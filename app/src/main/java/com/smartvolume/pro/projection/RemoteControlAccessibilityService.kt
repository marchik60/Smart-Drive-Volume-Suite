package com.smartvolume.pro.projection

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.smartvolume.pro.data.AppLog
import java.util.concurrent.Executors

/**
 * Служба спецвозможностей для управления экраном смартфона (включая Huawei без Google)
 * прямо с экрана магнитолы: тапы, свайпы, Back, Home, Recents — без Root.
 */
class RemoteControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instance: RemoteControlAccessibilityService? = null

        fun isConnected(): Boolean = instance != null

        fun dispatchTouch(action: String, normX: Float, normY: Float) {
            instance?.handleTouch(action, normX, normY)
        }

        fun performSystemKey(key: String) {
            instance?.handleSystemKey(key)
        }
    }

    private val gestureExecutor = Executors.newSingleThreadExecutor()
    private var currentPath: Path? = null
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppLog.i("REMOTE", "RemoteControlAccessibilityService подключён")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Не требуется для выполнения жестов
    }

    override fun onInterrupt() {
        // Не требуется
    }

    override fun onDestroy() {
        instance = null
        gestureExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun handleSystemKey(key: String) {
        val globalAction = when (key.uppercase()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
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

        val px = (normX.coerceIn(0f, 1f) * metrics.widthPixels).coerceIn(1f, (metrics.widthPixels - 1).toFloat())
        val py = (normY.coerceIn(0f, 1f) * metrics.heightPixels).coerceIn(1f, (metrics.heightPixels - 1).toFloat())

        when (action.uppercase()) {
            "DOWN" -> {
                downTime = System.currentTimeMillis()
                lastX = px
                lastY = py
                currentPath = Path().apply {
                    moveTo(px, py)
                }
            }
            "MOVE" -> {
                val p = currentPath ?: return
                p.lineTo(px, py)
                lastX = px
                lastY = py
            }
            "UP", "CANCEL" -> {
                val p = currentPath ?: Path().apply { moveTo(px, py) }
                p.lineTo(px, py)
                currentPath = null

                val elapsed = (System.currentTimeMillis() - downTime).coerceIn(40L, 600L)
                val pathToDispatch = p
                gestureExecutor.execute {
                    runCatching {
                        val stroke = GestureDescription.StrokeDescription(pathToDispatch, 0L, elapsed)
                        val gesture = GestureDescription.Builder()
                            .addStroke(stroke)
                            .build()
                        dispatchGesture(gesture, null, null)
                    }.onFailure {
                        AppLog.w("REMOTE", "Ошибка выполнения жеста: ${it.message}")
                    }
                }
            }
        }
    }
}
