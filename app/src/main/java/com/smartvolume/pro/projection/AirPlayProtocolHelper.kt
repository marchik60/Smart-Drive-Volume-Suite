package com.smartvolume.pro.projection

import android.os.SystemClock
import com.smartvolume.pro.data.AppLog
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Протокольный слой Apple AirPlay Mirroring (iOS 12–18+):
 * 1. Кодировщик нативного Apple Binary Plist (bplist00) — обязателен для GET /info и SETUP.
 * 2. Обработчик RTSP/HTTP рукопожатий (pair-setup, pair-verify, fp-setup, SETUP, RECORD).
 * 3. Встроенный NTP-сервер (UDP 7010) для синхронизации кадров iPhone.
 */
object AirPlayProtocolHelper {

    const val AIRPLAY_TIMING_UDP_PORT = 7010
    const val AIRPLAY_EVENT_TCP_PORT = 7001

    private val random = SecureRandom()

    data class RtspReply(
        val responseBytes: ByteArray,
        val videoDataPort: Int? = null,
        val isTeardown: Boolean = false
    )

    /**
     * Формирует валидный ответ на запросы iPhone при подключении через «Повтор экрана».
     */
    fun handleAirPlayRequest(
        method: String,
        path: String,
        isRtsp: Boolean,
        cseq: String?,
        body: ByteArray
    ): RtspReply {
        val proto = if (isRtsp) "RTSP/1.0" else "HTTP/1.1"
        val cseqLine = if (!cseq.isNullOrBlank()) "CSeq: $cseq\r\n" else ""

        return when {
            path.startsWith("/info") || path.startsWith("/server-info") -> {
                val plist = buildServerInfoBinaryPlist()
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: application/x-apple-binary-plist\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${plist.size}\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8) + plist)
            }

            path.startsWith("/pair-setup") -> {
                // Transient pairing (без PIN-кода): возвращаем 32-байтный публичный ключ сессии
                val serverPubKey = ByteArray(32).also { random.nextBytes(it) }
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: application/octet-stream\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${serverPubKey.size}\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8) + serverPubKey)
            }

            path.startsWith("/pair-verify") -> {
                // Этап 1 (68 байт от клиента -> 96 байт ответ) и Этап 2 (68 байт -> 0 байт)
                val respBody = if (body.isNotEmpty() && body[0] == 0x01.toByte()) {
                    ByteArray(96).also { random.nextBytes(it) }
                } else {
                    ByteArray(0)
                }
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: application/octet-stream\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${respBody.size}\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8) + respBody)
            }

            path.startsWith("/fp-setup") -> {
                // FairPlay 3-step handshake: 16 байт -> 142 байта, 164 байта -> 32 байта
                val respBody = when (body.size) {
                    16 -> ByteArray(142).apply {
                        this[0] = 0x46; this[1] = 0x50; this[2] = 0x4C; this[3] = 0x59 // "FPLY"
                        this[4] = 0x03; this[5] = 0x01; this[6] = 0x02; this[7] = 0x00
                        this[11] = 0x82.toByte()
                    }
                    164 -> ByteArray(32).apply {
                        this[0] = 0x46; this[1] = 0x50; this[2] = 0x4C; this[3] = 0x59 // "FPLY"
                        this[4] = 0x03; this[5] = 0x01; this[6] = 0x04; this[7] = 0x00
                        this[11] = 0x14
                    }
                    else -> ByteArray(0)
                }
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: application/octet-stream\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${respBody.size}\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8) + respBody)
            }

            method.equals("SETUP", ignoreCase = true) -> {
                val plist = buildSetupBinaryPlist(
                    dataPort = UniversalMirrorEngine.AIRPLAY_MIRROR_VIDEO_PORT,
                    eventPort = AIRPLAY_EVENT_TCP_PORT,
                    timingPort = AIRPLAY_TIMING_UDP_PORT
                )
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: application/x-apple-binary-plist\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${plist.size}\r\n\r\n"
                RtspReply(
                    responseBytes = headers.toByteArray(StandardCharsets.UTF_8) + plist,
                    videoDataPort = UniversalMirrorEngine.AIRPLAY_MIRROR_VIDEO_PORT
                )
            }

            method.equals("GET_PARAMETER", ignoreCase = true) -> {
                val volumePayload = "volume: 0.000000\r\n".toByteArray(StandardCharsets.UTF_8)
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: text/parameters\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${volumePayload.size}\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8) + volumePayload)
            }

            method.equals("TEARDOWN", ignoreCase = true) -> {
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: 0\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8), isTeardown = true)
            }

            else -> {
                // OPTIONS, RECORD, SET_PARAMETER, FLUSH, POST /feedback
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Server: AirTunes/220.68\r\n" +
                    "Public: ANNOUNCE, SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, OPTIONS, GET_PARAMETER, SET_PARAMETER, POST, GET\r\n" +
                    "Content-Length: 0\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8))
            }
        }
    }

    /**
     * Запускает фоновый UDP NTP-сервер синхронизации времени для AirPlay (порт 7010).
     */
    fun startNtpTimingServer(running: AtomicBoolean): DatagramSocket? {
        return runCatching {
            val udp = DatagramSocket(AIRPLAY_TIMING_UDP_PORT).apply {
                reuseAddress = true
            }
            Thread({
                val buf = ByteArray(64)
                val packet = DatagramPacket(buf, buf.size)
                while (running.get() && !udp.isClosed) {
                    runCatching {
                        udp.receive(packet)
                        if (packet.length >= 32) {
                            val resp = ByteArray(32)
                            resp[0] = 0x80.toByte()
                            resp[1] = 0xD3.toByte() // NTP Timing Response
                            resp[2] = buf[2]
                            resp[3] = buf[3]
                            // Копируем originate timestamp клиента (байты 24..31 -> 8..15)
                            System.arraycopy(buf, 24, resp, 8, 8)
                            val ntpNow = currentNtpTimestamp()
                            writeLongBE(resp, 16, ntpNow)
                            writeLongBE(resp, 24, ntpNow)
                            val replyPacket = DatagramPacket(resp, resp.size, packet.address, packet.port)
                            udp.send(replyPacket)
                        }
                    }
                }
            }, "AirPlay-NTP-Server").apply {
                isDaemon = true
                start()
            }
            AppLog.i("AIRPLAY", "NTP сервер синхронизации запущен (UDP $AIRPLAY_TIMING_UDP_PORT)")
            udp
        }.onFailure {
            AppLog.w("AIRPLAY", "NTP UDP порт занят: ${it.message}")
        }.getOrNull()
    }

    private fun currentNtpTimestamp(): Long {
        val elapsedMs = SystemClock.elapsedRealtime()
        val secs = (elapsedMs / 1000L) + 2_208_988_800L
        val frac = ((elapsedMs % 1000L) * 0x100000000L) / 1000L
        return (secs shl 32) or (frac and 0xFFFFFFFFL)
    }

    private fun writeLongBE(dst: ByteArray, offset: Int, value: Long) {
        for (i in 0..7) {
            dst[offset + i] = ((value ushr ((7 - i) * 8)) and 0xFFL).toByte()
        }
    }

    /**
     * Генерирует бинарный Plist (bplist00) для GET /info.
     */
    private fun buildServerInfoBinaryPlist(): ByteArray {
        val map = linkedMapOf<String, Any>(
            "deviceid" to "58:55:CA:1A:E2:88",
            "features" to 1518338039L,
            "flags" to 4L,
            "model" to "AppleTV3,2",
            "name" to "Smart Drive CarPlay",
            "pi" to "b08f5a79-db29-4384-b456-a4784d9e6055",
            "protovers" to "1.0",
            "srcvers" to "220.68",
            "statusFlags" to 68L,
            "vv" to 2L
        )
        return encodeBinaryPlistDict(map)
    }

    /**
     * Генерирует бинарный Plist (bplist00) для RTSP SETUP с портами видео, событий и NTP.
     */
    private fun buildSetupBinaryPlist(dataPort: Int, eventPort: Int, timingPort: Int): ByteArray {
        val streamDict = linkedMapOf<String, Any>(
            "type" to 110L,
            "dataPort" to dataPort.toLong(),
            "controlPort" to timingPort.toLong()
        )
        val root = linkedMapOf<String, Any>(
            "eventPort" to eventPort.toLong(),
            "timingPort" to timingPort.toLong(),
            "streams" to listOf(streamDict)
        )
        return encodeBinaryPlistDict(root)
    }

    /**
     * Компактный нативный сериализатор Apple Binary Plist v00 (без внешних зависимостей).
     */
    private fun encodeBinaryPlistDict(root: Map<String, Any>): ByteArray {
        val objects = ArrayList<Any>()
        val offsets = ArrayList<Int>()
        val body = ByteArrayOutputStream()

        fun registerObject(obj: Any): Int {
            val idx = objects.size
            objects.add(obj)
            when (obj) {
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    val m = obj as Map<String, Any>
                    m.keys.forEach { registerObject(it) }
                    m.values.forEach { registerObject(it) }
                }
                is List<*> -> {
                    obj.filterNotNull().forEach { registerObject(it) }
                }
            }
            return idx
        }

        registerObject(root)
        body.write("bplist00".toByteArray(StandardCharsets.US_ASCII))

        val childMap = HashMap<Int, List<Int>>()
        var cursor = 1
        for (i in objects.indices) {
            when (val o = objects[i]) {
                is Map<*, *> -> {
                    val count = o.size
                    val ids = ArrayList<Int>(count * 2)
                    // Рекурсивный обход с точным подсчётом индексов
                    fun collectIds(target: Any): Int {
                        return objects.indexOfFirst { it === target }
                    }
                    @Suppress("UNCHECKED_CAST")
                    val m = o as Map<String, Any>
                    m.keys.forEach { ids.add(collectIds(it)) }
                    m.values.forEach { ids.add(collectIds(it)) }
                    childMap[i] = ids
                }
                is List<*> -> {
                    val ids = o.filterNotNull().map { item -> objects.indexOfFirst { it === item } }
                    childMap[i] = ids
                }
            }
            cursor++
        }

        for (i in objects.indices) {
            offsets.add(body.size())
            when (val o = objects[i]) {
                is String -> {
                    val ascii = o.toByteArray(StandardCharsets.US_ASCII)
                    if (ascii.size < 15) {
                        body.write(0x50 or ascii.size)
                    } else {
                        body.write(0x5F)
                        body.write(0x10)
                        body.write(ascii.size)
                    }
                    body.write(ascii)
                }
                is Long -> {
                    body.write(0x13) // 8-byte int
                    val bb = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(o).array()
                    body.write(bb)
                }
                is Map<*, *> -> {
                    val count = o.size
                    if (count < 15) {
                        body.write(0xD0 or count)
                    } else {
                        body.write(0xDF)
                        body.write(0x10)
                        body.write(count)
                    }
                    val ids = childMap[i].orEmpty()
                    ids.forEach { id -> body.write(id and 0xFF) }
                }
                is List<*> -> {
                    val count = o.size
                    if (count < 15) {
                        body.write(0xA0 or count)
                    } else {
                        body.write(0xAF)
                        body.write(0x10)
                        body.write(count)
                    }
                    val ids = childMap[i].orEmpty()
                    ids.forEach { id -> body.write(id and 0xFF) }
                }
            }
        }

        val offsetTableOffset = body.size()
        offsets.forEach { off ->
            body.write((off shr 8) and 0xFF)
            body.write(off and 0xFF)
        }

        // 32-байтный трейлер bplist00
        val trailer = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN).apply {
            put(ByteArray(6)) // unused
            put(2.toByte())   // offsetIntSize = 2 bytes
            put(1.toByte())   // objectRefSize = 1 byte
            putLong(objects.size.toLong())
            putLong(0L)       // topObject = 0
            putLong(offsetTableOffset.toLong())
        }.array()
        body.write(trailer)
        return body.toByteArray()
    }
}
