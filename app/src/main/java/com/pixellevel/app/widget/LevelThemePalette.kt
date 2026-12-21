package com.pixellevel.app.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.unit.ColorProvider

data class CanvasPalette(
    val trackBg: Int,
    val trackBorder: Int,
    val tickMajor: Int,
    val tickMinor: Int,
    val crosshair: Int,
    val bubbleNormal: Int,
    val bubbleLevel: Int,
    val bubbleHaloNormal: Int,
    val bubbleHaloLevel: Int,
    val bubbleGloss: Int,
    val reticleNormal: Int,
    val reticleLevel: Int,
    val levelZoneTint: Int,
    val stabilizingRing: Int,
)

data class WidgetThemeColors(
    val widgetBackground: ColorProvider,
    val widgetBorder: ColorProvider,
    val primaryText: ColorProvider,
    val secondaryText: ColorProvider,
    val levelAccentText: ColorProvider,
    val statusBadgeBg: ColorProvider,
    val statusBadgeText: ColorProvider,
    val metricCardBg: ColorProvider,
    val iconTint: ColorProvider,
    val canvas: CanvasPalette,
)

object LevelThemePalette {

    fun resolve(
        context: Context,
        translucencyPercent: Int,
        isLevel: Boolean,
        isStabilizing: Boolean,
    ): WidgetThemeColors {
        val light = dynamicLightColorScheme(context)
        val dark = dynamicDarkColorScheme(context)
        val alpha = (translucencyPercent.coerceIn(20, 100) / 100f)

        val lightBg = buildBackgroundColor(light, alpha, isLevel)
        val darkBg = buildBackgroundColor(dark, alpha, isLevel)

        val lightBorder = if (isLevel) {
            light.tertiary.copy(alpha = 0.65f)
        } else {
            light.outlineVariant.copy(alpha = 0.55f)
        }
        val darkBorder = if (isLevel) {
            dark.tertiary.copy(alpha = 0.70f)
        } else {
            dark.outlineVariant.copy(alpha = 0.50f)
        }

        val statusBgLight = when {
            isStabilizing -> light.secondaryContainer.copy(alpha = 0.90f)
            isLevel -> light.tertiaryContainer.copy(alpha = 0.92f)
            else -> light.surfaceContainerHighest.copy(alpha = 0.80f)
        }
        val statusBgDark = when {
            isStabilizing -> dark.secondaryContainer.copy(alpha = 0.90f)
            isLevel -> dark.tertiaryContainer.copy(alpha = 0.92f)
            else -> dark.surfaceContainerHighest.copy(alpha = 0.80f)
        }

        val statusTextLight = when {
            isStabilizing -> light.onSecondaryContainer
            isLevel -> light.onTertiaryContainer
            else -> light.onSurfaceVariant
        }
        val statusTextDark = when {
            isStabilizing -> dark.onSecondaryContainer
            isLevel -> dark.onTertiaryContainer
            else -> dark.onSurfaceVariant
        }

        val isNight = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val activeScheme = if (isNight) dark else light

        val canvas = CanvasPalette(
            trackBg = activeScheme.surfaceContainerHighest
                .copy(alpha = if (isNight) 0.55f else 0.68f).toArgb(),
            trackBorder = activeScheme.outlineVariant
                .copy(alpha = if (isNight) 0.60f else 0.70f).toArgb(),
            tickMajor = activeScheme.onSurfaceVariant.copy(alpha = 0.62f).toArgb(),
            tickMinor = activeScheme.onSurfaceVariant.copy(alpha = 0.30f).toArgb(),
            crosshair = activeScheme.outline.copy(alpha = 0.38f).toArgb(),
            bubbleNormal = activeScheme.primary.toArgb(),
            bubbleLevel = activeScheme.tertiary.toArgb(),
            bubbleHaloNormal = activeScheme.primary.copy(alpha = 0.24f).toArgb(),
            bubbleHaloLevel = activeScheme.tertiary.copy(alpha = 0.30f).toArgb(),
            bubbleGloss = Color.White.copy(alpha = if (isNight) 0.42f else 0.58f).toArgb(),
            reticleNormal = activeScheme.onSurface.copy(alpha = 0.55f).toArgb(),
            reticleLevel = activeScheme.tertiary.toArgb(),
            levelZoneTint = activeScheme.tertiaryContainer.copy(alpha = 0.36f).toArgb(),
            stabilizingRing = activeScheme.secondary.copy(alpha = 0.75f).toArgb(),
        )

        return WidgetThemeColors(
            widgetBackground = DayNightColorProvider(day = lightBg, night = darkBg),
            widgetBorder = DayNightColorProvider(day = lightBorder, night = darkBorder),
            primaryText = DayNightColorProvider(day = light.onSurface, night = dark.onSurface),
            secondaryText = DayNightColorProvider(
                day = light.onSurfaceVariant,
                night = dark.onSurfaceVariant,
            ),
            levelAccentText = DayNightColorProvider(day = light.tertiary, night = dark.tertiary),
            statusBadgeBg = DayNightColorProvider(day = statusBgLight, night = statusBgDark),
            statusBadgeText = DayNightColorProvider(day = statusTextLight, night = statusTextDark),
            metricCardBg = DayNightColorProvider(
                day = light.surfaceContainerHigh.copy(alpha = (alpha * 0.78f).coerceIn(0.22f, 0.72f)),
                night = dark.surfaceContainerHigh.copy(alpha = (alpha * 0.78f).coerceIn(0.22f, 0.72f)),
            ),
            iconTint = DayNightColorProvider(
                day = light.onSurfaceVariant,
                night = dark.onSurfaceVariant,
            ),
            canvas = canvas,
        )
    }

    private fun buildBackgroundColor(
        scheme: ColorScheme,
        alpha: Float,
        isLevel: Boolean,
    ): Color {
        val base = if (isLevel) {
            lerp(scheme.surfaceContainer, scheme.tertiaryContainer, 0.28f)
        } else {
            scheme.surfaceContainer
        }
        return base.copy(alpha = alpha)
    }
}
