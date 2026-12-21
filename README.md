# Pixel Level

A native Android tap-to-measure bubble level app and resizable home screen widget designed for Google Pixel devices with Material You Dynamic Color and frosted-glass translucency.

## Install on Your Pixel (No PC Needed)

1. Open the **[Latest Release](../../releases/tag/latest)** on your Pixel phone.
2. Tap **`app-debug.apk`** to download it directly.
3. Open the downloaded APK and approve **Install unknown apps** if prompted.
4. Long-press your home screen → **Widgets** → **Pixel Level**, or launch the **Pixel Level** app and tap **Add Widget to Home Screen**.

## Features

- **Zero background battery drain**: No continuous background polling. Sensors stay off until you tap the widget.
- **Tap-to-measure with stabilization**:
  1. Immediately transitions to a **"Stabilizing…"** state on tap.
  2. Waits through the stabilization delay (default **1.0s**, configurable 0.5s / 1.0s / 1.5s / 2.0s) so tap vibrations settle.
  3. Uses `BroadcastReceiver.goAsync()` + coroutine to burst-sample `TYPE_ROTATION_VECTOR` (with fallback to `TYPE_GRAVITY` / `TYPE_ACCELEROMETER`) at `SENSOR_DELAY_FASTEST` for ~250 ms, averaging ~15–20+ unit vectors to eliminate micro-jitter.
  4. Immediately unregisters the listener, applies zero-calibration offsets, triggers a crisp haptic click (`VibrationEffect.EFFECT_CLICK`), persists the reading via `PreferencesGlanceStateDefinition`, and redraws.
- **Material You Dynamic Color & Translucency**: Pulls live light/dark wallpaper colors via Jetpack Glance and Material 3 (`dynamicLightColorScheme` / `dynamicDarkColorScheme`), renders a frosted translucent background (default 70% opacity), native `system_app_widget_background_radius` corners, and a 1dp translucent `outlineVariant` border. Highlights in `tertiary` when within ±0.5° of level.
- **Crisp anti-aliased Canvas graphics**: Density-aware bitmaps (capped safely for RemoteViews Binder limits) draw smooth bubbles, specular gloss, tick marks, and concentric bullseye reticles.
- **Resizable & Responsive (`SizeMode.Exact`)**:
  - **Compact** (`width < 180dp` or `height < 140dp`): Automatically picks the axis nearest to level (Pitch X vs. Roll Y) with a clean single-axis bar and degree readout.
  - **Medium / Wide-Short** (`width >= 220dp` and `height < 140dp`): Wide single-axis nearest-level bar with expanded ±2.5°/5°/7.5°/10°/12.5°/15° ticks and timestamp.
  - **Large** (`width >= 180dp` and `height >= 140dp`): 2D circular bullseye, vertical Pitch (X) bar, horizontal Roll (Y) bar, X/Y/Tilt/Z-plumb readouts, orientation badge, and a corner settings gear.
- **Companion Settings App**:
  - Live Quick-Test Readout (runs strictly while the screen is resumed).
  - Zero Calibration (*Set Current Angle as 0°* and *Reset*).
  - Widget Translucency Slider (20%–100%, live-updates widgets).
  - Stabilization Delay Selector (0.5s, 1.0s, 1.5s, 2.0s).
  - One-tap *Add Widget to Home Screen*.

## Building Locally

Requires JDK 17+, Android SDK 35, and Gradle 8.10.2:

```bash
gradle testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
