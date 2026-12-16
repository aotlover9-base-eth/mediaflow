package com.mediaflow.app.data.network

import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.security.SecretCipher
import com.mediaflow.app.data.db.daos.NetworkShareDao
import com.mediaflow.app.data.db.entities.NetworkShareEntity
import com.mediaflow.app.data.prefs.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class SavedShare(
    val id: Long,
    val shareType: ShareType,
    val host: String,
    val port: Int,
    val sharePath: String,
    val displayName: String,
    val username: String?,
    val hasSavedPassword: Boolean,
    val createdMs: Long,
) {
    val summaryAddress: String
        get() {
            val cleanPath = sharePath.trimStart('/')
            val portSuffix = if (port != shareType.defaultPort) ":$port" else ""
            return if (cleanPath.isEmpty()) "$host$portSuffix" else "$host$portSuffix/$cleanPath"
        }
}

data class ShareDraft(
    val id: Long = 0L,
    val shareType: ShareType,
    val host: String,
    val port: Int?,
    val sharePath: String,
    val username: String?,
    val password: String?,
    val keepExistingPasswordIfBlank: Boolean = false,
    val displayName: String,
)

enum class ShareValidationError {
    EMPTY_HOST,
    INVALID_HOST_SCHEME,
    INVALID_PORT,
    EMPTY_PATH,
    NFS_PATH_MUST_START_WITH_SLASH,
}

/**
 * Coordinates SMB and NFS share persistence, Keystore AES-256-GCM password encryption,
 * connection tests, and folder listing without ever exposing passwords in URLs or logs.
 */
@Singleton
class ShareRepository @Inject constructor(
    private val networkShareDao: NetworkShareDao,
    private val secretCipher: SecretCipher,
    private val smbNfsSource: SmbNfsSource,
    private val settingsStore: SettingsStore,
    private val dispatchers: DispatcherProvider,
) {

    fun observeShares(): Flow<List<SavedShare>> =
        networkShareDao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun getShare(id: Long): SavedShare? = withContext(dispatchers.io) {
        networkShareDao.getById(id)?.toModel()
    }

    fun validateDraft(draft: ShareDraft): ShareValidationError? {
        val host = draft.host.trim()
        if (host.isEmpty()) return ShareValidationError.EMPTY_HOST
        if (host.contains("://") || host.any { it.isWhitespace() }) {
            return ShareValidationError.INVALID_HOST_SCHEME
        }
        val port = draft.port
        if (port != null && port !in 1..65535) return ShareValidationError.INVALID_PORT
        val path = draft.sharePath.trim()
        if (path.isEmpty()) return ShareValidationError.EMPTY_PATH
        if (draft.shareType == ShareType.NFS && !path.startsWith("/")) {
            return ShareValidationError.NFS_PATH_MUST_START_WITH_SLASH
        }
        return null
    }

    suspend fun saveShare(draft: ShareDraft): AppResult<Long> = withContext(dispatchers.io) {
        val validationError = validateDraft(draft)
        if (validationError != null) {
            return@withContext AppResult.Failure(AppError.Unsupported(validationError.name))
        }

        val existing = if (draft.id > 0L) networkShareDao.getById(draft.id) else null
        var cipherText: String? = null
        var iv: String? = null

        val rawPassword = draft.password.orEmpty()
        if (rawPassword.isNotEmpty()) {
            when (val enc = secretCipher.encrypt(rawPassword)) {
                is AppResult.Success -> {
                    cipherText = enc.data.cipherTextBase64
                    iv = enc.data.ivBase64
                }
                is AppResult.Failure -> return@withContext enc
            }
        } else if (draft.keepExistingPasswordIfBlank && existing != null) {
            cipherText = existing.passwordCipher
            iv = existing.passwordIv
        }

        val resolvedPort = draft.port ?: draft.shareType.defaultPort
        val cleanHost = draft.host.trim()
        val cleanPath = draft.sharePath.trim()
        val cleanName = draft.displayName.trim().ifBlank {
            "$cleanHost (${draft.shareType.name})"
        }
        val entity = NetworkShareEntity(
            id = draft.id,
            shareType = draft.shareType.name,
            host = cleanHost,
            port = resolvedPort,
            sharePath = cleanPath,
            displayName = cleanName,
            username = draft.username?.trim()?.takeIf { it.isNotEmpty() },
            passwordCipher = cipherText,
            passwordIv = iv,
            createdMs = existing?.createdMs ?: System.currentTimeMillis(),
        )
        val savedId = networkShareDao.upsert(entity)
        smbNfsSource.invalidateShareCache(savedId)
        AppResult.Success(savedId)
    }

    suspend fun forgetPassword(shareId: Long) = withContext(dispatchers.io) {
        networkShareDao.clearPassword(shareId)
        smbNfsSource.invalidateShareCache(shareId)
    }

    suspend fun deleteShare(shareId: Long) = withContext(dispatchers.io) {
        networkShareDao.deleteById(shareId)
        smbNfsSource.invalidateShareCache(shareId)
    }

    suspend fun testConnection(draft: ShareDraft): AppResult<Int> = withContext(dispatchers.io) {
        val validationError = validateDraft(draft)
        if (validationError != null) {
            return@withContext AppResult.Failure(AppError.Unsupported(validationError.name))
        }
        val passwordToUse = when {
            !draft.password.isNullOrEmpty() -> draft.password
            draft.id > 0L && draft.keepExistingPasswordIfBlank -> {
                val entity = networkShareDao.getById(draft.id)
                when (val dec = decryptPasswordOrNull(entity)) {
                    is AppResult.Success -> dec.data
                    is AppResult.Failure -> return@withContext dec
                }
            }
            else -> null
        }
        val settings = settingsStore.settings.first()
        val config = ShareConnectionConfig(
            shareId = draft.id,
            shareType = draft.shareType,
            host = draft.host.trim(),
            port = draft.port ?: draft.shareType.defaultPort,
            sharePath = draft.sharePath.trim(),
            username = draft.username?.trim()?.takeIf { it.isNotEmpty() },
            password = passwordToUse,
        )
        when (val res = smbNfsSource.listDirectory(config, "", settings.networkTimeoutSeconds, forceRefresh = true)) {
            is AppResult.Success -> AppResult.Success(res.data.size)
            is AppResult.Failure -> res
        }
    }

    suspend fun listDirectory(
        shareId: Long,
        subPath: String = "",
        forceRefresh: Boolean = false,
    ): AppResult<List<NetworkBrowseEntry>> = withContext(dispatchers.io) {
        val entity = networkShareDao.getById(shareId)
            ?: return@withContext AppResult.Failure(AppError.NotFound("Share not found."))

        val decryptedPassword = when (val dec = decryptPasswordOrNull(entity)) {
            is AppResult.Success -> dec.data
            is AppResult.Failure -> return@withContext dec
        }
        val shareType = ShareType.entries.firstOrNull { it.name == entity.shareType } ?: ShareType.SMB
        val settings = settingsStore.settings.first()
        val config = ShareConnectionConfig(
            shareId = entity.id,
            shareType = shareType,
            host = entity.host,
            port = entity.port,
            sharePath = entity.sharePath,
            username = entity.username,
            password = decryptedPassword,
        )
        smbNfsSource.listDirectory(config, subPath, settings.networkTimeoutSeconds, forceRefresh)
    }

    private fun decryptPasswordOrNull(entity: NetworkShareEntity?): AppResult<String?> {
        if (entity == null) return AppResult.Success(null)
        val cipher = entity.passwordCipher
        val iv = entity.passwordIv
        if (cipher.isNullOrBlank() || iv.isNullOrBlank()) return AppResult.Success(null)
        return when (val decrypted = secretCipher.decrypt(cipher, iv)) {
            is AppResult.Success -> AppResult.Success(decrypted.data)
            is AppResult.Failure -> AppResult.Failure(
                AppError.AccessDenied("Saved password can't be read. Enter it again."),
            )
        }
    }

    private fun NetworkShareEntity.toModel(): SavedShare {
        val type = ShareType.entries.firstOrNull { it.name == shareType } ?: ShareType.SMB
        return SavedShare(
            id = id,
            shareType = type,
            host = host,
            port = port,
            sharePath = sharePath,
            displayName = displayName,
            username = username,
            hasSavedPassword = !passwordCipher.isNullOrBlank() && !passwordIv.isNullOrBlank(),
            createdMs = createdMs,
        )
    }

    companion object {
        fun canonicalIdForUri(cleanUri: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(cleanUri.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
