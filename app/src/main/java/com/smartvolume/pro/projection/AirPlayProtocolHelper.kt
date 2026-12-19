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
 * 1. Кодировщик нативного Apple Binary Plist (bplist00) с дедупликацией объектов и корректными заголовками длины.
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
                val serverPubKey = ByteArray(32).also { random.nextBytes(it) }
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Content-Type: application/octet-stream\r\n" +
                    "Server: AirTunes/220.68\r\n" +
                    "Content-Length: ${serverPubKey.size}\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8) + serverPubKey)
            }

            path.startsWith("/pair-verify") -> {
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
                val headers = "$proto 200 OK\r\n" +
                    cseqLine +
                    "Server: AirTunes/220.68\r\n" +
                    "Public: ANNOUNCE, SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, OPTIONS, GET_PARAMETER, SET_PARAMETER, POST, GET\r\n" +
                    "Content-Length: 0\r\n\r\n"
                RtspReply(headers.toByteArray(StandardCharsets.UTF_8))
            }
        }
    }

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
                            resp[1] = 0xD3.toByte()
                            resp[2] = buf[2]
                            resp[3] = buf[3]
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

    private data class PlistKey(val kind: Int, val value: Any)

    private fun toPlistKey(obj: Any): PlistKey = when (obj) {
        is String -> PlistKey(0, obj)
        is Long -> PlistKey(1, obj)
        is Int -> PlistKey(1, obj.toLong())
        is List<*> -> PlistKey(2, obj.mapNotNull { it?.let(::toPlistKey) })
        is Map<*, *> -> {
            val entries = obj.entries.mapNotNull { (k, v) ->
                val ks = k as? String ?: return@mapNotNull null
                val vv = v ?: return@mapNotNull null
                ks to toPlistKey(vv)
            }
            PlistKey(3, entries)
        }
        else -> PlistKey(0, obj.toString())
    }

    /**
     * Нативный сериализатор Apple Binary Plist v00 с дедупликацией объектов по значению.
     */
    private fun encodeBinaryPlistDict(root: Map<String, Any>): ByteArray {
        val rootKey = toPlistKey(root)
        val indexByKey = LinkedHashMap<PlistKey, Int>()
        val objects = ArrayList<PlistKey>()

        fun register(key: PlistKey): Int {
            indexByKey[key]?.let { return it }
            val id = objects.size
            indexByKey[key] = id
            objects.add(key)
            when (key.kind) {
                2 -> {
                    @Suppress("UNCHECKED_CAST")
                    (key.value as List<PlistKey>).forEach { register(it) }
                }
                3 -> {
                    @Suppress("UNCHECKED_CAST")
                    val entries = key.value as List<Pair<String, PlistKey>>
                    entries.forEach { (k, v) ->
                        register(PlistKey(0, k))
                        register(v)
                    }
                }
            }
            return id
        }

        register(rootKey)

        val objectCount = objects.size
        val refSize = if (objectCount <= 0xFF) 1 else 2

        val body = ByteArrayOutputStream()
        body.write("bplist00".toByteArray(StandardCharsets.US_ASCII))

        val offsets = IntArray(objectCount)
        for (i in 0 until objectCount) {
            offsets[i] = body.size()
            val obj = objects[i]
            when (obj.kind) {
                0 -> {
                    val ascii = (obj.value as String).toByteArray(StandardCharsets.US_ASCII)
                    writeCountHeader(body, 0x50, ascii.size)
                    body.write(ascii)
                }
                1 -> {
                    body.write(0x13)
                    val bb = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(obj.value as Long)
                    body.write(bb.array())
                }
                2 -> {
                    @Suppress("UNCHECKED_CAST")
                    val items = obj.value as List<PlistKey>
                    writeCountHeader(body, 0xA0, items.size)
                    for (item in items) {
                        val ref = indexByKey.getValue(item)
                        writeRef(body, ref, refSize)
                    }
                }
                3 -> {
                    @Suppress("UNCHECKED_CAST")
                    val entries = obj.value as List<Pair<String, PlistKey>>
                    writeCountHeader(body, 0xD0, entries.size)
                    for ((k, _) in entries) {
                        val ref = indexByKey.getValue(PlistKey(0, k))
                        writeRef(body, ref, refSize)
                    }
                    for ((_, v) in entries) {
                        val ref = indexByKey.getValue(v)
                        writeRef(body, ref, refSize)
                    }
                }
            }
        }

        val offsetTableOffset = body.size()
        val maxOffset = offsets.lastOrNull() ?: 0
        val offsetIntSize = if (maxOffset <= 0xFF) 1 else 2
        for (off in offsets) {
            if (offsetIntSize == 1) {
                body.write(off and 0xFF)
            } else {
                body.write((off ushr 8) and 0xFF)
                body.write(off and 0xFF)
            }
        }

        val trailer = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN).apply {
            put(ByteArray(6))
            put(offsetIntSize.toByte())
            put(refSize.toByte())
            putLong(objectCount.toLong())
            putLong(0L)
            putLong(offsetTableOffset.toLong())
        }.array()
        body.write(trailer)
        return body.toByteArray()
    }

    private fun writeCountHeader(out: ByteArrayOutputStream, markerNibble: Int, count: Int) {
        if (count < 15) {
            out.write(markerNibble or count)
        } else {
            out.write(markerNibble or 0x0F)
            out.write(0x11)
            out.write((count ushr 8) and 0xFF)
            out.write(count and 0xFF)
        }
    }

    private fun writeRef(out: ByteArrayOutputStream, ref: Int, refSize: Int) {
        if (refSize == 1) {
            out.write(ref and 0xFF)
        } else {
            out.write((ref ushr 8) and 0xFF)
            out.write(ref and 0xFF)
        }
    }
}
