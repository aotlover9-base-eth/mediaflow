package com.mediaflow.app.connections.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.mediaflow.app.MainActivity
import com.mediaflow.app.R

/**
 * S27 Medium (4x2) home-screen widget matching Stitch 27-home-screen-widgets.html.
 */
@Composable
fun WidgetMedium(
    context: Context,
    state: RecentWidgetState,
) {
    when (state) {
        RecentWidgetState.Empty -> {
            WidgetMediumNotice(
                message = context.getString(R.string.widget_empty_title),
                buttonLabel = context.getString(R.string.widget_open_app),
            )
        }
        RecentWidgetState.MissingFile -> {
            WidgetMediumNotice(
                message = context.getString(R.string.widget_missing_title),
                buttonLabel = context.getString(R.string.widget_open_app),
            )
        }
        is RecentWidgetState.Ready -> {
            val mediaKey = ActionParameters.Key<String>(RecentVideoWidget.EXTRA_MEDIA_ID)
            val openAction = actionStartActivity<MainActivity>(
                parameters = actionParametersOf(mediaKey to state.mediaId),
            )
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(24.dp)
                    .background(GlanceTheme.colors.surface)
                    .clickable(openAction)
                    .padding(14.dp),
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .width(64.dp)
                            .height(48.dp)
                            .cornerRadius(12.dp)
                            .background(GlanceTheme.colors.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.thumbnail != null) {
                            Image(
                                provider = ImageProvider(state.thumbnail),
                                contentDescription = state.title,
                                contentScale = ContentScale.Crop,
                                modifier = GlanceModifier.fillMaxSize(),
                            )
                        } else if (state.qualityBadge != null) {
                            Text(
                                text = state.qualityBadge,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onPrimaryContainer,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.width(12.dp))

                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = state.title,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        Text(
                            text = state.timeSummary,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 12.sp,
                            ),
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(8.dp))

                LinearProgressIndicator(
                    progress = state.progressFraction,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .cornerRadius(3.dp),
                    color = GlanceTheme.colors.primary,
                    backgroundColor = GlanceTheme.colors.surfaceVariant,
                )

                Spacer(modifier = GlanceModifier.height(8.dp))

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(48.dp)
                            .cornerRadius(24.dp)
                            .clickable(actionRunCallback<WidgetPreviousAction>()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "⏮",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 16.sp,
                            ),
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(16.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(48.dp)
                            .cornerRadius(24.dp)
                            .background(GlanceTheme.colors.primary)
                            .clickable(actionRunCallback<WidgetPlayPauseAction>()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.isPlaying) "II" else "▶",
                            style = TextStyle(
                                color = GlanceTheme.colors.onPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(16.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(48.dp)
                            .cornerRadius(24.dp)
                            .clickable(actionRunCallback<WidgetNextAction>()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "⏭",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 16.sp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetMediumNotice(
    message: String,
    buttonLabel: String,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(GlanceTheme.colors.surface)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            ),
            modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(modifier = GlanceModifier.width(12.dp))
        Button(
            text = buttonLabel,
            onClick = actionStartActivity<MainActivity>(),
        )
    }
}
