package com.smartvolume.pro.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.smartvolume.pro.data.AppLog

class OverlayLifecycleGuard(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var attachedView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    val isShowing: Boolean
        get() = attachedView?.isAttachedToWindow == true

    fun showOrUpdate(viewFactory: () -> View, x: Int, y: Int) {
        if (!Settings.canDrawOverlays(context)) {
            removeSafely()
            return
        }

        val currentView = attachedView
        val currentParams = layoutParams

        if (currentView != null && currentParams != null && currentView.isAttachedToWindow) {
            val clamped = clampCoordinates(x, y, currentView)
            currentParams.x = clamped.first
            currentParams.y = clamped.second
            try {
                windowManager.updateViewLayout(currentView, currentParams)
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
            if (!v.isAttachedToWindow || v.width <= 0 || v.height <= 0) return@addOnLayoutChangeListener
            val clamped = clampCoordinates(p.x, p.y, v)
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

    fun updatePosition(x: Int, y: Int): Pair<Int, Int> {
        val view = attachedView ?: return x to y
        val params = layoutParams ?: return x to y
        val clamped = clampCoordinates(x, y, view)
        params.x = clamped.first
        params.y = clamped.second
        if (view.isAttachedToWindow) {
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) { }
        }
        return clamped
    }

    fun removeSafely() {
        val view = attachedView
        if (view != null) {
            try {
                if (view.isAttachedToWindow) {
                    windowManager.removeViewImmediate(view)
                }
            } catch (_: Exception) { }
        }
        attachedView = null
        layoutParams = null
    }

    private fun clampCoordinates(x: Int, y: Int, view: View): Pair<Int, Int> {
        val metrics = context.resources.displayMetrics
        val viewW = if (view.width > 0) view.width else view.measuredWidth.coerceAtLeast(60)
        val viewH = if (view.height > 0) view.height else view.measuredHeight.coerceAtLeast(60)
        val maxX = (metrics.widthPixels - viewW).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - viewH).coerceAtLeast(0)
        return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
    }
}
