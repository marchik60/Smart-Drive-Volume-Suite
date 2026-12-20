package com.smartvolume.pro.projection

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.util.Base64
import android.view.Surface
import com.smartvolume.pro.data.AppLog
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class UniversalMirrorEngine(
    private val onStreamStateChanged: (active: Boolean, sourceLabel: String, isAirPlay: Boolean) -> Unit,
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
    private val serverSockets = CopyOnWriteArrayList<ServerSocket>()
    private val clientSockets = CopyOnWriteArrayList<Socket>()
    private val wsClients = CopyOnWriteArrayList<OutputStream>()
    private val directControlClients = CopyOnWriteArrayList<DataOutputStream>()

    @Volatile
    private var executor: ExecutorService? = null

    @Volatile
    private var discoveryUdpSocket: DatagramSocket? = null

    @Volatile
    private var airPlayNtpSocket: DatagramSocket? = null

    @Volatile
    private var targetSurface: Surface? = null

    @Volatile
    private var cachedConfigAnnexB: ByteArray? = null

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

    @Volatile
    var isAirPlayActive: Boolean = false
        private set

    fun start() {
        if (running.getAndSet(true)) return
        val pool = Executors.newCachedThreadPool()
        executor = pool

        startHttpWebSocketMirrorServer(pool, WEB_MIRROR_PORT)
        startAirPlayEventServer(pool, AirPlayProtocolHelper.AIRPLAY_EVENT_TCP_PORT)
        startAirPlayMirrorVideoServer(pool, AIRPLAY_MIRROR_VIDEO_PORT)
        startDirectH264Server(pool, DIRECT_H264_TCP_PORT)
        startDiscoveryBeaconServer(pool, DISCOVERY_UDP_PORT)
        airPlayNtpSocket = AirPlayProtocolHelper.startNtpTimingServer(running)
    }

    fun disconnectActiveStream() {
        clientSockets.forEach { runCatching { it.close() } }
        clientSockets.clear()
        wsClients.forEach { runCatching { it.close() } }
        wsClients.clear()
        directControlClients.clear()
        cachedConfigAnnexB = null
        lastVideoWidth = 0
        lastVideoHeight = 0
        releaseDecoder()
        updateStreamState(false, "", isAirPlay = false)
    }

    fun stop() {
        running.set(false)
        disconnectActiveStream()
        serverSockets.forEach { runCatching { it.close() } }
        serverSockets.clear()
        runCatching { discoveryUdpSocket?.close() }
        discoveryUdpSocket = null
        runCatching { airPlayNtpSocket?.close() }
        airPlayNtpSocket = null
        executor?.shutdownNow()
        executor = null
    }

    fun attachSurface(surface: Surface?) {
        synchronized(codecLock) {
            targetSurface = surface
            if (surface == null) {
                releaseDecoderLocked()
            } else {
                val cfg = cachedConfigAnnexB
                if (cfg != null && cfg.isNotEmpty() && mediaCodec == null) {
                    initDecoderLocked(surface, cfg)
                }
            }
        }
    }

    fun sendTouchToPhone(action: String, normX: Float, normY: Float) {
        if (isAirPlayActive) return
        val cx = normX.coerceIn(0f, 1f)
        val cy = normY.coerceIn(0f, 1f)
        val json = String.format(
            Locale.US,
            """{"type":"touch","action":"%s","x":%.4f,"y":%.4f}""",
            action, cx, cy
        )
        sendControlJson(json)
    }

    fun sendKeyToPhone(key: String) {
        if (isAirPlayActive) return
        val json = """{"type":"key","key":"$key"}"""
        sendControlJson(json)
    }

    private fun sendControlJson(json: String) {
        val pool = executor ?: return
        val payload = json.toByteArray(StandardCharsets.UTF_8)

        if (directControlClients.isNotEmpty()) {
            pool.execute {
                directControlClients.forEach { dos ->
                    runCatching {
                        synchronized(dos) {
                            dos.writeByte(0x02)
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
                pool.execute {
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

    private fun updateStreamState(active: Boolean, source: String, isAirPlay: Boolean) {
        if (isStreaming == active && activeSourceName == source && isAirPlayActive == isAirPlay) return
        isStreaming = active
        activeSourceName = source
        isAirPlayActive = isAirPlay
        if (!active) {
            lastVideoWidth = 0
            lastVideoHeight = 0
        }
        onStreamStateChanged(active, source, isAirPlay)
    }

    private fun applyExplicitVideoSize(w: Int, h: Int) {
        if (w > 0 && h > 0 && (w != lastVideoWidth || h != lastVideoHeight)) {
            lastVideoWidth = w
            lastVideoHeight = h
            AppLog.i("MIRROR", "Размер видеопотока: ${w}x${h}")
            onVideoSizeChanged(w, h)
        }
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

        applyExplicitVideoSize(w, h)
    }

    private fun startDiscoveryBeaconServer(pool: ExecutorService, port: Int) {
        pool.execute {
            runCatching {
                val udp = DatagramSocket(port).apply {
                    reuseAddress = true
                    broadcast = true
                }
                discoveryUdpSocket = udp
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

    private fun startAirPlayEventServer(pool: ExecutorService, port: Int) {
        pool.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    clientSockets.add(client)
                    pool.execute {
                        try {
                            val buf = ByteArray(1024)
                            val inp = client.getInputStream()
                            val out = client.getOutputStream()
                            while (running.get() && !client.isClosed) {
                                val read = inp.read(buf)
                                if (read <= 0) break
                                val ok = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".toByteArray(StandardCharsets.UTF_8)
                                out.write(ok)
                                out.flush()
                            }
                        } catch (_: Exception) {
                        } finally {
                            clientSockets.remove(client)
                            runCatching { client.close() }
                        }
                    }
                }
            }.onFailure {
                AppLog.w("MIRROR", "AirPlay event порт ($port): ${it.message}")
            }
        }
    }

    private fun startHttpWebSocketMirrorServer(pool: ExecutorService, port: Int) {
        pool.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    clientSockets.add(client)
                    pool.execute { handleHttpOrWsClient(client) }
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
                updateStreamState(true, "WebSocket ($remoteIp)", isAirPlay = false)
                try {
                    readWebSocketFrames(inp, remoteIp)
                } finally {
                    wsClients.remove(out)
                    if (wsClients.isEmpty()) {
                        updateStreamState(false, "", isAirPlay = false)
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
            clientSockets.remove(client)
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

            if (payloadLen == 126L) payloadLen = dis.readUnsignedShort().toLong()
            else if (payloadLen == 127L) payloadLen = dis.readLong()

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
                updateStreamState(true, "WebSocket ($remoteIp)", isAirPlay = false)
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
                for (i in 7 downTo 0) out.write(((data.size.toLong() shr (i * 8)) and 0xFFL).toInt())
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
          .card{background:#0f172a;border:1px solid #1e293b;border-radius:20px;padding:24px;max-width:420px;width:100%}
          h1{font-size:20px;margin:0 0 8px}
          p{color:#94a3b8;font-size:14px;line-height:1.5;margin:0 0 16px}
          .ip{font-family:monospace;font-size:15px;font-weight:700;color:#34d399;padding:10px;border-radius:12px;background:#020617;border:1px solid #1e293b}
        </style>
        </head>
        <body>
        <div class="card">
          <h1>Smart Drive Projection</h1>
          <p><b>Android / Huawei:</b> откройте Smart Drive Suite → Проекция → Передатчик.<br>
          <b>iPhone:</b> Пункт управления → Повтор экрана → Smart Drive CarPlay.</p>
          <div class="ip">H.264: $DIRECT_H264_TCP_PORT • AirPlay: $AIRPLAY_MIRROR_VIDEO_PORT</div>
        </div>
        </body>
        </html>
    """.trimIndent()

    private fun startAirPlayMirrorVideoServer(pool: ExecutorService, port: Int) {
        pool.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    clientSockets.add(client)
                    pool.execute { handleAirPlayVideoStream(client) }
                }
            }.onFailure {
                AppLog.w("MIRROR", "AirPlay видео-порт ($port): ${it.message}")
            }
        }
    }

    private fun handleAirPlayVideoStream(client: Socket) {
        val remoteIp = client.inetAddress?.hostAddress ?: "iPhone"
        releaseDecoder()
        cachedConfigAnnexB = null
        lastVideoWidth = 0
        lastVideoHeight = 0
        updateStreamState(true, "AirPlay / iPhone ($remoteIp)", isAirPlay = true)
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
            clientSockets.remove(client)
            runCatching { client.close() }
            lastVideoWidth = 0
            lastVideoHeight = 0
            releaseDecoder()
            updateStreamState(false, "", isAirPlay = false)
        }
    }

    private fun startDirectH264Server(pool: ExecutorService, port: Int) {
        pool.execute {
            runCatching {
                val server = ServerSocket(port)
                serverSockets.add(server)
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    clientSockets.add(client)
                    pool.execute {
                        val ip = client.inetAddress?.hostAddress ?: "Android"
                        runCatching { client.tcpNoDelay = true }
                        val dos = runCatching { DataOutputStream(client.getOutputStream()) }.getOrNull()
                        if (dos != null) directControlClients.add(dos)

                        releaseDecoder()
                        cachedConfigAnnexB = null
                        lastVideoWidth = 0
                        lastVideoHeight = 0
                        updateStreamState(true, "Android ($ip)", isAirPlay = false)
                        try {
                            val dis = DataInputStream(BufferedInputStream(client.getInputStream()))
                            while (running.get() && !client.isClosed) {
                                val packetType = dis.readUnsignedByte()
                                val len = dis.readInt()
                                if (len <= 0 || len > 4 * 1024 * 1024) break
                                val payload = ByteArray(len)
                                dis.readFully(payload)

                                when (packetType) {
                                    3 -> {
                                        runCatching {
                                            val obj = JSONObject(String(payload, StandardCharsets.UTF_8))
                                            val w = obj.optInt("w", 0)
                                            val h = obj.optInt("h", 0)
                                            applyExplicitVideoSize(w, h)
                                        }
                                    }
                                    1 -> feedH264ToDecoder(payload, isConfig = true)
                                    else -> feedH264ToDecoder(payload, isConfig = false)
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            if (dos != null) directControlClients.remove(dos)
                            clientSockets.remove(client)
                            runCatching { client.close() }
                            lastVideoWidth = 0
                            lastVideoHeight = 0
                            releaseDecoder()
                            updateStreamState(false, "", isAirPlay = false)
                        }
                    }
                }
            }.onFailure {
                AppLog.w("MIRROR", "Direct H.264 ($port): ${it.message}")
            }
        }
    }

    private fun initDecoderLocked(surface: Surface, configAnnexB: ByteArray) {
        val w = if (lastVideoWidth > 0) lastVideoWidth else 1280
        val h = if (lastVideoHeight > 0) lastVideoHeight else 720
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(configAnnexB))
        }
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, surface, null, 0)
        codec.start()
        mediaCodec = codec
    }

    private fun feedH264ToDecoder(data: ByteArray, isConfig: Boolean) {
        if (data.isEmpty()) return
        synchronized(codecLock) {
            if (isConfig) {
                cachedConfigAnnexB = data
                if (mediaCodec != null) {
                    releaseDecoderLocked()
                }
            }
            val surface = targetSurface ?: return
            try {
                if (mediaCodec == null) {
                    val cfg = cachedConfigAnnexB ?: return
                    initDecoderLocked(surface, cfg)
                    if (isConfig) return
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
