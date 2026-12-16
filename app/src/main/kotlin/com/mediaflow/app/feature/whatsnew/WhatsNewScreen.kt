package com.mediaflow.app.feature.whatsnew

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.BuildConfig
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing

/**
 * S25 What's new screen matching Stitch 25-what-s-new.html.
 * Reads bullet points from assets/changelog.md and marks the version seen on dismiss.
 */
@Composable
fun WhatsNewScreen(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    versionName: String = BuildConfig.VERSION_NAME,
) {
    val context = LocalContext.current
    val spacing = LocalMediaFlowSpacing.current
    val notes = remember(context, versionName) {
        loadChangelogBullets(context)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Text(
                        text = stringResource(R.string.whatsnew_version_pill, versionName),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = stringResource(R.string.whatsnew_title, versionName),
                        style = MaterialTheme.typography.headlineLarge,
                    )
                }
            }

            if (notes.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.whatsnew_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(spacing.lg),
                    )
                }
            } else {
                notes.forEach { bullet ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(spacing.md),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = onDismiss,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.md)
                .defaultMinSize(minHeight = spacing.touchMin),
        ) {
            Text(
                text = stringResource(R.string.whatsnew_got_it),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

internal fun loadChangelogBullets(context: Context): List<String> = runCatching {
    context.assets.open("changelog.md").bufferedReader().useLines { lines ->
        parseLatestChangelogBullets(lines)
    }
}.getOrDefault(emptyList())

/** Parses bullets only from the first release section in changelog.md, stopping at the next heading. */
internal fun parseLatestChangelogBullets(lines: Sequence<String>): List<String> {
    val bullets = mutableListOf<String>()
    var seenHeading = false
    for (raw in lines) {
        val line = raw.trim()
        if (line.startsWith("#")) {
            if (seenHeading && bullets.isNotEmpty()) break
            seenHeading = true
            continue
        }
        if (line.startsWith("- ") || line.startsWith("* ")) {
            val item = line.drop(2).trim()
            if (item.isNotEmpty()) bullets.add(item)
        }
    }
    return bullets
}
