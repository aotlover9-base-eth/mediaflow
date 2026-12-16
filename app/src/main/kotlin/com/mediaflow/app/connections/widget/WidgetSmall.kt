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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.mediaflow.app.MainActivity
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters

/**
 * S27 Small (2x2) home-screen widget matching Stitch 27-home-screen-widgets.html.
 */
@Composable
fun WidgetSmall(
    context: Context,
    state: RecentWidgetState,
) {
    when (state) {
        RecentWidgetState.Empty -> {
            WidgetSmallNotice(
                message = context.getString(R.string.widget_empty_title),
                buttonLabel = context.getString(R.string.widget_open_app),
            )
        }
        RecentWidgetState.MissingFile -> {
            WidgetSmallNotice(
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
                    .background(GlanceTheme.colors.primaryContainer)
                    .clickable(openAction)
                    .padding(12.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .cornerRadius(12.dp)
                        .background(GlanceTheme.colors.surfaceVariant),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    if (state.thumbnail != null) {
                        Image(
                            provider = ImageProvider(state.thumbnail),
                            contentDescription = state.title,
                            contentScale = ContentScale.Crop,
                            modifier = GlanceModifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = GlanceModifier
                            .padding(4.dp)
                            .cornerRadius(8.dp)
                            .background(GlanceTheme.colors.surface)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = Formatters.formatDuration(state.durationMs),
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(8.dp))

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.title,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(modifier = GlanceModifier.size(6.dp))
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
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetSmallNotice(
    message: String,
    buttonLabel: String,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(GlanceTheme.colors.surface)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        Button(
            text = buttonLabel,
            onClick = actionStartActivity<MainActivity>(),
        )
    }
}
