package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_TIMER_MINUTES = 120

@Composable
fun FullScreenCircularTimerOverlay(
    timerActive: Boolean,
    remainingSeconds: Int,
    onStartTimer: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    var isDragging by remember { mutableStateOf(false) }
    var currentAngle by remember {
        mutableFloatStateOf(
            if (timerActive && remainingSeconds > 0) {
                ((remainingSeconds / (MAX_TIMER_MINUTES * 60f)) * 360f).coerceIn(0f, 360f)
            } else {
                0f
            },
        )
    }

    LaunchedEffect(timerActive, remainingSeconds, isDragging) {
        if (!isDragging) {
            currentAngle = if (timerActive && remainingSeconds > 0) {
                ((remainingSeconds / (MAX_TIMER_MINUTES * 60f)) * 360f).coerceIn(0f, 360f)
            } else {
                0f
            }
        }
    }

    val draggedMinutes = ((currentAngle / 360f) * MAX_TIMER_MINUTES).roundToInt().coerceIn(0, MAX_TIMER_MINUTES)
    val displayTotalSeconds = if (isDragging || !timerActive) draggedMinutes * 60 else remainingSeconds.coerceAtLeast(0)
    val hours = displayTotalSeconds / 3600
    val minutes = (displayTotalSeconds % 3600) / 60
    val seconds = displayTotalSeconds % 60
    val shownBadgeMinutes = if (isDragging || !timerActive) {
        draggedMinutes
    } else {
        ceil(remainingSeconds / 60.0).toInt().coerceIn(0, MAX_TIMER_MINUTES)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White.copy(alpha = 0.97f))
            .safeDrawingPadding()
            .testTag("fullscreen_timer_overlay"),
    ) {
        // Botón cerrar × arriba a la derecha (estilo HTML proporcionado)
        Surface(
            onClick = onDismiss,
            shape = CircleShape,
            color = Color.White,
            border = BorderStroke(1.dp, Color(0xFFE5E5E5)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 20.dp, end = 24.dp)
                .size(48.dp)
                .testTag("timer_close_button"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar temporizador",
                    tint = Color(0xFF666666),
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(24.dp),
            ) {
                BoxWithConstraints(
                    modifier = Modifier.padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val dialSize = min(320.dp, maxWidth * 0.86f)
                    var lastPointerAngle by remember { mutableFloatStateOf(0f) }

                    Box(
                        modifier = Modifier
                            .size(dialSize)
                            .testTag("circular_timer_dial"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        val angle = getPointerAngleDeg(offset.x, offset.y, cx, cy)
                                        val mins = ((angle / 360f) * MAX_TIMER_MINUTES)
                                            .roundToInt()
                                            .coerceIn(0, MAX_TIMER_MINUTES)
                                        currentAngle = (mins / MAX_TIMER_MINUTES.toFloat()) * 360f
                                        if (mins > 0) onStartTimer(mins) else onCancelTimer()
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            isDragging = true
                                            val cx = size.width / 2f
                                            val cy = size.height / 2f
                                            val pointerAngle = getPointerAngleDeg(offset.x, offset.y, cx, cy)
                                            currentAngle = when {
                                                currentAngle <= 5f && pointerAngle > 345f -> 0f
                                                currentAngle >= 355f && pointerAngle < 15f -> 360f
                                                else -> pointerAngle
                                            }
                                            lastPointerAngle = pointerAngle
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val cx = size.width / 2f
                                            val cy = size.height / 2f
                                            val pointerAngle = getPointerAngleDeg(
                                                change.position.x,
                                                change.position.y,
                                                cx,
                                                cy,
                                            )
                                            var delta = pointerAngle - lastPointerAngle
                                            if (delta > 180f) delta -= 360f
                                            else if (delta < -180f) delta += 360f
                                            currentAngle = (currentAngle + delta).coerceIn(0f, 360f)
                                            lastPointerAngle = pointerAngle
                                        },
                                        onDragEnd = {
                                            isDragging = false
                                            val mins = ((currentAngle / 360f) * MAX_TIMER_MINUTES)
                                                .roundToInt()
                                                .coerceIn(0, MAX_TIMER_MINUTES)
                                            currentAngle = (mins / MAX_TIMER_MINUTES.toFloat()) * 360f
                                            if (mins > 0) onStartTimer(mins) else onCancelTimer()
                                        },
                                        onDragCancel = {
                                            isDragging = false
                                        },
                                    )
                                },
                        ) {
                            val strokePx = 8.dp.toPx()
                            val knobRadius = if (isDragging) 11.8.dp.toPx() else 10.dp.toPx()
                            val pad = knobRadius + 4.dp.toPx()
                            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                            val topLeft = Offset(pad, pad)
                            val radius = arcSize.width / 2f
                            val center = Offset(size.width / 2f, size.height / 2f)

                            // Pista circular #F0F0F0
                            drawCircle(
                                color = Color(0xFFF0F0F0),
                                radius = radius,
                                center = center,
                                style = Stroke(width = strokePx),
                            )

                            val sweep = currentAngle.coerceIn(0f, 360f)
                            if (sweep > 0.05f) {
                                val midFrac = ((sweep * 0.55f) / 360f).coerceIn(0.01f, 0.99f)
                                val endFrac = (sweep / 360f).coerceIn(midFrac + 0.005f, 1.0f)
                                val sweepBrush = Brush.sweepGradient(
                                    0.0f to Color(0xFFFFD000),
                                    midFrac to Color(0xFFFF7A00),
                                    endFrac to Color(0xFFFF1A00),
                                    center = center,
                                )
                                withTransform({ rotate(degrees = -90f, pivot = center) }) {
                                    drawArc(
                                        brush = sweepBrush,
                                        startAngle = 0f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                                    )
                                }

                                // Tapa inicial amarilla #FFD000 a las 12:00
                                drawCircle(
                                    color = Color(0xFFFFD000),
                                    radius = strokePx / 2f,
                                    center = Offset(center.x, center.y - radius),
                                )
                            }

                            // Punto rojo indicador #FF0000
                            val rad = (sweep * PI / 180.0)
                            val knobX = center.x + (radius * sin(rad)).toFloat()
                            val knobY = center.y - (radius * cos(rad)).toFloat()
                            drawCircle(
                                color = Color(0x55FF0000),
                                radius = knobRadius + 3.dp.toPx(),
                                center = Offset(knobX, knobY),
                            )
                            drawCircle(
                                color = Color(0xFFFF0000),
                                radius = knobRadius,
                                center = Offset(knobX, knobY),
                            )
                        }

                        // Lectura central 00 00 00 + badge min
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "%02d %02d".format(hours, minutes),
                                    style = TextStyle(
                                        fontSize = 48.sp,
                                        fontWeight = FontWeight.ExtraLight,
                                        letterSpacing = 2.sp,
                                        fontFeatureSettings = "tnum",
                                        color = Color(0xFF444444),
                                    ),
                                )
                                Text(
                                    text = "%02d".format(seconds),
                                    style = TextStyle(
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraLight,
                                        letterSpacing = 1.sp,
                                        fontFeatureSettings = "tnum",
                                        color = Color(0xFF666666),
                                    ),
                                    modifier = Modifier.padding(bottom = 5.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "$shownBadgeMinutes min",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Light,
                                color = Color(0xFF999999),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Tiempos por defecto debajo: 15, 30, 60, 90 min
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(15, 30, 60, 90).forEach { preset ->
                    val selected = !isDragging && timerActive && shownBadgeMinutes == preset
                    OutlinedButton(
                        onClick = {
                            currentAngle = (preset / MAX_TIMER_MINUTES.toFloat()) * 360f
                            onStartTimer(preset)
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) Color(0xFFFF3D00) else Color(0xFFE0E0E0),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (selected) Color(0xFFFFF3EE) else Color.White,
                            contentColor = if (selected) Color(0xFFFF3D00) else Color(0xFF333333),
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("timer_preset_$preset"),
                    ) {
                        Text(
                            text = "${preset} min",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            if (timerActive) {
                Spacer(modifier = Modifier.height(14.dp))
                TextButton(
                    onClick = {
                        currentAngle = 0f
                        onCancelTimer()
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cancel_timer_button"),
                ) {
                    Text(
                        text = "Cancelar temporizador",
                        color = Color(0xFFFF1A00),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

private fun getPointerAngleDeg(x: Float, y: Float, cx: Float, cy: Float): Float {
    val dx = x - cx
    val dy = y - cy
    var angle = Math.toDegrees(atan2(dx.toDouble(), (-dy).toDouble())).toFloat()
    if (angle < 0f) angle += 360f
    return angle.coerceIn(0f, 360f)
}
