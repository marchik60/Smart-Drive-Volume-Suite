package com.smartvolume.pro.projection

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.util.Base64
import android.view.Surface
import com.smartvolume.pro.data.AppLog
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/**
 * Универсальный движок приёма изображения без сторонних библиотек и Google-сервисов:
 * 1. UDP-маяк автопоиска (порт 5279) — телефон сам находит магнитолу в 1 касание без ручного ввода IP.
 * 2. Аппаратный H.264 MediaCodec декодер на SurfaceView (TCP 5278 и AirPlay Mirroring 7100)
 *    с передачей реального разрешения кадра (onVideoSizeChanged) для сохранения пропорций.
 * 3. Двусторонний канал управления касаниями и кнопками (BACK / HOME / RECENTS / NOTIFICATIONS)
 *    напрямую по TCP 5278 (для Android / Huawei без Google) и WebSocket (порт 8088).
 * 4. Встроенный NTP-сервер AirPlay (UDP 7010) и генератор QR-кода.
 */
class UniversalMirrorEngine(
    private val onStreamStateChanged: (active: Boolean, sourceLabel: String) -> Unit,
    private val onWebFrameReceived: (jpegBytes: ByteArray) -> Unit,
    private val onVideoSizeChanged: (width: Int, height: Int) -> Unit = { _, _ -> }
) {
    companion object {
        const val WEB_MIRROR_PORT = 8088
        const val AIRPLAY_MIRROR_VIDEO_PORT = 7100
        const val DIRECT_H264_TCP_PORT = 5278
        const val DISCOVERY_UDP_PORT = 5279
        const val DISCOVERY_MAGIC = "SMART_DRIVE_HU_BEACON_V1"
    }

    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private val serverSockets = CopyOnWriteArrayList<ServerSocket>()
    private val wsClients = CopyOnWriteArrayList<OutputStream>()
    private val directControlClients = CopyOnWriteArrayList<DataOutputStream>()

    @Volatile
    private var discoveryUdpSocket: DatagramSocket? = null

    @Volatile
    private var airPlayNtpSocket: DatagramSocket? = null

    @Volatile
    private var targetSurface: Surface? = null

    @Volatile
    private var mediaCodec: MediaCodec? = null
    private val codecLock = Any()

    @Volatile
    private var lastVideoWidth = 0

    @Volatile
    private var lastVideoHeight = 0

    @Volatile
    var isStreaming: Boolean = false
        private set

    @Volatile
    var activeSourceName: String = ""
        private set

    fun start() {
        if (running.getAndSet(true)) return
        startHttpWebSocketMirrorServer(WEB_MIRROR_PORT)
        startAirPlayMirrorVideoServer(AIRPLAY_MIRROR_VIDEO_PORT)
        startDirectH264Server(DIRECT_H264_TCP_PORT)
        startDiscoveryBeaconServer(DISCOVERY_UDP_PORT)
        airPlayNtpSocket = AirPlayProtocolHelper.startNtpTimingServer(running)
    }

    fun stop() {
        running.set(false)
        serverSockets.forEach { runCatching { it.close() } }
        serverSockets.clear()
        runCatching { discoveryUdpSocket?.close() }
        discoveryUdpSocket = null
        runCatching { airPlayNtpSocket?.close() }
        airPlayNtpSocket = null
        wsClients.clear()
        directControlClients.clear()
        releaseDecoder()
        executor.shutdownNow()
        updateStreamState(false, "")
    }

    fun attachSurface(surface: Surface?) {
        synchronized(codecLock) {
            targetSurface = surface
            if (surface == null) {
                releaseDecoderLocked()
            }
        }
    }

    /**
     * Отправка касания (DOWN / MOVE / UP) с нормализованными координатами 0.0..1.0
     * на подключённый смартфон (Direct H.264 TCP 5278 и WebSocket).
     */
    fun sendTouchToPhone(action: String, normX: Float, normY: Float) {
        val cx = normX.coerceIn(0f, 1f)
        val cy = normY.coerceIn(0f, 1f)
        val json = String.format(
            Locale.US,
            """{"type":"touch","action":"%s","x":%.4f,"y":%.4f}""",
            action, cx, cy
        )
        sendControlJson(json)
    }

    /**
     * Отправка системной кнопки на смартфон: "BACK", "HOME", "RECENTS", "NOTIFICATIONS".
     */
    fun sendKeyToPhone(key: String) {
        val json = """{"type":"key","key":"$key"}"""
        sendControlJson(json)
    }

    private fun sendControlJson(json: String) {
        val payload = json.toByteArray(StandardCharsets.UTF_8)

        if (directControlClients.isNotEmpty()) {
            executor.execute {
                directControlClients.forEach { dos ->
                    runCatching {
                        synchronized(dos) {
                            dos.writeByte(0x02) // Тип пакета 0x02 = JSON команда управления
                            dos.writeInt(payload.size)
                            dos.write(payload)
                            dos.flush()
                        }
                    }.onFailure {
                        directControlClients.remove(dos)
                    }
                }
            }
        }

        if (wsClients.isNotEmpty()) {
            val frame = encodeWsTextFrame(json)
            wsClients.forEach { out ->
                executor.execute {
                    runCatching {
                        synchronized(out) {
                            out.write(frame)
                            out.flush()
                        }
                    }.onFailure {
                        wsClients.remove(out)
                    }
                }
            }
        }
    }

    private fun updateStreamState(active: Boolean, source: String) {
        if (isStreaming == active && activeSourceName == source) return
        isStreaming = active
        activeSourceName = source
        if (!active) {
            lastVideoWidth = 0
            lastVideoHeight = 0
        }
        onStreamStateChanged(active, source)
    }

    private fun notifyVideoSize(format: MediaFormat) {
        val w = if (format.containsKey("crop-right") && format.containsKey("crop-left")) {
            format.getInteger("crop-right") - format.getInteger("crop-left") + 1
        } else if (format.containsKey(MediaFormat.KEY_WIDTH)) {
            format.getInteger(MediaFormat.KEY_WIDTH)
        } else 0

        val h = if (format.containsKey("crop-bottom") && format.containsKey("crop-top")) {
            format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1
        } else if (format.containsKey(MediaFormat.KEY_HEIGHT)) {
            format.getInteger(MediaFormat.KEY_HEIGHT)
        } else 0

        if (w > 0 && h > 0 && (w != lastVideoWidth || h != lastVideoHeight)) {
            lastVideoWidth = w
            lastVideoHeight = h
            AppLog.i("MIRROR", "Размер видеопотока: ${w}x${h}")
            onVideoSizeChanged(w, h)
        }
    }

    // =========================================================================
    // 0. UDP-маяк автообнаружения магнитолы в локальной сети (порт 5279)
    // =========================================================================
    private fun startDiscoveryBeaconServer(port: Int) {
        executor.execute {
            runCatching {
                val udp = DatagramSocket(port).apply {
                    reuseAddress = true
                    broadcast = true
                }
                discoveryUdpSocket = udp
                AppLog.i("MIRROR", "UDP-маяк автопоиска ГУ запущен на порту $port")

                val buf = ByteArray(256)
                val packet = DatagramPacket(buf, buf.size)
                while (running.get() && !udp.isClosed) {
                    udp.receive(packet)
                    val msg = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
                    if (msg.startsWith("DISCOVER_SMART_DRIVE_HU")) {
                        val huName = Build.MODEL.ifBlank { "Android Head Unit" }
                        val reply = "$DISCOVERY_MAGIC|$huName|$DIRECT_H264_TCP_PORT|$WEB_MIRROR_PORT"
                        val outBytes = reply.toByteArray(StandardCharsets.UTF_8)
                        udp.send(DatagramPacket(outBytes, outBytes.size, packet.address, packet.port))
                    }
                }
            }.onFailure {
                AppLog.w("MIRROR", "UDP-маяк ($port): ${it.message}")
            }
        }
    }

    // =========================================================================
    // 1. Информационный HTTP + WebSocket сервер (порт 8088)
    // =========================================================================
    private fun startHttpWebSocketMirrorServer(port: Int) {
        executor.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                AppLog.i("MIRROR", "Web-сервер запущен на порту $port")
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    executor.execute { handleHttpOrWsClient(client) }
                }
            }.onFailure {
                AppLog.w("MIRROR", "Web-сервер ($port): ${it.message}")
            }
        }
    }

    private fun handleHttpOrWsClient(client: Socket) {
        val remoteIp = client.inetAddress?.hostAddress ?: "Phone"
        try {
            client.tcpNoDelay = true
            val inp = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()

            val headerBytes = readHttpHeaders(inp) ?: return
            val headerText = String(headerBytes, StandardCharsets.UTF_8)
            val lines = headerText.split("\r\n")

            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) {
                    headers[lines[i].substring(0, idx).trim().lowercase()] =
                        lines[i].substring(idx + 1).trim()
                }
            }

            if (headers["upgrade"]?.equals("websocket", ignoreCase = true) == true) {
                val wsKey = headers["sec-websocket-key"] ?: return
                performWebSocketHandshake(out, wsKey)
                wsClients.add(out)
                updateStreamState(true, "WebSocket ($remoteIp)")
                try {
                    readWebSocketFrames(inp, remoteIp)
                } finally {
                    wsClients.remove(out)
                    if (wsClients.isEmpty()) {
                        updateStreamState(false, "")
                    }
                }
            } else {
                val html = buildCaptureWebPage().toByteArray(StandardCharsets.UTF_8)
                val respHeader = (
                    "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: text/html; charset=utf-8\r\n" +
                        "Cache-Control: no-store\r\n" +
                        "Content-Length: ${html.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(StandardCharsets.UTF_8)
                out.write(respHeader)
                out.write(html)
                out.flush()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
        }
    }

    private fun readHttpHeaders(inp: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        var state = 0
        while (buf.size() < 16384) {
            val b = inp.read()
            if (b == -1) return null
            buf.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) 4 else 0
                else -> 0
            }
            if (state == 4) return buf.toByteArray()
        }
        return null
    }

    private fun performWebSocketHandshake(out: OutputStream, wsKey: String) {
        val acceptSeed = wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val sha1 = MessageDigest.getInstance("SHA-1").digest(acceptSeed.toByteArray(StandardCharsets.UTF_8))
        val acceptKey = Base64.encodeToString(sha1, Base64.NO_WRAP)
        val response = (
            "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $acceptKey\r\n\r\n"
            ).toByteArray(StandardCharsets.UTF_8)
        out.write(response)
        out.flush()
    }

    private fun readWebSocketFrames(inp: InputStream, remoteIp: String) {
        val dis = DataInputStream(inp)
        while (running.get()) {
            val b0 = dis.readUnsignedByte()
            val b1 = dis.readUnsignedByte()
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var payloadLen = (b1 and 0x7F).toLong()

            if (payloadLen == 126L) {
                payloadLen = dis.readUnsignedShort().toLong()
            } else if (payloadLen == 127L) {
                payloadLen = dis.readLong()
            }

            if (opcode == 8) break
            if (payloadLen < 0 || payloadLen > 8 * 1024 * 1024) break

            val maskKey = if (masked) ByteArray(4).also { dis.readFully(it) } else null
            val payload = ByteArray(payloadLen.toInt())
            dis.readFully(payload)

            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }

            if (opcode == 2 && payload.size > 100) {
                updateStreamState(true, "WebSocket ($remoteIp)")
                onWebFrameReceived(payload)
            }
        }
    }

    private fun encodeWsTextFrame(text: String): ByteArray {
        val data = text.toByteArray(StandardCharsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(0x81)
        when {
            data.size <= 125 -> out.write(data.size)
            data.size <= 65535 -> {
                out.write(126)
                out.write((data.size shr 8) and 0xFF)
                out.write(data.size and 0xFF)
            }
            else -> {
                out.write(127)
                for (i in 7 downTo 0) {
                    out.write(((data.size.toLong() shr (i * 8)) and 0xFFL).toInt())
                }
            }
        }
        out.write(data)
        return out.toByteArray()
    }

    private fun buildCaptureWebPage(): String = """
        <!DOCTYPE html>
        <html lang="ru">
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
        <title>Smart Drive Suite</title>
        <style>
          body{margin:0;background:#070d19;color:#f8fafc;font-family:-apple-system,system-ui,sans-serif;
               display:flex;flex-direction:column;align-items:center;justify-content:center;min-height:100vh;padding:20px;box-sizing:border-box;text-align:center}
          .card{background:#0f172a;border:1px solid #1e293b;border-radius:20px;padding:24px;max-width:420px;width:100%;box-shadow:0 20px 40px rgba(0,0,0,.4)}
          h1{font-size:20px;margin:0 0 8px}
          p{color:#94a3b8;font-size:14px;line-height:1.5;margin:0 0 16px}
          .badge{display:inline-block;padding:4px 10px;border-radius:999px;background:rgba(56,189,248,.15);color:#38bdf8;font-size:12px;font-weight:700;margin-bottom:12px}
          .ip{font-family:monospace;font-size:16px;font-weight:700;color:#34d399;padding:10px;border-radius:12px;background:#020617;border:1px solid #1e293b}
        </style>
        </head>
        <body>
        <div class="card">
          <div class="badge">SMART DRIVE PRO</div>
          <h1>Беспроводная проекция</h1>
          <p><b>Для Android / Huawei:</b> откройте <b>Smart Drive Suite</b> на телефоне — магнитола определится автоматически в разделе «Проекция».<br><br>
          <b>Для iPhone:</b> откройте <b>Пункт управления → Повтор экрана</b> и выберите <b>Smart Drive CarPlay</b>.</p>
          <div class="ip">H.264: $DIRECT_H264_TCP_PORT • AirPlay: $AIRPLAY_MIRROR_VIDEO_PORT</div>
        </div>
        </body>
        </html>
    """.trimIndent()

    // =========================================================================
    // 2. Поток AirPlay Mirroring H.264 (порт 7100) для iPhone
    // =========================================================================
    private fun startAirPlayMirrorVideoServer(port: Int) {
        executor.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                AppLog.i("MIRROR", "AirPlay Mirroring H.264 порт $port открыт")
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    executor.execute { handleAirPlayVideoStream(client) }
                }
            }.onFailure {
                AppLog.w("MIRROR", "AirPlay видео-порт ($port): ${it.message}")
            }
        }
    }

    private fun handleAirPlayVideoStream(client: Socket) {
        val remoteIp = client.inetAddress?.hostAddress ?: "iPhone"
        releaseDecoder()
        updateStreamState(true, "AirPlay / iPhone ($remoteIp)")
        try {
            val dis = DataInputStream(BufferedInputStream(client.getInputStream()))
            val header = ByteArray(128)
            while (running.get() && !client.isClosed) {
                dis.readFully(header)
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val payloadSize = bb.getInt(0)
                val payloadType = bb.getShort(4).toInt() and 0xFFFF
                if (payloadSize <= 0 || payloadSize > 4 * 1024 * 1024) break

                val payload = ByteArray(payloadSize)
                dis.readFully(payload)

                if (payloadType == 1) {
                    val annexB = convertAvccConfigToAnnexB(payload)
                    feedH264ToDecoder(annexB, isConfig = true)
                } else if (payloadType == 0) {
                    val annexB = convertAvccFrameToAnnexB(payload)
                    feedH264ToDecoder(annexB, isConfig = false)
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
            releaseDecoder()
            updateStreamState(false, "")
        }
    }

    // =========================================================================
    // 3. Прямой TCP H.264 поток + обратный канал управления (порт 5278)
    // =========================================================================
    private fun startDirectH264Server(port: Int) {
        executor.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                AppLog.i("MIRROR", "Direct H.264 сервер запущен на порту $port")
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    executor.execute {
                        val ip = client.inetAddress?.hostAddress ?: "Android"
                        runCatching { client.tcpNoDelay = true }
                        val dos = runCatching { DataOutputStream(client.getOutputStream()) }.getOrNull()
                        if (dos != null) directControlClients.add(dos)

                        releaseDecoder()
                        updateStreamState(true, "Android ($ip)")
                        try {
                            val dis = DataInputStream(BufferedInputStream(client.getInputStream()))
                            while (running.get() && !client.isClosed) {
                                val packetType = dis.readUnsignedByte()
                                val len = dis.readInt()
                                if (len <= 0 || len > 4 * 1024 * 1024) break
                                val nal = ByteArray(len)
                                dis.readFully(nal)
                                feedH264ToDecoder(nal, isConfig = (packetType == 1))
                            }
                        } catch (_: Exception) {
                        } finally {
                            if (dos != null) directControlClients.remove(dos)
                            runCatching { client.close() }
                            releaseDecoder()
                            updateStreamState(false, "")
                        }
                    }
                }
            }.onFailure {
                AppLog.w("MIRROR", "Direct H.264 ($port): ${it.message}")
            }
        }
    }

    private fun feedH264ToDecoder(data: ByteArray, isConfig: Boolean) {
        if (data.isEmpty()) return
        synchronized(codecLock) {
            val surface = targetSurface ?: return
            try {
                if (mediaCodec == null) {
                    if (!isConfig) return
                    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 1280, 720).apply {
                        setByteBuffer("csd-0", ByteBuffer.wrap(data))
                    }
                    val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    codec.configure(format, surface, null, 0)
                    codec.start()
                    mediaCodec = codec
                    return
                }
                val codec = mediaCodec ?: return
                val inIdx = codec.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    inBuf?.clear()
                    inBuf?.put(data)
                    val flags = if (isConfig) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
                    codec.queueInputBuffer(inIdx, 0, data.size, System.nanoTime() / 1000L, flags)
                }
                val info = MediaCodec.BufferInfo()
                var outIdx = codec.dequeueOutputBuffer(info, 0L)
                while (outIdx != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        notifyVideoSize(codec.outputFormat)
                    } else if (outIdx >= 0) {
                        codec.releaseOutputBuffer(outIdx, true)
                    }
                    outIdx = codec.dequeueOutputBuffer(info, 0L)
                }
            } catch (e: Exception) {
                AppLog.w("MIRROR", "Сброс декодера H.264: ${e.message}")
                releaseDecoderLocked()
            }
        }
    }

    private fun convertAvccConfigToAnnexB(avcc: ByteArray): ByteArray {
        if (avcc.size < 7) return ByteArray(0)
        val out = ByteArrayOutputStream()
        var pos = 5
        val numSps = avcc[pos++].toInt() and 0x1F
        repeat(numSps) {
            if (pos + 2 > avcc.size) return out.toByteArray()
            val len = ((avcc[pos].toInt() and 0xFF) shl 8) or (avcc[pos + 1].toInt() and 0xFF)
            pos += 2
            if (pos + len <= avcc.size) {
                out.write(byteArrayOf(0, 0, 0, 1))
                out.write(avcc, pos, len)
                pos += len
            }
        }
        if (pos < avcc.size) {
            val numPps = avcc[pos++].toInt() and 0xFF
            repeat(numPps) {
                if (pos + 2 > avcc.size) return out.toByteArray()
                val len = ((avcc[pos].toInt() and 0xFF) shl 8) or (avcc[pos + 1].toInt() and 0xFF)
                pos += 2
                if (pos + len <= avcc.size) {
                    out.write(byteArrayOf(0, 0, 0, 1))
                    out.write(avcc, pos, len)
                    pos += len
                }
            }
        }
        return out.toByteArray()
    }

    private fun convertAvccFrameToAnnexB(frame: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(frame.size + 16)
        var pos = 0
        while (pos + 4 <= frame.size) {
            val nalLen = ((frame[pos].toInt() and 0xFF) shl 24) or
                ((frame[pos + 1].toInt() and 0xFF) shl 16) or
                ((frame[pos + 2].toInt() and 0xFF) shl 8) or
                (frame[pos + 3].toInt() and 0xFF)
            pos += 4
            if (nalLen <= 0 || pos + nalLen > frame.size) break
            out.write(byteArrayOf(0, 0, 0, 1))
            out.write(frame, pos, nalLen)
            pos += nalLen
        }
        return out.toByteArray()
    }

    private fun releaseDecoder() {
        synchronized(codecLock) {
            releaseDecoderLocked()
        }
    }

    private fun releaseDecoderLocked() {
        val codec = mediaCodec
        mediaCodec = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
    }
}

/**
 * Компактный чистый Kotlin генератор QR-кода (ISO/IEC 18004, Byte mode, ECC Level L)
 */
object SimpleQrGenerator {

    fun generateQrBitmap(text: String, sizePx: Int = 360): Bitmap? {
        return runCatching {
            val bytes = text.toByteArray(StandardCharsets.ISO_8859_1)
            val version = when {
                bytes.size <= 17 -> 1
                bytes.size <= 32 -> 2
                bytes.size <= 53 -> 3
                bytes.size <= 78 -> 4
                else -> return null
            }
            val size = 17 + version * 4
            val modules = Array(size) { IntArray(size) }

            fun setFunctionModule(x: Int, y: Int, black: Boolean) {
                if (x in 0 until size && y in 0 until size) {
                    modules[y][x] = if (black) 2 else 1
                }
            }

            fun drawFinder(cx: Int, cy: Int) {
                for (dy in -4..4) {
                    for (dx in -4..4) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        val black = dist != 2 && dist != 4
                        setFunctionModule(cx + dx, cy + dy, black)
                    }
                }
            }

            drawFinder(3, 3)
            drawFinder(size - 4, 3)
            drawFinder(3, size - 4)

            if (version >= 2) {
                val alignPos = size - 7
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFunctionModule(alignPos + dx, alignPos + dy, dist != 1)
                    }
                }
            }

            for (i in 8 until size - 8) {
                setFunctionModule(i, 6, i % 2 == 0)
                setFunctionModule(6, i, i % 2 == 0)
            }
            setFunctionModule(8, size - 8, true)

            for (i in 0..8) {
                if (modules[8][i] == 0) modules[8][i] = 1
                if (modules[i][8] == 0) modules[i][8] = 1
            }
            for (i in 0..7) {
                if (modules[8][size - 1 - i] == 0) modules[8][size - 1 - i] = 1
                if (modules[size - 1 - i][8] == 0) modules[size - 1 - i][8] = 1
            }

            val dataCodewords = when (version) {
                1 -> 19
                2 -> 34
                3 -> 55
                else -> 80
            }
            val eccCodewords = when (version) {
                1 -> 7
                2 -> 10
                3 -> 15
                else -> 20
            }

            val bits = ArrayList<Int>()
            fun appendBits(value: Int, len: Int) {
                for (i in len - 1 downTo 0) {
                    bits.add((value ushr i) and 1)
                }
            }

            appendBits(0b0100, 4)
            appendBits(bytes.size, 8)
            for (b in bytes) appendBits(b.toInt() and 0xFF, 8)
            appendBits(0, min(4, dataCodewords * 8 - bits.size))
            while (bits.size % 8 != 0) bits.add(0)

            val dataBytes = IntArray(dataCodewords)
            for (i in 0 until bits.size / 8) {
                var v = 0
                for (b in 0..7) v = (v shl 1) or bits[i * 8 + b]
                dataBytes[i] = v
            }
            var padIdx = bits.size / 8
            var padToggle = true
            while (padIdx < dataCodewords) {
                dataBytes[padIdx++] = if (padToggle) 0xEC else 0x11
                padToggle = !padToggle
            }

            val eccBytes = computeReedSolomon(dataBytes, eccCodewords)
            val allCodewords = dataBytes + eccBytes

            var bitIndex = 0
            var upward = true
            var x = size - 1
            while (x >= 1) {
                if (x == 6) x--
                for (step in 0 until size) {
                    val y = if (upward) size - 1 - step else step
                    for (dx in 0..1) {
                        val xx = x - dx
                        if (modules[y][xx] == 0) {
                            val bit = if (bitIndex < allCodewords.size * 8) {
                                (allCodewords[bitIndex / 8] ushr (7 - (bitIndex % 8))) and 1
                            } else 0
                            bitIndex++
                            val maskedBit = bit xor (if ((xx + y) % 2 == 0) 1 else 0)
                            modules[y][xx] = if (maskedBit == 1) 2 else 1
                        }
                    }
                }
                upward = !upward
                x -= 2
            }

            val fmtBits = 0x77C4
            for (i in 0..5) {
                val b = ((fmtBits ushr i) and 1) == 1
                modules[8][i] = if (b) 2 else 1
                modules[size - 1 - i][8] = if (b) 2 else 1
            }
            modules[8][7] = if (((fmtBits ushr 6) and 1) == 1) 2 else 1
            modules[8][8] = if (((fmtBits ushr 7) and 1) == 1) 2 else 1
            modules[7][8] = if (((fmtBits ushr 8) and 1) == 1) 2 else 1
            for (i in 9..14) {
                val b = ((fmtBits ushr i) and 1) == 1
                modules[14 - i][8] = if (b) 2 else 1
                modules[8][size - 15 + i] = if (b) 2 else 1
            }

            val quiet = 2
            val totalModules = size + quiet * 2
            val bmp = Bitmap.createBitmap(totalModules, totalModules, Bitmap.Config.ARGB_8888)
            for (yy in 0 until totalModules) {
                for (xx in 0 until totalModules) {
                    val mx = xx - quiet
                    val my = yy - quiet
                    val isBlack = mx in 0 until size && my in 0 until size && modules[my][mx] == 2
                    bmp.setPixel(xx, yy, if (isBlack) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt())
                }
            }
            Bitmap.createScaledBitmap(bmp, sizePx, sizePx, false)
        }.getOrNull()
    }

    private fun computeReedSolomon(data: IntArray, eccLen: Int): IntArray {
        val gen = IntArray(eccLen + 1)
        gen[0] = 1
        var root = 1
        for (i in 0 until eccLen) {
            for (j in i + 1 downTo 1) {
                gen[j] = gen[j] xor gfMul(gen[j - 1], root)
            }
            root = gfMul(root, 2)
        }
        val rem = IntArray(eccLen)
        for (b in data) {
            val factor = b xor rem[0]
            System.arraycopy(rem, 1, rem, 0, eccLen - 1)
            rem[eccLen - 1] = 0
            for (i in 0 until eccLen) {
                rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
            }
        }
        return rem
    }

    private fun gfMul(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }
}
