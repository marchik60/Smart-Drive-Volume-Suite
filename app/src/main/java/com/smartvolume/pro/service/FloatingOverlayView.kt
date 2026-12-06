package com.smartvolume.pro.service

import android.view.KeyEvent
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.audio.VolumeController
import com.smartvolume.pro.data.OverlayOrientation
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.ui.TactileButton3D

@Composable
fun FloatingControlWindow3D(
    onOpenAppSettings: () -> Unit
) {
    val context = LocalContext.current
    val isNight = SettingsStore.isNightActive
    val isVertical = SettingsStore.overlayOrientation == OverlayOrientation.VERTICAL
    val scale = SettingsStore.overlayScale
    val alphaVal = SettingsStore.overlayAlpha

    val totalVol = VolumeController.getDisplayVolume(context)
    val maxVol = SettingsStore.maxVolumeSteps.coerceAtLeast(15)
    val progress = (totalVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)

    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)

    val capsuleShape = RoundedCornerShape(24.dp)
    val capsuleBg = if (isNight) {
        Brush.verticalGradient(listOf(Color(0xFF18243C), Color(0xFF090F1D)))
    } else {
        Brush.verticalGradient(listOf(Color.White, Color(0xFFE2E8F0)))
    }
    val rimBorder = if (isNight) {
        Brush.verticalGradient(listOf(accentBlue.copy(alpha = 0.55f), Color(0xFF1E293B)))
    } else {
        Brush.verticalGradient(listOf(Color.White, Color(0xFF94A3B8)))
    }

    fun sendMedia(code: Int) {
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }

    var swipeAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(alphaVal)
            .shadow(16.dp, capsuleShape, spotColor = accentBlue.copy(alpha = 0.35f))
            .clip(capsuleShape)
            .background(capsuleBg)
            .border(BorderStroke(1.5.dp, rimBorder), capsuleShape)
            .pointerInput(SettingsStore.overlaySwipesEnabled) {
                if (SettingsStore.overlaySwipesEnabled) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (swipeAccum > 45f) sendMedia(KeyEvent.KEYCODE_MEDIA_NEXT)
                            else if (swipeAccum < -45f) sendMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                            swipeAccum = 0f
                        },
                        onHorizontalDrag = { _, dragAmount -> swipeAccum += dragAmount }
                    )
                }
            }
            .padding(10.dp)
    ) {
        if (isVertical) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.width(62.dp)
            ) {
                // Кнопка "+" (3D)
                TactileButton3D(
                    onClick = { VolumeController.stepVolume(context, 1, showUi = true) },
                    isNight = isNight,
                    accentColor = accentBlue,
                    cornerRadius = 15.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "+", tint = Color.White, modifier = Modifier.size(26.dp))
                }

                // 3D-индикатор текущего уровня громкости
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isNight) Color(0xFF070B14) else Color(0xFFCBD5E1)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .align(Alignment.CenterStart)
                            .background(accentBlue.copy(alpha = 0.32f))
                    )
                    Text(
                        text = if (SettingsStore.isMuted) "MUTE" else "$totalVol",
                        color = if (SettingsStore.isMuted) Color(0xFFEF4444) else textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                // Кнопка "-" (3D)
                TactileButton3D(
                    onClick = { VolumeController.stepVolume(context, -1, showUi = true) },
                    isNight = isNight,
                    cornerRadius = 15.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "-", tint = textPrimary, modifier = Modifier.size(26.dp))
                }

                // Кнопка MUTE (3D)
                TactileButton3D(
                    onClick = { VolumeController.toggleMute(context) },
                    isNight = isNight,
                    accentColor = if (SettingsStore.isMuted) Color(0xFFEF4444) else null,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (SettingsStore.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = "Mute",
                        tint = if (SettingsStore.isMuted) Color.White else textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Индикатор / кнопка быстрого перехода в настройки
                TactileButton3D(
                    onClick = onOpenAppSettings,
                    isNight = isNight,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = accentBlue, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(58.dp)
            ) {
                TactileButton3D(
                    onClick = { VolumeController.stepVolume(context, -1, showUi = true) },
                    isNight = isNight,
                    cornerRadius = 15.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "-", tint = textPrimary, modifier = Modifier.size(26.dp))
                }

                Box(
                    modifier = Modifier
                        .width(54.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isNight) Color(0xFF070B14) else Color(0xFFCBD5E1)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (SettingsStore.isMuted) "MUTE" else "$totalVol",
                        color = if (SettingsStore.isMuted) Color(0xFFEF4444) else textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                TactileButton3D(
                    onClick = { VolumeController.stepVolume(context, 1, showUi = true) },
                    isNight = isNight,
                    accentColor = accentBlue,
                    cornerRadius = 15.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "+", tint = Color.White, modifier = Modifier.size(26.dp))
                }

                TactileButton3D(
                    onClick = { VolumeController.toggleMute(context) },
                    isNight = isNight,
                    accentColor = if (SettingsStore.isMuted) Color(0xFFEF4444) else null,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (SettingsStore.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = "Mute",
                        tint = if (SettingsStore.isMuted) Color.White else textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                TactileButton3D(
                    onClick = onOpenAppSettings,
                    isNight = isNight,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = accentBlue, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
