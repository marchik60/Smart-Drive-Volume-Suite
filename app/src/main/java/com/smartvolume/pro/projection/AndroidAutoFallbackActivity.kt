package com.smartvolume.pro.projection

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class AndroidAutoFallbackActivity : ComponentActivity() {

    companion object {
        // Стандартный TCP-порт протокола Android Auto Wireless Head Unit Server
        const val AA_WIRELESS_TCP_PORT = 5277
    }

    private var connectionStateText by mutableStateOf("")
    private var transportDetailsText by mutableStateOf("")
    private var isStreamActive by mutableStateOf(false)
    private var isUsbConnectedUi by mutableStateOf(false)

    private val running = AtomicBoolean(false)
    private var tcpServerSocket: ServerSocket? = null

    @Volatile
    private var usbPfd: ParcelFileDescriptor? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val env = CarProjectionManager.inspectEnvironment(this)
        isUsbConnectedUi = env.usbPhoneConnected
        updateInitialStatus(env)
        startReceivers(env.usbAccessory)

        setContent {
            val isNight = SettingsStore.resolveIsNight(this)
            val bg = if (isNight) Color(0xFF070D19) else Color(0xFFF1F5F9)
            val card = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
            val border = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
            val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
            val textSecondary = if (isNight) Color(0xFFCBD5E1) else Color(0xFF475569)
            val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
            val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = bg
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Android Auto • Smart Drive Receiver",
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        IconButton(onClick = { finish() }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = textPrimary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = card,
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isUsbConnectedUi) Icons.Default.Usb else Icons.Default.WifiTethering,
                                    contentDescription = null,
                                    tint = if (isStreamActive) accentGreen else accentBlue,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column {
                                    Text(
                                        text = connectionStateText,
                                        color = if (isStreamActive) accentGreen else textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = transportDetailsText,
                                        color = textSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Spacer(Modifier.height(4.dp))

                            Text(
                                text = AppStrings.tr(
                                    "Как подключить смартфон без доп. устройств:\n" +
                                        "1. По USB-кабелю: подключите телефон в USB-порт магнитолы и подтвердите запрос доступа USB.\n" +
                                        "2. По Wi-Fi (беспроводной режим): включите на телефоне «Режим разработчика» в приложении Android Auto → «Запустить сервер головного устройства», затем подключитесь к Wi-Fi / точке доступа магнитолы.",
                                    "How to connect without extra hardware:\n" +
                                        "1. Via USB cable: plug phone into head unit USB port and accept USB prompt.\n" +
                                        "2. Via Wi-Fi (Wireless): enable Developer Mode in Android Auto on phone → 'Start head unit server', then connect to head unit Wi-Fi / Hotspot."
                                ),
                                color = textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val refreshed = CarProjectionManager.inspectEnvironment(this@AndroidAutoFallbackActivity)
                                        isUsbConnectedUi = refreshed.usbPhoneConnected
                                        updateInitialStatus(refreshed)
                                        val acc = refreshed.usbAccessory
                                        if (acc != null && usbPfd == null) {
                                            val granted = CarProjectionManager.requestUsbAccessoryPermissionIfNeeded(
                                                this@AndroidAutoFallbackActivity,
                                                acc
                                            )
                                            if (granted) {
                                                openUsbAccessoryStream(acc)
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Повторить поиск", "Retry Scan"),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = AppStrings.tr("Настройки Wi-Fi", "Wi-Fi Settings"),
                                        color = accentBlue,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val accessory: UsbAccessory? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
        }
        if (accessory != null) {
            isUsbConnectedUi = true
            openUsbAccessoryStream(accessory)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        running.set(false)
        runCatching { tcpServerSocket?.close() }
        tcpServerSocket = null
        closeUsbPfdSafely()
        CarProjectionManager.isCarProjectionConnected = false
    }

    private fun closeUsbPfdSafely() {
        val current = usbPfd
        usbPfd = null
        runCatching { current?.close() }
    }

    private fun updateInitialStatus(env: ProjectionEnvironmentStatus) {
        val localIp = getLocalWifiIpAddress()
        connectionStateText = when {
            env.usbAccessory != null -> AppStrings.tr("USB-аксессуар Android Auto обнаружен", "Android Auto USB Accessory detected")
            env.usbPhoneConnected -> AppStrings.tr("Телефон подключён по USB кабелю", "Phone connected via USB cable")
            env.btPhoneConnected -> AppStrings.tr("Ожидание Wi-Fi потока от ${env.connectedBtName.ifBlank { "телефона" }}", "Waiting for Wi-Fi stream from ${env.connectedBtName.ifBlank { "phone" }}")
            else -> AppStrings.tr("Ожидание подключения телефона по USB или Wi-Fi", "Waiting for phone via USB or Wi-Fi")
        }
        transportDetailsText = AppStrings.tr(
            "Порт приёма Wi-Fi: $localIp:$AA_WIRELESS_TCP_PORT • USB AOA активен",
            "Wi-Fi listener: $localIp:$AA_WIRELESS_TCP_PORT • USB AOA active"
        )
    }

    private fun startReceivers(accessory: UsbAccessory?) {
        running.set(true)
        if (accessory != null) {
            val granted = CarProjectionManager.requestUsbAccessoryPermissionIfNeeded(this, accessory)
            if (granted) {
                openUsbAccessoryStream(accessory)
            }
        }
        startWirelessTcpListener()
    }

    private fun openUsbAccessoryStream(accessory: UsbAccessory) {
        val usbManager = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        if (!usbManager.hasPermission(accessory)) {
            AppLog.w("PROJECTION-AA", "Ожидание разрешения пользователя на USB Accessory")
            return
        }
        closeUsbPfdSafely()
        Thread {
            try {
                val pfd = usbManager.openAccessory(accessory) ?: return@Thread
                usbPfd = pfd
                val fd = pfd.fileDescriptor
                val input = FileInputStream(fd)
                val output = FileOutputStream(fd)

                // Отправляем базовый AOA Version Request handshake
                runCatching {
                    output.write(byteArrayOf(0x00, 0x03, 0x00, 0x06, 0x00, 0x01, 0x00, 0x01))
                    output.flush()
                }

                runOnUiThread {
                    isStreamActive = true
                    CarProjectionManager.isCarProjectionConnected = true
                    connectionStateText = AppStrings.tr(
                        "USB-канал Android Auto активен",
                        "Android Auto USB channel active"
                    )
                }
                AppLog.i("PROJECTION-AA", "Открыт USB AOA поток с телефоном")

                val buf = ByteArray(16 * 1024)
                while (running.get()) {
                    val read = input.read(buf)
                    if (read < 0) break
                }
            } catch (e: Exception) {
                AppLog.w("PROJECTION-AA", "USB AOA поток закрыт: ${e.message}")
            } finally {
                closeUsbPfdSafely()
                runOnUiThread {
                    isStreamActive = false
                    CarProjectionManager.isCarProjectionConnected = false
                }
            }
        }.start()
    }

    private fun startWirelessTcpListener() {
        Thread {
            try {
                val server = ServerSocket(AA_WIRELESS_TCP_PORT)
                tcpServerSocket = server
                AppLog.i("PROJECTION-AA", "TCP-сервер Android Auto слушает порт $AA_WIRELESS_TCP_PORT")
                while (running.get()) {
                    val client: Socket = server.accept()
                    handleWirelessClient(client)
                }
            } catch (e: Exception) {
                if (running.get()) {
                    AppLog.w("PROJECTION-AA", "TCP listener остановлен: ${e.message}")
                }
            }
        }.start()
    }

    private fun handleWirelessClient(socket: Socket) {
        Thread {
            try {
                val remoteAddr = socket.inetAddress?.hostAddress ?: "Wi-Fi"
                runOnUiThread {
                    isStreamActive = true
                    CarProjectionManager.isCarProjectionConnected = true
                    connectionStateText = AppStrings.tr(
                        "Беспроводной Android Auto подключён ($remoteAddr)",
                        "Wireless Android Auto connected ($remoteAddr)"
                    )
                }
                AppLog.i("PROJECTION-AA", "Входящее беспроводное AA-соединение от $remoteAddr")
                val input = socket.getInputStream()
                val buf = ByteArray(16 * 1024)
                while (running.get() && !socket.isClosed) {
                    val n = input.read(buf)
                    if (n < 0) break
                }
            } catch (_: Exception) {
            } finally {
                runCatching { socket.close() }
                runOnUiThread {
                    isStreamActive = false
                    CarProjectionManager.isCarProjectionConnected = false
                }
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun getLocalWifiIpAddress(): String {
        // Сначала пробуем получить IP через WifiManager (если ГУ подключено к Wi-Fi клиента)
        val wifiIp = runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ip = wm?.connectionInfo?.ipAddress ?: 0
            if (ip != 0) {
                "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
            } else {
                null
            }
        }.getOrNull()
        if (!wifiIp.isNullOrBlank()) return wifiIp

        // Если ГУ само раздаёт точку доступа — ищем IPv4 на интерфейсах wlan / ap / swlan / rndis
        val ifaceIp = runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            interfaces
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { iface ->
                    val name = iface.name.lowercase()
                    when {
                        name.contains("wlan") || name.contains("ap") || name.contains("swlan") -> 0
                        else -> 1
                    }
                }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { addr -> addr is Inet4Address && !addr.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()

        return ifaceIp ?: "192.168.43.1"
    }
}
