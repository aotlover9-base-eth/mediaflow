package com.mediaflow.app.feature.network

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.network.LinkKind
import com.mediaflow.app.data.network.LinkRepository
import com.mediaflow.app.data.network.LinkValidationError
import com.mediaflow.app.data.network.LinkValidationResult
import com.mediaflow.app.data.network.LinkValidator
import com.mediaflow.app.data.network.NetworkBrowseEntry
import com.mediaflow.app.data.network.SavedLink
import com.mediaflow.app.data.network.SavedShare
import com.mediaflow.app.data.network.ShareDraft
import com.mediaflow.app.data.network.ShareRepository
import com.mediaflow.app.data.network.ShareType
import com.mediaflow.app.data.network.ShareValidationError
import com.mediaflow.app.data.network.SmbNfsSource
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class NetworkTab {
    SHARES,
    LINKS,
}

data class ShareFormState(
    val editingId: Long = 0L,
    val shareType: ShareType = ShareType.SMB,
    val host: String = "",
    val portText: String = "",
    val sharePath: String = "",
    val username: String = "",
    val password: String = "",
    val hasExistingPassword: Boolean = false,
    val displayName: String = "",
    val passwordVisible: Boolean = false,
    val isTesting: Boolean = false,
    val testItemCount: Int? = null,
    val testError: AppError? = null,
    val validationError: ShareValidationError? = null,
)

data class LinkFormState(
    val editingId: Long = 0L,
    val url: String = "",
    val displayName: String = "",
    val detectedKind: LinkKind? = null,
    val allowUntrustedCert: Boolean = false,
    val validationError: LinkValidationError? = null,
    val submitError: AppError? = null,
)

data class ActiveShareBrowseState(
    val share: SavedShare,
    val currentSubPath: String = "",
    val isLoading: Boolean = false,
    val entries: List<NetworkBrowseEntry> = emptyList(),
    val error: AppError? = null,
)

data class NetworkUiState(
    val activeTab: NetworkTab = NetworkTab.SHARES,
    val shares: List<SavedShare> = emptyList(),
    val links: List<SavedLink> = emptyList(),
    val isOnline: Boolean = true,
    val globalAllowUntrustedCerts: Boolean = false,
    val activeBrowse: ActiveShareBrowseState? = null,
    val shareSheet: ShareFormState? = null,
    val linkSheet: LinkFormState? = null,
) {
    val hasSources: Boolean
        get() = shares.isNotEmpty() || links.isNotEmpty()
}

sealed interface NetworkEvent {
    data class SelectTab(val tab: NetworkTab) : NetworkEvent
    data object AddShareClicked : NetworkEvent
    data object AddLinkClicked : NetworkEvent
    data class EditShareClicked(val share: SavedShare) : NetworkEvent
    data class TestSavedShareClicked(val share: SavedShare) : NetworkEvent
    data class ForgetSharePasswordClicked(val shareId: Long) : NetworkEvent
    data class RemoveShareClicked(val shareId: Long) : NetworkEvent
    data class OpenShare(val share: SavedShare) : NetworkEvent
    data class OpenBrowseEntry(val entry: NetworkBrowseEntry) : NetworkEvent
    data object BrowseUpClicked : NetworkEvent
    data object RefreshBrowseClicked : NetworkEvent
    data object CloseBrowseClicked : NetworkEvent

    data class UpdateShareForm(val transform: (ShareFormState) -> ShareFormState) : NetworkEvent
    data object TestShareFormClicked : NetworkEvent
    data object SaveShareFormClicked : NetworkEvent
    data object DismissShareSheet : NetworkEvent

    data class UpdateLinkForm(val transform: (LinkFormState) -> LinkFormState) : NetworkEvent
    data class PasteLinkUrl(val text: String) : NetworkEvent
    data object SaveLinkFormClicked : NetworkEvent
    data object DismissLinkSheet : NetworkEvent

    data class PlaySavedLink(val link: SavedLink) : NetworkEvent
    data class EditSavedLink(val link: SavedLink) : NetworkEvent
    data class RemoveSavedLink(val linkId: Long) : NetworkEvent
    data object RefreshConnectivity : NetworkEvent
}

sealed interface NetworkEffect {
    data class ShowMessage(val text: String? = null, val messageRes: Int? = null, val argInt: Int? = null) : NetworkEffect
    data object OpenPlayer : NetworkEffect
}

/**
 * Coordinates S09 Network tab: saved SMB/NFS shares, direct HTTP/HLS/DASH links,
 * folder browsing, connection testing, and Add/Edit bottom sheets.
 */
@HiltViewModel
class NetworkViewModel @Inject constructor(
    private val shareRepository: ShareRepository,
    private val linkRepository: LinkRepository,
    private val smbNfsSource: SmbNfsSource,
    private val settingsStore: SettingsStore,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private data class LocalState(
        val activeTab: NetworkTab = NetworkTab.SHARES,
        val isOnline: Boolean = true,
        val activeBrowse: ActiveShareBrowseState? = null,
        val shareSheet: ShareFormState? = null,
        val linkSheet: LinkFormState? = null,
    )

    private val localState = MutableStateFlow(
        LocalState(isOnline = smbNfsSource.hasNetworkConnection()),
    )

    val uiState: StateFlow<NetworkUiState> = combine(
        shareRepository.observeShares(),
        linkRepository.observeLinks(),
        settingsStore.settings,
        localState,
    ) { shares, links, settings, local ->
        NetworkUiState(
            activeTab = local.activeTab,
            shares = shares,
            links = links,
            isOnline = local.isOnline,
            globalAllowUntrustedCerts = settings.allowUntrustedCerts,
            activeBrowse = local.activeBrowse,
            shareSheet = local.shareSheet,
            linkSheet = local.linkSheet,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NetworkUiState(isOnline = smbNfsSource.hasNetworkConnection()),
    )

    private val _effects = Channel<NetworkEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: NetworkEvent) {
        when (event) {
            is NetworkEvent.SelectTab -> localState.update { it.copy(activeTab = event.tab) }
            NetworkEvent.AddShareClicked -> localState.update {
                it.copy(shareSheet = ShareFormState(), linkSheet = null)
            }
            NetworkEvent.AddLinkClicked -> localState.update {
                it.copy(linkSheet = LinkFormState(), shareSheet = null)
            }
            is NetworkEvent.EditShareClicked -> localState.update {
                it.copy(
                    shareSheet = ShareFormState(
                        editingId = event.share.id,
                        shareType = event.share.shareType,
                        host = event.share.host,
                        portText = if (event.share.port == event.share.shareType.defaultPort) "" else event.share.port.toString(),
                        sharePath = event.share.sharePath,
                        username = event.share.username.orEmpty(),
                        password = "",
                        hasExistingPassword = event.share.hasSavedPassword,
                        displayName = event.share.displayName,
                    ),
                )
            }
            is NetworkEvent.TestSavedShareClicked -> testSavedShare(event.share)
            is NetworkEvent.ForgetSharePasswordClicked -> viewModelScope.launch {
                shareRepository.forgetPassword(event.shareId)
                _effects.send(NetworkEffect.ShowMessage(messageRes = R.string.network_password_forgotten))
            }
            is NetworkEvent.RemoveShareClicked -> viewModelScope.launch {
                shareRepository.deleteShare(event.shareId)
                localState.update { state ->
                    if (state.activeBrowse?.share?.id == event.shareId) state.copy(activeBrowse = null) else state
                }
            }
            is NetworkEvent.OpenShare -> browseShare(event.share, "", forceRefresh = false)
            is NetworkEvent.OpenBrowseEntry -> {
                val browse = localState.value.activeBrowse ?: return
                if (event.entry.isDirectory) {
                    browseShare(browse.share, event.entry.relativePath, forceRefresh = false)
                } else {
                    playNetworkEntry(event.entry)
                }
            }
            NetworkEvent.BrowseUpClicked -> {
                val browse = localState.value.activeBrowse ?: return
                if (browse.currentSubPath.isEmpty()) {
                    localState.update { it.copy(activeBrowse = null) }
                } else {
                    val parent = browse.currentSubPath.substringBeforeLast('/', "")
                    browseShare(browse.share, parent, forceRefresh = false)
                }
            }
            NetworkEvent.RefreshBrowseClicked -> {
                val browse = localState.value.activeBrowse ?: return
                browseShare(browse.share, browse.currentSubPath, forceRefresh = true)
            }
            NetworkEvent.CloseBrowseClicked -> localState.update { it.copy(activeBrowse = null) }

            is NetworkEvent.UpdateShareForm -> localState.update { state ->
                val current = state.shareSheet ?: return@update state
                val updated = event.transform(current).copy(
                    validationError = null,
                    testError = null,
                    testItemCount = null,
                )
                state.copy(shareSheet = updated)
            }
            NetworkEvent.TestShareFormClicked -> testShareForm()
            NetworkEvent.SaveShareFormClicked -> saveShareForm()
            NetworkEvent.DismissShareSheet -> localState.update { it.copy(shareSheet = null) }

            is NetworkEvent.UpdateLinkForm -> localState.update { state ->
                val current = state.linkSheet ?: return@update state
                val updated = event.transform(current)
                val detected = if (updated.url.isNotBlank()) LinkValidator.detectKind(updated.url) else null
                state.copy(
                    linkSheet = updated.copy(
                        detectedKind = detected,
                        validationError = null,
                        submitError = null,
                    ),
                )
            }
            is NetworkEvent.PasteLinkUrl -> {
                val extracted = LinkValidator.extractFirstHttpUrl(event.text) ?: event.text.trim()
                onEvent(NetworkEvent.UpdateLinkForm { it.copy(url = extracted) })
            }
            NetworkEvent.SaveLinkFormClicked -> saveLinkForm()
            NetworkEvent.DismissLinkSheet -> localState.update { it.copy(linkSheet = null) }

            is NetworkEvent.PlaySavedLink -> playSavedLink(event.link)
            is NetworkEvent.EditSavedLink -> localState.update {
                it.copy(
                    linkSheet = LinkFormState(
                        editingId = event.link.id,
                        url = event.link.url,
                        displayName = event.link.displayName,
                        detectedKind = event.link.kind,
                        allowUntrustedCert = event.link.allowUntrustedCert,
                    ),
                )
            }
            is NetworkEvent.RemoveSavedLink -> viewModelScope.launch {
                linkRepository.deleteLink(event.linkId)
            }
            NetworkEvent.RefreshConnectivity -> localState.update {
                it.copy(isOnline = smbNfsSource.hasNetworkConnection())
            }
        }
    }

    private fun browseShare(share: SavedShare, subPath: String, forceRefresh: Boolean) {
        localState.update {
            it.copy(
                isOnline = smbNfsSource.hasNetworkConnection(),
                activeBrowse = ActiveShareBrowseState(
                    share = share,
                    currentSubPath = subPath,
                    isLoading = true,
                ),
            )
        }
        viewModelScope.launch {
            when (val res = shareRepository.listDirectory(share.id, subPath, forceRefresh)) {
                is AppResult.Success -> {
                    localState.update { state ->
                        val browse = state.activeBrowse ?: return@update state
                        if (browse.share.id != share.id || browse.currentSubPath != subPath) return@update state
                        state.copy(
                            activeBrowse = browse.copy(
                                isLoading = false,
                                entries = res.data,
                                error = null,
                            ),
                        )
                    }
                }
                is AppResult.Failure -> {
                    localState.update { state ->
                        val browse = state.activeBrowse ?: return@update state
                        if (browse.share.id != share.id || browse.currentSubPath != subPath) return@update state
                        state.copy(
                            activeBrowse = browse.copy(
                                isLoading = false,
                                error = res.error,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun testSavedShare(share: SavedShare) {
        viewModelScope.launch {
            val draft = ShareDraft(
                id = share.id,
                shareType = share.shareType,
                host = share.host,
                port = share.port,
                sharePath = share.sharePath,
                username = share.username,
                password = null,
                keepExistingPasswordIfBlank = true,
                displayName = share.displayName,
            )
            when (val res = shareRepository.testConnection(draft)) {
                is AppResult.Success -> _effects.send(
                    NetworkEffect.ShowMessage(messageRes = R.string.network_test_connected, argInt = res.data),
                )
                is AppResult.Failure -> _effects.send(
                    NetworkEffect.ShowMessage(text = res.error.detail, messageRes = res.error.messageRes),
                )
            }
        }
    }

    private fun testShareForm() {
        val form = localState.value.shareSheet ?: return
        val draft = form.toDraftOrError()
        if (draft.second != null) {
            localState.update { it.copy(shareSheet = form.copy(validationError = draft.second)) }
            return
        }
        val validDraft = draft.first ?: return
        localState.update {
            it.copy(shareSheet = form.copy(isTesting = true, testError = null, testItemCount = null))
        }
        viewModelScope.launch {
            when (val res = shareRepository.testConnection(validDraft)) {
                is AppResult.Success -> localState.update { state ->
                    state.copy(
                        shareSheet = state.shareSheet?.copy(
                            isTesting = false,
                            testItemCount = res.data,
                            testError = null,
                        ),
                    )
                }
                is AppResult.Failure -> localState.update { state ->
                    state.copy(
                        shareSheet = state.shareSheet?.copy(
                            isTesting = false,
                            testError = res.error,
                        ),
                    )
                }
            }
        }
    }

    private fun saveShareForm() {
        val form = localState.value.shareSheet ?: return
        val (draft, error) = form.toDraftOrError()
        if (error != null || draft == null) {
            localState.update { it.copy(shareSheet = form.copy(validationError = error)) }
            return
        }
        viewModelScope.launch {
            when (val res = shareRepository.saveShare(draft)) {
                is AppResult.Success -> localState.update { it.copy(shareSheet = null, activeTab = NetworkTab.SHARES) }
                is AppResult.Failure -> _effects.send(
                    NetworkEffect.ShowMessage(text = res.error.detail, messageRes = res.error.messageRes),
                )
            }
        }
    }

    private fun saveLinkForm() {
        val form = localState.value.linkSheet ?: return
        when (val validation = LinkValidator.validate(form.url)) {
            is LinkValidationResult.Invalid -> {
                localState.update { it.copy(linkSheet = form.copy(validationError = validation.reason)) }
            }
            is LinkValidationResult.Valid -> {
                viewModelScope.launch {
                    when (
                        val res = linkRepository.saveLink(
                            url = validation.normalizedUrl,
                            displayName = form.displayName,
                            allowUntrustedCert = form.allowUntrustedCert,
                            existingId = form.editingId,
                        )
                    ) {
                        is AppResult.Success -> localState.update {
                            it.copy(linkSheet = null, activeTab = NetworkTab.LINKS)
                        }
                        is AppResult.Failure -> localState.update {
                            it.copy(linkSheet = form.copy(submitError = res.error))
                        }
                    }
                }
            }
        }
    }

    private fun playNetworkEntry(entry: NetworkBrowseEntry) {
        val item = QueueItem(
            mediaId = ShareRepository.canonicalIdForUri(entry.cleanUri),
            uri = Uri.parse(entry.cleanUri),
            title = entry.name,
            mimeType = entry.mimeType,
        )
        playbackController.openQueue(listOf(item), startIndex = 0, startFromZero = false)
        viewModelScope.launch {
            _effects.send(NetworkEffect.OpenPlayer)
        }
    }

    private fun playSavedLink(link: SavedLink) {
        viewModelScope.launch {
            when (val probe = linkRepository.probeLink(link.url, link.allowUntrustedCert)) {
                is AppResult.Success -> {
                    val finalUri = Uri.parse(probe.data.finalUrl)
                    val item = QueueItem(
                        mediaId = ShareRepository.canonicalIdForUri(link.url),
                        uri = finalUri,
                        title = link.displayName,
                        mimeType = probe.data.contentType ?: "video/*",
                    )
                    playbackController.openQueue(listOf(item), startIndex = 0, startFromZero = true)
                    _effects.send(NetworkEffect.OpenPlayer)
                }
                is AppResult.Failure -> {
                    _effects.send(
                        NetworkEffect.ShowMessage(text = probe.error.detail, messageRes = probe.error.messageRes),
                    )
                }
            }
        }
    }

    private fun ShareFormState.toDraftOrError(): Pair<ShareDraft?, ShareValidationError?> {
        val parsedPort = if (portText.isBlank()) {
            null
        } else {
            val p = portText.trim().toIntOrNull()
            if (p == null || p !in 1..65535) return null to ShareValidationError.INVALID_PORT
            p
        }
        val draft = ShareDraft(
            id = editingId,
            shareType = shareType,
            host = host,
            port = parsedPort,
            sharePath = sharePath,
            username = username,
            password = password,
            keepExistingPasswordIfBlank = hasExistingPassword,
            displayName = displayName,
        )
        val err = shareRepository.validateDraft(draft)
        return if (err != null) null to err else draft to null
    }
}
