package com.pixellevel.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pixellevel.app.sensor.LevelMath
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun LiveLevelPreview(
    pitchDeg: Double,
    rollDeg: Double,
    isLevel: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val trackColor = scheme.surfaceContainerHighest
    val borderColor = if (isLevel) scheme.tertiary else scheme.outlineVariant
    val tickColor = scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val bubbleColor = if (isLevel) scheme.tertiary else scheme.primary
    val haloColor = bubbleColor.copy(alpha = 0.25f)
    val reticleColor = if (isLevel) scheme.tertiary else scheme.onSurface.copy(alpha = 0.55f)
    val levelZoneColor = scheme.tertiaryContainer.copy(alpha = 0.35f)
    val glossColor = Color.White.copy(alpha = 0.48f)

    val pitchLevel = LevelMath.isLevel(pitchDeg)
    val rollLevel = LevelMath.isLevel(rollDeg)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            // 2D Bullseye Dial
            Canvas(modifier = Modifier.size(136.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val strokePx = 1.6.dp.toPx()
                val outerR = min(size.width, size.height) / 2f - strokePx
                val bubbleR = outerR * 0.19f
                val usableR = (outerR - bubbleR - 4.dp.toPx()).coerceAtLeast(1f)

                drawCircle(color = trackColor, radius = outerR, center = Offset(cx, cy))
                if (isLevel) {
                    drawCircle(color = levelZoneColor, radius = bubbleR * 1.6f, center = Offset(cx, cy))
                }

                // Concentric 5°, 10° rings
                drawCircle(
                    color = tickColor.copy(alpha = 0.28f),
                    radius = usableR / 3f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(
                    color = tickColor.copy(alpha = 0.28f),
                    radius = usableR * 2f / 3f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )

                // Crosshairs
                val chInset = outerR * 0.08f
                drawLine(
                    color = tickColor,
                    start = Offset(cx - outerR + chInset, cy),
                    end = Offset(cx + outerR - chInset, cy),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = tickColor,
                    start = Offset(cx, cy - outerR + chInset),
                    end = Offset(cx, cy + outerR - chInset),
                    strokeWidth = 1.dp.toPx(),
                )

                // Bubble position
                var nx = (rollDeg / LevelMath.FULL_SCALE_DEG).toFloat()
                var ny = (-pitchDeg / LevelMath.FULL_SCALE_DEG).toFloat()
                val dist = hypot(nx, ny)
                if (dist > 1f) {
                    nx /= dist
                    ny /= dist
                }
                val bubbleCenter = Offset(cx + nx * usableR, cy + ny * usableR)
                drawCircle(color = haloColor, radius = bubbleR * 1.32f, center = bubbleCenter)
                drawCircle(color = bubbleColor, radius = bubbleR, center = bubbleCenter)
                drawCircle(
                    color = glossColor,
                    radius = bubbleR * 0.26f,
                    center = Offset(
                        bubbleCenter.x - bubbleR * 0.28f,
                        bubbleCenter.y - bubbleR * 0.28f,
                    ),
                )

                // Target reticle ring
                drawCircle(
                    color = reticleColor,
                    radius = bubbleR * 1.15f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.8.dp.toPx()),
                )
                // Outer ring
                drawCircle(
                    color = borderColor,
                    radius = outerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokePx),
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Vertical Pitch (X) bar
            Canvas(
                modifier = Modifier
                    .width(28.dp)
                    .height(136.dp),
            ) {
                drawLinearTrack(
                    angleDeg = pitchDeg,
                    vertical = true,
                    trackColor = trackColor,
                    borderColor = if (pitchLevel) scheme.tertiary else scheme.outlineVariant,
                    tickColor = tickColor,
                    bubbleColor = if (pitchLevel) scheme.tertiary else scheme.primary,
                    haloColor = (if (pitchLevel) scheme.tertiary else scheme.primary).copy(alpha = 0.25f),
                    reticleColor = if (pitchLevel) scheme.tertiary else scheme.onSurface.copy(alpha = 0.55f),
                    levelZoneColor = levelZoneColor,
                    glossColor = glossColor,
                    isLevel = pitchLevel,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Horizontal Roll (Y) bar
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
        ) {
            drawLinearTrack(
                angleDeg = rollDeg,
                vertical = false,
                trackColor = trackColor,
                borderColor = if (rollLevel) scheme.tertiary else scheme.outlineVariant,
                tickColor = tickColor,
                bubbleColor = if (rollLevel) scheme.tertiary else scheme.primary,
                haloColor = (if (rollLevel) scheme.tertiary else scheme.primary).copy(alpha = 0.25f),
                reticleColor = if (rollLevel) scheme.tertiary else scheme.onSurface.copy(alpha = 0.55f),
                levelZoneColor = levelZoneColor,
                glossColor = glossColor,
                isLevel = rollLevel,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLinearTrack(
    angleDeg: Double,
    vertical: Boolean,
    trackColor: Color,
    borderColor: Color,
    tickColor: Color,
    bubbleColor: Color,
    haloColor: Color,
    reticleColor: Color,
    levelZoneColor: Color,
    glossColor: Color,
    isLevel: Boolean,
) {
    val strokePx = 1.4.dp.toPx()
    val topLeft = Offset(strokePx / 2f, strokePx / 2f)
    val trackSize = Size(size.width - strokePx, size.height - strokePx)
    val radius = min(trackSize.width, trackSize.height) / 2f
    val corner = CornerRadius(radius, radius)

    drawRoundRect(color = trackColor, topLeft = topLeft, size = trackSize, cornerRadius = corner)

    val minor = if (vertical) trackSize.width else trackSize.height
    val major = if (vertical) trackSize.height else trackSize.width
    val bubbleR = minor * 0.36f
    val halfSpan = (major * 0.5f - bubbleR - minor * 0.14f).coerceAtLeast(1f)
    val cx = size.width / 2f
    val cy = size.height / 2f

    if (isLevel) {
        val zoneHalf = bubbleR * 1.15f
        val zoneTopLeft = if (vertical) Offset(topLeft.x, cy - zoneHalf) else Offset(cx - zoneHalf, topLeft.y)
        val zoneSize = if (vertical) Size(trackSize.width, zoneHalf * 2f) else Size(zoneHalf * 2f, trackSize.height)
        drawRoundRect(
            color = levelZoneColor,
            topLeft = zoneTopLeft,
            size = zoneSize,
            cornerRadius = CornerRadius(radius * 0.6f, radius * 0.6f),
        )
    }

    listOf(-10.0, -5.0, 5.0, 10.0).forEach { deg ->
        val norm = (deg / LevelMath.FULL_SCALE_DEG).toFloat()
        val tickLen = minor * 0.22f
        if (vertical) {
            val y = cy - norm * halfSpan
            drawLine(tickColor, Offset(topLeft.x + 2.dp.toPx(), y), Offset(topLeft.x + 2.dp.toPx() + tickLen, y), 1.2.dp.toPx(), StrokeCap.Round)
            drawLine(tickColor, Offset(size.width - 2.dp.toPx() - tickLen, y), Offset(size.width - 2.dp.toPx(), y), 1.2.dp.toPx(), StrokeCap.Round)
        } else {
            val x = cx + norm * halfSpan
            drawLine(tickColor, Offset(x, topLeft.y + 2.dp.toPx()), Offset(x, topLeft.y + 2.dp.toPx() + tickLen), 1.2.dp.toPx(), StrokeCap.Round)
            drawLine(tickColor, Offset(x, size.height - 2.dp.toPx() - tickLen), Offset(x, size.height - 2.dp.toPx()), 1.2.dp.toPx(), StrokeCap.Round)
        }
    }

    val clamped = (angleDeg / LevelMath.FULL_SCALE_DEG).coerceIn(-1.0, 1.0).toFloat()
    val bubbleCenter = if (vertical) Offset(cx, cy - clamped * halfSpan) else Offset(cx + clamped * halfSpan, cy)
    drawCircle(color = haloColor, radius = bubbleR * 1.24f, center = bubbleCenter)
    drawCircle(color = bubbleColor, radius = bubbleR, center = bubbleCenter)
    drawCircle(
        color = glossColor,
        radius = bubbleR * 0.26f,
        center = Offset(bubbleCenter.x - bubbleR * 0.28f, bubbleCenter.y - bubbleR * 0.28f),
    )

    val retOff = bubbleR * 1.08f
    if (vertical) {
        drawLine(reticleColor, Offset(topLeft.x + 2.dp.toPx(), cy - retOff), Offset(size.width - 2.dp.toPx(), cy - retOff), 1.6.dp.toPx(), StrokeCap.Round)
        drawLine(reticleColor, Offset(topLeft.x + 2.dp.toPx(), cy + retOff), Offset(size.width - 2.dp.toPx(), cy + retOff), 1.6.dp.toPx(), StrokeCap.Round)
    } else {
        drawLine(reticleColor, Offset(cx - retOff, topLeft.y + 2.dp.toPx()), Offset(cx - retOff, size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Round)
        drawLine(reticleColor, Offset(cx + retOff, topLeft.y + 2.dp.toPx()), Offset(cx + retOff, size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Round)
    }

    drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = trackSize,
        cornerRadius = corner,
        style = Stroke(width = strokePx),
    )
}
