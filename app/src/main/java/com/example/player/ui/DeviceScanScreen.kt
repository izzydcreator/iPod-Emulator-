package com.example.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LcdCobaltAccent
import com.example.ui.theme.LcdInkMuted
import com.example.ui.theme.LcdInkPrimary
import com.example.ui.theme.LcdInkSecondary
import com.example.ui.theme.LcdPlayGreen
import com.example.ui.theme.LcdSelectTop
import com.example.ui.theme.LcdTrackBg

/**
 * Retro LCD status view rendered inside [LcdScreen] when [ScreenRoute.DeviceScan] is active.
 * Fully offline: queries MediaStore locally and persists into `library.json`.
 */
@Composable
fun DeviceScanScreen(
    phase: ScanPhase,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onViewSongs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("device_scan_screen"),
        contentAlignment = Alignment.Center,
    ) {
        when (phase) {
            ScanPhase.Idle,
            ScanPhase.RequestingPermission,
            -> {
                ScanStatusCard(
                    iconTint = LcdCobaltAccent,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = LcdCobaltAccent,
                            modifier = Modifier.size(28.dp),
                        )
                    },
                    title = stringResource(R.string.scan_requesting_title),
                    subtitle = stringResource(R.string.scan_requesting_subtitle),
                    showProgress = true,
                )
            }

            is ScanPhase.Scanning -> {
                ScanStatusCard(
                    iconTint = LcdCobaltAccent,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = LcdCobaltAccent,
                            modifier = Modifier.size(28.dp),
                        )
                    },
                    title = stringResource(R.string.scan_progress_title),
                    subtitle = stringResource(R.string.scan_progress_found, phase.foundCount),
                    showProgress = true,
                )
            }

            is ScanPhase.Saving -> {
                ScanStatusCard(
                    iconTint = LcdCobaltAccent,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = LcdCobaltAccent,
                            modifier = Modifier.size(28.dp),
                        )
                    },
                    title = stringResource(R.string.scan_saving_title),
                    subtitle = stringResource(R.string.scan_saving_subtitle, phase.foundCount),
                    showProgress = true,
                )
            }

            is ScanPhase.Complete -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScanStatusCard(
                        iconTint = LcdPlayGreen,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = LcdPlayGreen,
                                modifier = Modifier.size(28.dp),
                            )
                        },
                        title = stringResource(R.string.scan_complete_title),
                        subtitle = phase.summaryText,
                        showProgress = false,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("scan_again_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.scan_again_button),
                                color = LcdInkSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Button(
                            onClick = onViewSongs,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LcdSelectTop,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("scan_view_songs_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.scan_view_songs_button),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            is ScanPhase.PermissionDenied -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScanStatusCard(
                        iconTint = Color(0xFFB3261E),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.FolderOff,
                                contentDescription = null,
                                tint = Color(0xFFB3261E),
                                modifier = Modifier.size(28.dp),
                            )
                        },
                        title = stringResource(R.string.scan_permission_denied_title),
                        subtitle = stringResource(R.string.scan_permission_denied_body),
                        showProgress = false,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("scan_open_settings_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.scan_open_settings_button),
                                color = LcdInkSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LcdSelectTop,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("scan_retry_permission_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.scan_retry_button),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            is ScanPhase.Error -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScanStatusCard(
                        iconTint = Color(0xFFB3261E),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFB3261E),
                                modifier = Modifier.size(28.dp),
                            )
                        },
                        title = stringResource(R.string.scan_error_title),
                        subtitle = phase.message,
                        showProgress = false,
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LcdSelectTop,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("scan_retry_error_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.scan_retry_button),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanStatusCard(
    iconTint: Color,
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    showProgress: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconTint.copy(alpha = 0.12f))
                .border(1.dp, iconTint.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                color = LcdInkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            ),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(
                color = LcdInkMuted,
                fontSize = 11.5.sp,
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("scan_status_subtitle"),
        )
        if (showProgress) {
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                color = LcdCobaltAccent,
                trackColor = LcdTrackBg,
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(3.dp)
                    .testTag("scan_progress_bar"),
            )
        }
    }
}
