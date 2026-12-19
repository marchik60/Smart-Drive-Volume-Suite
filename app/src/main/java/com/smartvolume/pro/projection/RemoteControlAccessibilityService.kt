package com.smartvolume.pro.projection

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.smartvolume.pro.data.AppLog
import java.util.concurrent.Executors
import kotlin.math.hypot

/**
 * Служба спецвозможностей для управления экраном смартфона (включая Huawei без Google)
 * прямо с экрана магнитолы в реальном времени:
 * - Мгновенные тапы, удержания и плавное перетаскивание карты (willContinue = true на Android 8+)
 * - Системные кнопки: BACK, HOME, RECENTS, NOTIFICATIONS
 * - Работает без Root-прав.
 */
class RemoteControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instance: RemoteControlAccessibilityService? = null

        fun isConnected(): Boolean = instance != null

        fun openAccessibilitySettings(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }

        fun dispatchTouch(action: String, normX: Float, normY: Float) {
            instance?.handleTouch(action, normX, normY)
        }

        fun performSystemKey(key: String) {
            instance?.handleSystemKey(key)
        }
    }

    private val gestureExecutor = Executors.newSingleThreadExecutor()
    private var activeStroke: GestureDescription.StrokeDescription? = null
    private var fallbackPath: Path? = null
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppLog.i("REMOTE", "RemoteControlAccessibilityService подключён")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Не требуется
    }

    override fun onInterrupt() {
        activeStroke = null
        fallbackPath = null
    }

    override fun onDestroy() {
        instance = null
        activeStroke = null
        fallbackPath = null
        gestureExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun handleSystemKey(key: String) {
        val globalAction = when (key.uppercase()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> GLOBAL_ACTION_NOTIFICATIONS
            "QUICK_SETTINGS" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return
        }
        runCatching { performGlobalAction(globalAction) }
            .onFailure { AppLog.w("REMOTE", "Ошибка системной кнопки $key: ${it.message}") }
    }

    private fun handleTouch(action: String, normX: Float, normY: Float) {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)

        val px = (normX.coerceIn(0f, 1f) * metrics.widthPixels)
            .coerceIn(1f, (metrics.widthPixels - 1).toFloat())
        val py = (normY.coerceIn(0f, 1f) * metrics.heightPixels)
            .coerceIn(1f, (metrics.heightPixels - 1).toFloat())

        // На Android 8.0+ (API 26) используем continuous strokes (willContinue = true),
        // чтобы перетаскивание карты (Яндекс Навигатор / 2ГИС) и скролл работали в реальном времени!
         if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            gestureExecutor.execute {
                runCatching {
                    when (action.uppercase()) {
                        "DOWN" -> {
                            downTime = System.currentTimeMillis()
                            lastX = px
                            lastY = py
                            val path = Path().apply { moveTo(px, py) }
                            val stroke = GestureDescription.StrokeDescription(path, 0L, 25L, true)
                            activeStroke = stroke
                            dispatchGesture(
                                GestureDescription.Builder().addStroke(stroke).build(),
                                null,
                                null
                            )
                        }
                        "MOVE" -> {
                            val prev = activeStroke ?: return@execute
                            if (hypot((px - lastX).toDouble(), (py - lastY).toDouble()) < 1.5) {
                                return@execute
                            }
                            val segPath = Path().apply {
                                moveTo(lastX, lastY)
                                lineTo(px, py)
                            }
                            lastX = px
                            lastY = py
                            val nextStroke = prev.continueStroke(segPath, 0L, 20L, true)
                            activeStroke = nextStroke
                            dispatchGesture(
                                GestureDescription.Builder().addStroke(nextStroke).build(),
                                null,
                                null
                            )
                        }
                        "UP", "CANCEL" -> {
                            val prev = activeStroke
                            activeStroke = null
                            if (prev != null) {
                                val endPath = Path().apply {
                                    moveTo(lastX, lastY)
                                    lineTo(px, py)
                                }
                                val finalStroke = prev.continueStroke(endPath, 0L, 20L, false)
                                dispatchGesture(
                                    GestureDescription.Builder().addStroke(finalStroke).build(),
                                    null,
                                    null
                                )
                            } else {
                                val tapPath = Path().apply { moveTo(px, py) }
                                val tapStroke = GestureDescription.StrokeDescription(tapPath, 0L, 40L, false)
                                dispatchGesture(
                                    GestureDescription.Builder().addStroke(tapStroke).build(),
                                    null,
                                    null
                                )
                            }
                        }
                        else -> Unit
                    }
                }.onFailure {
                    activeStroke = null
                }
            }
            return
        }

        // Резервный режим для Android 7.0–7.1 (API 24–25)
        when (action.uppercase()) {
            "DOWN" -> {
                downTime = System.currentTimeMillis()
                lastX = px
                lastY = py
                fallbackPath = Path().apply { moveTo(px, py) }
            }
            "MOVE" -> {
                fallbackPath?.lineTo(px, py)
                lastX = px
                lastY = py
            }
            "UP", "CANCEL" -> {
                val p = fallbackPath ?: Path().apply { moveTo(px, py) }
                p.lineTo(px, py)
                fallbackPath = null
                val elapsed = (System.currentTimeMillis() - downTime).coerceIn(40L, 600L)
                gestureExecutor.execute {
                    runCatching {
                        val stroke = GestureDescription.StrokeDescription(p, 0L, elapsed)
                        dispatchGesture(
                            GestureDescription.Builder().addStroke(stroke).build(),
                            null,
                            null
                        )
                    }
                }
            }
            else -> Unit
        }

    }
}
