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
import android.os.Build
import android.os.Bundle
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredHeadUnit(
    val name: String,
    val ipAddress: String,
    val videoPort: Int,
    val webPort: Int
)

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

    /**
     * Быстрый UDP-поиск магнитол Smart Drive в локальной сети / точке доступа (порт 5279).
     */
    fun discoverHeadUnits(
        timeoutMs: Int = 1100,
        onResult: (List<DiscoveredHeadUnit>) -> Unit
    ) {
        executor.execute {
            val found = linkedMapOf<String, DiscoveredHeadUnit>()
            runCatching {
                DatagramSocket().use { udp ->
                    udp.broadcast = true
                    udp.soTimeout = 350

                    val probeBytes = "DISCOVER_SMART_DRIVE_HU".toByteArray(StandardCharsets.UTF_8)
                    val targets = linkedSetOf<InetAddress>()
                    runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
                    runCatching { targets.add(InetAddress.getByName("192.168.43.1")) }
                    runCatching { targets.add(InetAddress.getByName("192.168.43.255")) }

                    // Добавляем broadcast-адреса всех активных сетевых интерфейсов (Wi-Fi / Hotspot / USB)
                    runCatching {
                        val interfaces = NetworkInterface.getNetworkInterfaces()
                        while (interfaces != null && interfaces.hasMoreElements()) {
                            val intf = interfaces.nextElement()
                            if (!intf.isUp || intf.isLoopback) continue
                            for (addr in intf.interfaceAddresses) {
                                val inet = addr.address
                                if (inet is Inet4Address) {
                                    addr.broadcast?.let { targets.add(it) }
                                }
                            }
                        }
                    }

                    repeat(2) {
                        for (dest in targets) {
                            runCatching {
                                udp.send(
                                    DatagramPacket(
                                        probeBytes,
                                        probeBytes.size,
                                        dest,
                                        UniversalMirrorEngine.DISCOVERY_UDP_PORT
                                    )
                                )
                            }
                        }

                        val deadline = System.currentTimeMillis() + (timeoutMs / 2)
                        val buf = ByteArray(512)
                        while (System.currentTimeMillis() < deadline) {
                            val pkt = DatagramPacket(buf, buf.size)
                            val received = runCatching {
                                udp.receive(pkt)
                                true
                            }.getOrDefault(false)
                            if (!received) break

                            val text = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8).trim()
                            if (text.startsWith(UniversalMirrorEngine.DISCOVERY_MAGIC)) {
                                val parts = text.split("|")
                                val huName = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "Smart Drive HU"
                                val vPort = parts.getOrNull(2)?.toIntOrNull()
                                    ?: UniversalMirrorEngine.DIRECT_H264_TCP_PORT
                                val wPort = parts.getOrNull(3)?.toIntOrNull()
                                    ?: UniversalMirrorEngine.WEB_MIRROR_PORT
                                val ip = pkt.address?.hostAddress.orEmpty()
                                if (ip.isNotBlank()) {
                                    found[ip] = DiscoveredHeadUnit(huName, ip, vPort, wPort)
                                }
                            }
                        }
                    }
                }
            }
            val list = found.values.toList()
            mainHandler.post { onResult(list) }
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

        notifyState(true, "Запуск службы захвата экрана...")

        ScreenCaptureService.start(context) {
            executor.execute {
                beginProjectionLoop(resultCode, resultData, targetHost, targetPort)
            }
        }
    }

    private fun resolveTargetResolution(): Triple<Int, Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        val isPortrait = metrics.heightPixels >= metrics.widthPixels
        val width = if (isPortrait) 720 else 1280
        val height = if (isPortrait) 1280 else 720
        return Triple(width, height, metrics.densityDpi)
    }

    private fun configureAndStartCodec(width: Int, height: Int): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_800_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        return codec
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

            // Запускаем фоновый поток приёма команд управления (тапы и системные кнопки с магнитолы)
            executor.execute {
                readControlCommandsLoop(sock)
            }

            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("getMediaProjection вернул null")
            mediaProjection = projection
            projection.registerCallback(projectionCallback, mainHandler)

            var (curW, curH, dpi) = resolveTargetResolution()
            var codec = configureAndStartCodec(curW, curH)
            var inputSurface = codec.createInputSurface()
            codec.start()
            mediaCodec = codec

            var vDisplay = projection.createVirtualDisplay(
                "SmartDriveSender",
                curW,
                curH,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                mainHandler
            )
            virtualDisplay = vDisplay

            // Запрашиваем немедленный ключевой кадр (IDR)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                runCatching {
                    val sync = Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }
                    codec.setParameters(sync)
                }
            }

            notifyState(true, "Трансляция экрана идёт (${curW}x${curH})")
            AppLog.i("SENDER", "H.264 стрим запущен -> $targetHost:$targetPort (${curW}x${curH})")

            val info = MediaCodec.BufferInfo()
            var configSent = false
            var lastOrientationCheckMs = System.currentTimeMillis()

            while (running.get() && !sock.isClosed) {
                // Проверяем смену ориентации экрана телефона раз в 600 мс
                val now = System.currentTimeMillis()
                if (now - lastOrientationCheckMs >= 600L) {
                    lastOrientationCheckMs = now
                    val (newW, newH, newDpi) = resolveTargetResolution()
                    if (newW != curW || newH != curH) {
                        curW = newW
                        curH = newH
                        dpi = newDpi
                        configSent = false
                        cachedConfigData = null

                        runCatching { codec.stop() }
                        runCatching { codec.release() }
                        codec = configureAndStartCodec(curW, curH)
                        inputSurface = codec.createInputSurface()
                        codec.start()
                        mediaCodec = codec

                        vDisplay?.resize(curW, curH, dpi)
                        vDisplay?.surface = inputSurface
                        notifyState(true, "Трансляция экрана идёт (${curW}x${curH})")
                        AppLog.i("SENDER", "Адаптация поворота экрана: ${curW}x${curH}")
                    }
                }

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
