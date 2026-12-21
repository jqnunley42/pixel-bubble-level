package com.pixellevel.app.sensor

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager

object HapticFeedbackHelper {

    fun triggerMeasurementCompleteClick(context: Context) {
        runCatching {
            val vibratorManager = context.getSystemService(VibratorManager::class.java)
            val vibrator = vibratorManager?.defaultVibrator ?: return
            if (vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            }
        }
    }
}
