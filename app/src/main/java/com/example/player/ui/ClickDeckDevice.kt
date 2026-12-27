package com.example.player.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.player.data.DeviceAudioPermissions
import com.example.ui.theme.BackdropInner
import com.example.ui.theme.BackdropOuter
import com.example.ui.theme.ShellBottom
import com.example.ui.theme.ShellFaceSheen
import com.example.ui.theme.ShellMid
import com.example.ui.theme.ShellRimHighlight
import com.example.ui.theme.ShellRimShadow
import com.example.ui.theme.ShellTop

private val AUDIO_MIME_TYPES = arrayOf(
    "audio/mpeg",
    "audio/mp4",
    "audio/x-m4a",
    "audio/wav",
    "audio/x-wav",
    "audio/flac",
    "audio/x-flac",
    "audio/ogg",
    "application/ogg",
    "audio/*",
)

@Composable
fun ClickDeckApp(
    pendingSharedUris: List<android.net.Uri> = emptyList(),
    onConsumeSharedUris: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModel: ClickDeckViewModel = viewModel(
        factory = ClickDeckViewModel.factory(context),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onAppStopped()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pendingSharedUris) {
        if (pendingSharedUris.isNotEmpty()) {
            viewModel.onImportUrisSelected(pendingSharedUris)
            onConsumeSharedUris()
        }
    }

    // Zero-permission Android Storage Access Framework multi-file picker
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.onImportUrisSelected(uris)
    }

    LaunchedEffect(state.importRequestId) {
        if (state.importRequestId > 0L) {
            audioPickerLauncher.launch(AUDIO_MIME_TYPES)
        }
    }

    // Runtime audio permission requested only when the user taps Scan Device
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onScanPermissionResult(granted)
    }

    LaunchedEffect(state.scanPermissionRequestId) {
        if (state.scanPermissionRequestId > 0L) {
            val permission = DeviceAudioPermissions.requiredPermission()
            val alreadyGranted = ContextCompat.checkSelfPermission(
                context,
                permission,
            ) == PackageManager.PERMISSION_GRANTED
            if (alreadyGranted) {
                viewModel.onScanPermissionResult(granted = true)
            } else {
                audioPermissionLauncher.launch(permission)
            }
        }
    }

    BackHandler(enabled = state.canNavigateBack) {
        viewModel.onSystemBack()
    }

    // Dark studio backdrop with subtle vignette framing the anodized player body
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(BackdropInner, BackdropOuter),
                    radius = 1600f,
                ),
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shellShape = RoundedCornerShape(34.dp)

        Box(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxSize()
                .shadow(
                    elevation = 24.dp,
                    shape = shellShape,
                    ambientColor = ShellRimShadow,
                    spotColor = Color.Black,
                )
                .clip(shellShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ShellTop, ShellMid, ShellBottom),
                    ),
                )
                .border(width = 1.25.dp, color = ShellRimHighlight, shape = shellShape),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(ShellFaceSheen, Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.22f,
                    ),
                )
                val step = 6.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color(0x06FFFFFF),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f,
                    )
                    y += step
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
            ) {
                val maxWheelSize = min(maxWidth * 0.84f, maxHeight * 0.44f).coerceIn(190.dp, 290.dp)

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    LcdScreen(
                        state = state,
                        onItemTap = viewModel::onItemTap,
                        onToggleShuffle = viewModel::onToggleShuffle,
                        onToggleRepeat = viewModel::onToggleRepeat,
                        onSeekFraction = viewModel::onSeekFraction,
                        onSearchQuerySubmit = viewModel::onSearchQuerySubmit,
                        onDismissSearchOverlay = viewModel::onDismissSearchOverlay,
                        onOpenDownloadQueue = viewModel::onOpenDownloadQueue,
                        onRetryDeviceScan = viewModel::onStartDeviceScan,
                        onOpenAppSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                            runCatching { context.startActivity(intent) }
                        },
                        onViewSongsAfterScan = viewModel::onOpenSongsAfterScan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.hint_drag_wheel),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0x99A8B1BD),
                        ),
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    ClickWheel(
                        activeZone = state.activeZone,
                        scrollFeedback = state.scrollFeedback,
                        onRotate = viewModel::onWheelRotate,
                        onRotationEnd = viewModel::onWheelRotationEnded,
                        onZonePress = viewModel::onZonePress,
                        hapticsEnabled = state.wheelHapticsEnabled,
                        modifier = Modifier
                            .widthIn(max = maxWheelSize)
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    )
                }
            }
        }
    }
}
