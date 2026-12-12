package com.smartvolume.pro.data

import android.location.Location
import kotlin.math.roundToInt

class SpeedFilterEngine {

    private var smoothedSpeedKmh = 0f
    private var zeroStreak = 0
    private var movingStreak = 0
    private var over20Streak = 0
    private var speed20HotspotTriggered = false

    data class FilteredSpeedResult(
        val cleanSpeedKmh: Float,
        val speedBoost: Int,
        val shouldTriggerHotspotOver20: Boolean
    )

    fun processLocation(location: Location): FilteredSpeedResult {
        if (location.hasAccuracy() && location.accuracy > 32f) {
            return buildResult(smoothedSpeedKmh)
        }

        val rawKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
        val calibratedKmh = rawKmh * (1f + SettingsStore.speedCalibrationPercent / 100f)

        val clampedKmh = when {
            calibratedKmh < 3.5f -> 0f
            location.hasAccuracy() && location.accuracy > 20f && calibratedKmh < 6.0f -> 0f
            else -> calibratedKmh.coerceIn(0f, 240f)
        }

        val alpha = (1.0f / SettingsStore.smoothingSeconds.coerceIn(1, 6)).coerceIn(0.18f, 0.85f)
        smoothedSpeedKmh = if (clampedKmh == 0f && smoothedSpeedKmh < 4f) {
            0f
        } else {
            smoothedSpeedKmh + alpha * (clampedKmh - smoothedSpeedKmh)
        }

        return buildResult(smoothedSpeedKmh)
    }

    private fun buildResult(speed: Float): FilteredSpeedResult {
        if (speed < 1.5f) {
            zeroStreak++
            movingStreak = 0
            over20Streak = 0
            speed20HotspotTriggered = false
        } else {
            movingStreak++
            if (movingStreak >= 2) {
                zeroStreak = 0
            }
            if (speed > 20f) {
                over20Streak++
            } else {
                over20Streak = 0
            }
        }

        val triggerHotspot = SettingsStore.autoHotspotOnSpeed20 &&
            over20Streak >= 3 &&
            !speed20HotspotTriggered

        if (triggerHotspot) {
            speed20HotspotTriggered = true
        }

        val boost = SettingsStore.calculateTargetBoost(speed)
        SettingsStore.currentSpeedKmh = speed.roundToInt()

        return FilteredSpeedResult(
            cleanSpeedKmh = speed,
            speedBoost = boost,
            shouldTriggerHotspotOver20 = triggerHotspot
        )
    }
}
