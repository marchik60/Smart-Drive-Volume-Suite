package com.smartvolume.pro.ui

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.smartvolume.pro.data.DashboardWallpaperMode
import com.smartvolume.pro.data.LiveWallpaperPreset
import com.smartvolume.pro.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object WallpaperStorageHelper {
    private const val WALLPAPER_DIR = "wallpapers"
    private const val WALLPAPER_FILE = "custom_dashboard_bg.jpg"

    fun importImageFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            val dir = File(context.filesDir, WALLPAPER_DIR).apply { mkdirs() }
            val outFile = File(dir, WALLPAPER_FILE)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 2048 || bounds.outHeight / sampleSize > 2048) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            }
            bitmap.recycle()
            outFile.absolutePath
        }.getOrNull()
    }

    fun openSystemLiveWallpaperPicker(context: Context): Boolean {
        val liveChooser = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedLive = runCatching {
            context.startActivity(liveChooser)
            true
        }.getOrDefault(false)
        if (launchedLive) return true

        val genericChooser = Intent(Intent.ACTION_SET_WALLPAPER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedGeneric = runCatching {
            context.startActivity(Intent.createChooser(genericChooser, "Wallpapers").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
        if (launchedGeneric) return true

        return runCatching {
            context.startActivity(
                Intent().apply {
                    component = ComponentName(
                        "com.android.wallpaper.livepicker",
                        "com.android.wallpaper.livepicker.LiveWallpaperActivity"
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false)
    }
}

@Composable
fun DashboardWallpaperBackground(
    isNight: Boolean,
    revisionTick: Int,
    bgTop: Color,
    bgBottom: Color,
    modifier: Modifier = Modifier
) {
    val mode = if (revisionTick >= 0) SettingsStore.dashboardWallpaperMode else DashboardWallpaperMode.DEFAULT
    val customPath = if (revisionTick >= 0) SettingsStore.customWallpaperPath else ""
    val livePreset = if (revisionTick >= 0) SettingsStore.liveWallpaperPreset else LiveWallpaperPreset.AURORA_WAVE
    val dimAlpha = (if (revisionTick >= 0) SettingsStore.wallpaperDimAlpha else 0.35f).coerceIn(0f, 0.85f)

    Box(modifier = modifier.fillMaxSize()) {
        when (mode) {
            DashboardWallpaperMode.SYSTEM_LIVE -> {
                // Прозрачный слой, сквозь который рендерятся системные живые обои Android / ГУ
                if (dimAlpha > 0.01f) {
                    val overlayBase = if (isNight) Color(0xFF040812) else Color(0xFFF8FAFC)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(overlayBase.copy(alpha = dimAlpha))
                    )
                }
            }

            DashboardWallpaperMode.CUSTOM_IMAGE -> {
                val imageBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
                    initialValue = null,
                    key1 = customPath,
                    key2 = revisionTick
                ) {
                    value = withContext(Dispatchers.IO) {
                        if (customPath.isNotBlank() && File(customPath).exists()) {
                            runCatching {
                                BitmapFactory.decodeFile(customPath)?.asImageBitmap()
                            }.getOrNull()
                        } else {
                            null
                        }
                    }
                }

                val bmp = imageBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (dimAlpha > 0.01f) {
                        val tint = if (isNight) Color(0xFF040812) else Color(0xFFEFF4FB)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(tint.copy(alpha = dimAlpha))
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
                    )
                }
            }

            DashboardWallpaperMode.BUILT_IN_LIVE -> {
                BuiltInLiveWallpaperCanvas(
                    preset = livePreset,
                    isNight = isNight,
                    dimAlpha = dimAlpha,
                    modifier = Modifier.fillMaxSize()
                )
            }

            DashboardWallpaperMode.DEFAULT -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
                )
            }
        }
    }
}

@Composable
private fun BuiltInLiveWallpaperCanvas(
    preset: LiveWallpaperPreset,
    isNight: Boolean,
    dimAlpha: Float,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "live_wallpaper_anim")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val linearProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "grid_progress"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        when (preset) {
            LiveWallpaperPreset.AURORA_WAVE -> {
                val baseColors = if (isNight) {
                    listOf(Color(0xFF040914), Color(0xFF0A192F), Color(0xFF071120))
                } else {
                    listOf(Color(0xFFE8F1FC), Color(0xFFD5E6FA), Color(0xFFEFF6FF))
                }
                drawRect(Brush.verticalGradient(baseColors))

                val c1 = if (isNight) Color(0xFF2563EB).copy(alpha = 0.34f) else Color(0xFF3B82F6).copy(alpha = 0.24f)
                val c2 = if (isNight) Color(0xFF06B6D4).copy(alpha = 0.26f) else Color(0xFF0EA5E9).copy(alpha = 0.20f)
                val c3 = if (isNight) Color(0xFF10B981).copy(alpha = 0.20f) else Color(0xFF6366F1).copy(alpha = 0.16f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c1, Color.Transparent),
                        center = Offset(
                            x = w * (0.30f + 0.16f * cos(phase)),
                            y = h * (0.32f + 0.12f * sin(phase))
                        ),
                        radius = w * 0.55f
                    ),
                    radius = w * 0.55f,
                    center = Offset(
                        x = w * (0.30f + 0.16f * cos(phase)),
                        y = h * (0.32f + 0.12f * sin(phase))
                    )
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c2, Color.Transparent),
                        center = Offset(
                            x = w * (0.72f + 0.15f * sin(phase * 0.8f)),
                            y = h * (0.62f + 0.14f * cos(phase * 0.8f))
                        ),
                        radius = w * 0.52f
                    ),
                    radius = w * 0.52f,
                    center = Offset(
                        x = w * (0.72f + 0.15f * sin(phase * 0.8f)),
                        y = h * (0.62f + 0.14f * cos(phase * 0.8f))
                    )
                )

                val wavePath = Path().apply {
                    moveTo(0f, h * 0.65f)
                    val steps = 24
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = w * t
                        val y = h * 0.62f + sin(t * 4.5f + phase) * (h * 0.06f)
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = wavePath,
                    brush = Brush.verticalGradient(listOf(c3, Color.Transparent))
                )
            }

            LiveWallpaperPreset.CYBER_HORIZON -> {
                val sky = if (isNight) {
                    listOf(Color(0xFF040711), Color(0xFF0D1B36), Color(0xFF162A52))
                } else {
                    listOf(Color(0xFFDCEAFE), Color(0xFFEFF6FF), Color(0xFFCBD5E1))
                }
                drawRect(Brush.verticalGradient(sky))

                val horizonY = h * 0.48f
                val lineColor = if (isNight) Color(0xFF38BDF8).copy(alpha = 0.28f) else Color(0xFF2563EB).copy(alpha = 0.22f)

                // Горизонтальная линия
                drawLine(
                    color = lineColor.copy(alpha = 0.55f),
                    start = Offset(0f, horizonY),
                    end = Offset(w, horizonY),
                    strokeWidth = 2.5f
                )

                // Перспективные лучи дороги
                val centerX = w * 0.5f
                for (i in -8..8) {
                    val spread = i / 8f
                    drawLine(
                        color = lineColor,
                        start = Offset(centerX + spread * (w * 0.08f), horizonY),
                        end = Offset(centerX + spread * (w * 0.95f), h),
                        strokeWidth = 1.6f
                    )
                }

                // Бегущие поперечные линии скорости
                val rows = 9
                for (r in 0 until rows) {
                    val rawT = ((r + linearProgress) / rows).coerceIn(0f, 1f)
                    val eased = rawT * rawT
                    val y = horizonY + eased * (h - horizonY)
                    drawLine(
                        color = lineColor.copy(alpha = lineColor.alpha * (0.3f + 0.7f * eased)),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.2f + 1.5f * eased
                    )
                }
            }

            LiveWallpaperPreset.STARFIELD_DRIVE -> {
                val spaceBg = if (isNight) {
                    listOf(Color(0xFF03060E), Color(0xFF091224))
                } else {
                    listOf(Color(0xFFE2E8F0), Color(0xFFF8FAFC))
                }
                drawRect(Brush.verticalGradient(spaceBg))

                val starColor = if (isNight) Color(0xFFBAE6FD) else Color(0xFF2563EB)
                val cx = w * 0.5f
                val cy = h * 0.5f
                val starCount = 42

                for (i in 0 until starCount) {
                    val angle = (i * 2.39996f) // золотой угол
                    val progress = ((i.toFloat() / starCount) + linearProgress) % 1f
                    val dist = progress * progress * (maxOf(w, h) * 0.65f)
                    val x = cx + cos(angle) * dist
                    val y = cy + sin(angle) * dist
                    val radius = 1.2f + progress * 3.2f
                    drawCircle(
                        color = starColor.copy(alpha = (0.15f + progress * 0.75f).coerceIn(0f, 1f)),
                        radius = radius,
                        center = Offset(x, y)
                    )
                }
            }
        }

        if (dimAlpha > 0.01f) {
            val dimColor = if (isNight) Color(0xFF030711) else Color(0xFFF8FAFC)
            drawRect(color = dimColor.copy(alpha = dimAlpha * 0.75f))
        }
    }
}
