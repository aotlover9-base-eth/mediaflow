package com.mediaflow.app.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.tokens.DesignTokens

/**
 * Picture-in-Picture layout showing only the video stage (or neutral artwork for audio-only media),
 * matching prompt.md §10.9 ("The PiP layout shows only the video").
 */
@Composable
fun PipLayout(
    isAudioOnly: Boolean,
    videoContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DesignTokens.Amoled.surface),
        contentAlignment = Alignment.Center,
    ) {
        videoContent()
        if (isAudioOnly) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = stringResource(R.string.player_audio_only),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
