package com.pixellevel.app.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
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
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.pixellevel.app.MainActivity
import com.pixellevel.app.R
import com.pixellevel.app.data.PixelLevelSettings
import com.pixellevel.app.data.SettingsRepository
import com.pixellevel.app.sensor.LevelMath
import java.util.Date

class PixelLevelWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val fallbackSettings = SettingsRepository.getSettings(context)
        provideContent {
            GlanceTheme {
                PixelLevelWidgetContent(fallbackSettings = fallbackSettings)
            }
        }
    }
}

@Composable
private fun PixelLevelWidgetContent(fallbackSettings: PixelLevelSettings) {
    val context = LocalContext.current
    val size = LocalSize.current
    val prefs = currentState<Preferences>()
    val state = prefs.toWidgetUiState(fallbackSettings)

    val nearest = LevelMath.nearestLevelAxis(state.pitchDeg, state.rollDeg)
    val isLarge = size.width >= 180.dp && size.height >= 140.dp
    val isWideShort = size.width >= 220.dp && size.height < 140.dp
    val highlightLevel = state.hasMeasurement && !state.isStabilizing &&
        if (isLarge) {
            state.isAllLevel
        } else {
            LevelMath.isLevel(nearest.second)
        }

    val themeColors = LevelThemePalette.resolve(
        context = context,
        translucencyPercent = state.translucencyPercent,
        isLevel = highlightLevel,
        isStabilizing = state.isStabilizing,
    )

    val measureIntent = Intent(context, MeasureReceiver::class.java).apply {
        action = MeasureReceiver.ACTION_MEASURE
    }
    val measureAction = actionSendBroadcast(measureIntent)
    val density = context.resources.displayMetrics.density

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .background(themeColors.widgetBackground)
            .clickable(measureAction),
    ) {
        // Subtle 1dp dynamic translucent inner border with native system widget radius.
        Image(
            provider = ImageProvider(R.drawable.widget_inner_border),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(themeColors.widgetBorder),
            modifier = GlanceModifier.fillMaxSize(),
        )

        when {
            isLarge -> LargeWidgetLayout(
                context = context,
                widthDp = size.width,
                heightDp = size.height,
                density = density,
                state = state,
                themeColors = themeColors,
            )
            isWideShort -> MediumWideWidgetLayout(
                context = context,
                widthDp = size.width,
                heightDp = size.height,
                density = density,
                state = state,
                nearestAxis = nearest.first,
                nearestAngle = nearest.second,
                isAxisLevel = highlightLevel,
                themeColors = themeColors,
            )
            else -> CompactWidgetLayout(
                context = context,
                widthDp = size.width,
                heightDp = size.height,
                density = density,
                state = state,
                nearestAxis = nearest.first,
                nearestAngle = nearest.second,
                isAxisLevel = highlightLevel,
                themeColors = themeColors,
            )
        }
    }
}

@Composable
private fun CompactWidgetLayout(
    context: Context,
    widthDp: Dp,
    heightDp: Dp,
    density: Float,
    state: WidgetUiState,
    nearestAxis: LevelMath.LevelAxis,
    nearestAngle: Double,
    isAxisLevel: Boolean,
    themeColors: WidgetThemeColors,
) {
    val horizPad = if (widthDp < 130.dp) 8.dp else 10.dp
    val vertPad = if (heightDp < 64.dp) 6.dp else 8.dp
    val barWidth = (widthDp - horizPad * 2).coerceAtLeast(64.dp)
    val showFooter = heightDp >= 90.dp && !state.isStabilizing
    val barHeight = when {
        heightDp < 58.dp -> 18.dp
        heightDp < 82.dp -> 22.dp
        else -> 28.dp
    }

    val barBitmap = LevelBitmapRenderer.renderLinearBubbleBar(
        widthDp = barWidth.value,
        heightDp = barHeight.value,
        density = density,
        angleDeg = if (state.hasMeasurement) nearestAngle else 0.0,
        vertical = false,
        isLevel = isAxisLevel,
        isStabilizing = state.isStabilizing,
        showExpandedTicks = false,
        palette = themeColors.canvas,
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = horizPad, vertical = vertPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val axisText = when {
                state.isStabilizing -> "Stabilizing…"
                !state.hasMeasurement -> if (widthDp >= 145.dp) "Tap to measure" else "Level"
                widthDp >= 150.dp -> nearestAxis.fullLabel
                else -> nearestAxis.shortLabel
            }
            Text(
                text = axisText,
                maxLines = 1,
                style = TextStyle(
                    color = if (state.isStabilizing) {
                        themeColors.statusBadgeText
                    } else {
                        themeColors.secondaryText
                    },
                    fontSize = if (widthDp < 130.dp) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (!state.isStabilizing) {
                val readout = when {
                    state.errorMsg != null && !state.hasMeasurement -> "—"
                    state.hasMeasurement -> LevelMath.formatUnsignedDegrees(nearestAngle)
                    else -> "—"
                }
                Text(
                    text = readout,
                    maxLines = 1,
                    style = TextStyle(
                        color = if (isAxisLevel) {
                            themeColors.levelAccentText
                        } else {
                            themeColors.primaryText
                        },
                        fontSize = if (widthDp < 130.dp) 14.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(if (heightDp < 60.dp) 3.dp else 6.dp))

        Image(
            provider = ImageProvider(barBitmap),
            contentDescription = "Bubble level indicator",
            modifier = GlanceModifier.width(barWidth).height(barHeight),
        )

        if (showFooter) {
            Spacer(modifier = GlanceModifier.height(5.dp))
            val footer = when {
                state.errorMsg != null -> state.errorMsg
                isAxisLevel -> "LEVEL · Tap to re-measure"
                state.hasMeasurement -> formatCompactTime(context, state.timestampMs)
                else -> "Tap anywhere"
            }
            Text(
                text = footer,
                maxLines = 1,
                style = TextStyle(
                    color = if (isAxisLevel) themeColors.levelAccentText else themeColors.secondaryText,
                    fontSize = 10.sp,
                    fontWeight = if (isAxisLevel) FontWeight.Medium else FontWeight.Normal,
                ),
            )
        }
    }
}

@Composable
private fun MediumWideWidgetLayout(
    context: Context,
    widthDp: Dp,
    heightDp: Dp,
    density: Float,
    state: WidgetUiState,
    nearestAxis: LevelMath.LevelAxis,
    nearestAngle: Double,
    isAxisLevel: Boolean,
    themeColors: WidgetThemeColors,
) {
    val horizPad = 12.dp
    val vertPad = if (heightDp < 64.dp) 6.dp else 9.dp
    val barWidth = (widthDp - horizPad * 2).coerceAtLeast(120.dp)
    val barHeight = when {
        heightDp < 58.dp -> 18.dp
        heightDp < 84.dp -> 24.dp
        else -> 32.dp
    }

    val barBitmap = LevelBitmapRenderer.renderLinearBubbleBar(
        widthDp = barWidth.value,
        heightDp = barHeight.value,
        density = density,
        angleDeg = if (state.hasMeasurement) nearestAngle else 0.0,
        vertical = false,
        isLevel = isAxisLevel,
        isStabilizing = state.isStabilizing,
        showExpandedTicks = true,
        palette = themeColors.canvas,
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = horizPad, vertical = vertPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .background(themeColors.statusBadgeBg)
                    .cornerRadius(99.dp)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                val badge = when {
                    state.isStabilizing -> "Stabilizing…"
                    !state.hasMeasurement -> "Pixel Level"
                    isAxisLevel -> "${nearestAxis.fullLabel} · LEVEL"
                    else -> nearestAxis.fullLabel
                }
                Text(
                    text = badge,
                    maxLines = 1,
                    style = TextStyle(
                        color = themeColors.statusBadgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }

            Spacer(modifier = GlanceModifier.width(8.dp))

            val status = when {
                state.isStabilizing -> "Hold steady"
                state.errorMsg != null -> state.errorMsg
                state.hasMeasurement -> formatCompactTime(context, state.timestampMs)
                else -> "Tap to measure"
            }
            Text(
                text = status,
                maxLines = 1,
                style = TextStyle(
                    color = themeColors.secondaryText,
                    fontSize = 11.sp,
                ),
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            val readout = when {
                state.isStabilizing -> "…"
                state.hasMeasurement -> LevelMath.formatSignedDegrees(nearestAngle)
                else -> "—"
            }
            Text(
                text = readout,
                maxLines = 1,
                style = TextStyle(
                    color = if (isAxisLevel) themeColors.levelAccentText else themeColors.primaryText,
                    fontSize = if (heightDp < 60.dp) 15.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(if (heightDp < 60.dp) 4.dp else 7.dp))

        Image(
            provider = ImageProvider(barBitmap),
            contentDescription = "Wide bubble level indicator",
            modifier = GlanceModifier.width(barWidth).height(barHeight),
        )
    }
}

@Composable
private fun LargeWidgetLayout(
    context: Context,
    widthDp: Dp,
    heightDp: Dp,
    density: Float,
    state: WidgetUiState,
    themeColors: WidgetThemeColors,
) {
    val horizPad = 14.dp
    val vertPad = 12.dp
    val contentWidth = (widthDp - horizPad * 2).coerceAtLeast(140.dp)

    val pitchLevel = state.hasMeasurement && !state.isStabilizing && LevelMath.isLevel(state.pitchDeg)
    val rollLevel = state.hasMeasurement && !state.isStabilizing && LevelMath.isLevel(state.rollDeg)
    val allLevel = state.isAllLevel

    // Estimate available canvas zone safely so nothing clips at 180x140 up to tablet/foldable sizes.
    val reservedChromeDp = 98.dp
    val availableCenterHeight = (heightDp - vertPad * 2 - reservedChromeDp).coerceAtLeast(56.dp)
    val pitchBarWidth = 26.dp
    val centerGap = 10.dp
    val bullseyeSize = minOf(
        availableCenterHeight,
        contentWidth - pitchBarWidth - centerGap,
        140.dp,
    ).coerceAtLeast(54.dp)

    val rollBarHeight = if (heightDp >= 210.dp) 24.dp else 20.dp

    val bullseyeBitmap = LevelBitmapRenderer.renderBullseyeLevel(
        sizeDp = bullseyeSize.value,
        density = density,
        pitchDeg = if (state.hasMeasurement) state.pitchDeg else 0.0,
        rollDeg = if (state.hasMeasurement) state.rollDeg else 0.0,
        isLevel = allLevel,
        isStabilizing = state.isStabilizing,
        palette = themeColors.canvas,
    )

    val pitchBitmap = LevelBitmapRenderer.renderLinearBubbleBar(
        widthDp = pitchBarWidth.value,
        heightDp = bullseyeSize.value,
        density = density,
        angleDeg = if (state.hasMeasurement) state.pitchDeg else 0.0,
        vertical = true,
        isLevel = pitchLevel,
        isStabilizing = state.isStabilizing,
        showExpandedTicks = bullseyeSize >= 90.dp,
        palette = themeColors.canvas,
    )

    val rollBitmap = LevelBitmapRenderer.renderLinearBubbleBar(
        widthDp = contentWidth.value,
        heightDp = rollBarHeight.value,
        density = density,
        angleDeg = if (state.hasMeasurement) state.rollDeg else 0.0,
        vertical = false,
        isLevel = rollLevel,
        isStabilizing = state.isStabilizing,
        showExpandedTicks = contentWidth >= 200.dp,
        palette = themeColors.canvas,
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = horizPad, vertical = vertPad),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header: Status pill + corner Settings gear.
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .background(themeColors.statusBadgeBg)
                    .cornerRadius(99.dp)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                val pillText = when {
                    state.isStabilizing -> "Stabilizing…"
                    state.errorMsg != null && !state.hasMeasurement -> state.errorMsg
                    allLevel -> "LEVEL"
                    state.hasMeasurement -> state.orientation.displayName
                    else -> "Tap to measure"
                }
                Text(
                    text = pillText,
                    maxLines = 1,
                    style = TextStyle(
                        color = themeColors.statusBadgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .size(28.dp)
                    .cornerRadius(14.dp)
                    .clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_settings_24),
                    contentDescription = "Open Pixel Level settings",
                    colorFilter = ColorFilter.tint(themeColors.iconTint),
                    modifier = GlanceModifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Central 2D Bullseye alongside vertical Pitch (X) bubble bar.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                provider = ImageProvider(bullseyeBitmap),
                contentDescription = "2D bullseye bubble level",
                modifier = GlanceModifier.size(bullseyeSize),
            )
            Spacer(modifier = GlanceModifier.width(centerGap))
            Image(
                provider = ImageProvider(pitchBitmap),
                contentDescription = "Pitch X axis bubble bar",
                modifier = GlanceModifier.width(pitchBarWidth).height(bullseyeSize),
            )
        }

        Spacer(modifier = GlanceModifier.height(6.dp))

        // Horizontal Roll (Y) bubble bar.
        Image(
            provider = ImageProvider(rollBitmap),
            contentDescription = "Roll Y axis bubble bar",
            modifier = GlanceModifier.width(contentWidth).height(rollBarHeight),
        )

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Telemetry row: Pitch (X), Roll (Y), and Total Tilt.
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetricPill(
                label = "X Pitch",
                value = if (state.hasMeasurement) LevelMath.formatSignedDegrees(state.pitchDeg) else "—",
                accent = pitchLevel,
                themeColors = themeColors,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            MetricPill(
                label = "Y Roll",
                value = if (state.hasMeasurement) LevelMath.formatSignedDegrees(state.rollDeg) else "—",
                accent = rollLevel,
                themeColors = themeColors,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            MetricPill(
                label = "Tilt",
                value = if (state.hasMeasurement) LevelMath.formatUnsignedDegrees(state.totalTiltDeg) else "—",
                accent = allLevel,
                themeColors = themeColors,
                modifier = GlanceModifier.defaultWeight(),
            )
        }

        Spacer(modifier = GlanceModifier.height(4.dp))

        val footer = when {
            state.isStabilizing -> "Holding steady before sampling…"
            state.errorMsg != null -> state.errorMsg
            state.hasMeasurement -> {
                val timeStr = formatCompactTime(context, state.timestampMs)
                "Z ${LevelMath.formatUnsignedDegrees(state.zPlumbDeg)} · $timeStr · Tap to measure"
            }
            else -> "Tap anywhere to measure"
        }
        Text(
            text = footer,
            maxLines = 1,
            style = TextStyle(
                color = themeColors.secondaryText,
                fontSize = 10.sp,
            ),
        )
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    accent: Boolean,
    themeColors: WidgetThemeColors,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .background(themeColors.metricCardBg)
            .cornerRadius(10.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                color = themeColors.secondaryText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        Text(
            text = value,
            maxLines = 1,
            style = TextStyle(
                color = if (accent) themeColors.levelAccentText else themeColors.primaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

private fun formatCompactTime(context: Context, timestampMs: Long): String {
    if (timestampMs <= 0L) return "Not measured"
    return DateFormat.getTimeFormat(context).format(Date(timestampMs))
}
