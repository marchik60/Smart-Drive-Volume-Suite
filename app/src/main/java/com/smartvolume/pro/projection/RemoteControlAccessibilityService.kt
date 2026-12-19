package com.smartvolume.pro.projection

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.smartvolume.pro.data.AppLog
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

/**
 * Служба спецвозможностей для управления экраном смартфона (включая Huawei без Google)
 * прямо с экрана магнитолы в реальном времени:
 * - Надёжные короткие тапы (атомарный жест)
 * - Плавные свайпы и перетаскивание карты через очередь GestureResultCallback
 * - Системные кнопки: BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS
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
            val svc = instance ?: return
            svc.mainHandler.post { svc.handleTouch(action, normX, normY) }
        }

        fun performSystemKey(key: String) {
            val svc = instance ?: return
            svc.mainHandler.post { svc.handleSystemKey(key) }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gestureQueue = ArrayDeque<GestureDescription>()
    private val isDispatching = AtomicBoolean(false)

    private var isTouchDown = false
    private var isDragMode = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTimeMs = 0L
    private var activeStroke: GestureDescription.StrokeDescription? = null

    private val promoteToDragRunnable = Runnable {
        if (!isTouchDown || isDragMode || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@Runnable
        isDragMode = true
        val path = Path().apply { moveTo(downX, downY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 40L, true)
        activeStroke = stroke
        enqueueGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppLog.i("REMOTE", "RemoteControlAccessibilityService подключён")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        resetGestureState()
    }

    override fun onDestroy() {
        instance = null
        mainHandler.removeCallbacksAndMessages(null)
        resetGestureState()
        super.onDestroy()
    }

    private fun resetGestureState() {
        isTouchDown = false
        isDragMode = false
        activeStroke = null
        gestureQueue.clear()
        isDispatching.set(false)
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

        val maxW = (metrics.widthPixels - 1).coerceAtLeast(1).toFloat()
        val maxH = (metrics.heightPixels - 1).coerceAtLeast(1).toFloat()
        val px = (normX.coerceIn(0f, 1f) * metrics.widthPixels).coerceIn(1f, maxW)
        val py = (normY.coerceIn(0f, 1f) * metrics.heightPixels).coerceIn(1f, maxH)

        when (action.uppercase()) {
            "DOWN" -> {
                mainHandler.removeCallbacks(promoteToDragRunnable)
                isTouchDown = true
                isDragMode = false
                activeStroke = null
                downX = px
                downY = py
                lastX = px
                lastY = py
                downTimeMs = System.currentTimeMillis()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mainHandler.postDelayed(promoteToDragRunnable, 85L)
                }
            }

            "MOVE" -> {
                if (!isTouchDown) return
                val distFromDown = hypot((px - downX).toDouble(), (py - downY).toDouble())
                val distFromLast = hypot((px - lastX).toDouble(), (py - lastY).toDouble())

                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    lastX = px
                    lastY = py
                    return
                }

                if (!isDragMode && distFromDown >= 14.0) {
                    mainHandler.removeCallbacks(promoteToDragRunnable)
                    isDragMode = true
                    val startPath = Path().apply { moveTo(downX, downY) }
                    val startStroke = GestureDescription.StrokeDescription(startPath, 0L, 30L, true)
                    activeStroke = startStroke
                    enqueueGesture(GestureDescription.Builder().addStroke(startStroke).build())
                }

                if (isDragMode && distFromLast >= 4.0) {
                    val prev = activeStroke ?: return
                    val segPath = Path().apply {
                        moveTo(lastX, lastY)
                        lineTo(px, py)
                    }
                    lastX = px
                    lastY = py
                    val nextStroke = prev.continueStroke(segPath, 0L, 28L, true)
                    activeStroke = nextStroke
                    enqueueGesture(GestureDescription.Builder().addStroke(nextStroke).build())
                }
            }

            "UP", "CANCEL" -> {
                mainHandler.removeCallbacks(promoteToDragRunnable)
                val wasDown = isTouchDown
                val wasDrag = isDragMode
                val prevStroke = activeStroke

                isTouchDown = false
                isDragMode = false
                activeStroke = null

                if (!wasDown) return

                val elapsed = (System.currentTimeMillis() - downTimeMs).coerceIn(35L, 700L)
                val dist = hypot((px - downX).toDouble(), (py - downY).toDouble())

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (wasDrag && prevStroke != null) {
                        val endPath = Path().apply {
                            moveTo(lastX, lastY)
                            lineTo(px, py)
                        }
                        val finalStroke = prevStroke.continueStroke(endPath, 0L, 25L, false)
                        enqueueGesture(GestureDescription.Builder().addStroke(finalStroke).build())
                    } else if (dist < 16.0) {
                        // Надёжный атомарный тап
                        val tapPath = Path().apply { moveTo(downX, downY) }
                        val tapStroke = GestureDescription.StrokeDescription(tapPath, 0L, 50L, false)
                        enqueueGesture(GestureDescription.Builder().addStroke(tapStroke).build())
                    } else {
                        // Короткий свайп
                        val swipePath = Path().apply {
                            moveTo(downX, downY)
                            lineTo(px, py)
                        }
                        val swipeStroke = GestureDescription.StrokeDescription(swipePath, 0L, elapsed.coerceIn(90L, 280L), false)
                        enqueueGesture(GestureDescription.Builder().addStroke(swipeStroke).build())
                    }
                } else {
                    val p = Path().apply {
                        moveTo(downX, downY)
                        if (dist >= 16.0) lineTo(px, py)
                    }
                    val stroke = GestureDescription.StrokeDescription(p, 0L, if (dist < 16.0) 50L else elapsed)
                    enqueueGesture(GestureDescription.Builder().addStroke(stroke).build())
                }
            }
        }
    }

    private fun enqueueGesture(gesture: GestureDescription) {
        gestureQueue.addLast(gesture)
        drainGestureQueue()
    }

    private fun drainGestureQueue() {
        if (isDispatching.getAndSet(true)) return
        val next = gestureQueue.pollFirst()
        if (next == null) {
            isDispatching.set(false)
            return
        }

        val dispatched = runCatching {
            dispatchGesture(next, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    mainHandler.post {
                        isDispatching.set(false)
                        drainGestureQueue()
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    mainHandler.post {
                        activeStroke = null
                        isDispatching.set(false)
                        drainGestureQueue()
                    }
                }
            }, mainHandler)
        }.getOrDefault(false)

        if (!dispatched) {
            activeStroke = null
            isDispatching.set(false)
            drainGestureQueue()
        }
    }
}
