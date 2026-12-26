package com.smartvolume.pro.network

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object LogTransferManager {
    private const val TCP_PORT = 49888
    private const val UDP_DISCOVERY_PORT = 49889
    private const val DISCOVERY_MAGIC = "SDS_LOG_DISCOVER_V1"
    private const val DISCOVERY_REPLY = "SDS_LOG_RECEIVER_OK"
    private const val STREAM_MAGIC = 0x53444C47 // "SDLG"
    private val BT_SERVICE_UUID: UUID = UUID.fromString("8ce255c0-200a-11e0-ac64-0800200c9a66")

    private val receiverRunning = AtomicBoolean(false)
    private var tcpServerSocket: ServerSocket? = null
    private var udpDiscoverySocket: DatagramSocket? = null
    private var btServerSocket: BluetoothServerSocket? = null

    @Volatile
    var lastReceivedLogText: String = ""

    @Volatile
    var lastReceivedFileName: String = ""

    /**
     * Гарантированный запуск приёмника логов (идемпотентный вызов из Activity, Service и настроек).
     */
    fun ensureReceiverStarted(context: Context) {
        startReceiver(context)
    }

    /**
     * Запускается в DriveMonitorService.onCreate() на телефоне (и может работать на любом устройстве).
     */
    fun startReceiver(context: Context) {
        if (HardwareInfo.isHeadUnit()) return // Магнитола выступает отправителем
        if (!receiverRunning.compareAndSet(false, true)) return

        val appCtx = context.applicationContext
        AppLog.i("LOG_SYNC", "Запуск приёмника логов с магнитолы (Wi-Fi TCP:$TCP_PORT + Bluetooth SPP)")

        // 1. UDP-ответчик для автопоиска телефона без ввода IP
        Thread({
            runCatching {
                val udp = DatagramSocket(UDP_DISCOVERY_PORT).apply {
                    broadcast = true
                    reuseAddress = true
                }
                udpDiscoverySocket = udp
                val buf = ByteArray(256)
                while (receiverRunning.get() && !udp.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    udp.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8).trim()
                    if (msg == DISCOVERY_MAGIC) {
                        val replyBytes = DISCOVERY_REPLY.toByteArray(StandardCharsets.UTF_8)
                        udp.send(DatagramPacket(replyBytes, replyBytes.size, pkt.address, pkt.port))
                    }
                }
            }.onFailure { tr ->
                if (receiverRunning.get()) {
                    AppLog.w("LOG_SYNC", "UDP discovery остановлен: ${tr.message}")
                }
            }
        }, "LogSync-UDP").start()

        // 2. Wi-Fi TCP приёмник
        Thread({
            runCatching {
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(TCP_PORT))
                }
                tcpServerSocket = server
                while (receiverRunning.get() && !server.isClosed) {
                    val client = server.accept()
                    Thread({
                        handleIncomingStream(
                            appCtx,
                            client.getInputStream(),
                            client.getOutputStream(),
                            "Wi-Fi (${client.inetAddress?.hostAddress})"
                        )
                        runCatching { client.close() }
                    }, "LogSync-TCP-Client").start()
                }
            }.onFailure { tr ->
                if (receiverRunning.get()) {
                    AppLog.w("LOG_SYNC", "TCP receiver остановлен: ${tr.message}")
                }
            }
        }, "LogSync-TCP").start()

        // 3. Bluetooth RFCOMM приёмник (работает даже без Wi-Fi)
        Thread({
            while (receiverRunning.get()) {
                val btSocket = openBtServerSocket(appCtx)
                if (btSocket == null) {
                    try {
                        Thread.sleep(5000)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }
                btServerSocket = btSocket
                while (receiverRunning.get()) {
                    val accepted: BluetoothSocket = try {
                        btSocket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    Thread({
                        val remoteName = runCatching { accepted.remoteDevice?.name }.getOrNull() ?: "HeadUnit"
                        handleIncomingStream(
                            appCtx,
                            accepted.inputStream,
                            accepted.outputStream,
                            "Bluetooth ($remoteName)"
                        )
                        runCatching { accepted.close() }
                    }, "LogSync-BT-Client").start()
                }
                runCatching { btSocket.close() }
            }
        }, "LogSync-BT").start()
    }

    fun stopReceiver() {
        receiverRunning.set(false)
        runCatching { udpDiscoverySocket?.close() }
        runCatching { tcpServerSocket?.close() }
        runCatching { btServerSocket?.close() }
    }

    @SuppressLint("MissingPermission")
    private fun openBtServerSocket(context: Context): BluetoothServerSocket? {
        return runCatching {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: BluetoothAdapter.getDefaultAdapter() ?: return null
            if (!adapter.isEnabled) return null
            adapter.listenUsingRfcommWithServiceRecord("SmartDriveLogSync", BT_SERVICE_UUID)
        }.getOrNull()
    }

    private fun handleIncomingStream(
        context: Context,
        rawIn: java.io.InputStream,
        rawOut: java.io.OutputStream,
        channelLabel: String
    ) {
        runCatching {
            val dis = DataInputStream(BufferedInputStream(rawIn))
            val magic = dis.readInt()
            if (magic != STREAM_MAGIC) return
            val len = dis.readInt()
            if (len <= 0 || len > 5 * 1024 * 1024) return
            val payload = ByteArray(len)
            dis.readFully(payload)

            val dos = DataOutputStream(BufferedOutputStream(rawOut))
            dos.writeInt(STREAM_MAGIC)
            dos.flush()

            val text = String(payload, StandardCharsets.UTF_8)
            val savedName = saveReceivedLogToDownloads(context, text)
            lastReceivedLogText = text
            lastReceivedFileName = savedName

            AppLog.i("LOG_SYNC", "Получен лог с магнитолы по $channelLabel -> $savedName (${payload.size} байт)")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    context,
                    AppStrings.tr(
                        "Лог магнитолы сохранён в Загрузки: $savedName",
                        "Head unit log saved to Downloads: $savedName"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }.onFailure { tr ->
            AppLog.e("LOG_SYNC", "Ошибка приёма лога по $channelLabel", tr)
        }
    }

    private fun saveReceivedLogToDownloads(context: Context, text: String): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val fileName = "SmartDrive_HU_$stamp.txt"
        val bytes = text.toByteArray(StandardCharsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SmartDriveLogs")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                return fileName
            }
        }

        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "SmartDriveLogs"
        ).apply { mkdirs() }
        File(dir, fileName).writeBytes(bytes)
        return fileName
    }

    /**
     * Вызывается с магнитолы по кнопке «На телефон».
     * Пробует: 1) Wi-Fi автопоиск в локальной сети/точке доступа; 2) Bluetooth SPP к сопряжённому телефону.
     */
    fun sendLogToPhone(
        context: Context,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val logText = AppLog.exportText()
        val payload = logText.toByteArray(StandardCharsets.UTF_8)

        Thread({
            // Шаг 1: Автопоиск телефона по Wi-Fi (UDP Broadcast + шлюз точки доступа)
            val discoveredIp = discoverPhoneIpOverWifi()
            if (!discoveredIp.isNullOrBlank()) {
                val wifiOk = sendPayloadOverTcp(discoveredIp, payload)
                if (wifiOk) {
                    val msg = AppStrings.tr(
                        "Лог отправлен на телефон по Wi-Fi ($discoveredIp)",
                        "Log sent to phone via Wi-Fi ($discoveredIp)"
                    )
                    AppLog.i("LOG_SYNC", msg)
                    Handler(Looper.getMainLooper()).post { onResult(true, msg) }
                    return@Thread
                }
            }

            // Шаг 2: Резервная отправка через Bluetooth SPP (если Wi-Fi не поднят)
            val btDeviceName = sendPayloadOverBluetooth(appCtx, payload)
            if (!btDeviceName.isNullOrBlank()) {
                val msg = AppStrings.tr(
                    "Лог отправлен на телефон по Bluetooth ($btDeviceName)",
                    "Log sent to phone via Bluetooth ($btDeviceName)"
                )
                AppLog.i("LOG_SYNC", msg)
                Handler(Looper.getMainLooper()).post { onResult(true, msg) }
                return@Thread
            }

            val err = AppStrings.tr(
                "Телефон не найден. Убедитесь, что на телефоне запущено приложение и включён Wi-Fi или Bluetooth.",
                "Phone not found. Ensure the app is running on your phone with Wi-Fi or Bluetooth active."
            )
            AppLog.w("LOG_SYNC", err)
            Handler(Looper.getMainLooper()).post { onResult(false, err) }
        }, "LogSync-Sender").start()
    }

    private fun discoverPhoneIpOverWifi(): String? {
        return runCatching {
            val socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 650
            }
            val req = DISCOVERY_MAGIC.toByteArray(StandardCharsets.UTF_8)

            // Шлём общий broadcast и локальные подсети (включая стандартную раздачу Android 192.168.43.1)
            val targets = LinkedHashSet<InetAddress>()
            targets.add(InetAddress.getByName("255.255.255.255"))
            targets.add(InetAddress.getByName("192.168.43.1"))

            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ia in nif.interfaceAddresses) {
                    ia.broadcast?.let { targets.add(it) }
                }
            }

            for (addr in targets) {
                runCatching {
                    socket.send(DatagramPacket(req, req.size, addr, UDP_DISCOVERY_PORT))
                }
            }

            val respBuf = ByteArray(128)
            val respPkt = DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPkt)
            val reply = String(respPkt.data, 0, respPkt.length, StandardCharsets.UTF_8).trim()
            socket.close()
            if (reply == DISCOVERY_REPLY) respPkt.address?.hostAddress else null
        }.getOrNull()
    }

    private fun sendPayloadOverTcp(ip: String, payload: ByteArray): Boolean {
        return runCatching {
            Socket().use { sock ->
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(ip, TCP_PORT), 1500)
                sock.soTimeout = 3000
                val dos = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
                dos.writeInt(STREAM_MAGIC)
                dos.writeInt(payload.size)
                dos.write(payload)
                dos.flush()

                val dis = DataInputStream(BufferedInputStream(sock.getInputStream()))
                dis.readInt() == STREAM_MAGIC
            }
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun sendPayloadOverBluetooth(context: Context, payload: ByteArray): String? {
        return runCatching {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: BluetoothAdapter.getDefaultAdapter() ?: return null
            if (!adapter.isEnabled) return null

            val paired: Set<BluetoothDevice> = adapter.bondedDevices ?: return null
            if (paired.isEmpty()) return null

            // Приоритет — устройству, которое уже указано в настройках авто/телефона
            val preferredAddr = SettingsStore.targetCarBtAddress
            val sortedDevices = paired.sortedByDescending {
                if (preferredAddr.isNotBlank() && it.address.equals(preferredAddr, ignoreCase = true)) 1 else 0
            }

            for (device in sortedDevices) {
                val sent = runCatching {
                    val sock = device.createInsecureRfcommSocketToServiceRecord(BT_SERVICE_UUID)
                    sock.use { s ->
                        s.connect()
                        val dos = DataOutputStream(BufferedOutputStream(s.outputStream))
                        dos.writeInt(STREAM_MAGIC)
                        dos.writeInt(payload.size)
                        dos.write(payload)
                        dos.flush()

                        val dis = DataInputStream(BufferedInputStream(s.inputStream))
                        dis.readInt() == STREAM_MAGIC
                    }
                }.getOrDefault(false)

                if (sent) {
                    return device.name ?: device.address
                }
            }
            null
        }.getOrNull()
    }
}
