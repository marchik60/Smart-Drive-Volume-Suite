package com.smartvolume.pro.projection

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.network.HotspotController
import kotlinx.coroutines.delay
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket

class IphoneMirrorFallbackActivity : ComponentActivity() {

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var airplaySocket: ServerSocket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.load(this)
        startAirPlayDiscoveryBeacon()

        setContent {
            val isNight = SettingsStore.resolveIsNight(this)
            IphoneMirrorScreen(
                isNight = isNight,
                onBack = { finish() }
            )
        }
    }

    override fun onDestroy() {
        stopAirPlayDiscoveryBeacon()
        super.onDestroy()
    }

    /**
     * Регистрирует mDNS-маячок AirPlay (_airplay._tcp), чтобы iPhone в одной Wi-Fi сети
     * видел магнитолу в пункте «Повтор экрана» (Screen Mirroring).
     */
    private fun startAirPlayDiscoveryBeacon() {
        runCatching {
            val socket = ServerSocket(0)
            airplaySocket = socket
            val localPort = socket.localPort

            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "Smart Drive Car (AirPlay)"
                serviceType = "_airplay._tcp."
                port = localPort
                setAttribute("deviceid", "58:55:CA:1A:E2:88")
                setAttribute("features", "0x5A7FFFF7,0x1E")
                setAttribute("model", "AppleTV3,2")
                setAttribute("srcvers", "220.68")
            }

            val manager = getSystemService(Context.NSD_SERVICE) as? NsdManager
            nsdManager = manager

            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {
                    AppLog.i("AIRPLAY", "mDNS маячок AirPlay активен: ${info.serviceName}")
                }

                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                    AppLog.w("AIRPLAY", "Ошибка mDNS AirPlay ($errorCode)")
                }

                override fun onServiceUnregistered(info: NsdServiceInfo) {}
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            manager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            AppLog.w("AIRPLAY", "Не удалось запустить mDNS маячок: ${it.message}")
        }
    }

    private fun stopAirPlayDiscoveryBeacon() {
        runCatching {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        }
        registrationListener = null
        runCatching { airplaySocket?.close() }
        airplaySocket = null
    }
}

@Composable
private fun IphoneMirrorScreen(
    isNight: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            val env = CarProjectionManager.inspectEnvironment(context)
            if (env.airPlayReceiverPackage != null) {
                CarProjectionManager.connectIphoneMirror(context, isAuto = false)
                onBack()
                break
            }
            tick++
        }
    }

    val bgPrimary = if (isNight) Color(0xFF070D19) else Color(0xFFF1F5F9)
    val bgCard = if (isNight) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val bgCardAlt = if (isNight) Color(0xFF162033) else Color(0xFFF8FAFC)
    val borderCol = if (isNight) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val textPrimary = if (isNight) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isNight) Color(0xFFCBD5E1) else Color(0xFF475569)
    val accentBlue = if (isNight) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val accentGreen = if (isNight) Color(0xFF34D399) else Color(0xFF059669)
    val accentAmber = if (isNight) Color(0xFFFBBF24) else Color(0xFFD97706)

    val env = remember(tick) { CarProjectionManager.inspectEnvironment(context) }
    val localIp = remember(tick) { resolveLocalWifiIpAddress(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Верхняя панель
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
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentBlue.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Cast, contentDescription = null, tint = accentBlue)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = AppStrings.tr("Зеркало iPhone (AirPlay)", "iPhone Mirror (AirPlay)"),
                            color = textPrimary,
                            fontWeight = FontWeight.Black,
                            fontSize = 17.sp
                        )
                        Text(
                            text = AppStrings.tr(
                                "Альтернатива CarPlay для навигатора без MFi-чипа",
                                "CarPlay navigation alternative without MFi chip"
                            ),
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                IconButton(onClick = { tick++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = accentBlue)
                }
            }
        }

        // Статус сети и IP-адрес ГУ
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bgCard,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (env.isWifiOrHotspotReady) Icons.Default.CheckCircle else Icons.Default.Wifi,
                            contentDescription = null,
                            tint = if (env.isWifiOrHotspotReady) accentGreen else accentAmber
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (env.isWifiOrHotspotReady) {
                                    AppStrings.tr("Wi-Fi канал готов • IP ГУ: $localIp", "Wi-Fi Ready • HU IP: $localIp")
                                } else {
                                    AppStrings.tr("Включите Wi-Fi или точку доступа", "Enable Wi-Fi or Hotspot")
                                },
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = AppStrings.tr(
                                    "iPhone и магнитола должны быть в одной Wi-Fi сети",
                                    "iPhone and head unit must share the same Wi-Fi network"
                                ),
                                color = textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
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

        // Пошаговая инструкция подключения iPhone
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bgCard,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = AppStrings.tr("Как вывести навигатор с iPhone на экран:", "How to mirror iPhone navigation to screen:"),
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )

                MirrorStepRow(
                    step = "1",
                    text = AppStrings.tr(
                        "Включите «Режим модема» на iPhone и подключите к нему магнитолу по Wi-Fi (либо включите точку доступа на магнитоле).",
                        "Enable Personal Hotspot on iPhone and connect the head unit to it via Wi-Fi (or enable hotspot on HU)."
                    ),
                    bgAlt = bgCardAlt,
                    accent = accentBlue,
                    textPrimary = textPrimary
                )

                MirrorStepRow(
                    step = "2",
                    text = AppStrings.tr(
                        "Установите на магнитолу любой бесплатный AirPlay-приёмник (например, AirScreen или LetsView) — кнопка «Зеркало iPhone» будет запускать его в один клик.",
                        "Install any AirPlay receiver app on the head unit (e.g., AirScreen or LetsView) — the 'iPhone Mirror' button will auto-launch it."
                    ),
                    bgAlt = bgCardAlt,
                    accent = accentBlue,
                    textPrimary = textPrimary
                )

                MirrorStepRow(
                    step = "3",
                    text = AppStrings.tr(
                        "На iPhone смахните вниз «Пункт управления» → нажмите «Повтор экрана» (два прямоугольника) → выберите магнитолу и откройте Яндекс Навигатор / 2ГИС.",
                        "On iPhone, swipe down Control Center → tap Screen Mirroring → select the head unit and open your navigation app."
                    ),
                    bgAlt = bgCardAlt,
                    accent = accentBlue,
                    textPrimary = textPrimary
                )

                Spacer(Modifier.height(4.dp))

                Button(
                    onClick = {
                        val searchUri = Uri.parse("https://play.google.com/store/search?q=AirScreen+AirPlay&c=apps")
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, searchUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = AppStrings.tr("Установить AirScreen (AirPlay-приёмник)", "Install AirScreen (AirPlay Receiver)"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MirrorStepRow(
    step: String,
    text: String,
    bgAlt: Color,
    accent: Color,
    textPrimary: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgAlt)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(accent),
            contentAlignment = Alignment.Center
        ) {
            Text(text = step, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
        }
        Text(
            text = text,
            color = textPrimary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun resolveLocalWifiIpAddress(context: Context): String {
    runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val ipInt = wm?.connectionInfo?.ipAddress ?: 0
        if (ipInt != 0) {
            return String.format(
                "%d.%d.%d.%d",
                ipInt and 0xff,
                ipInt shr 8 and 0xff,
                ipInt shr 16 and 0xff,
                ipInt shr 24 and 0xff
            )
        }
    }
    runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "192.168.43.1"
        for (intf in interfaces) {
            for (addr in intf.inetAddresses) {
                if (!addr.isLoopbackAddress && addr is Inet4Address) {
                    return addr.hostAddress ?: "192.168.43.1"
                }
            }
        }
    }
    return "192.168.43.1"
}
