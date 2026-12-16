package com.mediaflow.app.feature.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle

private data class NoticeEntry(
    val name: String,
    val version: String,
    val license: String,
    val purpose: String,
)

private val THIRD_PARTY_NOTICES = listOf(
    NoticeEntry("AndroidX Core / Activity / Lifecycle / Navigation", "1.x / 2.x", "Apache-2.0", "Android platform & Jetpack navigation"),
    NoticeEntry("Jetpack Compose & Material 3", "2026.12.00", "Apache-2.0", "Declarative UI & Material You components"),
    NoticeEntry("Dagger Hilt", "2.61", "Apache-2.0", "Compile-time dependency injection"),
    NoticeEntry("AndroidX Room", "2.8.5", "Apache-2.0", "Local SQLite persistence"),
    NoticeEntry("AndroidX DataStore", "1.3.0", "Apache-2.0", "Typed preference storage"),
    NoticeEntry("libVLC Android", "3.7.8", "LGPL-2.1-or-later", "Default media playback & SMB/NFS browsing"),
    NoticeEntry("libmpv Android", "1.1.0", "GPL-3.0-or-later / MIT", "Switchable high-accuracy playback engine"),
    NoticeEntry("AndroidX Media3 Session", "1.11.1", "Apache-2.0", "MediaSession, notification controls, Android Auto"),
    NoticeEntry("AndroidX DocumentFile & ExifInterface", "1.x", "Apache-2.0", "SAF folders and EXIF metadata"),
    NoticeEntry("AndroidX Glance", "1.2.0", "Apache-2.0", "Home-screen widgets"),
    NoticeEntry("AndroidX Biometric", "1.4.0", "Apache-2.0", "Fingerprint and face app lock"),
    NoticeEntry("Nunito, Roboto & Space Mono", "Google Fonts", "OFL-1.1 / Apache-2.0", "Display, body, and technical typography"),
)

private const val GPL3_SUMMARY = """GNU GENERAL PUBLIC LICENSE
Version 3, 29 June 2007

Copyright (C) 2007 Free Software Foundation, Inc. <https://fsf.org/>

Everyone is permitted to copy and distribute verbatim copies of this license document, but changing it is not allowed.

MediaFlow is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

MediaFlow is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the full LICENSE file in the source repository for complete terms and conditions:
https://www.gnu.org/licenses/gpl-3.0.txt"""

/**
 * S26 Licenses & third-party notices screen.
 */
@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                )
            }
            Text(
                text = stringResource(R.string.licenses_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val labels = listOf(
                stringResource(R.string.licenses_gpl_tab),
                stringResource(R.string.licenses_notices_tab),
            )
            labels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size),
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (selectedTab == 0) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = GPL3_SUMMARY,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(spacing.md),
                    )
                }
            } else {
                THIRD_PARTY_NOTICES.forEach { notice ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = notice.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = notice.license,
                                    style = MediaFlowMonoStyle,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = "${notice.version} • ${notice.purpose}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
