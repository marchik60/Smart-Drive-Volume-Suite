package com.smartvolume.pro.ui

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.smartvolume.pro.data.AppStrings
import com.smartvolume.pro.data.BrandGrilleStyle
import com.smartvolume.pro.data.EffectiveVehicleRenderSpec
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.VehicleBodyType
import com.smartvolume.pro.data.VehicleGarageCatalog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

@Composable
fun SplashOverlayScreen(
    visible: Boolean,
    context: Context,
    onDismiss: () -> Unit
) {
    var targetProgress by remember { mutableFloatStateOf(0f) }
    var animateAssemblyThisRun by remember { mutableStateOf(SettingsStore.vehicleNeedsAssemblyAnimation) }

    LaunchedEffect(visible) {
        if (visible) {
            VehicleGarageCatalog.ensureLoaded(context)
            VehicleGarageCatalog.normalizeStoredSelection(context)
            val shouldAssemble = SettingsStore.vehicleNeedsAssemblyAnimation
            animateAssemblyThisRun = shouldAssemble
            if (shouldAssemble && SettingsStore.vehicleSetupCompleted) {
                SettingsStore.vehicleNeedsAssemblyAnimation = false
                SettingsStore.save(context)
            }
            targetProgress = 1f
        }
    }

    val loadingProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 2500, easing = FastOutSlowInEasing),
        label = "splashProgress"
    )

    val isPro = SettingsStore.isProActive
    val versionTag = remember(context, isPro) {
        val rawVersion = runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.versionName?.trim().orEmpty()
        }.getOrDefault("")
        val ver = if (rawVersion.isNotEmpty()) rawVersion else "3.0"
        if (isPro) "v. $ver PRO" else "v. $ver"
    }

    val renderSpec = remember(
        context,
        SettingsStore.vehicleBodyType,
        SettingsStore.vehicleBrandId,
        SettingsStore.vehicleModelId,
        SettingsStore.vehicleIsCustomRare,
        SettingsStore.vehicleCustomLabel,
        isPro,
        SettingsStore.appLanguage
    ) {
        VehicleGarageCatalog.resolveEffectiveRenderSpec(context = context, isPro = isPro)
    }

    val assistantName = remember(SettingsStore.voiceWakeWord) {
        SettingsStore.resolveAssistantDisplayName()
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(420))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF01040A))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        ) {
            HologramOpenGL3DView(
                renderSpec = renderSpec,
                animateAssembly = animateAssemblyThisRun,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF01040A).copy(alpha = 0.90f),
                                Color(0xFF01040A).copy(alpha = 0.45f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF01040A).copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0F294A), Color(0xFF061021))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Transparent,
                            border = BorderStroke(
                                1.5.dp,
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF38BDF8), Color(0xFF34D399))
                                )
                            )
                        ) {}
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = Color(0xFF7DD3FC),
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SMART DRIVE",
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.1.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0EA5E9).copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.75f))
                            ) {
                                Text(
                                    text = versionTag,
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        val platformKind = if (HardwareInfo.isHeadUnit()) {
                            AppStrings.tr("Автомагнитола Android", "Android Head Unit")
                        } else {
                            AppStrings.tr("Смартфон / Планшет", "Smartphone / Tablet")
                        }
                        Text(
                            text = "$platformKind • ${Build.MODEL}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF071122).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.62f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RecordVoiceOver,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = AppStrings.tr(
                                "Вас приветствует $assistantName",
                                "Welcome, $assistantName at your service"
                            ),
                            color = Color(0xFFA7F3D0),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0F1E36))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(loadingProgress.coerceIn(0.05f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xFF0284C7),
                                        Color(0xFF38BDF8),
                                        Color(0xFF34D399)
                                    )
                                )
                            )
                    )
                }

                Spacer(Modifier.height(5.dp))

                val pct = (loadingProgress * 100).roundToInt().coerceIn(0, 100)
                val stageText = if (animateAssemblyThisRun) {
                    when {
                        pct < 28 -> AppStrings.tr("Сборка 3D-платформы, подвески и колёс", "Assembling 3D chassis, suspension & wheels")
                        pct < 60 -> AppStrings.tr("Монтаж силового каркаса и остекления", "Mounting body frame & glazing")
                        pct < 86 -> AppStrings.tr("Установка фирменной оптики и обвеса", "Installing signature optics & aero")
                        else -> AppStrings.tr("Автомобиль собран • Системы готовы", "Vehicle assembled • Systems ready")
                    }
                } else {
                    when {
                        pct < 45 -> AppStrings.tr("Проверка телеметрии и CAN / GPS", "Checking telemetry & CAN / GPS")
                        pct < 82 -> AppStrings.tr("Инициализация аудиоядра и ассистента", "Initializing audio core & assistant")
                        else -> AppStrings.tr("Системы кокпита готовы к движению", "Cockpit systems ready to drive")
                    }
                }
                Text(
                    text = "$stageText... [$pct%]",
                    color = Color(0xFFCBD5E1),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        "3D ГОЛОГРАММА: ${renderSpec.displayTitle.uppercase()}",
                        "3D HOLOGRAM: ${renderSpec.displayTitle.uppercase()}"
                    ),
                    color = Color(0xFF7DD3FC),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = AppStrings.tr(
                        "СИСТЕМЫ КОКПИТА ГОТОВЫ • НАЖМИТЕ ДЛЯ ВХОДА",
                        "COCKPIT SYSTEMS READY • TAP TO ENTER"
                    ),
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.7.sp
                )
            }
        }
    }
}

@Composable
private fun HologramOpenGL3DView(
    renderSpec: EffectiveVehicleRenderSpec,
    animateAssembly: Boolean,
    modifier: Modifier = Modifier
) {
    val renderer = remember { Hologram3DRenderer(renderSpec, animateAssembly) }
    var glViewRef: GLSurfaceView? = remember { null }

    DisposableEffect(renderer) {
        onDispose {
            glViewRef?.onPause()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                holder.setFormat(PixelFormat.TRANSLUCENT)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                glViewRef = this
            }
        },
        update = { view ->
            renderer.updateState(renderSpec, animateAssembly)
            view.onResume()
        }
    )
}

// =========================================================================================
// НЕОНОВЫЙ КИБЕР-ХУД, СБОРКА АВТОМОБИЛЯ И МОРГАНИЕ ФАРАМИ НА OPENGL ES 2.0
// =========================================================================================

private class Hologram3DRenderer(
    initialSpec: EffectiveVehicleRenderSpec,
    initialAssemble: Boolean
) : GLSurfaceView.Renderer {

    @Volatile
    private var currentSpec: EffectiveVehicleRenderSpec = initialSpec

    @Volatile
    private var shouldAnimateAssembly: Boolean = initialAssemble

    private var builtSignature: String? = null

    private var programId = 0
    private var uMVPMatrixLoc = 0
    private var uModelMatrixLoc = 0
    private var uScanXLoc = 0
    private var uTimeLoc = 0
    private var uPassModeLoc = 0
    private var uAlphaMultLoc = 0
    private var aPositionLoc = 0
    private var aColorLoc = 0

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var viewportAspect: Float = 1.6f
    private val fovYDeg: Float = 42f

    private var startTimeMs = SystemClock.elapsedRealtime()

    private var chassisWireMesh: HoloBuffer? = null
    private var bodyShellMesh: HoloBuffer? = null
    private var bodyWireMesh: HoloBuffer? = null
    private var cabinGlassShellMesh: HoloBuffer? = null
    private var cabinGlassWireMesh: HoloBuffer? = null
    private var grilleAndAeroMesh: HoloBuffer? = null
    private var headlightsBaseMesh: HoloBuffer? = null
    private var headlightsFlashMesh: HoloBuffer? = null

    private var wheelRingMesh: HoloBuffer? = null
    private var wheelSpokesMesh: HoloBuffer? = null
    private var wheelMounts: List<HoloWheelMount> = emptyList()
    private var modelBoundsRadius: Float = 2.35f
    private var modelCenterY: Float = 0.65f

    private var floorGridMesh: HoloBuffer? = null
    private var speedTrailsMesh: HoloBuffer? = null

    fun updateState(spec: EffectiveVehicleRenderSpec, animateAssembly: Boolean) {
        if (animateAssembly && !shouldAnimateAssembly) {
            startTimeMs = SystemClock.elapsedRealtime()
        }
        currentSpec = spec
        shouldAnimateAssembly = animateAssembly
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.004f, 0.012f, 0.030f, 1.0f)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)

        val vertexShaderCode = """
            uniform mat4 uMVPMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying vec3 vWorldPos;
            varying vec4 vColor;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vColor = aColor;
                gl_Position = uMVPMatrix * vec4(aPosition, 1.0);
            }
        """.trimIndent()

        val fragmentShaderCode = """
            precision mediump float;
            uniform float uScanX;
            uniform float uTime;
            uniform int uPassMode;
            uniform float uAlphaMult;
            varying vec3 vWorldPos;
            varying vec4 vColor;

            void main() {
                if (uPassMode == 2) {
                    float dist = length(vWorldPos.xz);
                    float fade = clamp(1.0 - (dist - 5.0) / 24.0, 0.0, 1.0);
                    gl_FragColor = vec4(vColor.rgb * fade, vColor.a * fade * uAlphaMult);
                    return;
                }

                float scanDist = abs(vWorldPos.x - uScanX);
                float scanPulse = exp(-scanDist * scanDist * 14.0);
                float holoLines = 0.85 + 0.15 * sin(vWorldPos.y * 95.0 - uTime * 8.0);

                vec3 scanColor = vec3(0.20, 0.98, 0.72);
                vec3 baseRgb = mix(vColor.rgb, scanColor, scanPulse * 0.75);

                if (uPassMode == 0) {
                    float alpha = (vColor.a * holoLines + scanPulse * 0.14) * uAlphaMult;
                    gl_FragColor = vec4(baseRgb * (1.0 + scanPulse * 0.8), alpha);
                } else {
                    float alpha = min(1.0, (vColor.a + scanPulse * 0.45) * uAlphaMult);
                    gl_FragColor = vec4(baseRgb * (1.25 + scanPulse * 1.1), alpha);
                }
            }
        """.trimIndent()

        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)
        programId = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vs)
            GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
        }

        uMVPMatrixLoc = GLES20.glGetUniformLocation(programId, "uMVPMatrix")
        uModelMatrixLoc = GLES20.glGetUniformLocation(programId, "uModelMatrix")
        uScanXLoc = GLES20.glGetUniformLocation(programId, "uScanX")
        uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")
        uPassModeLoc = GLES20.glGetUniformLocation(programId, "uPassMode")
        uAlphaMultLoc = GLES20.glGetUniformLocation(programId, "uAlphaMult")

        aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aColorLoc = GLES20.glGetAttribLocation(programId, "aColor")

        buildCyberEnvironment()
        ensureVehicleHologram(currentSpec)
        startTimeMs = SystemClock.elapsedRealtime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        viewportAspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, fovYDeg, viewportAspect, 0.2f, 80f)
    }

    private fun smoothStep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    override fun onDrawFrame(gl: GL10?) {
        ensureVehicleHologram(currentSpec)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(programId)

        val elapsedSec = (SystemClock.elapsedRealtime() - startTimeMs) / 1000f
        val scanX = sin(elapsedSec * 2.4f) * (modelBoundsRadius * 0.95f)

        GLES20.glUniform1f(uTimeLoc, elapsedSec)
        GLES20.glUniform1f(uScanXLoc, scanX)

        // Этапы 3D-сборки (только при первом запуске или смене авто в настройках)
        val stageChassis: Float
        val stageWheels: Float
        val stageBody: Float
        val stageCabin: Float
        val stageOpticsAndAero: Float

        if (shouldAnimateAssembly) {
            stageChassis = smoothStep((elapsedSec - 0.05f) / 0.40f)
            stageWheels = smoothStep((elapsedSec - 0.28f) / 0.45f)
            stageBody = smoothStep((elapsedSec - 0.58f) / 0.55f)
            stageCabin = smoothStep((elapsedSec - 0.95f) / 0.50f)
            stageOpticsAndAero = smoothStep((elapsedSec - 1.32f) / 0.52f)
        } else {
            stageChassis = 1f
            stageWheels = 1f
            stageBody = 1f
            stageCabin = 1f
            stageOpticsAndAero = 1f
        }

        // Двойное моргание дальним светом (стробоскоп-приветствие)
        val flashPhase = (elapsedSec % 1.45f)
        val flashIntensity = when {
            !shouldAnimateAssembly -> {
                val p1 = expPulse(flashPhase, center = 0.22f, width = 0.065f)
                val p2 = expPulse(flashPhase, center = 0.42f, width = 0.065f)
                (p1 + p2).coerceIn(0f, 1f)
            }
            elapsedSec > 1.65f -> {
                val postT = elapsedSec - 1.65f
                val p1 = expPulse(postT, center = 0.14f, width = 0.07f)
                val p2 = expPulse(postT, center = 0.34f, width = 0.07f)
                (p1 + p2).coerceIn(0f, 1f)
            }
            else -> 0f
        }

        // Адаптивная камера: целиком вмещает машину спереди-сбоку под 3/4
        val fovYRad = Math.toRadians(fovYDeg.toDouble())
        val fovXRad = 2.0 * atan(tan(fovYRad / 2.0) * viewportAspect.toDouble())
        val limitingHalfFov = min(fovYRad, fovXRad) / 2.0
        val safeFitDist = (modelBoundsRadius / sin(limitingHalfFov)).toFloat() * 1.18f

        val orbitProgress = (elapsedSec / 2.5f).coerceIn(0f, 1f)
        val smoothOrbit = smoothStep(orbitProgress)
        val camAngleDeg = 38f - smoothOrbit * 22f + sin(elapsedSec * 1.4f) * 3.0f
        val camAngleRad = Math.toRadians(camAngleDeg.toDouble())

        val camDist = max(5.2f, safeFitDist) + smoothOrbit * 0.35f
        val camX = (sin(camAngleRad) * camDist).toFloat()
        val camZ = (cos(camAngleRad) * camDist).toFloat()
        val camY = (modelCenterY + camDist * 0.14f) + sin(elapsedSec * 2.0f) * 0.03f

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            0.06f, modelCenterY, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        // 1. Перспективная лазерная сетка автобана и световые потоки скорости
        val gridScrollX = -((elapsedSec * 14.0f) % 2.0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, gridScrollX, 0f, 0f)
        GLES20.glLineWidth(1.5f)
        drawPrimitives(floorGridMesh, GLES20.GL_LINES, passMode = 2, alpha = 0.72f)

        val trailScrollX = -((elapsedSec * 26.0f) % 16.0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, trailScrollX, 0f, 0f)
        GLES20.glLineWidth(2.6f)
        drawPrimitives(speedTrailsMesh, GLES20.GL_LINES, passMode = 2, alpha = 0.90f)

        val hoverY = sin(elapsedSec * 8f) * 0.010f
        val wheelSpinDeg = -(elapsedSec * 960f) % 360f

        // 2. Зеркальное отражение голограммы под дорогой
        drawHologramVehicle(
            hoverY = -hoverY,
            wheelSpinDeg = wheelSpinDeg,
            isReflection = true,
            stageChassis = stageChassis,
            stageWheels = stageWheels,
            stageBody = stageBody,
            stageCabin = stageCabin,
            stageOpticsAndAero = stageOpticsAndAero,
            flashIntensity = flashIntensity
        )

        // 3. Основная 3D-голограмма
        drawHologramVehicle(
            hoverY = hoverY,
            wheelSpinDeg = wheelSpinDeg,
            isReflection = false,
            stageChassis = stageChassis,
            stageWheels = stageWheels,
            stageBody = stageBody,
            stageCabin = stageCabin,
            stageOpticsAndAero = stageOpticsAndAero,
            flashIntensity = flashIntensity
        )
    }

    private fun expPulse(t: Float, center: Float, width: Float): Float {
        val d = (t - center) / width
        return kotlin.math.exp(-d * d)
    }

    private fun drawHologramVehicle(
        hoverY: Float,
        wheelSpinDeg: Float,
        isReflection: Boolean,
        stageChassis: Float,
        stageWheels: Float,
        stageBody: Float,
        stageCabin: Float,
        stageOpticsAndAero: Float,
        flashIntensity: Float
    ) {
        val baseAlpha = if (isReflection) 0.24f else 1.0f

        // Этап 1: Рама и силовая платформа шасси
        if (stageChassis > 0.01f) {
            Matrix.setIdentityM(modelMatrix, 0)
            if (isReflection) Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
            Matrix.translateM(modelMatrix, 0, 0f, hoverY * 0.5f, 0f)
            GLES20.glLineWidth(if (isReflection) 1.2f else 2.0f)
            drawPrimitives(chassisWireMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageChassis)
        }

        // Этап 2: Колёса пристыковываются к ступицам снаружи внутрь
        if (stageWheels > 0.01f) {
            val slideOut = (1f - stageWheels) * 0.55f
            for (mount in wheelMounts) {
                val zSign = when {
                    mount.z > 0.01f -> 1f
                    mount.z < -0.01f -> -1f
                    else -> 0f
                }
                Matrix.setIdentityM(modelMatrix, 0)
                if (isReflection) Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
                Matrix.translateM(
                    modelMatrix,
                    0,
                    mount.x,
                    mount.y + hoverY * 0.5f,
                    mount.z + zSign * slideOut
                )
                if (mount.z < 0f) {
                    Matrix.rotateM(modelMatrix, 0, 180f, 0f, 1f, 0f)
                }
                Matrix.scaleM(modelMatrix, 0, mount.radius, mount.radius, mount.width)

                GLES20.glLineWidth(if (isReflection) 1.4f else 2.4f)
                drawPrimitives(wheelRingMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageWheels)

                Matrix.rotateM(modelMatrix, 0, wheelSpinDeg, 0f, 0f, 1f)
                drawPrimitives(wheelSpokesMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageWheels)
            }
        }

        // Этап 3: Нижний силовой корпус кузова опускается на платформу
        if (stageBody > 0.01f) {
            val dropY = (1f - stageBody) * 0.42f
            Matrix.setIdentityM(modelMatrix, 0)
            if (isReflection) Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
            Matrix.translateM(modelMatrix, 0, 0f, hoverY + dropY, 0f)

            drawPrimitives(bodyShellMesh, GLES20.GL_TRIANGLES, passMode = 0, alpha = baseAlpha * stageBody)
            GLES20.glLineWidth(if (isReflection) 1.4f else 2.5f)
            drawPrimitives(bodyWireMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageBody)
        }

        // Этап 4: Остекление салона, стойки крыши и верхний контур
        if (stageCabin > 0.01f) {
            val cabinDropY = (1f - stageCabin) * 0.34f
            Matrix.setIdentityM(modelMatrix, 0)
            if (isReflection) Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
            Matrix.translateM(modelMatrix, 0, 0f, hoverY + cabinDropY, 0f)

            drawPrimitives(cabinGlassShellMesh, GLES20.GL_TRIANGLES, passMode = 0, alpha = baseAlpha * stageCabin)
            GLES20.glLineWidth(if (isReflection) 1.3f else 2.3f)
            drawPrimitives(cabinGlassWireMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageCabin)
        }

        // Этап 5: Фирменная решётка радиатора, аэродинамика, габариты и моргающие фары
        if (stageOpticsAndAero > 0.01f) {
            Matrix.setIdentityM(modelMatrix, 0)
            if (isReflection) Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
            Matrix.translateM(modelMatrix, 0, 0f, hoverY, 0f)

            GLES20.glLineWidth(if (isReflection) 1.3f else 2.4f)
            drawPrimitives(grilleAndAeroMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageOpticsAndAero)

            GLES20.glLineWidth(if (isReflection) 1.5f else 2.8f)
            drawPrimitives(headlightsBaseMesh, GLES20.GL_LINES, passMode = 1, alpha = baseAlpha * stageOpticsAndAero)

            if (flashIntensity > 0.02f) {
                GLES20.glLineWidth(if (isReflection) 1.8f else 3.4f)
                drawPrimitives(
                    headlightsFlashMesh,
                    GLES20.GL_LINES,
                    passMode = 1,
                    alpha = baseAlpha * stageOpticsAndAero * flashIntensity
                )
            }
        }
    }

    private fun drawPrimitives(mesh: HoloBuffer?, mode: Int, passMode: Int, alpha: Float) {
        val m = mesh ?: return
        if (m.vertexCount == 0) return

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMVPMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelMatrixLoc, 1, false, modelMatrix, 0)
        GLES20.glUniform1i(uPassModeLoc, passMode)
        GLES20.glUniform1f(uAlphaMultLoc, alpha)

        val stride = 7 * 4
        m.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, stride, m.buffer)

        m.buffer.position(3)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glVertexAttribPointer(aColorLoc, 4, GLES20.GL_FLOAT, false, stride, m.buffer)

        GLES20.glDrawArrays(mode, 0, m.vertexCount)
    }

    private fun ensureVehicleHologram(spec: EffectiveVehicleRenderSpec) {
        if (builtSignature == spec.modelSignature && bodyWireMesh != null) return
        builtSignature = spec.modelSignature

        val built = HoloVehicleBuilder.build(spec)
        chassisWireMesh = built.chassisWire
        bodyShellMesh = built.bodyShell
        bodyWireMesh = built.bodyWire
        cabinGlassShellMesh = built.cabinShell
        cabinGlassWireMesh = built.cabinWire
        grilleAndAeroMesh = built.grilleAndAero
        headlightsBaseMesh = built.headlightsBase
        headlightsFlashMesh = built.headlightsFlash
        wheelMounts = built.wheels
        modelBoundsRadius = built.boundsRadius
        modelCenterY = built.centerY

        if (wheelRingMesh == null || wheelSpokesMesh == null) {
            val (rings, spokes) = HoloVehicleBuilder.buildWheelHolo()
            wheelRingMesh = rings
            wheelSpokesMesh = spokes
        }
    }

    private fun buildCyberEnvironment() {
        val grid = HoloGeoBuilder()
        val xMin = -26f
        val xMax = 26f
        val zMin = -12f
        val zMax = 12f
        var x = xMin
        while (x <= xMax) {
            grid.addLine(x, 0f, zMin, x, 0f, zMax, 0.06f, 0.36f, 0.65f, 0.34f)
            x += 2.0f
        }
        var z = zMin
        while (z <= zMax) {
            val isLane = (abs(z - 1.5f) < 0.1f || abs(z + 1.5f) < 0.1f)
            if (isLane) {
                grid.addLine(xMin, 0.004f, z, xMax, 0.004f, z, 0.22f, 0.78f, 1.0f, 0.75f)
            } else {
                grid.addLine(xMin, 0f, z, xMax, 0f, z, 0.05f, 0.30f, 0.58f, 0.30f)
            }
            z += 1.5f
        }
        floorGridMesh = grid.build()

        val trails = HoloGeoBuilder()
        val trailDefs = listOf(
            Triple(-10f, 0.35f, -3.2f),
            Triple(-2f, 0.85f, -4.5f),
            Triple(6f, 1.45f, -6.0f),
            Triple(-6f, 0.22f, 2.9f),
            Triple(4f, 0.60f, 3.6f),
            Triple(12f, 1.15f, -5.2f),
            Triple(-14f, 1.85f, -7.5f),
            Triple(9f, 0.18f, -2.5f)
        )
        trailDefs.forEachIndexed { idx, (tx, ty, tz) ->
            val isEmerald = idx % 3 == 0
            val r = if (isEmerald) 0.18f else 0.22f
            val g = if (isEmerald) 0.92f else 0.76f
            val b = if (isEmerald) 0.68f else 1.0f
            trails.addLine(tx, ty, tz, tx + 4.2f, ty, tz, r, g, b, 0.85f)
        }
        speedTrailsMesh = trails.build()
    }

    private fun compileShader(type: Int, code: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
        }
    }
}

private data class HoloWheelMount(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val width: Float
)

private data class BuiltHoloVehicle(
    val chassisWire: HoloBuffer,
    val bodyShell: HoloBuffer,
    val bodyWire: HoloBuffer,
    val cabinShell: HoloBuffer,
    val cabinWire: HoloBuffer,
    val grilleAndAero: HoloBuffer,
    val headlightsBase: HoloBuffer,
    val headlightsFlash: HoloBuffer,
    val wheels: List<HoloWheelMount>,
    val boundsRadius: Float,
    val centerY: Float
)

private class HoloBuffer(
    val buffer: FloatBuffer,
    val vertexCount: Int
)

private class HoloGeoBuilder {
    private val data = ArrayList<Float>(4096)

    fun addLine(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        push(x1, y1, z1, r, g, b, a)
        push(x2, y2, z2, r, g, b, a)
    }

    fun addTri(
        p1: FloatArray, p2: FloatArray, p3: FloatArray,
        r: Float, g: Float, b: Float, a: Float
    ) {
        push(p1[0], p1[1], p1[2], r, g, b, a)
        push(p2[0], p2[1], p2[2], r, g, b, a)
        push(p3[0], p3[1], p3[2], r, g, b, a)
    }

    fun addQuad(
        p1: FloatArray, p2: FloatArray, p3: FloatArray, p4: FloatArray,
        r: Float, g: Float, b: Float, a: Float
    ) {
        addTri(p1, p2, p3, r, g, b, a)
        addTri(p1, p3, p4, r, g, b, a)
    }

    fun addSculptedHoloSection(
        pointsXY: List<Pair<Float, Float>>,
        zBottomHalf: Float,
        zTopHalf: Float,
        shellBuilder: HoloGeoBuilder,
        wireR: Float, wireG: Float, wireB: Float, wireA: Float,
        shellA: Float = 0.09f
    ) {
        if (pointsXY.size < 3) return
        val n = pointsXY.size
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var cx = 0f
        var cy = 0f
        pointsXY.forEach { (x, y) ->
            cx += x
            cy += y
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        cx /= n
        cy /= n
        val spanY = (maxY - minY).coerceAtLeast(0.01f)

        fun zAt(y: Float): Float {
            val t = ((y - minY) / spanY).coerceIn(0f, 1f)
            val baseZ = zBottomHalf + (zTopHalf - zBottomHalf) * t
            val shoulder = sin(t * PI).toFloat() * 0.04f
            return (baseZ + shoulder).coerceAtLeast(0.02f)
        }

        val cFront = floatArrayOf(cx, cy, zAt(cy))
        val cBack = floatArrayOf(cx, cy, -zAt(cy))

        for (i in 0 until n) {
            val next = (i + 1) % n
            val (x1, y1) = pointsXY[i]
            val (x2, y2) = pointsXY[next]
            val z1 = zAt(y1)
            val z2 = zAt(y2)

            val f1 = floatArrayOf(x1, y1, z1)
            val f2 = floatArrayOf(x2, y2, z2)
            val b1 = floatArrayOf(x1, y1, -z1)
            val b2 = floatArrayOf(x2, y2, -z2)

            addLine(x1, y1, z1, x2, y2, z2, wireR, wireG, wireB, wireA)
            addLine(x1, y1, -z1, x2, y2, -z2, wireR, wireG, wireB, wireA)
            addLine(x1, y1, -z1, x1, y1, z1, wireR, wireG, wireB, wireA * 0.65f)

            shellBuilder.addTri(cFront, f1, f2, wireR, wireG, wireB, shellA)
            shellBuilder.addTri(cBack, b2, b1, wireR, wireG, wireB, shellA)
            shellBuilder.addQuad(b1, b2, f2, f1, wireR, wireG, wireB, shellA * 1.25f)
        }
    }

    private fun push(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, a: Float) {
        data.add(x)
        data.add(y)
        data.add(z)
        data.add(r)
        data.add(g)
        data.add(b)
        data.add(a)
    }

    fun build(): HoloBuffer {
        val floats = FloatArray(data.size)
        for (i in data.indices) floats[i] = data[i]
        val bb = ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer().apply {
            put(floats)
            position(0)
        }
        return HoloBuffer(fb, floats.size / 7)
    }
}

private object HoloVehicleBuilder {

    fun buildWheelHolo(): Pair<HoloBuffer, HoloBuffer> {
        val rings = HoloGeoBuilder()
        val spokes = HoloGeoBuilder()
        val segs = 36

        val rOuter = 1.0f
        val rInner = 0.72f
        val rBrake = 0.54f
        val zHalf = 0.44f

        for (i in 0 until segs) {
            val a1 = (i * 2.0 * PI / segs).toFloat()
            val a2 = ((i + 1) * 2.0 * PI / segs).toFloat()
            val c1 = cos(a1)
            val s1 = sin(a1)
            val c2 = cos(a2)
            val s2 = sin(a2)

            rings.addLine(c1 * rOuter, s1 * rOuter, zHalf, c2 * rOuter, s2 * rOuter, zHalf, 0.22f, 0.78f, 1.0f, 0.90f)
            rings.addLine(c1 * rOuter, s1 * rOuter, -zHalf, c2 * rOuter, s2 * rOuter, -zHalf, 0.22f, 0.78f, 1.0f, 0.65f)
            if (i % 3 == 0) {
                rings.addLine(c1 * rOuter, s1 * rOuter, -zHalf, c1 * rOuter, s1 * rOuter, zHalf, 0.16f, 0.62f, 0.95f, 0.42f)
            }

            rings.addLine(c1 * rInner, s1 * rInner, zHalf, c2 * rInner, s2 * rInner, zHalf, 0.55f, 0.92f, 1.0f, 0.95f)
            rings.addLine(c1 * rInner, s1 * rInner, -zHalf, c2 * rInner, s2 * rInner, -zHalf, 0.55f, 0.92f, 1.0f, 0.65f)
            rings.addLine(c1 * rBrake, s1 * rBrake, 0.24f, c2 * rBrake, s2 * rBrake, 0.24f, 0.20f, 0.95f, 0.72f, 0.75f)
        }

        for (p in 0 until 5) {
            val baseAng = Math.toRadians((p * 72.0)).toFloat()
            val leftAng = Math.toRadians((p * 72.0 - 13.0)).toFloat()
            val rightAng = Math.toRadians((p * 72.0 + 13.0)).toFloat()

            val sx = cos(baseAng) * 0.18f
            val sy = sin(baseAng) * 0.18f
            val lx = cos(leftAng) * rInner
            val ly = sin(leftAng) * rInner
            val rx = cos(rightAng) * rInner
            val ry = sin(rightAng) * rInner

            spokes.addLine(sx, sy, 0.30f, lx, ly, zHalf, 0.75f, 0.96f, 1.0f, 0.95f)
            spokes.addLine(sx, sy, 0.30f, rx, ry, zHalf, 0.75f, 0.96f, 1.0f, 0.95f)
        }

        return rings.build() to spokes.build()
    }

    fun build(spec: EffectiveVehicleRenderSpec): BuiltHoloVehicle {
        val bodyType = spec.bodyType
        val lx = spec.lengthScale
        val dyRoof = spec.roofHeightDelta
        val dyClr = spec.clearanceDelta

        val chassis = HoloGeoBuilder()
        val bodyShell = HoloGeoBuilder()
        val bodyWire = HoloGeoBuilder()
        val cabinShell = HoloGeoBuilder()
        val cabinWire = HoloGeoBuilder()
        val grilleAndAero = HoloGeoBuilder()
        val headlightsBase = HoloGeoBuilder()
        val headlightsFlash = HoloGeoBuilder()

        val cr = 0.26f
        val cg = 0.82f
        val cb = 1.00f

        val er = 0.20f
        val eg = 0.96f
        val eb = 0.72f

        fun scalePts(pts: List<Pair<Float, Float>>, affectRoofFromY: Float = 0.85f): List<Pair<Float, Float>> {
            return pts.map { (x, y) ->
                val ny = if (y >= affectRoofFromY) y + dyRoof + dyClr else y + dyClr
                (x * lx) to ny
            }
        }

        fun addSignatureBrandOpticsAndGrille(
            frontX: Float, headY: Float,
            rearX: Float, tailY: Float,
            zHalf: Float
        ) {
            val fx = frontX * lx
            val rx = rearX * lx
            val hy = headY + dyClr
            val ty = tailY + dyClr

            // Базовые контуры фар и задних фонарей
            headlightsBase.addLine(fx, hy, zHalf * 0.48f, fx, hy, zHalf * 0.88f, 0.82f, 0.97f, 1.0f, 1.0f)
            headlightsBase.addLine(fx, hy, -zHalf * 0.48f, fx, hy, -zHalf * 0.88f, 0.82f, 0.97f, 1.0f, 1.0f)
            headlightsBase.addLine(rx, ty, -zHalf * 0.84f, rx, ty, zHalf * 0.84f, 1.0f, 0.18f, 0.26f, 1.0f)

            // Яркие дальние лучи при моргании фарами
            headlightsFlash.addLine(fx, hy, zHalf * 0.68f, fx + 4.4f, 0.02f, zHalf * 1.45f, 0.75f, 0.98f, 1.0f, 0.95f)
            headlightsFlash.addLine(fx, hy, -zHalf * 0.68f, fx + 4.4f, 0.02f, -zHalf * 1.45f, 0.75f, 0.98f, 1.0f, 0.95f)
            headlightsFlash.addLine(fx, hy + 0.03f, zHalf * 0.55f, fx + 3.2f, 0.18f, zHalf * 0.92f, 1.0f, 1.0f, 1.0f, 0.90f)
            headlightsFlash.addLine(fx, hy + 0.03f, -zHalf * 0.55f, fx + 3.2f, 0.18f, -zHalf * 0.92f, 1.0f, 1.0f, 1.0f, 0.90f)

            // Сплошная LED-полоса сзади для современных моделей
            if (spec.hasFullWidthLightbar) {
                grilleAndAero.addLine(rx - 0.01f, ty + 0.04f, -zHalf * 0.86f, rx - 0.01f, ty + 0.04f, zHalf * 0.86f, 1.0f, 0.22f, 0.32f, 0.95f)
            }

            // Фирменная решётка радиатора и ДХО по марке
            val gTop = hy + 0.03f
            val gBot = (hy - 0.16f).coerceAtLeast(0.24f)
            when (spec.grilleStyle) {
                BrandGrilleStyle.BMW_KIDNEY -> {
                    // Двойные «ноздри» BMW + двойные «ангельские глазки»
                    for (side in listOf(-1f, 1f)) {
                        val zIn = side * zHalf * 0.06f
                        val zOut = side * zHalf * 0.36f
                        grilleAndAero.addLine(fx + 0.01f, gTop, zIn, fx + 0.01f, gTop, zOut, er, eg, eb, 1.0f)
                        grilleAndAero.addLine(fx + 0.01f, gBot, zIn, fx + 0.01f, gBot, zOut, er, eg, eb, 1.0f)
                        grilleAndAero.addLine(fx + 0.01f, gBot, zIn, fx + 0.01f, gTop, zIn, er, eg, eb, 1.0f)
                        grilleAndAero.addLine(fx + 0.01f, gBot, zOut, fx + 0.01f, gTop, zOut, er, eg, eb, 1.0f)
                        headlightsBase.addLine(fx, hy - 0.04f, side * zHalf * 0.52f, fx, hy - 0.04f, side * zHalf * 0.84f, 0.9f, 1.0f, 1.0f, 0.95f)
                    }
                }
                BrandGrilleStyle.AUDI_HEX -> {
                    // Широкая шестиугольная решётка Singleframe
                    val zW = zHalf * 0.44f
                    val zMid = zHalf * 0.52f
                    val yMid = (gTop + gBot) * 0.5f
                    grilleAndAero.addLine(fx + 0.01f, gTop, -zW, fx + 0.01f, gTop, zW, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gBot, -zW * 0.82f, fx + 0.01f, gBot, zW * 0.82f, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gTop, zW, fx + 0.01f, yMid, zMid, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, yMid, zMid, fx + 0.01f, gBot, zW * 0.82f, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gTop, -zW, fx + 0.01f, yMid, -zMid, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, yMid, -zMid, fx + 0.01f, gBot, -zW * 0.82f, er, eg, eb, 1.0f)
                }
                BrandGrilleStyle.MERCEDES_STAR -> {
                    // Трапеция с центральной планкой и звездой
                    val zW = zHalf * 0.46f
                    val yMid = (gTop + gBot) * 0.5f
                    grilleAndAero.addLine(fx + 0.01f, yMid, -zW, fx + 0.01f, yMid, zW, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.02f, yMid + 0.06f, 0f, fx + 0.02f, yMid - 0.05f, zHalf * 0.07f, 1f, 1f, 1f, 1.0f)
                    grilleAndAero.addLine(fx + 0.02f, yMid + 0.06f, 0f, fx + 0.02f, yMid - 0.05f, -zHalf * 0.07f, 1f, 1f, 1f, 1.0f)
                }
                BrandGrilleStyle.LADA_X_FACE -> {
                    // Фирменные X-бумеранги LADA по краям бампера
                    for (side in listOf(-1f, 1f)) {
                        grilleAndAero.addLine(fx + 0.01f, gTop + 0.02f, side * zHalf * 0.48f, fx + 0.01f, (gTop + gBot) * 0.5f, side * zHalf * 0.34f, er, eg, eb, 1.0f)
                        grilleAndAero.addLine(fx + 0.01f, (gTop + gBot) * 0.5f, side * zHalf * 0.34f, fx + 0.01f, gBot - 0.02f, side * zHalf * 0.50f, er, eg, eb, 1.0f)
                    }
                }
                BrandGrilleStyle.CHEVROLET_SPLIT -> {
                    // Двухъярусная решётка с горизонтальной перемычкой и логотипом-крестом
                    val zW = zHalf * 0.46f
                    val yMid = (gTop + gBot) * 0.5f
                    grilleAndAero.addLine(fx + 0.01f, gTop, -zW, fx + 0.01f, gTop, zW, er, eg, eb, 0.95f)
                    grilleAndAero.addLine(fx + 0.01f, yMid, -zW * 1.05f, fx + 0.01f, yMid, zW * 1.05f, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gBot, -zW * 0.92f, fx + 0.01f, gBot, zW * 0.92f, er, eg, eb, 0.95f)
                    grilleAndAero.addLine(fx + 0.02f, yMid + 0.03f, 0f, fx + 0.02f, yMid - 0.03f, 0f, 1f, 0.92f, 0.45f, 1.0f)
                }
                BrandGrilleStyle.KIA_TIGER -> {
                    // «Улыбка тигра» + бумеранговые ДХО
                    val zW = zHalf * 0.48f
                    grilleAndAero.addLine(fx + 0.01f, gTop, -zW, fx + 0.01f, gTop - 0.03f, 0f, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gTop - 0.03f, 0f, fx + 0.01f, gTop, zW, er, eg, eb, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gBot, -zW, fx + 0.01f, gBot, zW, er, eg, eb, 0.95f)
                }
                BrandGrilleStyle.JEEP_SLOTS -> {
                    // Вертикальные прорези внедорожной решётки
                    for (s in -3..3) {
                        val zs = zHalf * (s * 0.12f)
                        grilleAndAero.addLine(fx + 0.01f, gBot, zs, fx + 0.01f, gTop, zs, er, eg, eb, 0.95f)
                    }
                }
                BrandGrilleStyle.CHINESE_WIDE_LED -> {
                    // Сплошная передняя LED-монобровь и широкая решётка
                    grilleAndAero.addLine(fx + 0.01f, hy + 0.04f, -zHalf * 0.85f, fx + 0.01f, hy + 0.04f, zHalf * 0.85f, 0.85f, 1.0f, 1.0f, 1.0f)
                    grilleAndAero.addLine(fx + 0.01f, gBot, -zHalf * 0.52f, fx + 0.01f, gBot, zHalf * 0.52f, er, eg, eb, 0.95f)
                }
                BrandGrilleStyle.TOYOTA_TRAPEZOID, BrandGrilleStyle.GENERIC_BARS -> {
                    val zW = zHalf * 0.45f
                    grilleAndAero.addLine(fx + 0.01f, gTop, -zW * 0.85f, fx + 0.01f, gTop, zW * 0.85f, er, eg, eb, 0.92f)
                    grilleAndAero.addLine(fx + 0.01f, gBot, -zW, fx + 0.01f, gBot, zW, er, eg, eb, 0.92f)
                }
            }
        }

        fun addModelAeroAndAccessories(
            frontX: Float,
            rearX: Float,
            roofTopY: Float,
            roofRearX: Float,
            roofFrontX: Float,
            zHalf: Float
        ) {
            val fx = frontX * lx
            val rx = rearX * lx
            val rTop = roofTopY + dyRoof + dyClr

            if (spec.hasWingSpoiler) {
                val spY = rTop - 0.34f
                grilleAndAero.addLine(rx + 0.06f, spY, -zHalf * 0.70f, rx - 0.09f, spY + 0.09f, -zHalf * 0.70f, er, eg, eb, 0.98f)
                grilleAndAero.addLine(rx + 0.06f, spY, zHalf * 0.70f, rx - 0.09f, spY + 0.09f, zHalf * 0.70f, er, eg, eb, 0.98f)
                grilleAndAero.addLine(rx - 0.09f, spY + 0.09f, -zHalf * 0.74f, rx - 0.09f, spY + 0.09f, zHalf * 0.74f, er, eg, eb, 1.0f)
            }

            if (spec.hasRoofRails) {
                val x1 = roofRearX * lx
                val x2 = roofFrontX * lx
                grilleAndAero.addLine(x1, rTop + 0.05f, zHalf * 0.54f, x2, rTop + 0.05f, zHalf * 0.54f, er, eg, eb, 0.92f)
                grilleAndAero.addLine(x1, rTop + 0.05f, -zHalf * 0.54f, x2, rTop + 0.05f, -zHalf * 0.54f, er, eg, eb, 0.92f)
            }

            if (spec.hasRearSpareWheel) {
                // Запасное колесо на пятой двери внедорожника
                val spareX = rx - 0.12f
                val spareY = 0.88f + dyClr
                val spareR = 0.30f
                for (i in 0 until 16) {
                    val a1 = (i * 2.0 * PI / 16).toFloat()
                    val a2 = ((i + 1) * 2.0 * PI / 16).toFloat()
                    grilleAndAero.addLine(
                        spareX, spareY + sin(a1) * spareR, cos(a1) * spareR,
                        spareX, spareY + sin(a2) * spareR, cos(a2) * spareR,
                        er, eg, eb, 0.95f
                    )
                }
            }

            if (spec.hasDualExhaust) {
                val exY = 0.28f + dyClr
                grilleAndAero.addLine(rx - 0.02f, exY, zHalf * 0.58f, rx + 0.08f, exY, zHalf * 0.58f, er, eg, eb, 0.95f)
                grilleAndAero.addLine(rx - 0.02f, exY, -zHalf * 0.58f, rx + 0.08f, exY, -zHalf * 0.58f, er, eg, eb, 0.95f)
            }

            // Нижний спортивный диффузор / сплиттер
            grilleAndAero.addLine(fx + 0.04f, 0.25f + dyClr, -zHalf * 0.88f, fx + 0.04f, 0.25f + dyClr, zHalf * 0.88f, cr, cg, cb, 0.85f)
        }

        val wheels: List<HoloWheelMount>
        val boundsRadius: Float
        val centerY: Float

        when (bodyType) {
            VehicleBodyType.MOTORCYCLE -> {
                val r = 0.34f
                bodyWire.addSculptedHoloSection(
                    listOf(
                        -0.96f to 0.76f,
                        -0.46f to 0.64f,
                        -0.12f to 0.88f,
                        0.32f to 0.90f,
                        0.86f to 0.68f,
                        0.58f to 0.36f,
                        -0.16f to 0.36f,
                        -0.58f to 0.52f
                    ),
                    zBottomHalf = 0.12f, zTopHalf = 0.22f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.92f
                )
                cabinWire.addSculptedHoloSection(
                    listOf(0.32f to 0.90f, 0.62f to 1.12f, 0.78f to 0.74f),
                    zBottomHalf = 0.16f, zTopHalf = 0.08f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.95f
                )
                chassis.addLine(0.74f, r, 0.11f, 0.52f, 0.88f, 0.11f, er, eg, eb, 0.95f)
                chassis.addLine(0.74f, r, -0.11f, 0.52f, 0.88f, -0.11f, er, eg, eb, 0.95f)
                chassis.addLine(-0.74f, r, 0.12f, -0.16f, 0.44f, 0.14f, cr, cg, cb, 0.85f)
                chassis.addLine(-0.74f, r, -0.12f, -0.16f, 0.44f, -0.14f, cr, cg, cb, 0.85f)
                grilleAndAero.addLine(-0.20f, 0.40f, 0.18f, -0.84f, 0.58f, 0.22f, er, eg, eb, 0.95f)

                addSignatureBrandOpticsAndGrille(0.86f, 0.68f, -0.96f, 0.76f, 0.20f)
                wheels = listOf(
                    HoloWheelMount(-0.74f, r, 0f, r, 0.22f),
                    HoloWheelMount(0.74f, r, 0f, r, 0.18f)
                )
                boundsRadius = 1.45f
                centerY = 0.56f
            }

            VehicleBodyType.SEDAN -> {
                val r = 0.34f
                val zH = 0.90f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -2.06f to 0.32f,
                            -2.02f to 0.74f,
                            -1.45f to 0.79f,
                            0.92f to 0.79f,
                            1.98f to 0.66f,
                            2.06f to 0.44f,
                            1.98f to 0.28f
                        )
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.90f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.42f to 0.79f,
                            -0.84f to 1.24f,
                            0.16f to 1.24f,
                            0.90f to 0.79f
                        )
                    ),
                    zBottomHalf = zH * 0.86f, zTopHalf = zH * 0.68f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.04f, 0.58f, -2.04f, 0.68f, zH)
                addModelAeroAndAccessories(2.04f, -2.04f, 1.24f, -0.82f, 0.14f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.26f * lx, r, zH * 0.94f, r, 0.28f),
                    HoloWheelMount(-1.26f * lx, r, -zH * 0.94f, r, 0.28f),
                    HoloWheelMount(1.30f * lx, r, zH * 0.94f, r, 0.28f),
                    HoloWheelMount(1.30f * lx, r, -zH * 0.94f, r, 0.28f)
                )
                boundsRadius = 2.30f * lx
                centerY = 0.62f + dyClr * 0.5f
            }

            VehicleBodyType.COUPE -> {
                val r = 0.35f
                val zH = 0.94f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -2.04f to 0.30f,
                            -1.96f to 0.75f,
                            0.88f to 0.77f,
                            2.02f to 0.58f,
                            2.10f to 0.38f,
                            2.00f to 0.26f
                        )
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.90f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.92f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.28f to 0.76f,
                            -0.66f to 1.15f,
                            0.24f to 1.15f,
                            0.86f to 0.77f
                        )
                    ),
                    zBottomHalf = zH * 0.84f, zTopHalf = zH * 0.68f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.95f
                )
                addSignatureBrandOpticsAndGrille(2.08f, 0.52f, -2.00f, 0.68f, zH)
                addModelAeroAndAccessories(2.08f, -2.00f, 1.15f, -0.64f, 0.22f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.24f * lx, r, zH * 0.95f, r, 0.32f),
                    HoloWheelMount(-1.24f * lx, r, -zH * 0.95f, r, 0.32f),
                    HoloWheelMount(1.32f * lx, r, zH * 0.95f, r, 0.30f),
                    HoloWheelMount(1.32f * lx, r, -zH * 0.95f, r, 0.30f)
                )
                boundsRadius = 2.32f * lx
                centerY = 0.58f
            }

            VehicleBodyType.HATCHBACK_5D -> {
                val r = 0.33f
                val zH = 0.88f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.84f to 0.32f,
                            -1.76f to 0.80f,
                            0.88f to 0.78f,
                            1.88f to 0.64f,
                            1.94f to 0.42f,
                            1.86f to 0.28f
                        )
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.88f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.74f to 0.80f,
                            -1.56f to 1.22f,
                            0.12f to 1.24f,
                            0.86f to 0.78f
                        )
                    ),
                    zBottomHalf = zH * 0.86f, zTopHalf = zH * 0.70f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(1.92f, 0.56f, -1.78f, 0.78f, zH)
                addModelAeroAndAccessories(1.92f, -1.78f, 1.24f, -1.52f, 0.10f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.14f * lx, r, zH * 0.94f, r, 0.27f),
                    HoloWheelMount(-1.14f * lx, r, -zH * 0.94f, r, 0.27f),
                    HoloWheelMount(1.22f * lx, r, zH * 0.94f, r, 0.27f),
                    HoloWheelMount(1.22f * lx, r, -zH * 0.94f, r, 0.27f)
                )
                boundsRadius = 2.15f * lx
                centerY = 0.62f
            }

            VehicleBodyType.HATCHBACK_3D -> {
                val r = 0.34f
                val zH = 0.90f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.76f to 0.32f,
                            -1.66f to 0.78f,
                            0.92f to 0.76f,
                            1.88f to 0.62f,
                            1.94f to 0.40f,
                            1.86f to 0.28f
                        )
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.88f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.92f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.64f to 0.78f,
                            -1.44f to 1.20f,
                            0.18f to 1.22f,
                            0.90f to 0.76f
                        )
                    ),
                    zBottomHalf = zH * 0.86f, zTopHalf = zH * 0.70f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(1.92f, 0.55f, -1.70f, 0.78f, zH)
                addModelAeroAndAccessories(1.92f, -1.70f, 1.22f, -1.40f, 0.16f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.08f * lx, r, zH * 0.95f, r, 0.29f),
                    HoloWheelMount(-1.08f * lx, r, -zH * 0.95f, r, 0.29f),
                    HoloWheelMount(1.22f * lx, r, zH * 0.95f, r, 0.29f),
                    HoloWheelMount(1.22f * lx, r, -zH * 0.95f, r, 0.29f)
                )
                boundsRadius = 2.12f * lx
                centerY = 0.62f
            }

            VehicleBodyType.WAGON -> {
                val r = 0.34f
                val zH = 0.90f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -2.06f to 0.32f,
                            -2.00f to 0.80f,
                            0.92f to 0.78f,
                            1.98f to 0.66f,
                            2.04f to 0.44f,
                            1.96f to 0.28f
                        )
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.88f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.98f to 0.80f,
                            -1.86f to 1.22f,
                            0.18f to 1.24f,
                            0.90f to 0.78f
                        )
                    ),
                    zBottomHalf = zH * 0.86f, zTopHalf = zH * 0.70f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.02f, 0.58f, -2.02f, 0.76f, zH)
                addModelAeroAndAccessories(2.02f, -2.02f, 1.24f, -1.80f, 0.16f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.28f * lx, r, zH * 0.94f, r, 0.28f),
                    HoloWheelMount(-1.28f * lx, r, -zH * 0.94f, r, 0.28f),
                    HoloWheelMount(1.30f * lx, r, zH * 0.94f, r, 0.28f),
                    HoloWheelMount(1.30f * lx, r, -zH * 0.94f, r, 0.28f)
                )
                boundsRadius = 2.30f * lx
                centerY = 0.62f
            }

            VehicleBodyType.CROSSOVER -> {
                val r = 0.38f
                val zH = 0.94f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.96f to 0.38f,
                            -1.88f to 0.88f,
                            0.94f to 0.88f,
                            1.96f to 0.74f,
                            2.02f to 0.50f,
                            1.94f to 0.34f
                        )
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.90f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.86f to 0.88f,
                            -1.70f to 1.34f,
                            0.18f to 1.36f,
                            0.92f to 0.88f
                        )
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.72f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.00f, 0.66f, -1.92f, 0.84f, zH)
                addModelAeroAndAccessories(2.00f, -1.92f, 1.36f, -1.64f, 0.16f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.22f * lx, r, zH * 0.95f, r, 0.30f),
                    HoloWheelMount(-1.22f * lx, r, -zH * 0.95f, r, 0.30f),
                    HoloWheelMount(1.28f * lx, r, zH * 0.95f, r, 0.30f),
                    HoloWheelMount(1.28f * lx, r, -zH * 0.95f, r, 0.30f)
                )
                boundsRadius = 2.28f * lx
                centerY = 0.68f
            }

            VehicleBodyType.SUV -> {
                val r = 0.42f
                val zH = 0.98f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.96f to 0.42f,
                            -1.92f to 0.96f,
                            0.92f to 0.96f,
                            2.00f to 0.90f,
                            2.04f to 0.44f
                        )
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.92f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.90f to 0.96f,
                            -1.82f to 1.48f,
                            0.26f to 1.48f,
                            0.90f to 0.96f
                        )
                    ),
                    zBottomHalf = zH * 0.90f, zTopHalf = zH * 0.78f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.02f, 0.78f, -1.94f, 0.92f, zH)
                addModelAeroAndAccessories(2.02f, -1.94f, 1.48f, -1.76f, 0.24f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.22f * lx, r, zH * 0.96f, r, 0.33f),
                    HoloWheelMount(-1.22f * lx, r, -zH * 0.96f, r, 0.33f),
                    HoloWheelMount(1.32f * lx, r, zH * 0.96f, r, 0.33f),
                    HoloWheelMount(1.32f * lx, r, -zH * 0.96f, r, 0.33f)
                )
                boundsRadius = 2.34f * lx
                centerY = 0.74f
            }

            VehicleBodyType.PICKUP -> {
                val r = 0.41f
                val zH = 0.96f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -2.08f to 0.42f,
                            -2.04f to 0.96f,
                            1.02f to 0.96f,
                            2.04f to 0.90f,
                            2.06f to 0.44f
                        )
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.92f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -0.64f to 0.96f,
                            -0.56f to 1.46f,
                            0.46f to 1.46f,
                            1.00f to 0.96f
                        )
                    ),
                    zBottomHalf = zH * 0.90f, zTopHalf = zH * 0.80f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.04f, 0.78f, -2.06f, 0.84f, zH)
                addModelAeroAndAccessories(2.04f, -2.06f, 1.46f, -0.52f, 0.42f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.32f * lx, r, zH * 0.96f, r, 0.32f),
                    HoloWheelMount(-1.32f * lx, r, -zH * 0.96f, r, 0.32f),
                    HoloWheelMount(1.36f * lx, r, zH * 0.96f, r, 0.32f),
                    HoloWheelMount(1.36f * lx, r, -zH * 0.96f, r, 0.32f)
                )
                boundsRadius = 2.38f * lx
                centerY = 0.72f
            }

            VehicleBodyType.MINIVAN -> {
                val r = 0.35f
                val zH = 0.94f
                bodyWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -2.02f to 0.34f,
                            -1.96f to 0.88f,
                            1.42f to 0.88f,
                            1.98f to 0.68f,
                            2.02f to 0.44f,
                            1.96f to 0.30f
                        )
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.90f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    scalePts(
                        listOf(
                            -1.94f to 0.88f,
                            -1.86f to 1.38f,
                            0.48f to 1.40f,
                            1.40f to 0.88f
                        )
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.76f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.00f, 0.62f, -1.98f, 0.84f, zH)
                addModelAeroAndAccessories(2.00f, -1.98f, 1.40f, -1.80f, 0.44f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.26f * lx, r, zH * 0.94f, r, 0.28f),
                    HoloWheelMount(-1.26f * lx, r, -zH * 0.94f, r, 0.28f),
                    HoloWheelMount(1.32f * lx, r, zH * 0.94f, r, 0.28f),
                    HoloWheelMount(1.32f * lx, r, -zH * 0.94f, r, 0.28f)
                )
                boundsRadius = 2.32f * lx
                centerY = 0.70f
            }

            VehicleBodyType.CAMPER -> {
                val r = 0.36f
                val zH = 0.98f
                bodyWire.addSculptedHoloSection(
                    listOf(
                        -2.08f to 0.36f,
                        -2.08f to 0.94f,
                        1.52f to 0.92f,
                        2.04f to 0.78f,
                        2.06f to 0.36f
                    ),
                    zBottomHalf = zH, zTopHalf = zH * 0.96f,
                    shellBuilder = bodyShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.90f
                )
                cabinWire.addSculptedHoloSection(
                    listOf(
                        -2.08f to 0.94f,
                        -2.08f to 1.72f,
                        1.18f to 1.72f,
                        1.38f to 1.44f,
                        0.96f to 1.38f,
                        1.50f to 0.92f
                    ),
                    zBottomHalf = zH * 0.94f, zTopHalf = zH * 0.88f,
                    shellBuilder = cabinShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(2.04f, 0.66f, -2.08f, 0.76f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.28f, r, zH * 0.94f, r, 0.29f),
                    HoloWheelMount(-1.28f, r, -zH * 0.94f, r, 0.29f),
                    HoloWheelMount(1.36f, r, zH * 0.94f, r, 0.29f),
                    HoloWheelMount(1.36f, r, -zH * 0.94f, r, 0.29f)
                )
                boundsRadius = 2.48f
                centerY = 0.86f
            }

            VehicleBodyType.TRACTOR_TRUCK -> {
                val r = 0.38f
                val zH = 0.98f
                bodyWire.addSculptedHoloSection(
                    listOf(
                        -1.88f to 0.42f,
                        -1.88f to 0.64f,
                        0.12f to 0.64f,
                        0.12f to 0.42f
                    ),
                    zBottomHalf = zH * 0.82f, zTopHalf = zH * 0.82f,
                    shellBuilder = bodyShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.88f
                )
                cabinWire.addSculptedHoloSection(
                    listOf(
                        0.12f to 0.44f,
                        0.12f to 1.84f,
                        1.26f to 1.84f,
                        1.74f to 1.54f,
                        1.98f to 0.92f,
                        1.98f to 0.42f
                    ),
                    zBottomHalf = zH, zTopHalf = zH * 0.86f,
                    shellBuilder = cabinShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(1.98f, 0.64f, -1.88f, 0.56f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.55f, r, zH * 0.94f, r, 0.32f),
                    HoloWheelMount(-1.55f, r, -zH * 0.94f, r, 0.32f),
                    HoloWheelMount(-0.72f, r, zH * 0.94f, r, 0.32f),
                    HoloWheelMount(-0.72f, r, -zH * 0.94f, r, 0.32f),
                    HoloWheelMount(1.42f, r, zH * 0.94f, r, 0.30f),
                    HoloWheelMount(1.42f, r, -zH * 0.94f, r, 0.30f)
                )
                boundsRadius = 2.46f
                centerY = 0.90f
            }

            VehicleBodyType.CARGO_TRUCK -> {
                val r = 0.38f
                val zH = 0.98f
                bodyWire.addSculptedHoloSection(
                    listOf(
                        -2.06f to 0.44f,
                        -2.06f to 1.82f,
                        0.72f to 1.82f,
                        0.72f to 0.44f
                    ),
                    zBottomHalf = zH, zTopHalf = zH,
                    shellBuilder = bodyShell, wireR = er, wireG = eg, wireB = eb, wireA = 0.88f
                )
                cabinWire.addSculptedHoloSection(
                    listOf(
                        0.74f to 0.44f,
                        0.74f to 1.62f,
                        1.48f to 1.62f,
                        1.98f to 0.96f,
                        2.00f to 0.44f
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.84f,
                    shellBuilder = cabinShell, wireR = cr, wireG = cg, wireB = cb, wireA = 0.92f
                )
                addSignatureBrandOpticsAndGrille(1.98f, 0.66f, -2.06f, 0.66f, zH)
                wheels = listOf(
                    HoloWheelMount(-1.48f, r, zH * 0.94f, r, 0.32f),
                    HoloWheelMount(-1.48f, r, -zH * 0.94f, r, 0.32f),
                    HoloWheelMount(-0.66f, r, zH * 0.94f, r, 0.32f),
                    HoloWheelMount(-0.66f, r, -zH * 0.94f, r, 0.32f),
                    HoloWheelMount(1.42f, r, zH * 0.94f, r, 0.30f),
                    HoloWheelMount(1.42f, r, -zH * 0.94f, r, 0.30f)
                )
                boundsRadius = 2.50f
                centerY = 0.90f
            }
        }

        // Общая силовая рама и мосты подвески для 4+ колёсных авто
        if (bodyType != VehicleBodyType.MOTORCYCLE) {
            val fX = 1.75f * lx
            val rX = -1.75f * lx
            chassis.addLine(rX, 0.28f, 0.52f, fX, 0.28f, 0.52f, er, eg, eb, 0.88f)
            chassis.addLine(rX, 0.28f, -0.52f, fX, 0.28f, -0.52f, er, eg, eb, 0.88f)
            chassis.addLine(rX, 0.28f, -0.52f, rX, 0.28f, 0.52f, er, eg, eb, 0.85f)
            chassis.addLine(fX, 0.28f, -0.52f, fX, 0.28f, 0.52f, er, eg, eb, 0.85f)
            chassis.addLine(-1.25f * lx, 0.30f, -0.78f, -1.25f * lx, 0.30f, 0.78f, cr, cg, cb, 0.90f)
            chassis.addLine(1.30f * lx, 0.30f, -0.78f, 1.30f * lx, 0.30f, 0.78f, cr, cg, cb, 0.90f)
        }

        return BuiltHoloVehicle(
            chassisWire = chassis.build(),
            bodyShell = bodyShell.build(),
            bodyWire = bodyWire.build(),
            cabinShell = cabinShell.build(),
            cabinWire = cabinWire.build(),
            grilleAndAero = grilleAndAero.build(),
            headlightsBase = headlightsBase.build(),
            headlightsFlash = headlightsFlash.build(),
            wheels = wheels,
            boundsRadius = boundsRadius,
            centerY = centerY
        )
    }
}

// =========================================================================================
// 2D-ПРЕВЬЮ КУЗОВА ДЛЯ НАСТРОЕК ВНЕШНЕГО ВИДА
// =========================================================================================

fun DrawScope.DrawDetailedVehicle(
    bodyType: VehicleBodyType,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    wheelRotation: Float,
    canvasWidth: Float,
    lightSweepPhase: Float = 0.55f,
    renderSpec: EffectiveVehicleRenderSpec? = null
) {
    val liquidPearlBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFFFFFFFF),
            0.22f to Color(0xFFF8FAFC),
            0.46f to Color(0xFF94A3B8),
            0.52f to Color(0xFFFFFFFF),
            0.74f to Color(0xFFCBD5E1),
            0.92f to Color(0xFF334155),
            1.00f to Color(0xFF090E1A)
        ),
        startY = top,
        endY = top + height
    )

    val cargoBoxBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF475569)),
        startY = top,
        endY = top + height
    )

    val tintedGlassBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF050A14).copy(alpha = 0.94f),
            Color(0xFF132846).copy(alpha = 0.84f),
            Color(0xFF070E1A).copy(alpha = 0.95f)
        ),
        startY = top + height * 0.12f,
        endY = top + height * 0.56f
    )

    val chromeTrimColor = Color(0xFFF1F5F9).copy(alpha = 0.92f)
    val outerRimColor = Color(0xFFCBD5E1).copy(alpha = 0.88f)

    fun drawWheel(cx: Float, cy: Float, radius: Float) {
        drawCircle(color = Color(0xFF060A12), radius = radius * 1.15f, center = Offset(cx, cy))
        drawCircle(color = Color(0xFF0F172A), radius = radius, center = Offset(cx, cy))
        val rimR = radius * 0.70f
        drawCircle(color = Color(0xFF060A12), radius = rimR, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFFF8FAFC),
            radius = rimR,
            center = Offset(cx, cy),
            style = Stroke(width = 2.0f)
        )
        rotate(degrees = wheelRotation, pivot = Offset(cx, cy)) {
            for (i in 0 until 5) {
                val a1 = Math.toRadians((i * 72.0 - 11.0)).toFloat()
                val a2 = Math.toRadians((i * 72.0 + 11.0)).toFloat()
                drawLine(
                    color = Color.White,
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(a1) * (rimR - 1f), cy + sin(a1) * (rimR - 1f)),
                    strokeWidth = 1.8f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White,
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(a2) * (rimR - 1f), cy + sin(a2) * (rimR - 1f)),
                    strokeWidth = 1.8f,
                    cap = StrokeCap.Round
                )
            }
        }
        drawCircle(color = Color(0xFF38BDF8), radius = rimR * 0.16f, center = Offset(cx, cy))
    }

    val isHighWheel = bodyType in listOf(
        VehicleBodyType.SUV, VehicleBodyType.PICKUP,
        VehicleBodyType.TRACTOR_TRUCK, VehicleBodyType.CARGO_TRUCK
    )
    val wheelR = if (bodyType == VehicleBodyType.MOTORCYCLE) {
        height * 0.25f
    } else if (isHighWheel) {
        height * 0.24f
    } else {
        height * 0.21f
    }
    val wheelY = top + height - wheelR
    val rearX = left + width * 0.22f
    val frontX = left + width * 0.80f

    if (bodyType == VehicleBodyType.CARGO_TRUCK) {
        val box = Path().apply {
            moveTo(left + width * 0.04f, top + height * 0.72f)
            lineTo(left + width * 0.04f, top + height * 0.08f)
            lineTo(left + width * 0.63f, top + height * 0.08f)
            lineTo(left + width * 0.63f, top + height * 0.72f)
            close()
        }
        drawPath(box, brush = cargoBoxBrush)
        drawPath(box, color = outerRimColor, style = Stroke(width = 1.4f))

        val cab = Path().apply {
            moveTo(left + width * 0.65f, top + height * 0.72f)
            lineTo(left + width * 0.65f, top + height * 0.16f)
            lineTo(left + width * 0.83f, top + height * 0.16f)
            lineTo(left + width * 0.96f, top + height * 0.48f)
            lineTo(left + width * 0.96f, top + height * 0.72f)
            close()
        }
        drawPath(cab, brush = liquidPearlBrush)
        drawPath(cab, color = outerRimColor, style = Stroke(width = 1.4f))

        val cabGlass = Path().apply {
            moveTo(left + width * 0.74f, top + height * 0.44f)
            lineTo(left + width * 0.74f, top + height * 0.21f)
            lineTo(left + width * 0.82f, top + height * 0.21f)
            lineTo(left + width * 0.92f, top + height * 0.44f)
            close()
        }
        drawPath(cabGlass, brush = tintedGlassBrush)
        drawPath(cabGlass, color = chromeTrimColor, style = Stroke(width = 1.2f))

        drawCircle(color = Color(0xFFEF4444), radius = 4.5f, center = Offset(left + width * 0.05f, top + height * 0.62f))
        drawCircle(color = Color(0xFF7DD3FC), radius = 5.0f, center = Offset(left + width * 0.94f, top + height * 0.60f))

        drawWheel(left + width * 0.17f, wheelY, wheelR)
        drawWheel(left + width * 0.38f, wheelY, wheelR)
        drawWheel(left + width * 0.82f, wheelY, wheelR)
        return
    }

    val body = Path().apply {
        when (bodyType) {
            VehicleBodyType.MOTORCYCLE -> {
                moveTo(left + width * 0.22f, top + height * 0.72f)
                lineTo(left + width * 0.16f, top + height * 0.42f)
                lineTo(left + width * 0.42f, top + height * 0.48f)
                lineTo(left + width * 0.56f, top + height * 0.28f)
                lineTo(left + width * 0.74f, top + height * 0.36f)
                lineTo(left + width * 0.84f, top + height * 0.54f)
                lineTo(left + width * 0.64f, top + height * 0.74f)
                close()
            }
            VehicleBodyType.COUPE -> {
                moveTo(left + width * 0.05f, top + height * 0.76f)
                lineTo(left + width * 0.08f, top + height * 0.48f)
                lineTo(left + width * 0.26f, top + height * 0.25f)
                lineTo(left + width * 0.53f, top + height * 0.25f)
                lineTo(left + width * 0.74f, top + height * 0.48f)
                lineTo(left + width * 0.97f, top + height * 0.58f)
                lineTo(left + width * 0.96f, top + height * 0.77f)
                close()
            }
            VehicleBodyType.HATCHBACK_5D -> {
                moveTo(left + width * 0.08f, top + height * 0.75f)
                lineTo(left + width * 0.15f, top + height * 0.23f)
                lineTo(left + width * 0.55f, top + height * 0.23f)
                lineTo(left + width * 0.73f, top + height * 0.47f)
                lineTo(left + width * 0.95f, top + height * 0.57f)
                lineTo(left + width * 0.94f, top + height * 0.76f)
                close()
            }
            VehicleBodyType.HATCHBACK_3D -> {
                moveTo(left + width * 0.10f, top + height * 0.75f)
                lineTo(left + width * 0.19f, top + height * 0.24f)
                lineTo(left + width * 0.56f, top + height * 0.24f)
                lineTo(left + width * 0.74f, top + height * 0.48f)
                lineTo(left + width * 0.94f, top + height * 0.58f)
                lineTo(left + width * 0.93f, top + height * 0.76f)
                close()
            }
            VehicleBodyType.WAGON -> {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                lineTo(left + width * 0.09f, top + height * 0.23f)
                lineTo(left + width * 0.56f, top + height * 0.23f)
                lineTo(left + width * 0.74f, top + height * 0.46f)
                lineTo(left + width * 0.96f, top + height * 0.56f)
                lineTo(left + width * 0.95f, top + height * 0.76f)
                close()
            }
            VehicleBodyType.CROSSOVER -> {
                moveTo(left + width * 0.06f, top + height * 0.73f)
                lineTo(left + width * 0.11f, top + height * 0.19f)
                lineTo(left + width * 0.56f, top + height * 0.19f)
                lineTo(left + width * 0.74f, top + height * 0.42f)
                lineTo(left + width * 0.96f, top + height * 0.50f)
                lineTo(left + width * 0.95f, top + height * 0.74f)
                close()
            }
            VehicleBodyType.SUV -> {
                moveTo(left + width * 0.05f, top + height * 0.72f)
                lineTo(left + width * 0.07f, top + height * 0.14f)
                lineTo(left + width * 0.60f, top + height * 0.14f)
                lineTo(left + width * 0.73f, top + height * 0.40f)
                lineTo(left + width * 0.96f, top + height * 0.44f)
                lineTo(left + width * 0.96f, top + height * 0.72f)
                close()
            }
            VehicleBodyType.PICKUP -> {
                moveTo(left + width * 0.04f, top + height * 0.72f)
                lineTo(left + width * 0.05f, top + height * 0.42f)
                lineTo(left + width * 0.41f, top + height * 0.42f)
                lineTo(left + width * 0.44f, top + height * 0.16f)
                lineTo(left + width * 0.65f, top + height * 0.16f)
                lineTo(left + width * 0.76f, top + height * 0.42f)
                lineTo(left + width * 0.96f, top + height * 0.46f)
                lineTo(left + width * 0.96f, top + height * 0.72f)
                close()
            }
            VehicleBodyType.MINIVAN -> {
                moveTo(left + width * 0.05f, top + height * 0.74f)
                lineTo(left + width * 0.08f, top + height * 0.16f)
                lineTo(left + width * 0.64f, top + height * 0.16f)
                lineTo(left + width * 0.84f, top + height * 0.44f)
                lineTo(left + width * 0.96f, top + height * 0.54f)
                lineTo(left + width * 0.95f, top + height * 0.75f)
                close()
            }
            VehicleBodyType.CAMPER -> {
                moveTo(left + width * 0.05f, top + height * 0.74f)
                lineTo(left + width * 0.05f, top + height * 0.08f)
                lineTo(left + width * 0.76f, top + height * 0.08f)
                lineTo(left + width * 0.72f, top + height * 0.24f)
                lineTo(left + width * 0.84f, top + height * 0.44f)
                lineTo(left + width * 0.96f, top + height * 0.52f)
                lineTo(left + width * 0.95f, top + height * 0.74f)
                close()
            }
            VehicleBodyType.TRACTOR_TRUCK -> {
                moveTo(left + width * 0.06f, top + height * 0.72f)
                lineTo(left + width * 0.06f, top + height * 0.58f)
                lineTo(left + width * 0.54f, top + height * 0.58f)
                lineTo(left + width * 0.54f, top + height * 0.08f)
                lineTo(left + width * 0.81f, top + height * 0.08f)
                lineTo(left + width * 0.95f, top + height * 0.44f)
                lineTo(left + width * 0.95f, top + height * 0.72f)
                close()
            }
            else -> {
                moveTo(left + width * 0.05f, top + height * 0.75f)
                lineTo(left + width * 0.07f, top + height * 0.46f)
                lineTo(left + width * 0.18f, top + height * 0.45f)
                lineTo(left + width * 0.34f, top + height * 0.22f)
                lineTo(left + width * 0.55f, top + height * 0.22f)
                lineTo(left + width * 0.73f, top + height * 0.46f)
                lineTo(left + width * 0.96f, top + height * 0.56f)
                lineTo(left + width * 0.95f, top + height * 0.76f)
                close()
            }
        }
    }

    drawPath(body, brush = liquidPearlBrush)
    clipPath(body) {
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(left + width * 0.08f, top + height * 0.50f),
            end = Offset(left + width * 0.92f, top + height * 0.51f),
            strokeWidth = 2.0f
        )
    }
    drawPath(body, color = outerRimColor, style = Stroke(width = 1.4f, join = StrokeJoin.Round))

    if (renderSpec?.hasModelEnhancements == true) {
        drawLine(
            color = Color(0xFF34D399),
            start = Offset(left + width * 0.10f, top + height * 0.73f),
            end = Offset(left + width * 0.94f, top + height * 0.73f),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round
        )
    }

    val glass = Path().apply {
        when (bodyType) {
            VehicleBodyType.MOTORCYCLE -> {
                moveTo(left + width * 0.58f, top + height * 0.30f)
                lineTo(left + width * 0.66f, top + height * 0.16f)
                lineTo(left + width * 0.74f, top + height * 0.35f)
                close()
            }
            VehicleBodyType.PICKUP -> {
                moveTo(left + width * 0.46f, top + height * 0.40f)
                lineTo(left + width * 0.47f, top + height * 0.20f)
                lineTo(left + width * 0.63f, top + height * 0.20f)
                lineTo(left + width * 0.72f, top + height * 0.40f)
                close()
            }
            VehicleBodyType.TRACTOR_TRUCK -> {
                moveTo(left + width * 0.72f, top + height * 0.42f)
                lineTo(left + width * 0.72f, top + height * 0.14f)
                lineTo(left + width * 0.80f, top + height * 0.14f)
                lineTo(left + width * 0.91f, top + height * 0.42f)
                close()
            }
            VehicleBodyType.CAMPER -> {
                moveTo(left + width * 0.68f, top + height * 0.42f)
                lineTo(left + width * 0.68f, top + height * 0.24f)
                lineTo(left + width * 0.74f, top + height * 0.24f)
                lineTo(left + width * 0.82f, top + height * 0.42f)
                close()
            }
            VehicleBodyType.SUV, VehicleBodyType.CROSSOVER, VehicleBodyType.MINIVAN -> {
                moveTo(left + width * 0.12f, top + height * 0.40f)
                lineTo(left + width * 0.14f, top + height * 0.19f)
                lineTo(left + width * 0.57f, top + height * 0.19f)
                lineTo(left + width * 0.70f, top + height * 0.40f)
                close()
            }
            VehicleBodyType.HATCHBACK_5D, VehicleBodyType.HATCHBACK_3D, VehicleBodyType.WAGON -> {
                moveTo(left + width * 0.13f, top + height * 0.43f)
                lineTo(left + width * 0.18f, top + height * 0.26f)
                lineTo(left + width * 0.54f, top + height * 0.26f)
                lineTo(left + width * 0.69f, top + height * 0.43f)
                close()
            }
            else -> {
                moveTo(left + width * 0.20f, top + height * 0.43f)
                lineTo(left + width * 0.33f, top + height * 0.26f)
                lineTo(left + width * 0.52f, top + height * 0.26f)
                lineTo(left + width * 0.68f, top + height * 0.43f)
                close()
            }
        }
    }
    drawPath(glass, brush = tintedGlassBrush)
    drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.2f))

    if (bodyType == VehicleBodyType.MOTORCYCLE) {
        drawCircle(color = Color(0xFFEF4444), radius = 4f, center = Offset(left + width * 0.18f, top + height * 0.44f))
        drawCircle(color = Color(0xFF7DD3FC), radius = 4.5f, center = Offset(left + width * 0.82f, top + height * 0.50f))
        drawWheel(left + width * 0.26f, wheelY, wheelR)
        drawWheel(left + width * 0.76f, wheelY, wheelR)
    } else if (bodyType == VehicleBodyType.TRACTOR_TRUCK) {
        drawCircle(color = Color(0xFFEF4444), radius = 4f, center = Offset(left + width * 0.07f, top + height * 0.64f))
        drawCircle(color = Color(0xFF7DD3FC), radius = 5f, center = Offset(left + width * 0.93f, top + height * 0.58f))
        drawWheel(left + width * 0.17f, wheelY, wheelR)
        drawWheel(left + width * 0.38f, wheelY, wheelR)
        drawWheel(left + width * 0.82f, wheelY, wheelR)
    } else {
        drawCircle(color = Color(0xFFEF4444), radius = 4.5f, center = Offset(left + width * 0.07f, top + height * 0.50f))
        drawCircle(color = Color(0xFF7DD3FC), radius = 5f, center = Offset(left + width * 0.93f, top + height * 0.58f))
        drawWheel(rearX, wheelY, wheelR)
        drawWheel(frontX, wheelY, wheelR)
    }
}
