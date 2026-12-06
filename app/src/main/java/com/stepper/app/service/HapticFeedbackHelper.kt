package com.stepper.app.service

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticFeedbackHelper(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    /** Very subtle tick when crossing a whole floor milestone. */
    fun vibrateFloorMilestone() {
        vibrateOneShot(durationMs = 30L, amplitude = 90)
    }

    /** Two light ticks when elevator descent is detected and the current set is saved. */
    fun vibrateElevatorDetected() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val timings = longArrayOf(0L, 45L, 70L, 45L)
        val amplitudes = intArrayOf(0, 140, 0, 140)
        v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    /** Single medium tick when a new climbing set begins. */
    fun vibrateNewSetStarted() {
        vibrateOneShot(durationMs = 65L, amplitude = 160)
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
    }
}
