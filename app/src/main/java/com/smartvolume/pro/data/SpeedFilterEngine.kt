package com.smartvolume.pro.data

import android.location.Location
import android.os.SystemClock

class SpeedFilterEngine {

    private var smoothedSpeedKmh = 0f
    private var zeroStreak = 0
    private var movingStreak = 0
    private var over20Streak = 0

    private var stoppedSinceMs = 0L
    private var trafficLightMuted = false
    private var speed20HotspotTriggered = false

    data class FilteredSpeedResult(
        val cleanSpeedKmh: Float,
        val speedBoost: Int,
        val shouldTriggerHotspotOver20: Boolean
    )

    fun processLocation(location: Location): FilteredSpeedResult {
        // 1. Отбрасываем неточные спутниковые выбросы
        if (location.hasAccuracy() && location.accuracy > 32f) {
            return buildResult(smoothedSpeedKmh)
        }

        val rawKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
        val calibratedKmh = rawKmh * (1f + SettingsStore.speedCalibrationPercent / 100f)

        // 2. Порог мёртвой зоны на месте: всё ниже 3.5 км/ч (или < 6 км/ч при слабом GPS) считаем нулём
        val clampedKmh = when {
            calibratedKmh < 3.5f -> 0f
            location.hasAccuracy() && location.accuracy > 20f && calibratedKmh < 6.0f -> 0f
            else -> calibratedKmh.coerceIn(0f, 240f)
        }

        // 3. Экспоненциальное сглаживание (EMA) в зависимости от настройки плавности (1..6 сек)
        val alpha = (1.0f / SettingsStore.smoothingSeconds.coerceIn(1, 6)).coerceIn(0.18f, 0.85f)
        smoothedSpeedKmh = if (clampedKmh == 0f && smoothedSpeedKmh < 4f) {
            0f
        } else {
            smoothedSpeedKmh + alpha * (clampedKmh - smoothedSpeedKmh)
        }

        return buildResult(smoothedSpeedKmh)
    }

    private fun buildResult(speed: Float): FilteredSpeedResult {
        val now = SystemClock.elapsedRealtime()

        if (speed < 1.5f) {
            zeroStreak++
            movingStreak = 0
            over20Streak = 0
            speed20HotspotTriggered = false

            // Требуем 3 подряд нулевых замера, прежде чем засчитать остановку
            if (zeroStreak >= 3) {
                if (stoppedSinceMs == 0L) {
                    stoppedSinceMs = now
                }
                if (SettingsStore.trafficLightMuteEnabled && (now - stoppedSinceMs) >= 5000L) {
                    trafficLightMuted = true
                }
            }
        } else {
            movingStreak++
            if (movingStreak >= 2) {
                zeroStreak = 0
                stoppedSinceMs = 0L
                trafficLightMuted = false
            }

            if (speed > 20f) {
                over20Streak++
            } else {
                over20Streak = 0
            }
        }

        // Триггер авто-раздачи Wi-Fi срабатывает только после 3 замеров > 20 км/ч подряд
        val triggerHotspot = SettingsStore.autoHotspotOnSpeed20 &&
            over20Streak >= 3 &&
            !speed20HotspotTriggered

        if (triggerHotspot) {
            speed20HotspotTriggered = true
        }

        var boost = when {
            speed >= SettingsStore.speedStep3 -> SettingsStore.boostStep3
            speed >= SettingsStore.speedStep2 -> SettingsStore.boostStep2
            speed >= SettingsStore.speedStep1 -> SettingsStore.boostStep1
            else -> 0
        }

        if (trafficLightMuted) {
            boost -= 2
        }

        SettingsStore.currentSpeedKmh = speed
        return FilteredSpeedResult(
            cleanSpeedKmh = speed,
            speedBoost = boost,
            shouldTriggerHotspotOver20 = triggerHotspot
        )
    }
}
