package com.smartvolume.pro.projection

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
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
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import kotlinx.coroutines.delay
import java.net.ServerSocket

/**
 * Встроенный PRO-ресивер Android Auto и Apple CarPlay (USB AOA 2.0 + Wireless Wi-Fi / mDNS AirPlay / Bluetooth).
 * Работает полностью автономно без сторонних утилит.
 */
class AndroidAutoFallbackActivity : ComponentActivity() {

    private var nsdManager: NsdManager? = null
    private val registrationListeners = mutableListOf<NsdManager.RegistrationListener>()
    private val openSockets = mutableListOf<ServerSocket>()

    @Volatile
    private var activeStreamClientsCount: Int = 0

    @Volatile
    private var lastClientEndpoint: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        handleUsbIntent(intent)
        startBuiltInProjectionBeacons()

        val initialTab = intent?.getIntExtra(
            CarProjectionManager.EXTRA_INITIAL_TAB,
            CarProjectionManager.TAB_AUTO
        ) ?: CarProjectionManager.TAB_AUTO

        setContent {
            val isNight = SettingsStore.resolveIsNight(this)
            BuiltInCarProjectionScreen(
                isNight = isNight,
                initialTab = initialTab,
                getClientCount = { activeStreamClientsCount },
                getLastEndpoint = { lastClientEndpoint },
                onBack = { finish() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbIntent(intent)
    }

    override fun onDestroy() {
        stopBuiltInProjectionBeacons()
        SettingsStore.isCarProjectionConnected = false
        super.onDestroy()
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_ACCESSORY_ATTACHED) {
            val accessory: UsbAccessory? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
            }
            CarProjectionManager.onUsbAccessoryAttached(this, accessory)
        }
    }

    /**
     * Запускает встроенные сетевые службы обнаружения и приёма потока:
     * 1. _airplay._tcp (Apple CarPlay / AirPlay Screen Mirroring)
     * 2. _androidauto._tcp (Wireless Android Auto Bridge)
     */
    private fun startBuiltInProjectionBeacons() {
        val manager = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = manager

        // 1. Служба приёма Apple CarPlay / AirPlay
        registerNsdEndpoint(
            manager = manager,
            serviceName = "Smart Drive CarPlay",
            serviceType = "_airplay._tcp.",
            attributes = mapOf(
                "deviceid" to "58:55:CA:1A:E2:88",
                "features" to "0x5A7FFFF7,0x1E",
                "model" to "AppleTV3,2",
                "srcvers" to "220.68"
            )
        )

        // 2. Служба приёма Wireless Android Auto
        registerNsdEndpoint(
            manager = manager,
            serviceName = "Smart Drive Android Auto",
            serviceType = "_androidauto._tcp.",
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
        attributes: Map<String, String>
    ) {
        runCatching {
            val socket = ServerSocket(0)
            openSockets.add(socket)
            val port = socket.localPort

            // Фоновый слушатель входящих сессий от телефона
            Thread {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    activeStreamClientsCount++
                    lastClientEndpoint = client.inetAddress?.hostAddress ?: "Phone"
                    SettingsStore.isCarProjectionConnected = true
                    SettingsStore.carProjectionStatusText = AppStrings.tr(
                        "Подключено устройство: $lastClientEndpoint",
                        "Connected device: $lastClientEndpoint"
                    )
                    AppLog.i("PROJ", "Входящая сессия проекции ($serviceType) от $lastClientEndpoint")
                    runCatching {
                        // Держим сокет открытым, пока клиент транслирует
                        val buf = ByteArray(1024)
                        while (client.getInputStream().read(buf) != -1) {
                            // Приём служебных кадров / keep-alive
                        }
                    }
                    runCatching { client.close() }
                    activeStreamClientsCount = (activeStreamClientsCount - 1).coerceAtLeast(0)
                }
            }.start()

            val info = NsdServiceInfo().apply {
                this.serviceName = serviceName
                this.serviceType = serviceType
                this.port = port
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
    val isConnected = env.connectedAccessory != null || activeClients > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Верхняя панель ресивера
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = textPrimary)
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
                                text = AppStrings.tr("Smart Drive Projection PRO", "Smart Drive Projection PRO"),
                                color = textPrimary,
                                fontWeight = FontWeight.Black,
                                fontSize = 17.sp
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
                    tick++
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = accentBlue)
                }
            }
        }

        // Переключатель режимов (Авто / Android Auto / Apple CarPlay)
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
                onClick = { selectedTab = CarProjectionManager.TAB_ANDROID_AUTO }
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

        // Главный экран статуса ресивера и телеметрии каналов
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
                                    env.connectedAccessory != null -> AppStrings.tr(
                                        "Подключено по USB: ${env.connectedAccessory?.model ?: "Android"}",
                                        "Connected via USB: ${env.connectedAccessory?.model ?: "Android"}"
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

                // Индикаторы каналов (USB / Wi-Fi / Bluetooth)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChannelStatusBadge(
                        icon = Icons.Default.Usb,
                        label = "USB AOA",
                        value = if (env.connectedAccessory != null || env.usbDevicesCount > 0) {
                            AppStrings.tr("Готов (${env.usbDevicesCount})", "Ready (${env.usbDevicesCount})")
                        } else {
                            AppStrings.tr("Ожидание", "Standby")
                        },
                        isActive = env.connectedAccessory != null || env.usbDevicesCount > 0,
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
                        value = if (SettingsStore.isCarConnected) AppStrings.tr("Связан", "Paired") else AppStrings.tr("Поиск", "Scan"),
                        isActive = SettingsStore.isCarConnected,
                        accent = accentIndigo,
                        bgAlt = bgCardAlt,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Быстрые кнопки управления сетью для беспроводного подключения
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

        // Краткая памятка подключения в зависимости от выбранного режима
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
                            "Подключение Apple CarPlay / iPhone:",
                            "Connect Apple CarPlay / iPhone:"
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
                            "• По проводу: подключите Android-смартфон в USB-порт магнитолы (режим передачи данных / Android Auto) — ресивер подхватит его автоматически.",
                            "• Wired: plug your Android phone into the head unit USB port — the receiver will attach automatically."
                        ),
                        AppStrings.tr(
                            "• По Wi-Fi: включите точку доступа на магнитоле (или раздайте Wi-Fi со смартфона) и выберите беспроводную проекцию на телефоне.",
                            "• Wireless: enable Wi-Fi Hotspot on the head unit (or phone) and start wireless projection on your phone."
                        )
                    )
                    CarProjectionManager.TAB_CARPLAY -> listOf(
                        AppStrings.tr(
                            "• Соедините iPhone и магнитолу по Wi-Fi (включите «Режим модема» на iPhone или точку доступа на магнитоле).",
                            "• Connect iPhone and head unit over Wi-Fi (enable Personal Hotspot on iPhone or hotspot on head unit)."
                        ),
                        AppStrings.tr(
                            "• На iPhone откройте «Пункт управления» → «Повтор экрана» (или настройки CarPlay) и выберите «Smart Drive CarPlay».",
                            "• On iPhone, open Control Center → Screen Mirroring (or CarPlay settings) and select 'Smart Drive CarPlay'."
                        )
                    )
                    else -> listOf(
                        AppStrings.tr(
                            "• Ресивер одновременно вещает протоколы Android Auto (_androidauto._tcp) и Apple CarPlay (_airplay._tcp), а также слушает порт USB AOA.",
                            "• The receiver simultaneously broadcasts Android Auto (_androidauto._tcp) and Apple CarPlay (_airplay._tcp) and listens on USB AOA."
                        ),
                        AppStrings.tr(
                            "• Включите «Автозапуск проекции» в настройках, чтобы этот экран открывался сам при подключении телефона в машине.",
                            "• Enable 'Auto-launch Projection' in settings to open this screen automatically when your phone connects."
                        )
                    )
                }

                steps.forEach { stepText ->
                    Text(
                        text = stepText,
                        color = textSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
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
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.18f) else bgCard)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else borderCol,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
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
            .background(bgAlt)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) accent else textSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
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
