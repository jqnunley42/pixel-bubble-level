package com.pixellevel.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import com.pixellevel.app.sensor.LevelMath
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders crisp, anti-aliased bubble level tracks and circular bullseyes onto
 * density-aware bitmaps capped well below RemoteViews' Binder transaction limit.
 */
object LevelBitmapRenderer {

    private const val MAX_BITMAP_PX = 360f
    private const val MIN_EFFECTIVE_DENSITY = 1.5f
    private const val MAX_EFFECTIVE_DENSITY = 2.5f

    private fun computeScale(widthDp: Float, heightDp: Float, density: Float): Float {
        val clampedDensity = density.coerceIn(MIN_EFFECTIVE_DENSITY, MAX_EFFECTIVE_DENSITY)
        val longestDp = max(widthDp, heightDp).coerceAtLeast(1f)
        val maxAllowedDensity = MAX_BITMAP_PX / longestDp
        return min(clampedDensity, maxAllowedDensity).coerceAtLeast(0.5f)
    }

    fun renderLinearBubbleBar(
        widthDp: Float,
        heightDp: Float,
        density: Float,
        angleDeg: Double,
        vertical: Boolean,
        isLevel: Boolean,
        isStabilizing: Boolean,
        showExpandedTicks: Boolean,
        palette: CanvasPalette,
    ): Bitmap {
        val safeWidthDp = widthDp.coerceAtLeast(24f)
        val safeHeightDp = heightDp.coerceAtLeast(18f)
        val scale = computeScale(safeWidthDp, safeHeightDp, density)
        val widthPx = (safeWidthDp * scale).roundToInt().coerceAtLeast(24)
        val heightPx = (safeHeightDp * scale).roundToInt().coerceAtLeast(18)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val strokePx = (1.1f * scale).coerceAtLeast(1.0f)
        val inset = strokePx
        val trackRect = RectF(inset, inset, widthPx - inset, heightPx - inset)
        val cornerRadius = min(trackRect.width(), trackRect.height()) / 2f

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = palette.trackBg
        }
        canvas.drawRoundRect(trackRect, cornerRadius, cornerRadius, fillPaint)

        val minorThickness = if (vertical) trackRect.width() else trackRect.height()
        val majorLength = if (vertical) trackRect.height() else trackRect.width()
        val bubbleRadius = (minorThickness * 0.36f).coerceAtLeast(3f)
        val usableHalfSpan = (majorLength * 0.5f - bubbleRadius - minorThickness * 0.14f)
            .coerceAtLeast(1f)
        val cx = trackRect.centerX()
        val cy = trackRect.centerY()

        // Highlight sweet-spot zone when level.
        if (isLevel && !isStabilizing) {
            val zoneHalf = max(bubbleRadius * 1.15f, usableHalfSpan * 0.12f)
            val zoneRect = if (vertical) {
                RectF(trackRect.left + inset, cy - zoneHalf, trackRect.right - inset, cy + zoneHalf)
            } else {
                RectF(cx - zoneHalf, trackRect.top + inset, cx + zoneHalf, trackRect.bottom - inset)
            }
            val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = palette.levelZoneTint
            }
            canvas.drawRoundRect(zoneRect, cornerRadius * 0.7f, cornerRadius * 0.7f, zonePaint)
        }

        // Scale ticks at ±5°, ±10°, ±15° (and ±2.5°, ±7.5°, ±12.5° when expanded).
        val majorMarks = listOf(-15.0, -10.0, -5.0, 5.0, 10.0, 15.0)
        val minorMarks = if (showExpandedTicks) {
            listOf(-12.5, -7.5, -2.5, 2.5, 7.5, 12.5)
        } else {
            emptyList()
        }

        val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.2f * scale).coerceAtLeast(1f)
            strokeCap = Paint.Cap.ROUND
            color = palette.tickMajor
        }
        val minorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (0.9f * scale).coerceAtLeast(0.8f)
            strokeCap = Paint.Cap.ROUND
            color = palette.tickMinor
        }

        fun drawTick(deg: Double, isMajor: Boolean) {
            val norm = (deg / LevelMath.FULL_SCALE_DEG).toFloat().coerceIn(-1f, 1f)
            val paint = if (isMajor) majorTickPaint else minorTickPaint
            val tickFraction = if (isMajor) 0.24f else 0.14f
            val tickHalfLen = minorThickness * tickFraction
            if (vertical) {
                val y = cy - norm * usableHalfSpan
                canvas.drawLine(trackRect.left + minorThickness * 0.1f, y, trackRect.left + minorThickness * 0.1f + tickHalfLen, y, paint)
                canvas.drawLine(trackRect.right - minorThickness * 0.1f - tickHalfLen, y, trackRect.right - minorThickness * 0.1f, y, paint)
            } else {
                val x = cx + norm * usableHalfSpan
                canvas.drawLine(x, trackRect.top + minorThickness * 0.1f, x, trackRect.top + minorThickness * 0.1f + tickHalfLen, paint)
                canvas.drawLine(x, trackRect.bottom - minorThickness * 0.1f - tickHalfLen, x, trackRect.bottom - minorThickness * 0.1f, paint)
            }
        }

        majorMarks.forEach { drawTick(it, isMajor = true) }
        minorMarks.forEach { drawTick(it, isMajor = false) }

        // Bubble or stabilizing placeholder ring.
        if (isStabilizing) {
            val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (1.6f * scale).coerceAtLeast(1.2f)
                color = palette.stabilizingRing
                pathEffect = DashPathEffect(floatArrayOf(4f * scale, 3f * scale), 0f)
            }
            canvas.drawCircle(cx, cy, bubbleRadius, dashPaint)
        } else {
            val clampedNorm = (angleDeg / LevelMath.FULL_SCALE_DEG).coerceIn(-1.0, 1.0).toFloat()
            val bx = if (vertical) cx else cx + clampedNorm * usableHalfSpan
            val by = if (vertical) cy - clampedNorm * usableHalfSpan else cy

            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isLevel) palette.bubbleHaloLevel else palette.bubbleHaloNormal
            }
            canvas.drawCircle(bx, by, bubbleRadius * 1.24f, haloPaint)

            val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isLevel) palette.bubbleLevel else palette.bubbleNormal
            }
            canvas.drawCircle(bx, by, bubbleRadius, bubblePaint)

            val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = palette.bubbleGloss
            }
            canvas.drawCircle(
                bx - bubbleRadius * 0.28f,
                by - bubbleRadius * 0.28f,
                bubbleRadius * 0.26f,
                glossPaint,
            )
        }

        // Crisp center reticle brackets.
        val reticleOffset = bubbleRadius * 1.08f
        val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.5f * scale).coerceAtLeast(1.2f)
            strokeCap = Paint.Cap.ROUND
            color = if (isLevel && !isStabilizing) palette.reticleLevel else palette.reticleNormal
        }
        val pad = minorThickness * 0.08f
        if (vertical) {
            canvas.drawLine(trackRect.left + pad, cy - reticleOffset, trackRect.right - pad, cy - reticleOffset, reticlePaint)
            canvas.drawLine(trackRect.left + pad, cy + reticleOffset, trackRect.right - pad, cy + reticleOffset, reticlePaint)
        } else {
            canvas.drawLine(cx - reticleOffset, trackRect.top + pad, cx - reticleOffset, trackRect.bottom - pad, reticlePaint)
            canvas.drawLine(cx + reticleOffset, trackRect.top + pad, cx + reticleOffset, trackRect.bottom - pad, reticlePaint)
        }

        // Outer tube border.
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = if (isLevel && !isStabilizing) palette.reticleLevel else palette.trackBorder
        }
        canvas.drawRoundRect(trackRect, cornerRadius, cornerRadius, borderPaint)

        return bitmap
    }

    fun renderBullseyeLevel(
        sizeDp: Float,
        density: Float,
        pitchDeg: Double,
        rollDeg: Double,
        isLevel: Boolean,
        isStabilizing: Boolean,
        palette: CanvasPalette,
    ): Bitmap {
        val safeSizeDp = sizeDp.coerceAtLeast(48f)
        val scale = computeScale(safeSizeDp, safeSizeDp, density)
        val sizePx = (safeSizeDp * scale).roundToInt().coerceAtLeast(48)

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val strokePx = (1.2f * scale).coerceAtLeast(1.0f)
        val outerRadius = (sizePx / 2f) - strokePx * 1.4f
        val bubbleRadius = (outerRadius * 0.19f).coerceAtLeast(4f)
        val usableRadius = (outerRadius - bubbleRadius - strokePx * 2f).coerceAtLeast(1f)

        // Dial background.
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = palette.trackBg
        }
        canvas.drawCircle(cx, cy, outerRadius, bgPaint)

        if (isLevel && !isStabilizing) {
            val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = palette.levelZoneTint
            }
            canvas.drawCircle(cx, cy, bubbleRadius * 1.65f, zonePaint)
        }

        // Concentric 5°, 10°, 15° rings.
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (0.9f * scale).coerceAtLeast(0.8f)
            color = palette.tickMinor
        }
        listOf(1f / 3f, 2f / 3f).forEach { fraction ->
            canvas.drawCircle(cx, cy, usableRadius * fraction, ringPaint)
        }

        // Subtle crosshair axes.
        val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.0f * scale).coerceAtLeast(0.8f)
            color = palette.crosshair
        }
        val chInset = outerRadius * 0.10f
        canvas.drawLine(cx - outerRadius + chInset, cy, cx + outerRadius - chInset, cy, crosshairPaint)
        canvas.drawLine(cx, cy - outerRadius + chInset, cx, cy + outerRadius - chInset, crosshairPaint)

        // Bubble or stabilizing dashed circle.
        if (isStabilizing) {
            val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (1.8f * scale).coerceAtLeast(1.3f)
                color = palette.stabilizingRing
                pathEffect = DashPathEffect(floatArrayOf(5f * scale, 3.5f * scale), 0f)
            }
            canvas.drawCircle(cx, cy, bubbleRadius * 1.15f, dashPaint)
        } else {
            var nx = (rollDeg / LevelMath.FULL_SCALE_DEG).toFloat()
            var ny = (-pitchDeg / LevelMath.FULL_SCALE_DEG).toFloat()
            val dist = hypot(nx, ny)
            if (dist > 1f) {
                nx /= dist
                ny /= dist
            }
            val bx = cx + nx * usableRadius
            val by = cy + ny * usableRadius

            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isLevel) palette.bubbleHaloLevel else palette.bubbleHaloNormal
            }
            canvas.drawCircle(bx, by, bubbleRadius * 1.32f, haloPaint)

            val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isLevel) palette.bubbleLevel else palette.bubbleNormal
            }
            canvas.drawCircle(bx, by, bubbleRadius, bubblePaint)

            val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = palette.bubbleGloss
            }
            canvas.drawCircle(
                bx - bubbleRadius * 0.28f,
                by - bubbleRadius * 0.28f,
                bubbleRadius * 0.28f,
                glossPaint,
            )
        }

        // Center target reticle ring.
        val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (1.6f * scale).coerceAtLeast(1.2f)
            color = if (isLevel && !isStabilizing) palette.reticleLevel else palette.reticleNormal
        }
        canvas.drawCircle(cx, cy, bubbleRadius * 1.15f, reticlePaint)

        // Outer dial ring border.
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = if (isLevel && !isStabilizing) palette.reticleLevel else palette.trackBorder
        }
        canvas.drawCircle(cx, cy, outerRadius, borderPaint)

        return bitmap
    }
}
