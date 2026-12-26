package com.smartvolume.pro.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.SnapAnchor

class OverlayLifecycleGuard(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var attachedView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentSnapAnchor: SnapAnchor? = null

    val isShowing: Boolean
        get() = attachedView != null && attachedView?.windowToken != null

    val currentView: View?
        get() = attachedView

    fun showOrUpdate(
        viewFactory: () -> View,
        x: Int,
        y: Int,
        snapAnchor: SnapAnchor? = null,
        forceRecreate: Boolean = false
    ) {
        if (!Settings.canDrawOverlays(context)) {
            removeSafely()
            return
        }

        currentSnapAnchor = snapAnchor
        val existingView = attachedView
        val existingParams = layoutParams

        if (!forceRecreate && existingView != null && existingParams != null && existingView.windowToken != null) {
            val clamped = clampCoordinates(x, y, existingView, snapAnchor)
            existingParams.x = clamped.first
            existingParams.y = clamped.second
            try {
                windowManager.updateViewLayout(existingView, existingParams)
            } catch (e: Exception) {
                AppLog.w("OVERLAY", "Ошибка updateViewLayout: ${e.message}")
            }
            return
        }

        removeSafely()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x.coerceAtLeast(0)
            this.y = y.coerceAtLeast(0)
        }

        val newView = viewFactory()
        newView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val p = layoutParams ?: return@addOnLayoutChangeListener
            if (v.windowToken == null || v.width <= 0 || v.height <= 0) return@addOnLayoutChangeListener
            val clamped = clampCoordinates(p.x, p.y, v, currentSnapAnchor)
            if (clamped.first != p.x || clamped.second != p.y) {
                p.x = clamped.first
                p.y = clamped.second
                runCatching { windowManager.updateViewLayout(v, p) }
            }
        }

        try {
            windowManager.addView(newView, params)
            attachedView = newView
            layoutParams = params
        } catch (e: Exception) {
            AppLog.e("OVERLAY", "Не удалось добавить оверлей: ${e.message}")
            attachedView = null
            layoutParams = null
        }
    }

    fun requestRelayout(x: Int, y: Int, snapAnchor: SnapAnchor? = currentSnapAnchor): Pair<Int, Int> {
        currentSnapAnchor = snapAnchor
        val view = attachedView ?: return x to y
        val params = layoutParams ?: return x to y
        view.requestLayout()
        val clamped = clampCoordinates(x, y, view, snapAnchor)
        params.x = clamped.first
        params.y = clamped.second
        if (view.windowToken != null) {
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) { }
        }
        return clamped
    }

    fun updatePosition(x: Int, y: Int, snapAnchor: SnapAnchor? = currentSnapAnchor): Pair<Int, Int> {
        currentSnapAnchor = snapAnchor
        val view = attachedView ?: return x to y
        val params = layoutParams ?: return x to y
        val clamped = clampCoordinates(x, y, view, snapAnchor)
        params.x = clamped.first
        params.y = clamped.second
        if (view.windowToken != null) {
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) { }
        }
        return clamped
    }

    fun removeSafely() {
        val view = attachedView
        attachedView = null
        layoutParams = null
        if (view != null) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
                runCatching { windowManager.removeView(view) }
            }
        }
    }

    private fun clampCoordinates(
        x: Int,
        y: Int,
        view: View,
        snapAnchor: SnapAnchor?
    ): Pair<Int, Int> {
        val metrics = context.resources.displayMetrics
        val viewW = if (view.width > 0) view.width else view.measuredWidth.coerceAtLeast(60)
        val viewH = if (view.height > 0) view.height else view.measuredHeight.coerceAtLeast(60)
        val maxX = (metrics.widthPixels - viewW).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - viewH).coerceAtLeast(0)
        val edgeMargin = if (SettingsStore.overlayEdgeDrawerEnabled) {
            0
        } else {
            (8 * metrics.density).toInt().coerceAtLeast(0)
        }

        var targetX = x.coerceIn(0, maxX)
        var targetY = y.coerceIn(0, maxY)

        when (snapAnchor) {
            SnapAnchor.LEFT -> targetX = edgeMargin.coerceIn(0, maxX)
            SnapAnchor.RIGHT -> targetX = (maxX - edgeMargin).coerceIn(0, maxX)
            SnapAnchor.TOP -> targetY = edgeMargin.coerceIn(0, maxY)
            SnapAnchor.BOTTOM -> targetY = (maxY - edgeMargin).coerceIn(0, maxY)
            null -> Unit
        }
        return targetX to targetY
    }
}
