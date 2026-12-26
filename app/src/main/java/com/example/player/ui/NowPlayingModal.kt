package com.example.player.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.model.PlayerState
import com.example.player.model.RepeatMode
import com.example.ui.theme.LcdBgBottom
import com.example.ui.theme.LcdBgTop
import com.example.ui.theme.LcdCobaltAccent
import com.example.ui.theme.LcdInkMuted
import com.example.ui.theme.LcdInkPrimary
import com.example.ui.theme.LcdInkSecondary
import com.example.ui.theme.LcdPlayGreen
import com.example.ui.theme.LcdSelectBottom
import com.example.ui.theme.LcdSelectMid
import com.example.ui.theme.LcdSelectTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Classic monochrome-styled Now Playing modal overlay with extracted album art,
 * live progress bar, diamond scrub handle, and Shuffle/Repeat controls.
 */
@Composable
fun NowPlayingModal(
    playerState: PlayerState,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playerState.currentTrack
    val progress = playerState.progressFraction
    val shuffleCd = stringResource(R.string.cd_toggle_shuffle)
    val repeatCd = stringResource(R.string.cd_toggle_repeat)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(LcdBgTop, LcdBgBottom)))
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("now_playing_modal"),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (playerState.queue.isNotEmpty()) {
                        stringResource(R.string.now_playing_queue_pos, playerState.index + 1, playerState.queue.size)
                    } else {
                        "—"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = LcdInkSecondary,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.testTag("now_playing_queue_pos"),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (playerState.isPlaying) "PLAYING" else "PAUSED",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (playerState.isPlaying) LcdPlayGreen else LcdInkMuted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                    ),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleShuffle)
                        .testTag("btn_toggle_shuffle")
                        .semantics { contentDescription = shuffleCd },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (playerState.shuffle) Color(0x222E74CE) else Color.Transparent)
                            .border(
                                width = if (playerState.shuffle) 1.dp else 0.dp,
                                color = if (playerState.shuffle) LcdCobaltAccent else Color.Transparent,
                                shape = RoundedCornerShape(5.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            tint = if (playerState.shuffle) LcdCobaltAccent else LcdInkMuted.copy(alpha = 0.55f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleRepeat)
                        .testTag("btn_toggle_repeat")
                        .semantics { contentDescription = repeatCd },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (playerState.repeat != RepeatMode.OFF) Color(0x222E74CE) else Color.Transparent)
                            .border(
                                width = if (playerState.repeat != RepeatMode.OFF) 1.dp else 0.dp,
                                color = if (playerState.repeat != RepeatMode.OFF) LcdCobaltAccent else Color.Transparent,
                                shape = RoundedCornerShape(5.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = if (playerState.repeat == RepeatMode.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = null,
                            tint = if (playerState.repeat != RepeatMode.OFF) LcdCobaltAccent else LcdInkMuted.copy(alpha = 0.55f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // Split classic Now Playing layout: extracted monochrome-tinted artwork or disc fallback
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtworkView(
                artworkPath = track?.artworkPath,
                isPlaying = playerState.isPlaying,
                albumDescription = track?.album ?: "Album artwork",
                modifier = Modifier
                    .fillMaxWidth(0.40f)
                    .aspectRatio(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = track?.title ?: "No Track",
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = LcdInkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("now_playing_title"),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = track?.artist ?: "—",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = LcdInkSecondary,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = track?.album ?: "",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = LcdInkMuted,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Classic glossy progress bar + diamond scrub handle + direct tap/drag seek
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            if (size.width > 0) {
                                onSeekFraction((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            if (size.width > 0) {
                                onSeekFraction((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    .testTag("now_playing_progress_bar"),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp),
                ) {
                    val barH = 10.dp.toPx()
                    val barTop = (size.height - barH) / 2f
                    val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())

                    drawRoundRect(
                        color = Color(0xFFC8D2DF),
                        topLeft = Offset(0f, barTop),
                        size = Size(size.width, barH),
                        cornerRadius = r,
                    )

                    val fillW = (size.width * progress).coerceIn(0f, size.width)
                    if (fillW > 0.5f) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(LcdSelectTop, LcdSelectMid, LcdSelectBottom),
                                startY = barTop,
                                endY = barTop + barH,
                            ),
                            topLeft = Offset(0f, barTop),
                            size = Size(fillW, barH),
                            cornerRadius = r,
                        )
                        drawLine(
                            color = Color(0x55FFFFFF),
                            start = Offset(2.dp.toPx(), barTop + 1.5.dp.toPx()),
                            end = Offset((fillW - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()), barTop + 1.5.dp.toPx()),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    drawRoundRect(
                        color = if (playerState.isScrubMode) LcdCobaltAccent else Color(0xFF8C9AAD),
                        topLeft = Offset(0f, barTop),
                        size = Size(size.width, barH),
                        cornerRadius = r,
                        style = Stroke(width = if (playerState.isScrubMode) 1.5.dp.toPx() else 0.75.dp.toPx()),
                    )

                    if (playerState.isScrubMode) {
                        val cx = fillW.coerceIn(7.dp.toPx(), size.width - 7.dp.toPx())
                        val cy = size.height / 2f
                        val d = 7.dp.toPx()
                        val diamond = Path().apply {
                            moveTo(cx, cy - d)
                            lineTo(cx + d, cy)
                            lineTo(cx, cy + d)
                            lineTo(cx - d, cy)
                            close()
                        }
                        drawPath(path = diamond, color = LcdCobaltAccent)
                        drawPath(path = diamond, color = Color.White, style = Stroke(width = 1.5.dp.toPx()))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTime(playerState.positionSec),
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (playerState.isScrubMode) LcdCobaltAccent else LcdInkPrimary,
                        fontWeight = if (playerState.isScrubMode) FontWeight.Bold else FontWeight.Medium,
                    ),
                    modifier = Modifier.testTag("now_playing_elapsed"),
                )
                Text(
                    text = if (playerState.effectiveDurationMs > 0) {
                        "-${formatTime(playerState.remainingSec)}"
                    } else {
                        "0:00"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (playerState.isScrubMode) LcdCobaltAccent else LcdInkSecondary,
                    ),
                    modifier = Modifier.testTag("now_playing_remaining"),
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = stringResource(
                    if (playerState.isScrubMode) R.string.now_playing_scrub_hint else R.string.now_playing_footer_hint,
                ),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (playerState.isScrubMode) LcdCobaltAccent else LcdInkMuted,
                    fontSize = 9.5.sp,
                    fontWeight = if (playerState.isScrubMode) FontWeight.Bold else FontWeight.Normal,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("now_playing_hint"),
            )
        }
    }
}

private fun formatTime(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%d:%02d".format(mins, secs)
}

@Composable
private fun TrackArtworkView(
    artworkPath: String?,
    isPlaying: Boolean,
    albumDescription: String,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = artworkPath) {
        value = if (artworkPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(artworkPath)
                    if (file.exists()) {
                        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                    } else null
                }.getOrNull()
            }
        }
    }

    val classicMonoFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.28f) })
    }

    val shape = RoundedCornerShape(6.dp)
    if (bitmap != null) {
        Box(
            modifier = modifier
                .clip(shape)
                .border(1.dp, Color(0xFF8B98A9), shape)
                .testTag("now_playing_artwork_image"),
        ) {
            Image(
                bitmap = bitmap!!,
                contentDescription = albumDescription,
                contentScale = ContentScale.Crop,
                colorFilter = classicMonoFilter,
                modifier = Modifier.fillMaxSize(),
            )
            // Subtle inner glass edge sheen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0x24FFFFFF), Color.Transparent, Color(0x18000000)),
                        ),
                    ),
            )
        }
    } else {
        MonochromeVinylFallback(isPlaying = isPlaying, modifier = modifier)
    }
}

@Composable
private fun MonochromeVinylFallback(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val spinTransition = rememberInfiniteTransition(label = "vinyl_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart,
        ),
        label = "vinyl_angle",
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF2B313A), Color(0xFF47505E), Color(0xFF1E232A)),
                ),
            )
            .border(1.dp, Color(0xFF8B98A9), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = minOf(size.width, size.height) / 2f
            rotate(degrees = if (isPlaying) spinAngle else 0f, pivot = c) {
                drawCircle(
                    color = Color(0xFF14181E),
                    radius = r,
                    center = c,
                )
                for (scale in listOf(0.84f, 0.70f, 0.56f)) {
                    drawCircle(
                        color = Color(0x28FFFFFF),
                        radius = r * scale,
                        center = c,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
                drawArc(
                    color = Color(0x36FFFFFF),
                    startAngle = -55f,
                    sweepAngle = 42f,
                    useCenter = false,
                    topLeft = Offset(c.x - r * 0.74f, c.y - r * 0.74f),
                    size = Size(r * 1.48f, r * 1.48f),
                    style = Stroke(width = 4.dp.toPx()),
                )
                drawCircle(
                    color = Color(0xFFC5CFD9),
                    radius = r * 0.34f,
                    center = c,
                )
                drawCircle(
                    color = Color(0xFF232830),
                    radius = r * 0.11f,
                    center = c,
                )
            }
        }
    }
}
