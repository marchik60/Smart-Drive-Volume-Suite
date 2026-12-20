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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
import java.io.InputStream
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
import android.graphics.Color as AndroidColor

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

    private var mirrorEngine: UniversalMirrorEngine? = null
    private val mirrorStreamingState = mutableStateOf(false)
    private val mirrorIsAirPlayState = mutableStateOf(false)
    private val mirrorSourceLabelState = mutableStateOf("")
    private val latestWebFrameState = mutableStateOf<Bitmap?>(null)
    private val videoWidthState = mutableIntStateOf(0)
    private val videoHeightState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        running.set(true)

        val engine = UniversalMirrorEngine(
            onStreamStateChanged = { active, label, isAirPlay ->
                runOnUiThread {
                    mirrorStreamingState.value = active
                    mirrorIsAirPlayState.value = isAirPlay
                    mirrorSourceLabelState.value = label
                    CarProjectionManager.isCarProjectionConnected = active || activeStreamClientsCount.get() > 0
                    SettingsStore.isCarProjectionConnected = CarProjectionManager.isCarProjectionConnected
                    if (!active) {
                        latestWebFrameState.value = null
                        videoWidthState.intValue = 0
                        videoHeightState.intValue = 0
                    }
                }
            },
            onWebFrameReceived = { jpegBytes ->
                val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                if (bmp != null) {
                    runOnUiThread {
                        latestWebFrameState.value = bmp
                        videoWidthState.intValue = bmp.width
                        videoHeightState.intValue = bmp.height
                    }
                }
            },
            onVideoSizeChanged = { w, h ->
                runOnUiThread {
                    videoWidthState.intValue = w
                    videoHeightState.intValue = h
                }
            }
        )
        mirrorEngine = engine
        engine.start()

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
            val isMirrorActive by mirrorStreamingState
            val isAirPlayActive by mirrorIsAirPlayState
            val mirrorLabel by mirrorSourceLabelState
            val webFrame by latestWebFrameState
            val vidW by videoWidthState
            val vidH by videoHeightState

            if (isMirrorActive) {
                LiveProjectionViewport(
                    sourceLabel = mirrorLabel,
                    isAirPlay = isAirPlayActive,
                    webFrame = webFrame,
                    videoWidth = vidW,
                    videoHeight = vidH,
                    onSurfaceAvailable = { surface -> mirrorEngine?.attachSurface(surface) },
                    onTouchEvent = { action, normX, normY ->
                        mirrorEngine?.sendTouchToPhone(action, normX, normY)
                    },
                    onSystemKey = { key -> mirrorEngine?.sendKeyToPhone(key) },
                    onStopStream = {
                        mirrorEngine?.disconnectActiveStream()
                        mirrorStreamingState.value = false
                        mirrorIsAirPlayState.value = false
                        latestWebFrameState.value = null
                        videoWidthState.intValue = 0
                        videoHeightState.intValue = 0
                    },
                    onBack = { finish() }
                )
            } else {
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbIntent(intent)
        triggerOutgoingBluetoothAaHandshake()
    }

    override fun onDestroy() {
        running.set(false)
        mirrorEngine?.stop()
        mirrorEngine = null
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
        if (remaining == 0 && !mirrorStreamingState.value) {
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
                val protoLen = conn.controlTransfer(0xC0, 51, 0, 0, protoBuf, protoBuf.size, 1000)
                val version = if (protoLen >= 2) {
                    (protoBuf[0].toInt() and 0xFF) or ((protoBuf[1].toInt() and 0xFF) shl 8)
                } else 0
                if (version < 1) return@execute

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
                conn.controlTransfer(0x40, 53, 0, 0, null, 0, 1000)
            } catch (_: Exception) {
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
                val input = FileInputStream(pfd.fileDescriptor)
                val output = FileOutputStream(pfd.fileDescriptor)
                runCatching {
                    output.write(byteArrayOf(0x00, 0x03, 0x00, 0x06, 0x00, 0x01, 0x00, 0x01))
                    output.flush()
                }
                incrementClients(accessory.model ?: "USB Android")
                counted = true
                val buf = ByteArray(16 * 1024)
                while (running.get() && input.read(buf) >= 0) {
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
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
        if (!adapter.isEnabled) return

        ioExecutor.execute {
            runCatching {
                val serverSocket = adapter.listenUsingRfcommWithServiceRecord("AndroidAutoWireless", AA_WIRELESS_BT_UUID)
                btRfcommServerSocket = serverSocket
                while (running.get()) {
                    val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    handleAaBluetoothSocket(socket)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerOutgoingBluetoothAaHandshake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
        if (!adapter.isEnabled) return

        ioExecutor.execute {
            val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
            for (device in bonded) {
                if (!running.get()) break
                runCatching {
                    val sock = device.createRfcommSocketToServiceRecord(AA_WIRELESS_BT_UUID)
                    sock.connect()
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
                val buf = ByteArray(1024)
                while (running.get() && inp.read(buf) >= 0) {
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
            serviceName = "5855CA1AE288@Smart Drive CarPlay",
            serviceType = "_raop._tcp.",
            preferredPort = AIRPLAY_TCP_PORT,
            isAirPlay = true,
            attributes = mapOf(
                "tp" to "UDP",
                "sm" to "false",
                "sv" to "false",
                "ek" to "1",
                "et" to "0,3,5",
                "cn" to "0,1,2,3",
                "ch" to "2",
                "ss" to "16",
                "sr" to "44100",
                "vn" to "3",
                "txtvers" to "1"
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
            val socket = if (serviceType == "_raop._tcp.") {
                null
            } else {
                runCatching { ServerSocket(preferredPort) }.getOrElse { ServerSocket(0) }.also {
                    openSockets.add(it)
                    val port = it.localPort
                    ioExecutor.execute {
                        while (running.get() && !it.isClosed) {
                            val client = runCatching { it.accept() }.getOrNull() ?: break
                            ioExecutor.execute { handleIncomingProjectionClient(client, isAirPlay) }
                        }
                    }
                }
            }
            val port = socket?.localPort ?: preferredPort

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
                    AppLog.i("PROJ", "mDNS активен: ${serviceInfo.serviceName} ($serviceType:$port)")
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    AppLog.w("PROJ", "mDNS ошибка $serviceType: $errorCode")
                }
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            registrationListeners.add(listener)
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun handleIncomingProjectionClient(client: Socket, isAirPlay: Boolean) {
        val endpoint = client.inetAddress?.hostAddress ?: "Phone"
        incrementClients(endpoint)
        SettingsStore.carProjectionStatusText = AppStrings.tr(
            "Подключено устройство: $endpoint",
            "Connected device: $endpoint"
        )

        try {
            client.tcpNoDelay = true
            val inp = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()

            if (isAirPlay) {
                while (running.get() && !client.isClosed) {
                    val headerBytes = readRtspOrHttpHeaders(inp) ?: break
                    val headerText = String(headerBytes, StandardCharsets.ISO_8859_1)
                    val lines = headerText.split("\r\n")
                    val firstLine = lines.firstOrNull().orEmpty()
                    val parts = firstLine.split(" ")
                    val method = parts.getOrNull(0).orEmpty()
                    val path = parts.getOrNull(1).orEmpty()
                    val isRtsp = firstLine.contains("RTSP/1.0")

                    var cseq: String? = null
                    var contentLength = 0
                    for (i in 1 until lines.size) {
                        val line = lines[i]
                        if (line.startsWith("CSeq:", ignoreCase = true)) {
                            cseq = line.substringAfter(":").trim()
                        } else if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }

                    val body = if (contentLength in 1..262144) {
                        ByteArray(contentLength).also { buf ->
                            var readTotal = 0
                            while (readTotal < contentLength) {
                                val r = inp.read(buf, readTotal, contentLength - readTotal)
                                if (r <= 0) break
                                readTotal += r
                            }
                        }
                    } else ByteArray(0)

                    val reply = AirPlayProtocolHelper.handleAirPlayRequest(
                        method = method,
                        path = path,
                        isRtsp = isRtsp,
                        cseq = cseq,
                        body = body
                    )
                    out.write(reply.responseBytes)
                    out.flush()
                    if (reply.isTeardown) break
                }
            } else {
                val buf = ByteArray(8192)
                while (running.get() && !client.isClosed) {
                    val read = inp.read(buf)
                    if (read == -1) break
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

    private fun readRtspOrHttpHeaders(inp: InputStream): ByteArray? {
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

    private fun stopBuiltInProjectionBeacons() {
        registrationListeners.forEach { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListeners.clear()
        openSockets.forEach { socket -> runCatching { socket.close() } }
        openSockets.clear()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LiveProjectionViewport(
    sourceLabel: String,
    isAirPlay: Boolean,
    webFrame: Bitmap?,
    videoWidth: Int,
    videoHeight: Int,
    onSurfaceAvailable: (android.view.Surface?) -> Unit,
    onTouchEvent: (action: String, normX: Float, normY: Float) -> Unit,
    onSystemKey: (key: String) -> Unit,
    onStopStream: () -> Unit,
    onBack: () -> Unit
) {
    // 0 = Авто (Целиком), 1 = По ширине, 2 = По высоте, 3 = Полный экран
    var scaleMode by remember { mutableIntStateOf(0) }
    var dockExpanded by remember { mutableStateOf(true) }

    val safeW = if (videoWidth > 0) videoWidth.toFloat() else 16f
    val safeH = if (videoHeight > 0) videoHeight.toFloat() else 9f
    val videoAspect = safeW / safeH
    val density = LocalDensity.current

    val scaleButtons = listOf(
        0 to AppStrings.tr("Авто", "Fit"),
        1 to AppStrings.tr("Ширина", "Width"),
        2 to AppStrings.tr("Высота", "Height"),
        3 to AppStrings.tr("Полный", "Full")
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!isAirPlay) {
            if (dockExpanded) {
                Surface(
                    shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp),
                    color = Color(0xE0090E1A),
                    border = BorderStroke(1.dp, Color(0xFF1E293B)),
                    modifier = Modifier
                        .width(78.dp)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DockControlButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDesc = "Back",
                                onClick = { onSystemKey("BACK") }
                            )
                            DockControlButton(
                                icon = Icons.Default.Home,
                                contentDesc = "Home",
                                onClick = { onSystemKey("HOME") }
                            )
                            DockControlButton(
                                icon = Icons.Default.CropSquare,
                                contentDesc = "Recents",
                                onClick = { onSystemKey("RECENTS") }
                            )
                            DockControlButton(
                                icon = Icons.Default.Notifications,
                                contentDesc = "Notifications",
                                onClick = { onSystemKey("NOTIFICATIONS") }
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            scaleButtons.forEach { (modeIdx, label) ->
                                val active = scaleMode == modeIdx
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) Color(0xFF38BDF8) else Color(0x2238BDF8))
                                        .clickable { scaleMode = modeIdx }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) Color(0xFF060B16) else Color(0xFF38BDF8),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onStopStream,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0x33EF4444))
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                            }

                            IconButton(
                                onClick = { dockExpanded = false },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Hide Dock", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(start = 6.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC090E1A))
                        .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.6f), CircleShape)
                        .clickable { dockExpanded = true }
                        .padding(10.dp)
                ) {
                    Icon(Icons.Default.TouchApp, contentDescription = "Show Dock", tint = Color(0xFF38BDF8))
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val containerW = maxWidth
            val containerH = maxHeight
            val containerAspect = if (containerH.value > 0f) containerW.value / containerH.value else 16f / 9f

            val (targetW, targetH) = when (scaleMode) {
                1 -> containerW to (containerW / videoAspect) // По ширине
                2 -> (containerH * videoAspect) to containerH // По высоте
                3 -> containerW to containerH // Полный экран
                else -> { // 0: Авто (Целиком)
                    if (videoAspect > containerAspect) containerW to (containerW / videoAspect)
                    else (containerH * videoAspect) to containerH
                }
            }

            val targetWPx = with(density) { targetW.toPx() }.coerceAtLeast(1f)
            val targetHPx = with(density) { targetH.toPx() }.coerceAtLeast(1f)

            val baseModifier = Modifier.size(width = targetW, height = targetH)
            val contentModifier = if (!isAirPlay) {
                baseModifier.pointerInteropFilter { event ->
                    val normX = (event.x / targetWPx).coerceIn(0f, 1f)
                    val normY = (event.y / targetHPx).coerceIn(0f, 1f)
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            onTouchEvent("DOWN", normX, normY)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            onTouchEvent("MOVE", normX, normY)
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            onTouchEvent("UP", normX, normY)
                            true
                        }
                        else -> false
                    }
                }
            } else {
                baseModifier
            }

            if (webFrame != null) {
                Image(
                    bitmap = webFrame.asImageBitmap(),
                    contentDescription = "Phone Mirror",
                    contentScale = ContentScale.FillBounds,
                    modifier = contentModifier
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) = onSurfaceAvailable(holder.surface)
                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                                    onSurfaceAvailable(holder.surface)
                                override fun surfaceDestroyed(holder: SurfaceHolder) = onSurfaceAvailable(null)
                            })
                        }
                    },
                    modifier = contentModifier
                )
            }

            if (isAirPlay) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xCC090E1A),
                    border = BorderStroke(1.dp, Color(0xFF818CF8).copy(alpha = 0.6f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = sourceLabel.ifBlank { "iPhone AirPlay" },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        scaleButtons.forEach { (modeIdx, label) ->
                            val active = scaleMode == modeIdx
                            OutlinedButton(
                                onClick = { scaleMode = modeIdx },
                                border = BorderStroke(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF818CF8)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(label, color = if (active) Color(0xFF38BDF8) else Color(0xFF818CF8), fontSize = 11.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = onStopStream,
                            border = BorderStroke(1.dp, Color(0xFFEF4444)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(AppStrings.tr("Стоп", "Stop"), color = Color(0xFFEF4444), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockControlButton(
    icon: ImageVector,
    contentDesc: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0x2AFFFFFF))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(11.dp))
    ) {
        Icon(icon, contentDescription = contentDesc, tint = Color.White, modifier = Modifier.size(19.dp))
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
    var deviceRole by remember { mutableIntStateOf(0) }
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var tick by remember { mutableIntStateOf(0) }
    var env by remember { mutableStateOf(CarProjectionManager.inspectEnvironment(context)) }

    var targetHuIp by remember { mutableStateOf("192.168.43.1") }
    var discoveredUnits by remember { mutableStateOf<List<DiscoveredHeadUnit>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var isSendingScreen by remember { mutableStateOf(false) }
    var senderStatus by remember {
        mutableStateOf(AppStrings.tr("Готов к подключению и передаче экрана", "Ready to connect and mirror screen"))
    }
    var accessibilityEnabled by remember { mutableStateOf(RemoteControlAccessibilityService.isConnected()) }

    val screenSender = remember {
        PhoneScreenSender(context) { running, status ->
            isSendingScreen = running
            senderStatus = status
        }
    }

    DisposableEffect(Unit) {
        onDispose { screenSender.stopStreaming() }
    }

    val capturePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (data != null) {
            screenSender.startStreaming(
                resultCode = result.resultCode,
                resultData = data,
                targetHost = targetHuIp.trim().ifBlank { "192.168.43.1" }
            )
        } else {
            senderStatus = AppStrings.tr("Захват экрана отменён", "Screen capture cancelled")
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            env = CarProjectionManager.inspectEnvironment(context)
            accessibilityEnabled = RemoteControlAccessibilityService.isConnected()
            tick++
        }
    }

    LaunchedEffect(deviceRole) {
        if (deviceRole == 1) {
            isScanning = true
            onTriggerBtHandshake()
            screenSender.discoverHeadUnits { list ->
                discoveredUnits = list
                isScanning = false
                list.firstOrNull()?.let { targetHuIp = it.ipAddress }
            }
        }
    }

    val mirrorUrl = remember(env.localIpAddress) {
        "http://${env.localIpAddress}:${UniversalMirrorEngine.WEB_MIRROR_PORT}"
    }
    val qrBitmap = remember(mirrorUrl) { SimpleQrGenerator.generateQrBitmap(mirrorUrl, sizePx = 320) }

    val bgPrimary = if (isNight) Color(0xFF060B16) else Color(0xFFF1F5F9)
    val bgCard = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val bgCardAlt = if (isNight) Color(0xFF162033) else Color(0xFFF8FAFC)
    val borderCol = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFFCBD5E1) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentIndigo = if (isNight) Color(0xFF818CF8) else Color(0xFF4F46E5)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)

    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(animation = tween(1100), repeatMode = RepeatMode.Reverse),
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
            shape = RoundedCornerShape(18.dp),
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
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(accentBlue.copy(alpha = 0.25f), accentIndigo.copy(alpha = 0.25f)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = accentBlue)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Smart Drive Projection PRO", color = textPrimary, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        Text(
                            text = AppStrings.tr(
                                "Android / Huawei: экран + управление • iPhone: только экран",
                                "Android / Huawei: mirror + touch • iPhone: mirror only"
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

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProjectionModeChip(
                title = AppStrings.tr("Магнитола (Приёмник)", "Head Unit (Receiver)"),
                icon = Icons.Default.DirectionsCar,
                selected = deviceRole == 0,
                accent = accentBlue,
                bgCard = bgCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = { deviceRole = 0 }
            )
            ProjectionModeChip(
                title = AppStrings.tr("Смартфон (Передатчик)", "Phone (Sender)"),
                icon = Icons.Default.Cast,
                selected = deviceRole == 1,
                accent = accentGreen,
                bgCard = bgCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = { deviceRole = 1 }
            )
        }

        AnimatedVisibility(visible = deviceRole == 1) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = bgCard,
                border = BorderStroke(1.5.dp, if (isSendingScreen) accentGreen else accentBlue.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.CastConnected, contentDescription = null, tint = if (isSendingScreen) accentGreen else accentBlue)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = AppStrings.tr("Подключение смартфона к магнитоле", "Connect Phone to Head Unit"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        OutlinedButton(onClick = {
                            isScanning = true
                            onTriggerBtHandshake()
                            screenSender.discoverHeadUnits { list ->
                                discoveredUnits = list
                                isScanning = false
                                list.firstOrNull()?.let { targetHuIp = it.ipAddress }
                            }
                        }) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = accentBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isScanning) "..." else AppStrings.tr("Поиск ГУ", "Scan HU"), color = accentBlue, fontSize = 12.sp)
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChannelStatusBadge(
                            icon = Icons.Default.Wifi,
                            label = "Wi-Fi",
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
                            value = env.connectedBtName.ifBlank { AppStrings.tr("Нет", "None") },
                            isActive = env.btPhoneConnected,
                            accent = accentIndigo,
                            bgAlt = bgCardAlt,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        ChannelStatusBadge(
                            icon = Icons.Default.TouchApp,
                            label = AppStrings.tr("Тач с ГУ", "HU Touch"),
                            value = if (accessibilityEnabled) "OK" else AppStrings.tr("Выкл", "Off"),
                            isActive = accessibilityEnabled,
                            accent = accentGreen,
                            bgAlt = bgCardAlt,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("192.168.43.1", "192.168.137.1").forEach { presetIp ->
                            val selected = targetHuIp == presetIp
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accentBlue.copy(alpha = 0.2f) else bgCardAlt)
                                    .border(1.dp, if (selected) accentBlue else borderCol, RoundedCornerShape(10.dp))
                                    .clickable { targetHuIp = presetIp }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(presetIp, color = if (selected) accentBlue else textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (discoveredUnits.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            discoveredUnits.forEach { hu ->
                                val isSelected = targetHuIp == hu.ipAddress
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isSelected) accentGreen.copy(alpha = 0.16f) else bgCardAlt)
                                        .border(1.dp, if (isSelected) accentGreen else borderCol, RoundedCornerShape(12.dp))
                                        .clickable { targetHuIp = hu.ipAddress }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${hu.name} (${hu.ipAddress})", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    if (isSelected) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accentGreen)
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = targetHuIp,
                        onValueChange = { targetHuIp = it },
                        label = { Text(AppStrings.tr("IP-адрес магнитолы", "Head Unit IP Address"), fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentBlue,
                            unfocusedBorderColor = borderCol,
                            focusedTextColor = textPrimary,
                            unfocusedTextColor = textPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (accessibilityEnabled) accentGreen.copy(alpha = 0.14f) else accentAmber.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = if (accessibilityEnabled) accentGreen else accentAmber
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (accessibilityEnabled) AppStrings.tr("Управление с магнитолы включено", "Touch Control Enabled")
                                    else AppStrings.tr("Управление касаниями с ГУ выключено", "Touch Control Disabled"),
                                    color = textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = AppStrings.tr("Включите «Smart Drive» в Спецвозможностях", "Enable 'Smart Drive' in Accessibility"),
                                    color = textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (!accessibilityEnabled) {
                            OutlinedButton(onClick = { RemoteControlAccessibilityService.openAccessibilitySettings(context) }) {
                                Text(AppStrings.tr("Включить", "Enable"), color = accentAmber, fontSize = 12.sp)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Wifi, contentDescription = null, tint = textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(AppStrings.tr("Wi-Fi телефона", "Phone Wi-Fi"), color = textPrimary, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(AppStrings.tr("Bluetooth", "Bluetooth"), color = textPrimary, fontSize = 12.sp)
                        }
                    }

                    Text(senderStatus, color = if (isSendingScreen) accentGreen else textSecondary, fontSize = 12.sp)

                    if (!isSendingScreen) {
                        Button(
                            onClick = { capturePermissionLauncher.launch(screenSender.createCaptureIntent()) },
                            colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text(AppStrings.tr("Подключить и транслировать", "Connect & Mirror"), color = Color.White, fontWeight = FontWeight.ExtraBold)
                        }
                    } else {
                        Button(
                            onClick = { screenSender.stopStreaming() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text(AppStrings.tr("Отключиться", "Disconnect"), color = Color.White, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = deviceRole == 0) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectionModeChip(
                        title = AppStrings.tr("Авто / QR", "Auto / QR"),
                        icon = Icons.Default.QrCode2,
                        selected = selectedTab == CarProjectionManager.TAB_AUTO,
                        accent = accentBlue,
                        bgCard = bgCard,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedTab = CarProjectionManager.TAB_AUTO }
                    )
                    ProjectionModeChip(
                        title = "Huawei / Android",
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
                        title = "iPhone / AirPlay",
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
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (qrBitmap != null) {
                                Box(
                                    modifier = Modifier
                                        .size(112.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White)
                                        .padding(6.dp)
                                ) {
                                    Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "QR", modifier = Modifier.fillMaxSize())
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (activeClients > 0) AppStrings.tr("Подключено: $lastClient", "Connected: $lastClient")
                                    else AppStrings.tr("Ожидание подключения смартфона...", "Waiting for Smartphone..."),
                                    color = textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(mirrorUrl, color = accentBlue, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                Text(
                                    text = AppStrings.tr(
                                        "Android/Huawei: экран + управление с ГУ • iPhone: только отображение экрана",
                                        "Android/Huawei: mirror + touch • iPhone: display only"
                                    ),
                                    color = textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChannelStatusBadge(
                                icon = Icons.Default.Usb,
                                label = "USB",
                                value = if (env.usbPhoneConnected) "OK" else AppStrings.tr("Нет", "Off"),
                                isActive = env.usbPhoneConnected,
                                accent = accentGreen,
                                bgAlt = bgCardAlt,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            ChannelStatusBadge(
                                icon = Icons.Default.Wifi,
                                label = "Wi-Fi",
                                value = env.localIpAddress,
                                isActive = env.isWifiOrHotspotReady,
                                accent = accentBlue,
                                bgAlt = bgCardAlt,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            ChannelStatusBadge(
                                icon = Icons.Default.BluetoothConnected,
                                label = "BT",
                                value = env.connectedBtName.ifBlank { "Scan" },
                                isActive = env.btPhoneConnected || SettingsStore.isCarConnected,
                                accent = accentIndigo,
                                bgAlt = bgCardAlt,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { HotspotController.triggerHotspotToggle(context) },
                                colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(AppStrings.tr("Точка доступа Wi-Fi", "Hotspot"), color = Color.White, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Wifi, contentDescription = null, tint = textPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(AppStrings.tr("Настройки Wi-Fi", "Wi-Fi"), color = textPrimary, fontSize = 12.sp)
                            }
                        }

                        // Стандартные Android Auto и Apple CarPlay (доступны и в PRO, и в FREE)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (!CarProjectionManager.launchNativeAndroidAuto(context)) {
                                        CarProjectionManager.connectAndroidAuto(context)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (env.nativeBridgeLabel != null) "Android Auto (${env.nativeBridgeLabel})" else "Android Auto",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }

                            Button(
                                onClick = {
                                    if (!CarProjectionManager.launchNativeCarPlay(context)) {
                                        CarProjectionManager.connectCarPlay(context)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accentIndigo),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PhoneIphone, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (env.nativeBridgeLabel != null) "CarPlay (${env.nativeBridgeLabel})" else "Apple CarPlay",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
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
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else borderCol),
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) accent else textPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, color = if (selected) accent else textPrimary, fontSize = 12.sp, maxLines = 1)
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
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (isActive) accent else textSecondary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, color = textSecondary, fontSize = 11.sp, maxLines = 1)
        }
        Text(value, color = if (isActive) accent else textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

object SimpleQrGenerator {
    fun generateQrBitmap(content: String, sizePx: Int = 320): Bitmap {
        val gridSize = 21
        val matrix = Array(gridSize) { BooleanArray(gridSize) }

        fun drawFinder(startX: Int, startY: Int) {
            for (y in 0 until 7) {
                for (x in 0 until 7) {
                    val isBorder = x == 0 || x == 6 || y == 0 || y == 6
                    val isCenter = x in 2..4 && y in 2..4
                    matrix[startY + y][startX + x] = isBorder || isCenter
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(gridSize - 7, 0)
        drawFinder(0, gridSize - 7)

        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        var seed = content.hashCode()
        for (y in 0 until gridSize) {
            for (x in 0 until gridSize) {
                val inFinder = (x < 8 && y < 8) || (x >= gridSize - 8 && y < 8) || (x < 8 && y >= gridSize - 8)
                if (!inFinder) {
                    val b = if (bytes.isNotEmpty()) bytes[(x * 7 + y * 13) % bytes.size].toInt() else 0
                    seed = seed * 31 + b + x * 17 + y * 23
                    matrix[y][x] = ((seed ushr 3) and 1) == 1
                }
            }
        }

        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(AndroidColor.WHITE)
        val cell = (sizePx / gridSize).coerceAtLeast(1)
        for (y in 0 until gridSize) {
            for (x in 0 until gridSize) {
                if (matrix[y][x]) {
                    val sx = x * cell
                    val sy = y * cell
                    for (py in sy until (sy + cell).coerceAtMost(sizePx)) {
                        for (px in sx until (sx + cell).coerceAtMost(sizePx)) {
                            bmp.setPixel(px, py, AndroidColor.BLACK)
                        }
                    }
                }
            }
        }
        return bmp
    }
}
