package com.smartvolume.pro.projection

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.SettingsStore
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class PhoneScreenSender(
    private val context: Context,
    private val onStateChanged: (running: Boolean, status: String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaCodec: MediaCodec? = null
    private var socket: Socket? = null
    private var cachedConfigData: ByteArray? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            AppLog.w("SENDER", "MediaProjection остановлен системой")
            stopStreaming()
        }
    }

    fun createCaptureIntent(): Intent {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return mpm.createScreenCaptureIntent()
    }

    private fun notifyState(isRunning: Boolean, status: String) {
        mainHandler.post {
            onStateChanged(isRunning, status)
        }
    }

    fun startStreaming(
        resultCode: Int,
        resultData: Intent,
        targetHost: String,
        targetPort: Int = UniversalMirrorEngine.DIRECT_H264_TCP_PORT
    ) {
        if (!SettingsStore.isProActive) {
            notifyState(false, "Трансляция экрана доступна только в PRO-версии")
            return
        }
        if (resultCode != Activity.RESULT_OK) {
            notifyState(false, "Разрешение на захват экрана отклонено")
            return
        }
        if (running.getAndSet(true)) return

        notifyState(true, "Запуск сервиса захвата экрана...")

        ScreenCaptureService.start(context) {
            executor.execute {
                beginProjectionLoop(resultCode, resultData, targetHost, targetPort)
            }
        }
    }

    private fun beginProjectionLoop(
        resultCode: Int,
        resultData: Intent,
        targetHost: String,
        targetPort: Int
    ) {
        try {
            notifyState(true, "Подключение к магнитоле $targetHost:$targetPort...")
            val sock = Socket(targetHost, targetPort)
            sock.tcpNoDelay = true
            socket = sock
            val dos = DataOutputStream(sock.getOutputStream())

            // Запускаем фоновый поток приёма команд управления (тапы и системные кнопки)
            executor.execute {
                readControlCommandsLoop(sock)
            }

            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("getMediaProjection вернул null")
            mediaProjection = projection
            // Обязательно регистрируем Callback ДО createVirtualDisplay (Android 14+)
            projection.registerCallback(projectionCallback, mainHandler)

            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)

            val isPortrait = metrics.heightPixels > metrics.widthPixels
            val width = if (isPortrait) 720 else 1280
            val height = if (isPortrait) 1280 else 720
            val dpi = metrics.densityDpi

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 24)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = codec.createInputSurface()
            codec.start()
            mediaCodec = codec

            virtualDisplay = projection.createVirtualDisplay(
                "SmartDriveSender",
                width,
                height,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                mainHandler
            )

            notifyState(true, "Трансляция экрана идёт (${width}x${height})")
            AppLog.i("SENDER", "H.264 стрим запущен -> $targetHost:$targetPort (${width}x${height})")

            val info = MediaCodec.BufferInfo()
            var configSent = false
            while (running.get() && !sock.isClosed) {
                val outIdx = codec.dequeueOutputBuffer(info, 15_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        outBuf.get(chunk)

                        val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (isConfig) {
                            cachedConfigData = chunk
                            dos.writeByte(1)
                            dos.writeInt(chunk.size)
                            dos.write(chunk)
                            dos.flush()
                            configSent = true
                        } else {
                            if (!configSent) {
                                cachedConfigData?.let { cfg ->
                                    dos.writeByte(1)
                                    dos.writeInt(cfg.size)
                                    dos.write(cfg)
                                    configSent = true
                                }
                            }
                            dos.writeByte(0)
                            dos.writeInt(chunk.size)
                            dos.write(chunk)
                            dos.flush()
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                }
            }
        } catch (e: Exception) {
            AppLog.e("SENDER", "Ошибка трансляции: ${e.message}")
            notifyState(false, "Ошибка: ${e.message}")
        } finally {
            stopStreaming()
        }
    }

    private fun readControlCommandsLoop(sock: Socket) {
        try {
            val dis = DataInputStream(BufferedInputStream(sock.getInputStream()))
            while (running.get() && !sock.isClosed) {
                val packetType = dis.readUnsignedByte()
                val len = dis.readInt()
                if (len <= 0 || len > 65535) continue
                val payload = ByteArray(len)
                dis.readFully(payload)

                if (packetType == 0x02) {
                    val jsonText = String(payload, StandardCharsets.UTF_8)
                    handleControlJson(jsonText)
                }
            }
        } catch (_: Exception) {
            // Сокет закрыт — выходим из цикла
        }
    }

    private fun handleControlJson(jsonText: String) {
        runCatching {
            val obj = JSONObject(jsonText)
            when (obj.optString("type")) {
                "touch" -> {
                    val action = obj.optString("action")
                    val x = obj.optDouble("x", 0.0).toFloat()
                    val y = obj.optDouble("y", 0.0).toFloat()
                    RemoteControlAccessibilityService.dispatchTouch(action, x, y)
                }
                "key" -> {
                    val key = obj.optString("key")
                    RemoteControlAccessibilityService.performSystemKey(key)
                }
            }
        }.onFailure {
            AppLog.w("SENDER", "Ошибка разбора команды управления: ${it.message}")
        }
    }

    fun stopStreaming() {
        val wasRunning = running.getAndSet(false)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { mediaCodec?.stop() }
        runCatching { mediaCodec?.release() }
        mediaCodec = null
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        runCatching { socket?.close() }
        socket = null
        cachedConfigData = null
        ScreenCaptureService.stop(context)
        if (wasRunning) {
            notifyState(false, "Трансляция остановлена")
        }
    }
}
