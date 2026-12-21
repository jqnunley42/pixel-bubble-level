package com.pixellevel.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pixellevel.app.data.PixelLevelSettings
import com.pixellevel.app.data.SettingsRepository
import com.pixellevel.app.sensor.HapticFeedbackHelper
import com.pixellevel.app.sensor.LevelMath
import com.pixellevel.app.sensor.LevelMath.RawLevelReading
import com.pixellevel.app.sensor.LevelSensorSampler
import com.pixellevel.app.ui.LiveLevelPreview
import com.pixellevel.app.ui.theme.PixelLevelTheme
import com.pixellevel.app.widget.PixelLevelWidgetReceiver
import com.pixellevel.app.widget.WidgetStateUpdater
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PixelLevelTheme {
                PixelLevelSettingsScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PixelLevelSettingsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val settings by SettingsRepository.settingsFlow(context)
        .collectAsStateWithLifecycle(initialValue = PixelLevelSettings())

    // Live sensor stream runs strictly while the Activity is RESUMED (zero background drain).
    var liveRaw by remember { mutableStateOf<RawLevelReading?>(null) }
    LaunchedEffect(lifecycleOwner, context) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            LevelSensorSampler.observeLiveReadings(context).collect { reading ->
                liveRaw = reading
            }
        }
    }

    var sliderValue by remember { mutableFloatStateOf(settings.translucencyPercent.toFloat()) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    LaunchedEffect(settings.translucencyPercent, isDraggingSlider) {
        if (!isDraggingSlider) {
            sliderValue = settings.translucencyPercent.toFloat()
        }
    }
    LaunchedEffect(sliderValue, isDraggingSlider) {
        if (isDraggingSlider) {
            kotlinx.coroutines.delay(120L)
            val livePercent = sliderValue.roundToInt()
            val updated = SettingsRepository.setTranslucencyPercent(context, livePercent)
            WidgetStateUpdater.syncSettingsToAllWidgets(context, updated)
        }
    }

    val appWidgetManager = remember(context) { AppWidgetManager.getInstance(context) }
    val canPinWidget = remember(appWidgetManager) {
        appWidgetManager.isRequestPinAppWidgetSupported
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Pixel Level",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Live Quick-Test Readout Card
            LiveQuickTestCard(
                liveRaw = liveRaw,
                settings = settings,
            )

            // 2. Zero Calibration Card
            CalibrationCard(
                settings = settings,
                hasLiveReading = liveRaw != null,
                onSetZero = {
                    val reading = liveRaw ?: return@CalibrationCard
                    scope.launch {
                        val updated = SettingsRepository.setCalibration(
                            context = context,
                            pitchOffsetDeg = reading.rawPitchDeg,
                            rollOffsetDeg = reading.rawRollDeg,
                        )
                        WidgetStateUpdater.syncSettingsToAllWidgets(context, updated)
                        HapticFeedbackHelper.triggerMeasurementCompleteClick(context)
                        snackbarHostState.showSnackbar(
                            "Zero offset saved (X ${LevelMath.formatSignedDegrees(updated.calibrationPitchDeg)}, Y ${LevelMath.formatSignedDegrees(updated.calibrationRollDeg)})",
                        )
                    }
                },
                onReset = {
                    scope.launch {
                        val updated = SettingsRepository.resetCalibration(context)
                        WidgetStateUpdater.syncSettingsToAllWidgets(context, updated)
                        snackbarHostState.showSnackbar("Calibration reset to factory zero")
                    }
                },
            )

            // 3. Widget Translucency Card
            TranslucencyCard(
                percent = sliderValue.roundToInt(),
                sliderValue = sliderValue,
                onSliderChange = { newVal ->
                    isDraggingSlider = true
                    sliderValue = newVal
                },
                onSliderFinished = {
                    val finalPercent = sliderValue.roundToInt()
                    isDraggingSlider = false
                    scope.launch {
                        val updated = SettingsRepository.setTranslucencyPercent(context, finalPercent)
                        WidgetStateUpdater.syncSettingsToAllWidgets(context, updated)
                    }
                },
            )

            // 4. Stabilization Delay Card
            StabilizationDelayCard(
                selectedDelayMs = settings.stabilizationDelayMs,
                onSelectDelay = { delayMs ->
                    scope.launch {
                        val updated = SettingsRepository.setStabilizationDelayMs(context, delayMs)
                        WidgetStateUpdater.syncSettingsToAllWidgets(context, updated)
                    }
                },
            )

            // 5. Optional One-Tap Pin Widget Button
            if (canPinWidget) {
                FilledTonalButton(
                    onClick = {
                        val provider = ComponentName(context, PixelLevelWidgetReceiver::class.java)
                        appWidgetManager.requestPinAppWidget(provider, null, null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.AddToHomeScreen,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Widget to Home Screen")
                }
            }

            Text(
                text = "Battery note: Home screen widgets use zero background polling. Sensors activate only for ~250 ms after you tap the widget and wait through the stabilization delay.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LiveQuickTestCard(
    liveRaw: RawLevelReading?,
    settings: PixelLevelSettings,
) {
    val calibrated = liveRaw?.let {
        LevelMath.applyCalibration(
            raw = it,
            pitchOffsetDeg = settings.calibrationPitchDeg,
            rollOffsetDeg = settings.calibrationRollDeg,
            timestampMs = System.currentTimeMillis(),
        )
    }
    val allLevel = calibrated != null &&
        LevelMath.isLevel(calibrated.pitchDeg) &&
        LevelMath.isLevel(calibrated.rollDeg)

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Live Quick-Test",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = liveRaw?.let {
                            "${it.sensorSource.displayName} · ${it.orientation.displayName}"
                        } ?: "Waiting for motion sensor…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = if (allLevel) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                ) {
                    Text(
                        text = if (allLevel) "LEVEL" else "LIVE",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (allLevel) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            LiveLevelPreview(
                pitchDeg = calibrated?.pitchDeg ?: 0.0,
                rollDeg = calibrated?.rollDeg ?: 0.0,
                isLevel = allLevel,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AxisMetricTile(
                    label = "Pitch (X)",
                    value = calibrated?.let { LevelMath.formatSignedDegrees(it.pitchDeg) } ?: "—",
                    highlight = calibrated != null && LevelMath.isLevel(calibrated.pitchDeg),
                    modifier = Modifier.weight(1f),
                )
                AxisMetricTile(
                    label = "Roll (Y)",
                    value = calibrated?.let { LevelMath.formatSignedDegrees(it.rollDeg) } ?: "—",
                    highlight = calibrated != null && LevelMath.isLevel(calibrated.rollDeg),
                    modifier = Modifier.weight(1f),
                )
                AxisMetricTile(
                    label = "Tilt",
                    value = calibrated?.let { LevelMath.formatUnsignedDegrees(it.totalTiltDeg) } ?: "—",
                    highlight = allLevel,
                    modifier = Modifier.weight(1f),
                )
                AxisMetricTile(
                    label = "Z Plumb",
                    value = calibrated?.let { LevelMath.formatUnsignedDegrees(it.zPlumbDeg) } ?: "—",
                    highlight = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AxisMetricTile(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlight) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CalibrationCard(
    settings: PixelLevelSettings,
    hasLiveReading: Boolean,
    onSetZero: () -> Unit,
    onReset: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Adjust,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Zero Calibration",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (settings.isCalibrated) {
                            "Offset X ${LevelMath.formatSignedDegrees(settings.calibrationPitchDeg)} · Y ${LevelMath.formatSignedDegrees(settings.calibrationRollDeg)}"
                        } else {
                            "Factory zero (compensate for camera bar or case)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onSetZero,
                    enabled = hasLiveReading,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Set Current Angle as 0°", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onReset,
                    enabled = settings.isCalibrated,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset calibration",
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset")
                }
            }
        }
    }
}

@Composable
private fun TranslucencyCard(
    percent: Int,
    sliderValue: Float,
    onSliderChange: (Float) -> Unit,
    onSliderFinished: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val alpha = percent.coerceIn(20, 100) / 100f

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Opacity,
                        contentDescription = null,
                        tint = scheme.primary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Widget Translucency",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary,
                )
            }

            // Mini wallpaper-bleed preview swatch showing frosted glass opacity live.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                scheme.primaryContainer,
                                scheme.tertiaryContainer,
                                scheme.secondaryContainer,
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainer.copy(alpha = alpha))
                        .border(
                            width = 1.dp,
                            color = scheme.outlineVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Frosted widget surface preview ($percent% opacity)",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurface,
                    )
                }
            }

            Slider(
                value = sliderValue,
                onValueChange = onSliderChange,
                onValueChangeFinished = onSliderFinished,
                valueRange = PixelLevelSettings.MIN_TRANSLUCENCY_PERCENT.toFloat()..
                    PixelLevelSettings.MAX_TRANSLUCENCY_PERCENT.toFloat(),
                steps = 15, // 5% increments between 20% and 100%
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StabilizationDelayCard(
    selectedDelayMs: Long,
    onSelectDelay: (Long) -> Unit,
) {
    val options = PixelLevelSettings.STABILIZATION_OPTIONS_MS

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Stabilization Delay",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Wait time after tapping the widget before sampling",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, delayMs ->
                    val label = when (delayMs) {
                        500L -> "0.5s"
                        1000L -> "1.0s"
                        1500L -> "1.5s"
                        2000L -> "2.0s"
                        else -> "${delayMs / 1000.0}s"
                    }
                    SegmentedButton(
                        selected = selectedDelayMs == delayMs,
                        onClick = { onSelectDelay(delayMs) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
}
