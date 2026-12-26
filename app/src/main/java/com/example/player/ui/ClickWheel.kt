package com.example.player.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.model.WheelScrollFeedback
import com.example.player.model.WheelZone
import com.example.ui.theme.WheelCenterBottom
import com.example.ui.theme.WheelCenterGlow
import com.example.ui.theme.WheelCenterPressedBottom
import com.example.ui.theme.WheelCenterPressedTop
import com.example.ui.theme.WheelCenterRim
import com.example.ui.theme.WheelCenterTop
import com.example.ui.theme.WheelDarkGroove
import com.example.ui.theme.WheelGlowColor
import com.example.ui.theme.WheelGroove
import com.example.ui.theme.WheelLabelColor
import com.example.ui.theme.WheelRimDark
import com.example.ui.theme.WheelRimLight
import com.example.ui.theme.WheelRingInner
import com.example.ui.theme.WheelRingMid
import com.example.ui.theme.WheelRingOuter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun ClickWheel(
    activeZone: WheelZone?,
    scrollFeedback: WheelScrollFeedback,
    onRotate: (deltaTicks: Int, multiplier: Int, angleRad: Float) -> Unit,
    onRotationEnd: () -> Unit,
    onZonePress: (WheelZone) -> Unit,
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true,
) {
    val view = LocalView.current
    val density = LocalDensity.current

    val currentOnRotate by rememberUpdatedState(onRotate)
    val currentOnRotationEnd by rememberUpdatedState(onRotationEnd)
    val currentOnZonePress by rememberUpdatedState(onZonePress)
    val currentHapticsEnabled by rememberUpdatedState(hapticsEnabled)

    var pressedZone by remember { mutableStateOf<WheelZone?>(null) }
    var isDraggingRing by remember { mutableStateOf(false) }
    var fingerAngleRad by remember { mutableStateOf(0f) }

    val centerPressed = pressedZone == WheelZone.SELECT || activeZone == WheelZone.SELECT
    val centerScale by animateFloatAsState(
        targetValue = if (centerPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "center_button_scale",
    )
    val displayZone = pressedZone ?: activeZone

    val dragThresholdPx = with(density) { 8.dp.toPx() }
    val wheelCd = stringResource(R.string.wheel_cd_surface)
    val menuCd = stringResource(R.string.wheel_cd_menu)
    val nextCd = stringResource(R.string.wheel_cd_next)
    val playPauseCd = stringResource(R.string.wheel_cd_play_pause)
    val prevCd = stringResource(R.string.wheel_cd_prev)
    val selectCd = stringResource(R.string.wheel_cd_select)

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .testTag("click_wheel"),
        contentAlignment = Alignment.Center,
    ) {
        val wheelSizePx = with(density) { maxWidth.toPx() }
        val outerRadiusPx = wheelSizePx * 0.5f
        val innerRadiusPx = outerRadiusPx * 0.36f
        val labelOffsetPx = outerRadiusPx * 0.69f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = wheelCd
                    customActions = listOf(
                        CustomAccessibilityAction("Scroll down") {
                            currentOnRotate(1, 1, 0f)
                            true
                        },
                        CustomAccessibilityAction("Scroll up") {
                            currentOnRotate(-1, 1, 0f)
                            true
                        },
                    )
                }
                .pointerInput(wheelSizePx) {
                    val accumulator = WheelDetentAccumulator()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = ClickWheelMath.distance(down.position.x, down.position.y, cx, cy)
                        val outerR = minOf(cx, cy)
                        val innerR = outerR * 0.36f

                        if (r > outerR * 1.06f) return@awaitEachGesture

                        if (r <= innerR) {
                            // Center SELECT button gesture
                            pressedZone = WheelZone.SELECT
                            var movedOutside = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val curR = ClickWheelMath.distance(change.position.x, change.position.y, cx, cy)
                                movedOutside = curR > innerR * 1.25f
                                pressedZone = if (movedOutside) null else WheelZone.SELECT
                            }
                            pressedZone = null
                            if (!movedOutside) {
                                if (currentHapticsEnabled) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                currentOnZonePress(WheelZone.SELECT)
                            }
                        } else {
                            // Outer wheel ring: either tap one of the 4 cardinal zones or drag to rotate
                            val startAngle = ClickWheelMath.angleRad(down.position.x, down.position.y, cx, cy)
                            val initialZone = ClickWheelMath.classifyRingZone(startAngle)
                            pressedZone = initialZone
                            fingerAngleRad = startAngle
                            isDraggingRing = false

                            var prevAngle = startAngle
                            var prevTime = down.uptimeMillis
                            var totalArcPx = 0f
                            var totalAbsAngle = 0f
                            var prevPos = down.position
                            accumulator.reset()

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }

                                val curPos = change.position
                                val movePx = ClickWheelMath.distance(curPos.x, curPos.y, prevPos.x, prevPos.y)
                                prevPos = curPos
                                totalArcPx += movePx

                                val curR = ClickWheelMath.distance(curPos.x, curPos.y, cx, cy)
                                if (curR >= innerR * 0.55f) {
                                    val curAngle = ClickWheelMath.angleRad(curPos.x, curPos.y, cx, cy)
                                    val deltaAngle = ClickWheelMath.shortestAngleDelta(prevAngle, curAngle)
                                    val dtMs = (change.uptimeMillis - prevTime).coerceAtLeast(1L)
                                    prevAngle = curAngle
                                    prevTime = change.uptimeMillis
                                    totalAbsAngle += abs(deltaAngle)
                                    fingerAngleRad = curAngle

                                    if (!isDraggingRing && (totalArcPx >= dragThresholdPx || totalAbsAngle >= 0.17f)) {
                                        isDraggingRing = true
                                        pressedZone = null
                                    }

                                    if (isDraggingRing) {
                                        change.consume()
                                        val (ticks, multiplier) = accumulator.consume(deltaAngle, dtMs)
                                        if (ticks != 0) {
                                            if (currentHapticsEnabled) {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            }
                                            currentOnRotate(ticks, multiplier, curAngle)
                                        }
                                    }
                                }
                            }

                            val wasDrag = isDraggingRing
                            isDraggingRing = false
                            pressedZone = null

                            if (wasDrag) {
                                currentOnRotationEnd()
                            } else {
                                if (currentHapticsEnabled) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                currentOnZonePress(initialZone)
                            }
                        }
                    }
                },
        ) {
            // Wheel hardware artwork & active zone glow
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outerR = minOf(size.width, size.height) / 2f
                val innerR = outerR * 0.36f
                val ringMidR = (outerR + innerR) / 2f
                val ringThickness = outerR - innerR

                // Soft outer recess shadow
                drawCircle(
                    color = WheelRimDark,
                    radius = outerR,
                    center = center,
                )

                // Matte charcoal wheel ring body
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(WheelRingInner, WheelRingMid, WheelRingOuter),
                        center = Offset(center.x - outerR * 0.14f, center.y - outerR * 0.18f),
                        radius = outerR * 1.15f,
                    ),
                    radius = outerR - 2.dp.toPx(),
                    center = center,
                )

                // Tactile concentric machined grooves on the ring
                for (factor in listOf(0.46f, 0.54f, 0.62f, 0.70f, 0.78f, 0.86f, 0.93f)) {
                    drawCircle(
                        color = if ((factor * 100).toInt() % 16 == 0) WheelGroove else WheelDarkGroove,
                        radius = outerR * factor,
                        center = center,
                        style = Stroke(width = 0.75.dp.toPx()),
                    )
                }

                // Top specular rim bevel
                drawArc(
                    brush = Brush.verticalGradient(listOf(WheelRimLight, Color.Transparent)),
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerR + 1.5.dp.toPx(), center.y - outerR + 1.5.dp.toPx()),
                    size = Size((outerR - 1.5.dp.toPx()) * 2f, (outerR - 1.5.dp.toPx()) * 2f),
                    style = Stroke(width = 1.8.dp.toPx()),
                )

                // Active cardinal touch zone glow
                if (!isDraggingRing && displayZone != null && displayZone != WheelZone.SELECT) {
                    val startDeg = when (displayZone) {
                        WheelZone.MENU -> -135f
                        WheelZone.NEXT -> -45f
                        WheelZone.PLAY_PAUSE -> 45f
                        WheelZone.PREV -> 135f
                        WheelZone.SELECT -> 0f
                    }
                    drawArc(
                        color = WheelGlowColor,
                        startAngle = startDeg,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(center.x - ringMidR, center.y - ringMidR),
                        size = Size(ringMidR * 2f, ringMidR * 2f),
                        style = Stroke(width = ringThickness - 4.dp.toPx()),
                    )
                }

                // Live tracking arc while spinning the wheel
                if (isDraggingRing || scrollFeedback.isRotating) {
                    val angleDeg = Math.toDegrees((if (isDraggingRing) fingerAngleRad else scrollFeedback.angleRad).toDouble()).toFloat()
                    val sweep = (28f + scrollFeedback.multiplier * 14f)
                    val arcR = outerR - 4.dp.toPx()
                    drawArc(
                        color = Color(0xCC5AA0EE),
                        startAngle = angleDeg - sweep / 2f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - arcR, center.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                    // Subtle dot orbiting with finger
                    val dotR = ringMidR
                    val dotX = center.x + cos(angleDeg * PI / 180.0).toFloat() * dotR
                    val dotY = center.y + sin(angleDeg * PI / 180.0).toFloat() * dotR
                    drawCircle(
                        color = Color(0x555AA0EE),
                        radius = 12.dp.toPx(),
                        center = Offset(dotX, dotY),
                    )
                }

                // Center button recess groove
                drawCircle(
                    color = WheelRimDark,
                    radius = innerR + 2.dp.toPx(),
                    center = center,
                )

                // Center SELECT metallic disc
                val scaledInnerR = innerR * centerScale
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = if (centerPressed) {
                            listOf(WheelCenterPressedTop, WheelCenterPressedBottom)
                        } else {
                            listOf(WheelCenterTop, WheelCenterBottom)
                        },
                        startY = center.y - scaledInnerR,
                        endY = center.y + scaledInnerR,
                    ),
                    radius = scaledInnerR,
                    center = center,
                )
                drawCircle(
                    color = WheelCenterRim,
                    radius = scaledInnerR,
                    center = center,
                    style = Stroke(width = 1.2.dp.toPx()),
                )
                if (centerPressed) {
                    drawCircle(
                        color = WheelCenterGlow,
                        radius = scaledInnerR * 0.85f,
                        center = center,
                    )
                }

                // Subtle bottom Play/Pause original geometric icon inside ring
                val ppCenter = Offset(center.x, center.y + outerR * 0.69f)
                val iconTint = if (displayZone == WheelZone.PLAY_PAUSE) Color.White else WheelLabelColor
                val iconH = 12.dp.toPx()
                val triPath = Path().apply {
                    moveTo(ppCenter.x - 10.dp.toPx(), ppCenter.y - iconH / 2f)
                    lineTo(ppCenter.x - 1.dp.toPx(), ppCenter.y)
                    lineTo(ppCenter.x - 10.dp.toPx(), ppCenter.y + iconH / 2f)
                    close()
                }
                drawPath(path = triPath, color = iconTint)
                drawRect(
                    color = iconTint,
                    topLeft = Offset(ppCenter.x + 2.5.dp.toPx(), ppCenter.y - iconH / 2f + 1.dp.toPx()),
                    size = Size(2.8.dp.toPx(), iconH - 2.dp.toPx()),
                )
                drawRect(
                    color = iconTint,
                    topLeft = Offset(ppCenter.x + 7.2.dp.toPx(), ppCenter.y - iconH / 2f + 1.dp.toPx()),
                    size = Size(2.8.dp.toPx(), iconH - 2.dp.toPx()),
                )
            }

            // Accessible label & testTag anchors positioned on the 5 touch zones
            // Using semantics onClick rather than Modifier.clickable keeps wheel drags seamless.
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(0, (-labelOffsetPx).roundToInt()) }
                    .size(width = 76.dp, height = 48.dp)
                    .testTag("wheel_btn_menu")
                    .semantics {
                        contentDescription = menuCd
                        onClick {
                            currentOnZonePress(WheelZone.MENU)
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.wheel_label_menu),
                    style = MaterialTheme.typography.labelLarge.copy(
                        color = if (displayZone == WheelZone.MENU) Color.White else WheelLabelColor,
                        fontSize = 13.sp,
                        letterSpacing = 1.6.sp,
                    ),
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(labelOffsetPx.roundToInt(), 0) }
                    .size(48.dp)
                    .testTag("wheel_btn_next")
                    .semantics {
                        contentDescription = nextCd
                        onClick {
                            currentOnZonePress(WheelZone.NEXT)
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = if (displayZone == WheelZone.NEXT) Color.White else WheelLabelColor,
                    modifier = Modifier.size(24.dp),
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(0, labelOffsetPx.roundToInt()) }
                    .size(width = 64.dp, height = 48.dp)
                    .testTag("wheel_btn_play_pause")
                    .semantics {
                        contentDescription = playPauseCd
                        onClick {
                            currentOnZonePress(WheelZone.PLAY_PAUSE)
                            true
                        }
                    },
            )

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset((-labelOffsetPx).roundToInt(), 0) }
                    .size(48.dp)
                    .testTag("wheel_btn_prev")
                    .semantics {
                        contentDescription = prevCd
                        onClick {
                            currentOnZonePress(WheelZone.PREV)
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = if (displayZone == WheelZone.PREV) Color.White else WheelLabelColor,
                    modifier = Modifier.size(24.dp),
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .graphicsLayer {
                        scaleX = centerScale
                        scaleY = centerScale
                    }
                    .testTag("wheel_btn_select")
                    .semantics {
                        contentDescription = selectCd
                        onClick {
                            currentOnZonePress(WheelZone.SELECT)
                            true
                        }
                    },
            )
        }
    }
}
