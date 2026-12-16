package com.smartvolume.pro.projection

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import kotlinx.coroutines.delay
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class AndroidAutoFallbackActivity : ComponentActivity() {

    companion object {
        const val AA_WIRELESS_TCP_PORT = 5277
        const val AIRPLAY_TCP_PORT = 7000
        val AA_WIRELESS_BT_UUID: UUID = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")
    }

    private var nsdManager: NsdManager? = null
    private val registrationListeners = mutableListOf<NsdManager.RegistrationListener>()
    private val openSockets = mutableListOf<ServerSocket>()
    private var btRfcommServerSocket: BluetoothServerSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val running = AtomicBoolean(false)
    private val ioExecutor = Executors.newCachedThreadPool()

    @Volatile
    private var usbPfd: ParcelFileDescriptor? = null

    private val activeStreamClientsCount = AtomicInteger(0)

    @Volatile
    private var lastClientEndpoint: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        running.set(true)

        acquireMulticastLock()
        handleUsbIntent(intent)
        val env = CarProjectionManager.inspectEnvironment(this)
        if (env.usbAccessory != null) {
            if (CarProjectionManager.requestUsbAccessoryPermissionIfNeeded(this, env.usbAccessory)) {
                openUsbAccessoryStream(env.usbAccessory)
            }
        } else if (env.usbDevice != null && env.usbDevice.vendorId != 0x05AC) {
            switchAndroidDeviceToAoaMode(env.usbDevice)
        }
        startBuiltInProjectionBeacons()
        startBluetoothAaHandshakeServer()
        triggerOutgoingBluetoothAaHandshake()

        val initialTab = intent?.getIntExtra(
            CarProjectionManager.EXTRA_INITIAL_TAB,
            CarProjectionManager.TAB_AUTO
        ) ?: CarProjectionManager.TAB_AUTO

        setContent {
            val isNight = SettingsStore.resolveIsNight(this)
            BuiltInCarProjectionScreen(
                isNight = isNight,
                initialTab = initialTab,
                getClientCount = { activeStreamClientsCount.get() },
                getLastEndpoint = { lastClientEndpoint },
                onTriggerBtHandshake = { triggerOutgoingBluetoothAaHandshake() },
                onBack = { finish() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbIntent(intent)
        triggerOutgoingBluetoothAaHandshake()
    }

    override fun onDestroy() {
        running.set(false)
        closeUsbPfdSafely()
        stopBuiltInProjectionBeacons()
        runCatching { btRfcommServerSocket?.close() }
        btRfcommServerSocket = null
        releaseMulticastLock()
        ioExecutor.shutdownNow()
        activeStreamClientsCount.set(0)
        CarProjectionManager.isCarProjectionConnected = false
        SettingsStore.isCarProjectionConnected = false
        super.onDestroy()
    }

    private fun incrementClients(endpoint: String) {
        activeStreamClientsCount.incrementAndGet()
        lastClientEndpoint = endpoint
        CarProjectionManager.isCarProjectionConnected = true
        SettingsStore.isCarProjectionConnected = true
    }

    private fun decrementClients() {
        val remaining = activeStreamClientsCount.decrementAndGet().coerceAtLeast(0)
        activeStreamClientsCount.set(remaining)
        if (remaining == 0) {
            CarProjectionManager.isCarProjectionConnected = false
            SettingsStore.isCarProjectionConnected = false
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val lock = wm.createMulticastLock("SmartDriveMdnsLock").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun closeUsbPfdSafely() {
        val current = usbPfd
        usbPfd = null
        runCatching { current?.close() }
    }

    private fun handleUsbIntent(intent: Intent?) {
        when (intent?.action) {
            UsbManager.ACTION_USB_ACCESSORY_ATTACHED -> {
                val accessory: UsbAccessory? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
                }
                CarProjectionManager.onUsbAccessoryAttached(this, accessory)
                if (accessory != null && CarProjectionManager.requestUsbAccessoryPermissionIfNeeded(this, accessory)) {
                    openUsbAccessoryStream(accessory)
                }
            }
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                if (device != null) {
                    if (device.vendorId == 0x05AC) {
                        CarProjectionManager.onUsbAppleCableAttached(this, device.productName)
                    } else {
                        switchAndroidDeviceToAoaMode(device)
                    }
                }
            }
        }
    }

    private fun switchAndroidDeviceToAoaMode(device: UsbDevice) {
        val usbManager = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        if (!usbManager.hasPermission(device)) {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = PendingIntent.getBroadcast(
                this,
                4022,
                Intent(CarProjectionManager.ACTION_USB_PERMISSION).apply { setPackage(packageName) },
                flags
            )
            runCatching { usbManager.requestPermission(device, pi) }
            return
        }

        ioExecutor.execute {
            val conn = usbManager.openDevice(device) ?: return@execute
            try {
                val protoBuf = ByteArray(2)
                val protoLen = conn.controlTransfer(
                    0xC0, // USB_DIR_IN | USB_TYPE_VENDOR
                    51,   // AOA_GET_PROTOCOL
                    0, 0, protoBuf, protoBuf.size, 1000
                )
                val version = if (protoLen >= 2) {
                    (protoBuf[0].toInt() and 0xFF) or ((protoBuf[1].toInt() and 0xFF) shl 8)
                } else 0

                if (version < 1) {
                    AppLog.w("PROJ-USB", "Устройство ${device.productName} не поддерживает AOA (ver=$version)")
                    return@execute
                }

                fun sendAoaString(index: Int, value: String) {
                    val bytes = (value + "\u0000").toByteArray(StandardCharsets.UTF_8)
                    conn.controlTransfer(0x40, 52, 0, index, bytes, bytes.size, 1000)
                }

                sendAoaString(0, "Android")
                sendAoaString(1, "Android Auto")
                sendAoaString(2, "Smart Drive Projection")
                sendAoaString(3, "2.0.1")
                sendAoaString(4, "https://www.android.com/auto")
                sendAoaString(5, "0000000012345678")

                conn.controlTransfer(0x40, 53, 0, 0, null, 0, 1000) // AOA_START
                AppLog.i("PROJ-USB", "Отправлена команда AOA_START для ${device.productName}")
            } catch (e: Exception) {
                AppLog.w("PROJ-USB", "Ошибка перевода USB в AOA: ${e.message}")
            } finally {
                runCatching { conn.close() }
            }
        }
    }

    private fun openUsbAccessoryStream(accessory: UsbAccessory) {
        val usbManager = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        if (!usbManager.hasPermission(accessory)) return
        closeUsbPfdSafely()
        ioExecutor.execute {
            var counted = false
            try {
                val pfd = usbManager.openAccessory(accessory) ?: return@execute
                usbPfd = pfd
                val fd = pfd.fileDescriptor
                val input = FileInputStream(fd)
                val output = FileOutputStream(fd)

                runCatching {
                    output.write(byteArrayOf(0x00, 0x03, 0x00, 0x06, 0x00, 0x01, 0x00, 0x01))
                    output.flush()
                }
                incrementClients(accessory.model ?: "USB Android")
                counted = true

                val buf = ByteArray(16 * 1024)
                while (running.get()) {
                    val read = input.read(buf)
                    if (read < 0) break
                }
            } catch (_: Exception) {
            } finally {
                closeUsbPfdSafely()
                if (counted) decrementClients()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBluetoothAaHandshakeServer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return

        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = btManager.adapter ?: return
        if (!adapter.isEnabled) return

        ioExecutor.execute {
            runCatching {
                val serverSocket = adapter.listenUsingRfcommWithServiceRecord("AndroidAutoWireless", AA_WIRELESS_BT_UUID)
                btRfcommServerSocket = serverSocket
                AppLog.i("PROJ-BT", "BT RFCOMM сервер Android Auto запущен")
                while (running.get()) {
                    val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    handleAaBluetoothSocket(socket)
                }
            }.onFailure {
                AppLog.w("PROJ-BT", "BT RFCOMM сервер: ${it.message}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerOutgoingBluetoothAaHandshake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return

        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = btManager.adapter ?: return
        if (!adapter.isEnabled) return

        ioExecutor.execute {
            val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
            for (device in bonded) {
                if (!running.get()) break
                runCatching {
                    val sock = device.createRfcommSocketToServiceRecord(AA_WIRELESS_BT_UUID)
                    sock.connect()
                    AppLog.i("PROJ-BT", "Подключён BT-канал AA к ${device.name ?: device.address}")
                    handleAaBluetoothSocket(sock)
                }
            }
        }
    }

    private fun handleAaBluetoothSocket(socket: BluetoothSocket) {
        ioExecutor.execute {
            try {
                val localIp = CarProjectionManager.resolveLocalIp(this)
                val out = socket.outputStream
                val inp = socket.inputStream

                val payload = buildAaWifiStartProtobuf(localIp, AA_WIRELESS_TCP_PORT)
                val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
                    .putShort(payload.size.toShort())
                    .putShort(1.toShort())
                    .array()
                out.write(header)
                out.write(payload)
                out.flush()
                AppLog.i("PROJ-BT", "Отправлен WifiStartRequest -> $localIp:$AA_WIRELESS_TCP_PORT")

                val buf = ByteArray(1024)
                while (running.get()) {
                    val n = inp.read(buf)
                    if (n < 0) break
                }
            } catch (_: Exception) {
            } finally {
                runCatching { socket.close() }
            }
        }
    }

    private fun buildAaWifiStartProtobuf(ip: String, port: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val ipBytes = ip.toByteArray(StandardCharsets.UTF_8)
        out.write(0x0A)
        out.write(ipBytes.size)
        out.write(ipBytes)
        out.write(0x10)
        var v = port
        while ((v and 0x7F.inv()) != 0) {
            out.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        out.write(v and 0x7F)
        return out.toByteArray()
    }

    private fun startBuiltInProjectionBeacons() {
        val manager = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = manager

        registerNsdEndpoint(
            manager = manager,
            serviceName = "Smart Drive CarPlay",
            serviceType = "_airplay._tcp.",
            preferredPort = AIRPLAY_TCP_PORT,
            isAirPlay = true,
            attributes = mapOf(
                "deviceid" to "58:55:CA:1A:E2:88",
                "features" to "0x5A7FFFF7,0x1E",
                "flags" to "0x4",
                "model" to "AppleTV3,2",
                "pi" to "b08f5a79-db29-4384-b456-a4784d9e6055",
                "pk" to "99fd4299889422515fbdc27949e4e7f4a21d08a40d34112e50a69503b7f4421d",
                "srcvers" to "220.68",
                "vv" to "2"
            )
        )

        registerNsdEndpoint(
            manager = manager,
            serviceName = "Smart Drive Android Auto",
            serviceType = "_androidauto._tcp.",
            preferredPort = AA_WIRELESS_TCP_PORT,
            isAirPlay = false,
            attributes = mapOf(
                "ver" to "2.0",
                "proto" to "aoa-wifi",
                "hu" to "SmartVolumePro"
            )
        )
    }

    private fun registerNsdEndpoint(
        manager: NsdManager,
        serviceName: String,
        serviceType: String,
        preferredPort: Int,
        isAirPlay: Boolean,
        attributes: Map<String, String>
    ) {
        runCatching {
            val socket = runCatching { ServerSocket(preferredPort) }.getOrElse { ServerSocket(0) }
            openSockets.add(socket)
            val port = socket.localPort

            ioExecutor.execute {
                while (running.get() && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    ioExecutor.execute {
                        handleIncomingProjectionClient(client, serviceType, isAirPlay)
                    }
                }
            }

            val localInet = runCatching {
                InetAddress.getByName(CarProjectionManager.resolveLocalIp(this))
            }.getOrNull()

            val info = NsdServiceInfo().apply {
                this.serviceName = serviceName
                this.serviceType = serviceType
                this.port = port
                if (localInet != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    runCatching { this.host = localInet }
                }
                attributes.forEach { (k, v) -> setAttribute(k, v) }
            }

            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    AppLog.i("PROJ", "Встроенный ресивер активен: ${serviceInfo.serviceName} ($serviceType:$port)")
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    AppLog.w("PROJ", "mDNS ошибка регистрации $serviceType: $errorCode")
                }

                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListeners.add(listener)
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            AppLog.w("PROJ", "Ошибка запуска службы $serviceType: ${it.message}")
        }
    }

    private fun handleIncomingProjectionClient(client: Socket, serviceType: String, isAirPlay: Boolean) {
        val endpoint = client.inetAddress?.hostAddress ?: "Phone"
        incrementClients(endpoint)
        SettingsStore.carProjectionStatusText = AppStrings.tr(
            "Подключено устройство: $endpoint",
            "Connected device: $endpoint"
        )
        AppLog.i("PROJ", "Входящая сессия проекции ($serviceType) от $endpoint")

        try {
            val inp = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()
            val buf = ByteArray(8192)

            while (running.get() && !client.isClosed) {
                val read = inp.read(buf)
                if (read == -1) break
                if (read == 0) continue

                if (isAirPlay) {
                    val reqPreview = String(buf, 0, read.coerceAtMost(512), StandardCharsets.ISO_8859_1)
                    val firstLine = reqPreview.lineSequence().firstOrNull().orEmpty()
                    val cseq = reqPreview.lineSequence()
                        .firstOrNull { it.startsWith("CSeq:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim()

                    val response = buildAirPlayHandshakeResponse(firstLine, cseq)
                    out.write(response)
                    out.flush()
                } else {
                    if (read >= 4 && buf[2] == 0x00.toByte() && buf[3] == 0x01.toByte()) {
                        out.write(byteArrayOf(0x00, 0x03, 0x00, 0x06, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00))
                        out.flush()
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
            decrementClients()
        }
    }

    private fun buildAirPlayHandshakeResponse(requestLine: String, cseq: String?): ByteArray {
        val isRtsp = requestLine.contains("RTSP/1.0")
        val proto = if (isRtsp) "RTSP/1.0" else "HTTP/1.1"
        val cseqHeader = if (cseq != null) "CSeq: $cseq\r\n" else ""

        if (requestLine.startsWith("GET /info") || requestLine.startsWith("GET /server-info")) {
            val xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                    <key>deviceid</key><string>58:55:CA:1A:E2:88</string>
                    <key>features</key><integer>1518338039</integer>
                    <key>model</key><string>AppleTV3,2</string>
                    <key>protovers</key><string>1.0</string>
                    <key>srcvers</key><string>220.68</string>
                    <key>vv</key><integer>2</integer>
                </dict>
                </plist>
            """.trimIndent().toByteArray(StandardCharsets.UTF_8)

            val headers = "$proto 200 OK\r\n" +
                cseqHeader +
                "Content-Type: text/x-apple-plist+xml\r\n" +
                "Content-Length: ${xml.size}\r\n\r\n"
            return headers.toByteArray(StandardCharsets.UTF_8) + xml
        }

        val okHeaders = "$proto 200 OK\r\n" +
            cseqHeader +
            "Server: AirTunes/220.68\r\n" +
            "Public: ANNOUNCE, SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, OPTIONS, GET_PARAMETER, SET_PARAMETER, POST, GET\r\n" +
            "Content-Length: 0\r\n\r\n"
        return okHeaders.toByteArray(StandardCharsets.UTF_8)
    }

    private fun stopBuiltInProjectionBeacons() {
        registrationListeners.forEach { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListeners.clear()
        openSockets.forEach { socket ->
            runCatching { socket.close() }
        }
        openSockets.clear()
    }
}

@Composable
private fun BuiltInCarProjectionScreen(
    isNight: Boolean,
    initialTab: Int,
    getClientCount: () -> Int,
    getLastEndpoint: () -> String,
    onTriggerBtHandshake: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var tick by remember { mutableIntStateOf(0) }
    var env by remember { mutableStateOf(CarProjectionManager.inspectEnvironment(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            env = CarProjectionManager.inspectEnvironment(context)
            tick++
        }
    }

    val bgPrimary = if (isNight) Color(0xFF060B16) else Color(0xFFF1F5F9)
    val bgCard = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val bgCardAlt = if (isNight) Color(0xFF162033) else Color(0xFFF8FAFC)
    val borderCol = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFFCBD5E1) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentIndigo = if (isNight) Color(0xFF818CF8) else Color(0xFF4F46E5)

    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val activeClients = remember(tick) { getClientCount() }
    val lastClient = remember(tick) { getLastEndpoint() }
    val isConnected = env.usbAccessory != null || env.usbTetheringIp != null || activeClients > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bgCard,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = textPrimary)
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(accentBlue.copy(alpha = 0.25f), accentIndigo.copy(alpha = 0.25f))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = accentBlue)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Smart Drive Projection PRO",
                                color = textPrimary,
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accentGreen.copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "BUILT-IN",
                                    color = accentGreen,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        Text(
                            text = AppStrings.tr(
                                "Встроенный ресивер Android Auto и Apple CarPlay (USB / Wi-Fi)",
                                "Built-in Android Auto & Apple CarPlay Receiver (USB / Wi-Fi)"
                            ),
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                IconButton(onClick = {
                    env = CarProjectionManager.inspectEnvironment(context)
                    onTriggerBtHandshake()
                    tick++
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = accentBlue)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProjectionModeChip(
                title = AppStrings.tr("Авто-поиск", "Auto Detect"),
                icon = Icons.Default.CastConnected,
                selected = selectedTab == CarProjectionManager.TAB_AUTO,
                accent = accentBlue,
                bgCard = bgCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = { selectedTab = CarProjectionManager.TAB_AUTO }
            )
            ProjectionModeChip(
                title = "Android Auto",
                icon = Icons.Default.PhoneAndroid,
                selected = selectedTab == CarProjectionManager.TAB_ANDROID_AUTO,
                accent = accentGreen,
                bgCard = bgCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = {
                    selectedTab = CarProjectionManager.TAB_ANDROID_AUTO
                    onTriggerBtHandshake()
                }
            )
            ProjectionModeChip(
                title = "Apple CarPlay",
                icon = Icons.Default.PhoneIphone,
                selected = selectedTab == CarProjectionManager.TAB_CARPLAY,
                accent = accentIndigo,
                bgCard = bgCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = { selectedTab = CarProjectionManager.TAB_CARPLAY }
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = bgCard,
            border = BorderStroke(
                width = if (isConnected) 2.dp else 1.dp,
                color = if (isConnected) accentGreen else accentBlue.copy(alpha = pulseAlpha)
            )
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isConnected) accentGreen.copy(alpha = 0.2f)
                                    else accentBlue.copy(alpha = pulseAlpha * 0.28f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConnected) Icons.Default.CheckCircle else Icons.Default.CastConnected,
                                contentDescription = null,
                                tint = if (isConnected) accentGreen else accentBlue,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = when {
                                    env.usbTetheringIp != null -> AppStrings.tr(
                                        "iPhone подключён по USB-кабелю (${env.usbTetheringIp})",
                                        "iPhone Connected via USB Cable (${env.usbTetheringIp})"
                                    )
                                    env.isAppleUsbCableConnected -> AppStrings.tr(
                                        "Обнаружен кабель iPhone • Включите «Режим модема» на iPhone",
                                        "iPhone Cable Detected • Enable Personal Hotspot on iPhone"
                                    )
                                    env.usbAccessory != null -> AppStrings.tr(
                                        "Подключено по USB: ${env.usbAccessory?.model ?: "Android"}",
                                        "Connected via USB: ${env.usbAccessory?.model ?: "Android"}"
                                    )
                                    activeClients > 0 -> AppStrings.tr(
                                        "Активна беспроводная сессия: $lastClient",
                                        "Wireless Session Active: $lastClient"
                                    )
                                    else -> AppStrings.tr(
                                        "Ресивер в эфире • Ожидание смартфона...",
                                        "Receiver Broadcasting • Waiting for Phone..."
                                    )
                                },
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = AppStrings.tr(
                                    "Имя магнитолы: Smart Drive CarPlay / Android Auto • IP: ${env.localIpAddress}",
                                    "Head Unit Name: Smart Drive CarPlay / Android Auto • IP: ${env.localIpAddress}"
                                ),
                                color = textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChannelStatusBadge(
                        icon = Icons.Default.Usb,
                        label = if (env.isAppleUsbCableConnected) "iPhone USB" else "USB AOA",
                        value = when {
                            env.usbTetheringIp != null -> AppStrings.tr("Модем OK", "Tether OK")
                            env.isAppleUsbCableConnected -> AppStrings.tr("Кабель OK", "Cable OK")
                            env.usbAccessory != null || env.usbDevicesCount > 0 -> AppStrings.tr(
                                "Готов (${env.usbDevicesCount})",
                                "Ready (${env.usbDevicesCount})"
                            )
                            else -> AppStrings.tr("Ожидание", "Standby")
                        },
                        isActive = env.isAppleUsbCableConnected || env.usbAccessory != null || env.usbDevicesCount > 0,
                        accent = accentGreen,
                        bgAlt = bgCardAlt,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    ChannelStatusBadge(
                        icon = Icons.Default.Wifi,
                        label = "Wi-Fi / mDNS",
                        value = if (env.isWifiOrHotspotReady) env.localIpAddress else AppStrings.tr("Выкл", "Off"),
                        isActive = env.isWifiOrHotspotReady,
                        accent = accentBlue,
                        bgAlt = bgCardAlt,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    ChannelStatusBadge(
                        icon = Icons.Default.BluetoothConnected,
                        label = "Bluetooth",
                        value = if (env.btPhoneConnected || SettingsStore.isCarConnected) {
                            env.connectedBtName.ifBlank { AppStrings.tr("Связан", "Paired") }
                        } else {
                            AppStrings.tr("Поиск", "Scan")
                        },
                        isActive = env.btPhoneConnected || SettingsStore.isCarConnected,
                        accent = accentIndigo,
                        bgAlt = bgCardAlt,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { HotspotController.triggerHotspotToggle(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.WifiTethering, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = AppStrings.tr("Точка доступа Wi-Fi", "Wi-Fi Hotspot"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = textPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = AppStrings.tr("Настройки Wi-Fi", "Wi-Fi Settings"),
                            color = textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bgCard,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = when (selectedTab) {
                        CarProjectionManager.TAB_ANDROID_AUTO -> AppStrings.tr(
                            "Подключение Android Auto (USB или Wi-Fi):",
                            "Connect Android Auto (USB or Wi-Fi):"
                        )
                        CarProjectionManager.TAB_CARPLAY -> AppStrings.tr(
                            "Подключение Apple CarPlay / iPhone (по кабелю или Wi-Fi):",
                            "Connect Apple CarPlay / iPhone (USB Cable or Wi-Fi):"
                        )
                        else -> AppStrings.tr(
                            "Автоматическое подключение смартфона:",
                            "Automatic Smartphone Connection:"
                        )
                    },
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )

                val steps = when (selectedTab) {
                    CarProjectionManager.TAB_ANDROID_AUTO -> listOf(
                        AppStrings.tr(
                            "• По проводу: подключите Android-смартфон в USB-порт магнитолы — встроенный ресивер AOA подхватит его автоматически.",
                            "• Wired: plug your Android phone into the head unit USB port — the built-in AOA receiver will attach automatically."
                        ),
                        AppStrings.tr(
                            "• По Wi-Fi: свяжите телефон по Bluetooth и соедините по Wi-Fi (точка доступа ГУ или телефона) — ресивер отправит сигнал старта на порт ${AndroidAutoFallbackActivity.AA_WIRELESS_TCP_PORT}.",
                            "• Wireless: pair via Bluetooth and connect Wi-Fi (HU or phone hotspot) — the receiver triggers wireless projection on port ${AndroidAutoFallbackActivity.AA_WIRELESS_TCP_PORT}."
                        )
                    )
                    CarProjectionManager.TAB_CARPLAY -> listOf(
                        AppStrings.tr(
                            "• По проводу iPhone: подключите USB-кабель и включите «Режим модема» (USB) на iPhone — магнитола автоматически создаст сетевой мост и примет поток CarPlay / AirPlay.",
                            "• Wired iPhone: plug in the USB cable and enable Personal Hotspot (USB) on iPhone — the head unit will bridge the network and accept CarPlay / AirPlay."
                        ),
                        AppStrings.tr(
                            "• По Wi-Fi: подключите iPhone к точке доступа магнитолы (или наоборот), откройте «Пункт управления» → «Повтор экрана» и выберите Smart Drive CarPlay.",
                            "• Wireless: connect iPhone to the head unit hotspot (or vice versa), open Control Center → Screen Mirroring and select Smart Drive CarPlay."
                        )
                    )
                    else -> listOf(
                        AppStrings.tr(
                            "• Подключите смартфон по USB-кабелю или по Wi-Fi + Bluetooth к магнитоле — встроенный ресивер автоматически определит Android Auto или Apple CarPlay.",
                            "• Connect your phone via USB cable or Wi-Fi + Bluetooth — the built-in receiver will automatically detect Android Auto or Apple CarPlay."
                        ),
                        AppStrings.tr(
                            "• Для беспроводного запуска нажмите «Точка доступа Wi-Fi» выше или убедитесь, что телефон и ГУ находятся в одной сети.",
                            "• For wireless connection, tap 'Wi-Fi Hotspot' above or ensure the phone and head unit are on the same network."
                        )
                    )
                }

                steps.forEach { step ->
                    Text(
                        text = step,
                        color = textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectionModeChip(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    bgCard: Color,
    borderCol: Color,
    textPrimary: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else bgCard,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else borderCol
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else textPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                color = if (selected) accent else textPrimary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ChannelStatusBadge(
    icon: ImageVector,
    label: String,
    value: String,
    isActive: Boolean,
    accent: Color,
    bgAlt: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) accent.copy(alpha = 0.14f) else bgAlt)
            .border(
                width = 1.dp,
                color = if (isActive) accent.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) accent else textSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Text(
            text = value,
            color = if (isActive) accent else textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
