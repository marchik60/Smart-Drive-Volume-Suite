package com.smartvolume.pro.projection

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager
import com.smartvolume.pro.data.AppLog
import java.io.DataOutputStream
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Нативный отправитель экрана смартфона (работает на Huawei без Google и любом Android).
 * Кодирует экран через аппаратный H.264 MediaCodec и шлёт напрямую в UniversalMirrorEngine
 * на магнитолу (TCP порт 5278).
 */
class PhoneScreenSender(
    private val context: Context,
    private val onStateChanged: (running: Boolean, status: String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor()

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaCodec: MediaCodec? = null
    private var socket: Socket? = null
    private var workerThread: HandlerThread? = null

    fun createCaptureIntent(): Intent {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return mpm.createScreenCaptureIntent()
    }

    fun startStreaming(
        resultCode: Int,
        resultData: Intent,
        targetHost: String,
        targetPort: Int = UniversalMirrorEngine.DIRECT_H264_TCP_PORT
    ) {
        if (resultCode != Activity.RESULT_OK) {
            onStateChanged(false, "Разрешение на захват экрана отклонено")
            return
        }
        if (running.getAndSet(true)) return

        onStateChanged(true, "Подключение к магнитоле $targetHost:$targetPort...")

        executor.execute {
            try {
                val sock = Socket(targetHost, targetPort)
                sock.tcpNoDelay = true
                socket = sock
                val dos = DataOutputStream(sock.getOutputStream())

                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val projection = mpm.getMediaProjection(resultCode, resultData)
                mediaProjection = projection

                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealMetrics(metrics)

                val width = 1280
                val height = 720
                val dpi = metrics.densityDpi

                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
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
                    null
                )

                onStateChanged(true, "Трансляция экрана идёт на магнитолу")
                AppLog.i("SENDER", "H.264 стрим запущен -> $targetHost:$targetPort")

                val info = MediaCodec.BufferInfo()
                while (running.get() && !sock.isClosed) {
                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)

                            dos.writeInt(chunk.size)
                            dos.write(chunk)
                            dos.flush()
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }
            } catch (e: Exception) {
                AppLog.e("SENDER", "Ошибка трансляции: ${e.message}")
                onStateChanged(false, "Ошибка: ${e.message}")
            } finally {
                stopStreaming()
            }
        }
    }

    fun stopStreaming() {
        running.set(false)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { mediaCodec?.stop() }
        runCatching { mediaCodec?.release() }
        mediaCodec = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        runCatching { socket?.close() }
        socket = null
        runCatching { workerThread?.quitSafely() }
        workerThread = null
        onStateChanged(false, "Трансляция остановлена")
    }
}
