package com.mediaflow.app.core.common

import androidx.annotation.StringRes
import com.mediaflow.app.R

/**
 * Suggested recovery actions shown next to typed repository and engine errors.
 */
enum class SuggestedAction(@StringRes val labelRes: Int?) {
    Retry(R.string.action_retry),
    OpenSettings(R.string.action_open_settings),
    EditShare(R.string.action_edit_share),
    SkipToNext(R.string.action_skip_next),
    OpenFileInfo(R.string.action_open_file_info),
    None(null),
}

/**
 * Typed domain errors returned across repository and playback engine boundaries.
 * Converts low-level exceptions into predictable messages and recovery actions.
 */
sealed class AppError(
    @StringRes val messageRes: Int,
    val suggestedAction: SuggestedAction,
    val detail: String? = null,
) {
    class PermissionMissing(detail: String? = null) :
        AppError(R.string.error_permission_missing, SuggestedAction.OpenSettings, detail)

    class NotFound(detail: String? = null) :
        AppError(R.string.error_not_found, SuggestedAction.SkipToNext, detail)

    class Unsupported(detail: String? = null) :
        AppError(R.string.error_unsupported, SuggestedAction.OpenFileInfo, detail)

    class Corrupt(detail: String? = null) :
        AppError(R.string.error_corrupt, SuggestedAction.OpenFileInfo, detail)

    class NetworkUnavailable(detail: String? = null) :
        AppError(R.string.error_network_unavailable, SuggestedAction.Retry, detail)

    class NetworkTimeout(detail: String? = null) :
        AppError(R.string.error_network_timeout, SuggestedAction.Retry, detail)

    class AuthRequired(detail: String? = null) :
        AppError(R.string.error_auth_required, SuggestedAction.EditShare, detail)

    class AccessDenied(detail: String? = null) :
        AppError(R.string.error_access_denied, SuggestedAction.EditShare, detail)

    class CertificateUntrusted(detail: String? = null) :
        AppError(R.string.error_certificate_untrusted, SuggestedAction.EditShare, detail)

    class StorageFull(detail: String? = null) :
        AppError(R.string.error_storage_full, SuggestedAction.None, detail)

    class StorageUnavailable(detail: String? = null) :
        AppError(R.string.error_storage_unavailable, SuggestedAction.Retry, detail)

    class Cancelled(detail: String? = null) :
        AppError(R.string.error_cancelled, SuggestedAction.None, detail)

    class Unknown(detail: String? = null) :
        AppError(R.string.error_unknown, SuggestedAction.Retry, detail)
}
