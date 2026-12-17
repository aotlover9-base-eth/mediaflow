package com.mediaflow.app

import android.Manifest
import android.app.LocaleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mediaflow.app.connections.shortcuts.ShortcutTarget
import com.mediaflow.app.connections.shortcuts.ShortcutsHelper
import com.mediaflow.app.connections.widget.RecentVideoWidget
import com.mediaflow.app.core.design.theme.MediaFlowTheme
import com.mediaflow.app.core.design.theme.ThemeConfig
import com.mediaflow.app.core.security.LockPolicy
import com.mediaflow.app.data.library.MediaStoreScanner
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.network.LinkRepository
import com.mediaflow.app.data.network.LinkValidationResult
import com.mediaflow.app.data.network.LinkValidator
import com.mediaflow.app.data.network.ShareRepository
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.ReduceMotionOption
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.feature.videos.VideoFilter
import com.mediaflow.app.navigation.ExternalNavCommand
import com.mediaflow.app.navigation.MediaFlowNavHost
import com.mediaflow.app.navigation.Routes
import com.mediaflow.app.navigation.TopLevelRoute
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import com.mediaflow.app.player.pip.PipController
import com.mediaflow.app.player.service.PlaybackService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Single Activity (extending FragmentActivity for BiometricPrompt) hosting MediaFlow's theme,
 * app lock lifecycle, PiP auto-enter, external VIEW/SEND/shortcut/widget intents, and nav host.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var playbackController: PlaybackController
    @Inject lateinit var settingsStore: SettingsStore
    @Inject lateinit var pipController: PipController
    @Inject lateinit var linkRepository: LinkRepository
    @Inject lateinit var videoRepository: VideoRepository
    @Inject lateinit var thumbnailCache: ThumbnailCache

    private var isLocked by mutableStateOf(false)
    private var lockInitialized by mutableStateOf(false)
    private var wasStoppedInBackground = false
    private var lastBackgroundedAtMs = 0L
    private var isInPlayerRoute = false
    private var latestSettings = AppSettings()
    private var pendingExternalIntent: Intent? = null

    private val externalCommands = Channel<ExternalNavCommand>(Channel.BUFFERED)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState != null) {
            isLocked = savedInstanceState.getBoolean(KEY_IS_LOCKED, false)
            lockInitialized = savedInstanceState.getBoolean(KEY_LOCK_INITIALIZED, false)
            lastBackgroundedAtMs = savedInstanceState.getLong(KEY_LAST_BACKGROUNDED_MS, 0L)
        } else if (hasActionableIntent(intent)) {
            pendingExternalIntent = intent
        }

        playbackController.setOnPlaybackActiveListener {
            ensurePlaybackServiceStarted()
            requestNotificationPermissionIfNeeded()
        }

        setContent {
            val settingsState by settingsStore.settings.collectAsStateWithLifecycle(initialValue = null)
            val currentSettings = settingsState

            if (currentSettings == null) {
                MediaFlowTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {}
                }
            } else {
                latestSettings = currentSettings

                LaunchedEffect(currentSettings.appLanguage) {
                    applyAppLanguage(currentSettings.appLanguage)
                }

                LaunchedEffect(currentSettings, isLocked) {
                    if (!lockInitialized) {
                        lockInitialized = true
                        val pinConfigured = currentSettings.pinHash.isNotBlank() &&
                            currentSettings.pinSalt.isNotBlank()
                        if (LockPolicy.shouldLockOnLaunch(currentSettings.appLockEnabled, pinConfigured)) {
                            isLocked = true
                        }
                    }
                    val gatesCleared = !isLocked &&
                        currentSettings.onboardingDone &&
                        currentSettings.lastSeenVersion == BuildConfig.VERSION_NAME
                    if (gatesCleared && pendingExternalIntent != null) {
                        val toHandle = pendingExternalIntent
                        pendingExternalIntent = null
                        if (toHandle != null) {
                            handleIncomingIntent(toHandle)
                        }
                    }
                }

                // Push Glance widget updates on play/pause/item transitions and every 30s while playing.
                LaunchedEffect(playbackController) {
                    var lastPlaying: Boolean? = null
                    var lastMediaId: String? = null
                    launch {
                        while (true) {
                            delay(WIDGET_REFRESH_INTERVAL_MS)
                            if (playbackController.state.value.isPlaying) {
                                RecentVideoWidget.pushUpdate(applicationContext)
                            }
                        }
                    }
                    playbackController.state.collect { state ->
                        val mediaId = state.currentItem?.mediaId
                        if (lastPlaying != null && (state.isPlaying != lastPlaying || mediaId != lastMediaId)) {
                            RecentVideoWidget.pushUpdate(applicationContext)
                        }
                        lastPlaying = state.isPlaying
                        lastMediaId = mediaId
                    }
                }

                val reduceMotion = when (currentSettings.reduceMotion) {
                    ReduceMotionOption.ON -> true
                    ReduceMotionOption.OFF -> false
                    ReduceMotionOption.FOLLOW_SYSTEM -> isSystemReduceMotionEnabled()
                }
                val themeConfig = ThemeConfig(
                    themeMode = currentSettings.themeMode,
                    amoledBlack = currentSettings.amoledBlack,
                    colorSource = currentSettings.colorSource,
                    brandPalette = currentSettings.brandPalette,
                    compactDensity = currentSettings.compactDensity,
                    motionMode = currentSettings.motionMode,
                    reduceMotion = reduceMotion,
                    cornerRoundness = currentSettings.cornerRoundness,
                )

                MediaFlowTheme(config = themeConfig) {
                    MediaFlowNavHost(
                        playbackController = playbackController,
                        settings = currentSettings,
                        linkRepository = linkRepository,
                        isLocked = isLocked,
                        onUnlocked = {
                            isLocked = false
                            lastBackgroundedAtMs = 0L
                            lifecycleScope.launch {
                                settingsStore.update { it[SettingKeys.LAST_BACKGROUNDED_MS] = 0L }
                            }
                            val gatesCleared = currentSettings.onboardingDone &&
                                currentSettings.lastSeenVersion == BuildConfig.VERSION_NAME
                            val queued = pendingExternalIntent
                            if (gatesCleared && queued != null) {
                                pendingExternalIntent = null
                                handleIncomingIntent(queued)
                            }
                        },
                        loadThumbnail = thumbnailCache::loadThumbnail,
                        onMarkWhatsNewSeen = {
                            lifecycleScope.launch {
                                settingsStore.update {
                                    it[SettingKeys.LAST_SEEN_VERSION] = BuildConfig.VERSION_NAME
                                }
                            }
                        },
                        externalCommands = externalCommands.receiveAsFlow(),
                        onCurrentRouteChanged = { route ->
                            isInPlayerRoute = route == Routes.PLAYER
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!hasActionableIntent(intent)) return
        if (!lockInitialized || isLocked) {
            pendingExternalIntent = intent
        } else {
            handleIncomingIntent(intent)
        }
    }

    override fun onStart() {
        super.onStart()
        if (wasStoppedInBackground) {
            wasStoppedInBackground = false
            val settings = latestSettings
            val pinConfigured = settings.pinHash.isNotBlank() && settings.pinSalt.isNotBlank()
            val bgMs = if (lastBackgroundedAtMs > 0L) lastBackgroundedAtMs else settings.lastBackgroundedMs
            if (
                LockPolicy.shouldLockOnResume(
                    appLockEnabled = settings.appLockEnabled,
                    pinConfigured = pinConfigured,
                    lockAfterSeconds = settings.lockAfterSeconds,
                    lastBackgroundedMs = bgMs,
                    nowMs = System.currentTimeMillis(),
                )
            ) {
                isLocked = true
                if (playbackController.state.value.isPlaying) {
                    playbackController.pause()
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            wasStoppedInBackground = true
            val now = System.currentTimeMillis()
            lastBackgroundedAtMs = now
            lifecycleScope.launch {
                settingsStore.update { it[SettingKeys.LAST_BACKGROUNDED_MS] = now }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IS_LOCKED, isLocked)
        outState.putBoolean(KEY_LOCK_INITIALIZED, lockInitialized)
        outState.putLong(KEY_LAST_BACKGROUNDED_MS, lastBackgroundedAtMs)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        val playback = playbackController.state.value
        if (
            isInPlayerRoute &&
            playback.isPlaying &&
            latestSettings.pipOnHome &&
            !isInPictureInPictureMode &&
            !isLocked
        ) {
            pipController.enterPip(
                activity = this,
                isPlaying = true,
                autoEnterEnabled = true,
                videoWidth = playback.width,
                videoHeight = playback.height,
            )
        }
    }

    override fun onDestroy() {
        playbackController.setOnPlaybackActiveListener(null)
        super.onDestroy()
    }

    private fun handleIncomingIntent(intent: Intent) {
        // 1. Launcher shortcuts (action or shortcut_target extra)
        val shortcutTarget = ShortcutsHelper.resolveTarget(intent)
            ?: intent.getStringExtra(EXTRA_SHORTCUT_TARGET)?.let { raw ->
                ShortcutTarget.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            }
        if (shortcutTarget != null) {
            val command = when (shortcutTarget) {
                ShortcutTarget.CONTINUE_WATCHING ->
                    ExternalNavCommand.OpenTab(TopLevelRoute.Videos, VideoFilter.IN_PROGRESS)
                ShortcutTarget.VIDEOS ->
                    ExternalNavCommand.OpenTab(TopLevelRoute.Videos, VideoFilter.ALL)
                ShortcutTarget.IMAGES ->
                    ExternalNavCommand.OpenTab(TopLevelRoute.Images)
                ShortcutTarget.NETWORK ->
                    ExternalNavCommand.OpenTab(TopLevelRoute.Network)
            }
            externalCommands.trySend(command)
            return
        }

        // 2. Home-screen widget item tap
        val widgetMediaId = intent.getStringExtra(RecentVideoWidget.EXTRA_MEDIA_ID)
        if (!widgetMediaId.isNullOrBlank()) {
            lifecycleScope.launch {
                val entity = videoRepository.getVideoById(widgetMediaId)
                if (entity != null && !entity.isMissing) {
                    val item = QueueItem(
                        mediaId = entity.id,
                        uri = Uri.parse(entity.sourceUri),
                        title = entity.displayName,
                        mimeType = entity.mimeType,
                        durationMs = entity.durationMs,
                        width = entity.width,
                        height = entity.height,
                    )
                    playbackController.openQueue(listOf(item), startIndex = 0, startFromZero = false)
                    externalCommands.send(ExternalNavCommand.OpenPlayer)
                } else {
                    externalCommands.send(ExternalNavCommand.ShowMessage(getString(R.string.error_not_found)))
                }
            }
            return
        }

        // 3. ACTION_VIEW (content/file video or image URI, or http/https URL)
        if (intent.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            openExternalUri(uri, intent.type)
            return
        }

        // 4. ACTION_SEND (shared media URI or shared text containing an http/https URL)
        if (intent.action == Intent.ACTION_SEND) {
            val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            if (streamUri != null) {
                openExternalUri(streamUri, intent.type)
                return
            }

            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val extractedUrl = LinkValidator.extractFirstHttpUrl(sharedText)
            if (extractedUrl != null) {
                openHttpLink(extractedUrl, intent.type)
            } else {
                externalCommands.trySend(
                    ExternalNavCommand.ShowMessage(getString(R.string.network_shared_no_link)),
                )
            }
        }
    }

    private fun openExternalUri(uri: Uri, intentMime: String?) {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "http" || scheme == "https") {
            when (LinkValidator.validate(uri.toString())) {
                is LinkValidationResult.Valid -> openHttpLink(uri.toString(), intentMime)
                is LinkValidationResult.Invalid -> {
                    externalCommands.trySend(
                        ExternalNavCommand.ShowMessage(getString(R.string.network_shared_no_link)),
                    )
                }
            }
            return
        }

        val resolvedMime = intentMime?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: contentResolver.getType(uri).orEmpty()
        if (isImageMedia(uri, resolvedMime)) {
            val uriText = uri.toString()
            externalCommands.trySend(
                ExternalNavCommand.OpenImageViewer(
                    startIdOrUri = uriText,
                    orderedIdsOrUris = listOf(uriText),
                    startSlideshow = false,
                ),
            )
        } else {
            val title = resolveDisplayName(uri) ?: getString(R.string.app_name)
            val item = QueueItem(
                mediaId = MediaStoreScanner.sha256(uri.toString()),
                uri = uri,
                title = title,
                mimeType = resolvedMime.ifBlank { "video/*" },
            )
            playbackController.openQueue(listOf(item), startIndex = 0, startFromZero = false)
            externalCommands.trySend(ExternalNavCommand.OpenPlayer)
        }
    }

    private fun openHttpLink(url: String, intentMime: String?) {
        val uri = Uri.parse(url)
        val title = uri.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: uri.host
            ?: url
        val item = QueueItem(
            mediaId = ShareRepository.canonicalIdForUri(url),
            uri = uri,
            title = title,
            mimeType = intentMime?.takeIf { it.isNotBlank() } ?: "video/*",
        )
        playbackController.openQueue(listOf(item), startIndex = 0, startFromZero = true)
        externalCommands.trySend(ExternalNavCommand.OpenPlayer)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && cursor.moveToFirst()) {
                        return cursor.getString(idx)
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    private fun isImageMedia(uri: Uri, mimeType: String): Boolean {
        if (mimeType.startsWith("image/", ignoreCase = true)) return true
        val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return ext in IMAGE_EXTENSIONS
    }

    private fun hasActionableIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (ShortcutsHelper.resolveTarget(intent) != null) return true
        if (!intent.getStringExtra(EXTRA_SHORTCUT_TARGET).isNullOrBlank()) return true
        if (!intent.getStringExtra(RecentVideoWidget.EXTRA_MEDIA_ID).isNullOrBlank()) return true
        return intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEND
    }

    private fun isSystemReduceMotionEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f,
        ) == 0f
    }.getOrDefault(false)

    private fun applyAppLanguage(appLanguage: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = getSystemService(LocaleManager::class.java) ?: return
            val desired = if (appLanguage == "system" || appLanguage.isBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(appLanguage)
            }
            if (localeManager.applicationLocales != desired) {
                localeManager.applicationLocales = desired
            }
        } else if (appLanguage != "system" && appLanguage.isNotBlank()) {
            val target = Locale.forLanguageTag(appLanguage)
            if (Locale.getDefault() != target) {
                Locale.setDefault(target)
            }
        }
    }

    private fun ensurePlaybackServiceStarted() {
        val intent = Intent(this, PlaybackService::class.java)
        startService(intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        private const val KEY_IS_LOCKED = "is_locked"
        private const val KEY_LOCK_INITIALIZED = "lock_initialized"
        private const val KEY_LAST_BACKGROUNDED_MS = "last_backgrounded_ms"
        private const val EXTRA_SHORTCUT_TARGET = "shortcut_target"
        private const val WIDGET_REFRESH_INTERVAL_MS = 30_000L

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp")
    }
}
