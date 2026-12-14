package com.smartvolume.pro.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.smartvolume.pro.data.AppLog
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.ThemeMode
import com.smartvolume.pro.data.TripRepository
import com.smartvolume.pro.network.HotspotController
import com.smartvolume.pro.projection.CarProjectionManager
import com.smartvolume.pro.projection.CarProjectionMode
import com.smartvolume.pro.service.SmartDriveService
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class MainTab(val idx: Int) {
    DASHBOARD(0),
    OVERLAY(1),
    VOICE_AI(2),
    TRIPS(3),
    SETTINGS(4)
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var uiRevision by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        SettingsStore.load(context)
        TripRepository.init(context)
        CarProjectionManager.ensurePrefsLoaded(context)
        CarProjectionManager.refreshStatusSummary(context)
        startSmartDriveService(context)
        while (true) {
            delay(1500L)
            CarProjectionManager.refreshStatusSummary(context)
            uiRevision++
        }
    }

    val isNight = remember(uiRevision, SettingsStore.themeMode) {
        SettingsStore.resolveIsNight(context)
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
    val accentRed = if (isNight) Color(0xFFF87171) else Color(0xFFDC2626)

    val colorScheme = if (isNight) {
        darkColorScheme(
            primary = accentBlue,
            background = bgPrimary,
            surface = bgCard,
            onBackground = textPrimary,
            onSurface = textPrimary
        )
    } else {
        lightColorScheme(
            primary = accentBlue,
            background = bgPrimary,
            surface = bgCard,
            onBackground = textPrimary,
            onSurface = textPrimary
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        startSmartDriveService(context, SmartDriveService.ACTION_REFRESH_UI)
        uiRevision++
    }

    fun requestAllRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(perms.toTypedArray())
    }

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            containerColor = bgPrimary,
            topBar = {
                TopHeaderBar(
                    isNight = isNight,
                    bgCard = bgCard,
                    borderCol = borderCol,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accentBlue = accentBlue,
                    accentGreen = accentGreen,
                    onVoiceClick = {
                        startSmartDriveService(context, SmartDriveService.ACTION_START_VOICE)
                    },
                    onInspectorClick = {
                        startSmartDriveService(context, SmartDriveService.ACTION_START_INSPECTOR_REC)
                    }
                )
            },
            bottomBar = {
                BottomNavigationDeck(
                    selectedTab = selectedTab,
                    bgCard = bgCard,
                    borderCol = borderCol,
                    textSecondary = textSecondary,
                    accentBlue = accentBlue,
                    onSelect = { selectedTab = it }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedTab) {
                    MainTab.DASHBOARD -> DashboardTabContent(
                        uiRevision = uiRevision,
                        bgCard = bgCard,
                        bgCardAlt = bgCardAlt,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        accentRed = accentRed,
                        onRequestPermissions = { requestAllRuntimePermissions() },
                        onRefresh = {
                            CarProjectionManager.refreshStatusSummary(context)
                            startSmartDriveService(context, SmartDriveService.ACTION_REFRESH_UI)
                            uiRevision++
                        }
                    )

                    MainTab.OVERLAY -> OverlayTabContent(
                        bgCard = bgCard,
                        bgCardAlt = bgCardAlt,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        onApply = {
                            SettingsStore.save(context)
                            startSmartDriveService(context, SmartDriveService.ACTION_REFRESH_UI)
                            uiRevision++
                        }
                    )

                    MainTab.VOICE_AI -> VoiceAiTabContent(
                        bgCard = bgCard,
                        bgCardAlt = bgCardAlt,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        onApply = {
                            SettingsStore.save(context)
                            startSmartDriveService(context, SmartDriveService.ACTION_REFRESH_UI)
                            uiRevision++
                        },
                        onTestVoice = {
                            startSmartDriveService(context, SmartDriveService.ACTION_START_VOICE)
                        }
                    )

                    MainTab.TRIPS -> TripsAndInspectorTabContent(
                        uiRevision = uiRevision,
                        bgCard = bgCard,
                        bgCardAlt = bgCardAlt,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentRed = accentRed,
                        onStartInspector = {
                            startSmartDriveService(context, SmartDriveService.ACTION_START_INSPECTOR_REC)
                        },
                        onStopInspector = {
                            startSmartDriveService(context, SmartDriveService.ACTION_STOP_INSPECTOR_REC)
                        }
                    )

                    MainTab.SETTINGS -> SettingsTabContent(
                        bgCard = bgCard,
                        bgCardAlt = bgCardAlt,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        accentBlue = accentBlue,
                        accentGreen = accentGreen,
                        accentAmber = accentAmber,
                        onApply = {
                            SettingsStore.save(context)
                            startSmartDriveService(context, SmartDriveService.ACTION_REFRESH_UI)
                            uiRevision++
                        },
                        onRequestPermissions = { requestAllRuntimePermissions() }
                    )
                }
            }
        }
    }
}

private fun startSmartDriveService(context: Context, action: String = SmartDriveService.ACTION_START) {
    val intent = Intent(context, SmartDriveService::class.java).apply {
        this.action = action
    }
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }
}

@Composable
private fun TopHeaderBar(
    isNight: Boolean,
    bgCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    onVoiceClick: () -> Unit,
    onInspectorClick: () -> Unit
) {
    Surface(
        color = bgCard,
        border = BorderStroke(1.dp, borderCol)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "SMART DRIVE SUITE",
                        color = textPrimary,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        letterSpacing = 0.6.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accentGreen)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isNight) {
                                AppStrings.tr("Ночной режим • Готов к поездке", "Night Mode • Ready")
                            } else {
                                AppStrings.tr("Дневной режим • Готов к поездке", "Day Mode • Ready")
                            },
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onInspectorClick,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = AppStrings.tr("ИНСПЕКТОР", "INSPECTOR"),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = onVoiceClick,
                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = SettingsStore.wakeWord.uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavigationDeck(
    selectedTab: MainTab,
    bgCard: Color,
    borderCol: Color,
    textSecondary: Color,
    accentBlue: Color,
    onSelect: (MainTab) -> Unit
) {
    val items = listOf(
        Triple(MainTab.DASHBOARD, Icons.Default.Dashboard, AppStrings.tr("Приборы", "Cockpit")),
        Triple(MainTab.OVERLAY, Icons.Default.Layers, AppStrings.tr("Оверлей", "Overlay")),
        Triple(MainTab.VOICE_AI, Icons.Default.GraphicEq, AppStrings.tr("Ассистент", "Voice AI")),
        Triple(MainTab.TRIPS, Icons.Default.Explore, AppStrings.tr("Поездки", "Trips")),
        Triple(MainTab.SETTINGS, Icons.Default.Settings, AppStrings.tr("Система", "System"))
    )

    Surface(
        color = bgCard,
        border = BorderStroke(1.dp, borderCol)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            items.forEach { (tab, icon, label) ->
                val active = selectedTab == tab
                val bg = if (active) accentBlue.copy(alpha = 0.16f) else Color.Transparent
                val tint = if (active) accentBlue else textSecondary

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .clickable { onSelect(tab) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
                    Text(
                        text = label,
                        color = tint,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    bgCard: Color,
    borderCol: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bgCard,
        border = BorderStroke(1.dp, borderCol),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun DashboardTabContent(
    uiRevision: Int,
    bgCard: Color,
    bgCardAlt: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    accentRed: Color,
    onRequestPermissions: () -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val hasOverlay = remember(uiRevision) { Settings.canDrawOverlays(context) }
    val hasLocation = remember(uiRevision) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
    val hasMic = remember(uiRevision) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val hasCamera = remember(uiRevision) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    var autoConnectProjection by remember(uiRevision) {
        mutableStateOf(CarProjectionManager.autoConnectCarProjection)
    }
    var projectionMode by remember(uiRevision) {
        mutableStateOf(CarProjectionManager.preferredProjectionMode)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricTile(
                    title = AppStrings.tr("ТЕКУЩАЯ СКОРОСТЬ", "CURRENT SPEED"),
                    value = "${SettingsStore.currentSpeedKmh.roundToInt()}",
                    unit = AppStrings.tr("км/ч", "km/h"),
                    icon = Icons.Default.Speed,
                    accent = accentBlue,
                    bgCard = bgCard,
                    borderCol = borderCol,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = AppStrings.tr("ПРОБЕГ ЗА СЕГОДНЯ", "TODAY DISTANCE"),
                    value = String.format(Locale.US, "%.1f", TripRepository.todayDistanceKm),
                    unit = AppStrings.tr("км", "km"),
                    icon = Icons.Default.Explore,
                    accent = accentGreen,
                    bgCard = bgCard,
                    borderCol = borderCol,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = AppStrings.tr("ОБЩИЙ ПРОБЕГ APP", "TOTAL LOGGED"),
                    value = String.format(Locale.US, "%.1f", TripRepository.totalDistanceKm),
                    unit = AppStrings.tr("км", "km"),
                    icon = Icons.Default.History,
                    accent = accentAmber,
                    bgCard = bgCard,
                    borderCol = borderCol,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Интеграция Android Auto / Apple CarPlay (проводная USB и беспроводная BT + Wi-Fi)
        item {
            val isProjectionConnected = CarProjectionManager.isCarProjectionConnected
            val statusMsg = CarProjectionManager.carProjectionStatusText.ifBlank {
                AppStrings.tr(
                    "Ожидание телефона по USB кабелю или Bluetooth + Wi-Fi",
                    "Waiting for phone via USB cable or Bluetooth + Wi-Fi"
                )
            }

            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background((if (isProjectionConnected) accentGreen else accentBlue).copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Smartphone,
                                contentDescription = null,
                                tint = if (isProjectionConnected) accentGreen else accentBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = AppStrings.tr("Android Auto и Apple CarPlay", "Android Auto & Apple CarPlay"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = statusMsg,
                                color = if (isProjectionConnected) accentGreen else textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    IconButton(onClick = {
                        CarProjectionManager.refreshStatusSummary(context)
                        onRefresh()
                    }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = textSecondary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            CarProjectionManager.connectAndroidAuto(context, isAuto = false)
                            onRefresh()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Android Auto",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }

                    Button(
                        onClick = {
                            val ok = CarProjectionManager.connectCarPlay(context, isAuto = false)
                            if (!ok) {
                                Toast.makeText(
                                    context,
                                    AppStrings.tr(
                                        "Штатный модуль CarPlay на ГУ не найден. Подключите адаптер Carlinkit.",
                                        "No native CarPlay module on HU. Connect Carlinkit dongle."
                                    ),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            onRefresh()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Smartphone,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Apple CarPlay",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                SettingSwitchRow(
                    title = AppStrings.tr("Автоподключение Android Auto / CarPlay", "Auto-connect Android Auto / CarPlay"),
                    subtitle = AppStrings.tr(
                        "Автоматически запускать при подключении телефона по USB-кабелю или по Bluetooth + Wi-Fi",
                        "Automatically launch when phone connects via USB cable or Bluetooth + Wi-Fi"
                    ),
                    checked = autoConnectProjection,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { enabled ->
                    autoConnectProjection = enabled
                    CarProjectionManager.setAutoConnect(context, enabled)
                    if (enabled) {
                        CarProjectionManager.evaluateAutoConnect(context, "USER_TOGGLE")
                    }
                    onRefresh()
                }

                if (autoConnectProjection) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            CarProjectionMode.AUTO to AppStrings.tr("Автоопределение", "Auto Detect"),
                            CarProjectionMode.ANDROID_AUTO to "Android Auto",
                            CarProjectionMode.CARPLAY to "Apple CarPlay"
                        ).forEach { (mode, label) ->
                            val selected = projectionMode == mode
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) accentBlue.copy(alpha = 0.18f) else bgCardAlt,
                                border = BorderStroke(1.dp, if (selected) accentBlue else borderCol),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        projectionMode = mode
                                        CarProjectionManager.setPreferredMode(context, mode)
                                        onRefresh()
                                    }
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) accentBlue else textSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Wi-Fi Точка доступа и Bluetooth
        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WifiTethering, contentDescription = null, tint = accentBlue)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = AppStrings.tr("Точка доступа Wi-Fi и Bluetooth", "Wi-Fi Hotspot & Bluetooth"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (SettingsStore.isCarConnected) {
                                    AppStrings.tr("Подключено: ${SettingsStore.carBluetoothName}", "Connected: ${SettingsStore.carBluetoothName}")
                                } else {
                                    AppStrings.tr("Ожидание подключения к ГУ...", "Waiting for head unit BT...")
                                },
                                color = if (SettingsStore.isCarConnected) accentGreen else textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Button(
                        onClick = { HotspotController.triggerHotspotToggle(context) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (SettingsStore.isHotspotActive) accentGreen else accentBlue
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = if (SettingsStore.isHotspotActive) {
                                AppStrings.tr("Раздача ВКЛ", "Hotspot ON")
                            } else {
                                AppStrings.tr("Включить Wi-Fi", "Enable Hotspot")
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                SettingSwitchRow(
                    title = AppStrings.tr("Автораздача при подключении Bluetooth", "Auto-Hotspot on Bluetooth Connect"),
                    subtitle = AppStrings.tr("Автоматически включает точку доступа для магнитолы", "Automatically enables hotspot when connected to car"),
                    checked = SettingsStore.autoHotspotOnBt,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) {
                    SettingsStore.autoHotspotOnBt = it
                    SettingsStore.save(context)
                    onRefresh()
                }
            }
        }

        // Разрешения и статус служб
        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.tr("Статус системных модулей", "System Modules Health"),
                        color = textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = accentBlue)
                    }
                }

                PermissionStatusRow(
                    label = AppStrings.tr("Поверх других окон (Плавающая панель)", "Draw Over Other Apps (Floating Overlay)"),
                    granted = hasOverlay,
                    accentGreen = accentGreen,
                    accentRed = accentRed,
                    textPrimary = textPrimary,
                    actionText = AppStrings.tr("Открыть", "Grant")
                ) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }

                PermissionStatusRow(
                    label = AppStrings.tr("Спец. возможности (Авто-кликер точки доступа)", "Accessibility Service (Auto-Hotspot Toggler)"),
                    granted = HotspotController.isAccessibilityEnabled(context),
                    accentGreen = accentGreen,
                    accentRed = accentRed,
                    textPrimary = textPrimary,
                    actionText = AppStrings.tr("Включить", "Enable")
                ) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }

                PermissionStatusRow(
                    label = AppStrings.tr("Доступ к уведомлениям (Управление плеерами)", "Notification Access (Media Controllers)"),
                    granted = HotspotController.isNotificationListenerEnabled(context),
                    accentGreen = accentGreen,
                    accentRed = accentRed,
                    textPrimary = textPrimary,
                    actionText = AppStrings.tr("Настроить", "Setup")
                ) {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }

                PermissionStatusRow(
                    label = AppStrings.tr("GPS + Микрофон + Камера + Bluetooth", "GPS + Microphone + Camera + Bluetooth"),
                    granted = hasLocation && hasMic && hasCamera,
                    accentGreen = accentGreen,
                    accentRed = accentRed,
                    textPrimary = textPrimary,
                    actionText = AppStrings.tr("Разрешить", "Allow")
                ) {
                    onRequestPermissions()
                }
            }
        }
    }
}

@Composable
private fun OverlayTabContent(
    bgCard: Color,
    bgCardAlt: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    onApply: () -> Unit
) {
    var enabled by remember { mutableStateOf(SettingsStore.overlayEnabled) }
    var locked by remember { mutableStateOf(SettingsStore.overlayLocked) }
    var swipes by remember { mutableStateOf(SettingsStore.overlaySwipesEnabled) }
    var showSpeed by remember { mutableStateOf(SettingsStore.overlayShowSpeed) }
    var showMedia by remember { mutableStateOf(SettingsStore.overlayShowMedia) }
    var showMic by remember { mutableStateOf(SettingsStore.overlayShowMic) }
    var opacity by remember { mutableFloatStateOf(SettingsStore.overlayOpacity) }
    var scale by remember { mutableFloatStateOf(SettingsStore.overlayScale) }

    var speedVolEnabled by remember { mutableStateOf(SettingsStore.speedVolumeEnabled) }
    var speedSensitivity by remember { mutableIntStateOf(SettingsStore.speedSensitivity) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Text(
                    text = AppStrings.tr("Плавающая панель управления", "Floating Control Panel"),
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )

                SettingSwitchRow(
                    title = AppStrings.tr("Показывать панель поверх всех окон", "Show Floating Panel Over Apps"),
                    subtitle = AppStrings.tr("Крупные кнопки громкости, треков и микрофона для экрана ГУ", "Large volume, media & mic controls for car screen"),
                    checked = enabled,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { enabled = it; SettingsStore.overlayEnabled = it; onApply() }

                SettingSwitchRow(
                    title = AppStrings.tr("Закрепить позицию окна", "Lock Panel Position"),
                    subtitle = AppStrings.tr("Защищает от случайного сдвига на кочках", "Prevents accidental dragging on bumpy roads"),
                    checked = locked,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { locked = it; SettingsStore.overlayLocked = it; onApply() }

                SettingSwitchRow(
                    title = AppStrings.tr("Свайпы для переключения треков", "Swipes for Track Skip"),
                    subtitle = AppStrings.tr("Свайп влево/вправо по закреплённой панели меняет трек", "Swipe left/right on locked panel to skip tracks"),
                    checked = swipes,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { swipes = it; SettingsStore.overlaySwipesEnabled = it; onApply() }

                SettingSwitchRow(
                    title = AppStrings.tr("Отображать спидометр GPS", "Show GPS Speedometer"),
                    subtitle = null,
                    checked = showSpeed,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { showSpeed = it; SettingsStore.overlayShowSpeed = it; onApply() }

                SettingSwitchRow(
                    title = AppStrings.tr("Кнопки управления плеером", "Media Playback Buttons"),
                    subtitle = null,
                    checked = showMedia,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { showMedia = it; SettingsStore.overlayShowMedia = it; onApply() }

                SettingSwitchRow(
                    title = AppStrings.tr("Кнопка голосового ассистента", "Voice Assistant Mic Button"),
                    subtitle = null,
                    checked = showMic,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { showMic = it; SettingsStore.overlayShowMic = it; onApply() }

                SliderSettingRow(
                    label = AppStrings.tr("Прозрачность панели: ${(opacity * 100).roundToInt()}%", "Panel Opacity: ${(opacity * 100).roundToInt()}%"),
                    value = opacity,
                    range = 0.35f..1.0f,
                    accent = accentBlue,
                    textPrimary = textPrimary
                ) {
                    opacity = it
                    SettingsStore.overlayOpacity = it
                    onApply()
                }

                SliderSettingRow(
                    label = AppStrings.tr("Масштаб кнопок: ${(scale * 100).roundToInt()}%", "Button Scale: ${(scale * 100).roundToInt()}%"),
                    value = scale,
                    range = 0.75f..1.45f,
                    accent = accentBlue,
                    textPrimary = textPrimary
                ) {
                    scale = it
                    SettingsStore.overlayScale = it
                    onApply()
                }

                OutlinedButton(
                    onClick = {
                        SettingsStore.overlayX = 32
                        SettingsStore.overlayY = 140
                        onApply()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(AppStrings.tr("Сбросить позицию окна в левый верхний угол", "Reset Overlay Position"))
                }
            }
        }

        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Text(
                    text = AppStrings.tr("Автогромкость от скорости (GPS)", "Speed-Dependent Volume (GPS)"),
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )

                SettingSwitchRow(
                    title = AppStrings.tr("Автоматически прибавлять звук на скорости", "Auto-Boost Volume at Speed"),
                    subtitle = AppStrings.tr("Компенсирует шум дороги и двигателя", "Compensates road and engine noise"),
                    checked = speedVolEnabled,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { speedVolEnabled = it; SettingsStore.speedVolumeEnabled = it; onApply() }

                SliderSettingRow(
                    label = AppStrings.tr("Чувствительность прироста: $speedSensitivity / 10", "Boost Sensitivity: $speedSensitivity / 10"),
                    value = speedSensitivity.toFloat(),
                    range = 1f..10f,
                    accent = accentBlue,
                    textPrimary = textPrimary
                ) {
                    speedSensitivity = it.roundToInt()
                    SettingsStore.speedSensitivity = speedSensitivity
                    onApply()
                }
            }
        }
    }
}

@Composable
private fun VoiceAiTabContent(
    bgCard: Color,
    bgCardAlt: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    onApply: () -> Unit,
    onTestVoice: () -> Unit
) {
    var voiceEnabled by remember { mutableStateOf(SettingsStore.voiceAssistantEnabled) }
    var wakeWord by remember { mutableStateOf(SettingsStore.wakeWord) }
    var duckingEnabled by remember { mutableStateOf(SettingsStore.voiceDuckingEnabled) }
    var duckingPercent by remember { mutableIntStateOf(SettingsStore.voiceDuckingPercent) }
    var ttsSpeed by remember { mutableFloatStateOf(SettingsStore.ttsSpeed) }
    var aiFallback by remember { mutableStateOf(SettingsStore.aiOnlineFallbackEnabled) }
    var apiKey by remember { mutableStateOf(SettingsStore.aiApiKey) }
    var apiUrl by remember { mutableStateOf(SettingsStore.aiBaseUrl) }
    var aiModel by remember { mutableStateOf(SettingsStore.aiModelName) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.tr("Голосовой ассистент «${wakeWord}»", "Voice Assistant «${wakeWord}»"),
                        color = textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Button(
                        onClick = onTestVoice,
                        colors = ButtonDefaults.buttonColors(containerColor = accentGreen),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(AppStrings.tr("Тест голоса", "Test Mic"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                SettingSwitchRow(
                    title = AppStrings.tr("Постоянное прослушивание ключевого слова", "Always-On Wake Word Listening"),
                    subtitle = AppStrings.tr("Произнесите «$wakeWord» в любой момент поездки", "Say '$wakeWord' anytime while driving"),
                    checked = voiceEnabled,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { voiceEnabled = it; SettingsStore.voiceAssistantEnabled = it; onApply() }

                OutlinedTextField(
                    value = wakeWord,
                    onValueChange = {
                        wakeWord = it
                        SettingsStore.wakeWord = it
                    },
                    label = { Text(AppStrings.tr("Слово активации (например: Марчик)", "Wake Word (e.g. Marchik)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = textPrimary,
                        unfocusedTextColor = textPrimary,
                        focusedBorderColor = accentBlue,
                        unfocusedBorderColor = borderCol
                    )
                )

                SettingSwitchRow(
                    title = AppStrings.tr("Приглушать музыку при разговоре (Audio Ducking)", "Duck Music During Voice (Audio Ducking)"),
                    subtitle = AppStrings.tr("Музыка не ставится на паузу, а плавно снижается до выбранного уровня", "Smoothly lowers music volume instead of pausing"),
                    checked = duckingEnabled,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { duckingEnabled = it; SettingsStore.voiceDuckingEnabled = it; onApply() }

                SliderSettingRow(
                    label = AppStrings.tr("Остаточная громкость музыки: $duckingPercent%", "Residual Music Volume: $duckingPercent%"),
                    value = duckingPercent.toFloat(),
                    range = 5f..70f,
                    accent = accentBlue,
                    textPrimary = textPrimary
                ) {
                    duckingPercent = it.roundToInt()
                    SettingsStore.voiceDuckingPercent = duckingPercent
                    onApply()
                }

                SliderSettingRow(
                    label = AppStrings.tr("Скорость речи TTS: ${String.format(Locale.US, "%.2f", ttsSpeed)}x", "TTS Speech Rate: ${String.format(Locale.US, "%.2f", ttsSpeed)}x"),
                    value = ttsSpeed,
                    range = 0.7f..1.5f,
                    accent = accentBlue,
                    textPrimary = textPrimary
                ) {
                    ttsSpeed = it
                    SettingsStore.ttsSpeed = it
                    onApply()
                }

                Button(
                    onClick = onApply,
                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(AppStrings.tr("Сохранить настройки ассистента", "Save Voice Settings"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Text(
                    text = AppStrings.tr("Онлайн ИИ-собеседник (OpenAI / DeepSeek / OpenRouter)", "Online AI Assistant (OpenAI-Compatible)"),
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )

                SettingSwitchRow(
                    title = AppStrings.tr("Отвечать на сложные вопросы через ИИ", "Answer General Questions via Cloud AI"),
                    subtitle = AppStrings.tr("Если команда не системная — запрос уходит в нейросеть", "Forwards conversational queries to AI model"),
                    checked = aiFallback,
                    accent = accentBlue,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                ) { aiFallback = it; SettingsStore.aiOnlineFallbackEnabled = it; onApply() }

                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it; SettingsStore.aiBaseUrl = it },
                    label = { Text("API Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = textPrimary,
                        unfocusedTextColor = textPrimary,
                        focusedBorderColor = accentBlue,
                        unfocusedBorderColor = borderCol
                    )
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it; SettingsStore.aiApiKey = it },
                    label = { Text("API Key (sk-...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = textPrimary,
                        unfocusedTextColor = textPrimary,
                        focusedBorderColor = accentBlue,
                        unfocusedBorderColor = borderCol
                    )
                )

                OutlinedTextField(
                    value = aiModel,
                    onValueChange = { aiModel = it; SettingsStore.aiModelName = it },
                    label = { Text(AppStrings.tr("Модель (например: gpt-4o-mini / deepseek-chat)", "Model Name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = textPrimary,
                        unfocusedTextColor = textPrimary,
                        focusedBorderColor = accentBlue,
                        unfocusedBorderColor = borderCol
                    )
                )

                Button(
                    onClick = onApply,
                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(AppStrings.tr("Сохранить конфигурацию ИИ", "Save AI Configuration"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TripsAndInspectorTabContent(
    uiRevision: Int,
    bgCard: Color,
    bgCardAlt: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentRed: Color,
    onStartInspector: () -> Unit,
    onStopInspector: () -> Unit
) {
    val context = LocalContext.current
    val recordsDir = remember {
        File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "InspectorRecords").apply { mkdirs() }
    }
    val recordFiles = remember(uiRevision) {
        recordsDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
    }
    val trips = remember(uiRevision) { TripRepository.trips }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = accentRed, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = AppStrings.tr("Режим «Инспектор» (Экстренная запись)", "«Inspector» Mode (Emergency Recording)"),
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = AppStrings.tr("Скрытая видео/аудио фиксация общения в файл на ГУ", "Background video/audio evidence capture to local storage"),
                                color = textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStartInspector,
                            colors = ButtonDefaults.buttonColors(containerColor = accentRed),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(AppStrings.tr("Начать", "Start"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onStopInspector,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(AppStrings.tr("Стоп", "Stop"), color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                if (recordFiles.isNotEmpty()) {
                    HorizontalDivider(color = borderCol)
                    Text(
                        text = AppStrings.tr("Сохранённые записи (${recordFiles.size}):", "Saved Recordings (${recordFiles.size}):"),
                        color = textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    recordFiles.take(5).forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgCardAlt)
                                .clickable {
                                    runCatching {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        val mime = if (file.name.endsWith(".mp4")) "video/mp4" else "audio/*"
                                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(uri, mime)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(viewIntent)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = accentBlue, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(file.name, color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text("${file.length() / 1024} KB", color = textSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.tr("Журнал поездок (GPS)", "GPS Trip History"),
                        color = textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    OutlinedButton(
                        onClick = { TripRepository.finishCurrentTrip(context) }
                    ) {
                        Text(AppStrings.tr("Завершить текущую", "Finish Current"), fontSize = 12.sp)
                    }
                }

                if (trips.isEmpty()) {
                    Text(
                        text = AppStrings.tr("Поездки начнут записываться автоматически при движении свыше 5 км/ч.", "Trips are recorded automatically when moving faster than 5 km/h."),
                        color = textSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        items(trips.take(15)) { trip ->
            val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = fmt.format(Date(trip.startTimeMs)),
                            color = textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = AppStrings.tr(
                                "Макс. скорость: ${trip.maxSpeedKmh.roundToInt()} км/ч • Длительность: ${(trip.durationSec / 60)} мин",
                                "Max speed: ${trip.maxSpeedKmh.roundToInt()} km/h • Duration: ${(trip.durationSec / 60)} min"
                            ),
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "${String.format(Locale.US, "%.2f", trip.distanceKm)} ${AppStrings.tr("км", "km")}",
                        color = accentGreen,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    bgCard: Color,
    bgCardAlt: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentBlue: Color,
    accentGreen: Color,
    accentAmber: Color,
    onApply: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(SettingsStore.themeMode) }
    var lang by remember { mutableStateOf(SettingsStore.appLanguage) }
    var targetBtAddr by remember { mutableStateOf(SettingsStore.targetCarBtAddress) }

    val bondedDevices = remember {
        val hasBt = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (hasBt) {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = bm?.adapter
            runCatching { adapter?.bondedDevices?.toList().orEmpty() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Text(
                    text = AppStrings.tr("Оформление и язык интерфейса", "Appearance & Language"),
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        ThemeMode.AUTO to AppStrings.tr("Авто (День/Ночь)", "Auto"),
                        ThemeMode.DAY to AppStrings.tr("Дневная", "Day"),
                        ThemeMode.NIGHT to AppStrings.tr("Ночная", "Night")
                    ).forEach { (mode, label) ->
                        val active = themeMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) accentBlue.copy(alpha = 0.18f) else bgCardAlt,
                            border = BorderStroke(1.dp, if (active) accentBlue else borderCol),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    themeMode = mode
                                    SettingsStore.themeMode = mode
                                    onApply()
                                }
                        ) {
                            Text(
                                text = label,
                                color = if (active) accentBlue else textSecondary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        "ru" to "Русский",
                        "en" to "English"
                    ).forEach { (code, label) ->
                        val active = lang == code
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) accentBlue.copy(alpha = 0.18f) else bgCardAlt,
                            border = BorderStroke(1.dp, if (active) accentBlue else borderCol),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    lang = code
                                    SettingsStore.appLanguage = code
                                    onApply()
                                }
                        ) {
                            Text(
                                text = label,
                                color = if (active) accentBlue else textSecondary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bluetooth, contentDescription = null, tint = accentBlue)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = AppStrings.tr("Целевое Bluetooth-устройство автомобиля", "Target Car Bluetooth Device"),
                        color = textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                if (bondedDevices.isEmpty()) {
                    Text(
                        text = AppStrings.tr("Нет сопряжённых Bluetooth-устройств или не выдано разрешение.", "No paired Bluetooth devices or permission not granted."),
                        color = textSecondary,
                        fontSize = 12.sp
                    )
                    Button(onClick = onRequestPermissions) {
                        Text(AppStrings.tr("Запросить доступ к Bluetooth", "Grant Bluetooth Permission"))
                    }
                } else {
                    bondedDevices.forEach { dev ->
                        val name = runCatching { dev.name }.getOrNull() ?: "Unknown BT"
                        val addr = dev.address
                        val selected = targetBtAddr.equals(addr, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) accentBlue.copy(alpha = 0.16f) else bgCardAlt)
                                .clickable {
                                    targetBtAddr = if (selected) "" else addr
                                    SettingsStore.targetCarBtAddress = targetBtAddr
                                    onApply()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(name, color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(addr, color = textSecondary, fontSize = 11.sp)
                            }
                            if (selected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accentGreen)
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(bgCard = bgCard, borderCol = borderCol) {
                Text(
                    text = AppStrings.tr("Диагностический журнал событий", "Diagnostic Event Log"),
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                val logs = AppLog.entries.takeLast(12).reversed()
                if (logs.isEmpty()) {
                    Text(AppStrings.tr("Журнал пуст", "Log is empty"), color = textSecondary, fontSize = 12.sp)
                } else {
                    logs.forEach { line ->
                        Text(
                            text = line,
                            color = textSecondary,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    unit: String,
    icon: ImageVector,
    accent: Color,
    bgCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textSecondary: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bgCard,
        border = BorderStroke(1.dp, borderCol),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = title,
                    color = textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    color = textPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 28.sp
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = unit,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, color = textSecondary, fontSize = 12.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accent)
        )
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    textPrimary: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    granted: Boolean,
    accentGreen: Color,
    accentRed: Color,
    textPrimary: Color,
    actionText: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (granted) accentGreen else accentRed,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(text = label, color = textPrimary, fontSize = 13.sp)
        }
        if (!granted) {
            OutlinedButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(text = actionText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
