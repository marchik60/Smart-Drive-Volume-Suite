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
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.smartvolume.pro.data.HardwareInfo
import com.smartvolume.pro.data.SettingsStore
import com.smartvolume.pro.data.VehicleBodyType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun SplashOverlayScreen(
    visible: Boolean,
    context: Context,
    onDismiss: () -> Unit
) {
    var targetProgress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            targetProgress = 1f
        }
    }

    val loadingProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 2500, easing = FastOutSlowInEasing),
        label = "splashProgress"
    )

    val versionTag = remember(context) {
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
        if (SettingsStore.isProActive) "v. $ver PRO" else "v. $ver"
    }

    val bodyType = SettingsStore.vehicleBodyType
    val bodyLabel = AppStrings.vehicleBodyName(bodyType)

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(420))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF01040B))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        ) {
            CinematicOpenGL3DView(
                bodyType = bodyType,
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
                                Color(0xFF01040B).copy(alpha = 0.88f),
                                Color(0xFF01040B).copy(alpha = 0.45f),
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
                                Color(0xFF01040B).copy(alpha = 0.85f)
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
                            text = "$platformKind • ${Build.MODEL} • $bodyLabel",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val limiterActive = SettingsStore.speedLimiterEnabled
                    val totalLimit = SettingsStore.speedLimitKmh + SettingsStore.speedLimitOffsetKmh
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF071122).copy(alpha = 0.88f),
                        border = BorderStroke(
                            1.dp,
                            if (limiterActive) Color(0xFF34D399).copy(alpha = 0.62f)
                            else Color(0xFF38BDF8).copy(alpha = 0.40f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = if (limiterActive) Color(0xFF34D399) else Color(0xFF38BDF8),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (limiterActive) {
                                    AppStrings.tr(
                                        "ЛИМИТАТОР: ${SettingsStore.speedLimitKmh} + ${SettingsStore.speedLimitOffsetKmh} ($totalLimit км/ч) • АКТИВЕН",
                                        "LIMITER: ${SettingsStore.speedLimitKmh} + ${SettingsStore.speedLimitOffsetKmh} ($totalLimit km/h) • ON"
                                    )
                                } else {
                                    AppStrings.tr(
                                        "ДОПУСК ЛИМИТАТОРА: +${SettingsStore.speedLimitOffsetKmh} км/ч • ГОТОВ",
                                        "LIMITER OFFSET: +${SettingsStore.speedLimitOffsetKmh} km/h • READY"
                                    )
                                },
                                color = if (limiterActive) Color(0xFFA7F3D0) else Color(0xFFBAE6FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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
                Text(
                    text = AppStrings.tr(
                        "Инициализация 3D-кокпита, GPS и голосового ядра... [$pct%]",
                        "Initializing 3D cockpit, GPS & neural voice... [$pct%]"
                    ),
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
                        "3D МОДЕЛЬ: ${bodyLabel.uppercase()} • ДОПУСК +${SettingsStore.speedLimitOffsetKmh} КМ/Ч",
                        "3D MODEL: ${bodyLabel.uppercase()} • OFFSET +${SettingsStore.speedLimitOffsetKmh} KM/H"
                    ),
                    color = Color(0xFF7DD3FC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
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
private fun CinematicOpenGL3DView(
    bodyType: VehicleBodyType,
    modifier: Modifier = Modifier
) {
    val renderer = remember(bodyType) { Autobahn3DRenderer(bodyType) }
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
            renderer.updateBodyType(bodyType)
            view.onResume()
        }
    )
}

// =========================================================================================
// ПРОДВИНУТЫЙ 3D-ДВИЖОК OPENGL ES 2.0 (СОВМЕСТИМ С ANDROID 7.0 - 16, ВКЛЮЧАЯ ГУ БЕЗ GOOGLE)
// =========================================================================================

private class Autobahn3DRenderer(initialBody: VehicleBodyType) : GLSurfaceView.Renderer {

    @Volatile
    private var currentBody: VehicleBodyType = initialBody
    private var builtBody: VehicleBodyType? = null

    private var programId = 0
    private var uMVPMatrixLoc = 0
    private var uModelMatrixLoc = 0
    private var uLightDirLoc = 0
    private var uCameraPosLoc = 0
    private var uMaterialTypeLoc = 0
    private var uAlphaMultLoc = 0
    private var uTimeLoc = 0
    private var aPositionLoc = 0
    private var aNormalLoc = 0
    private var aColorLoc = 0

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var startTimeMs = SystemClock.elapsedRealtime()

    private var vehicleStaticMesh: MeshBuffer? = null
    private var vehicleGlowMesh: MeshBuffer? = null
    private var wheelSpokesMesh: MeshBuffer? = null
    private var wheelTireRimMesh: MeshBuffer? = null
    private var wheelPositions: List<WheelMount> = emptyList()

    private var roadMesh: MeshBuffer? = null
    private var roadStripesMesh: MeshBuffer? = null
    private var lightPolesMesh: MeshBuffer? = null
    private var cityBuildingsMesh: MeshBuffer? = null

    fun updateBodyType(body: VehicleBodyType) {
        currentBody = body
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.006f, 0.014f, 0.038f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vertexShaderCode = """
            uniform mat4 uMVPMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec4 aColor;
            varying vec3 vWorldPos;
            varying vec3 vWorldNormal;
            varying vec4 vColor;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vWorldNormal = normalize(mat3(uModelMatrix) * aNormal);
                vColor = aColor;
                gl_Position = uMVPMatrix * vec4(aPosition, 1.0);
            }
        """.trimIndent()

        // Студийный GLSL ES 2.0 шейдер:
        // materialType 0 = автоэмаль Liquid Pearl / Clearcoat + френель + переливы фонарей
        // materialType 1 = HDR-подобная самосветящаяся LED-оптика и конусы света
        // materialType 2 = мокрый зернистый асфальт с отражением фар
        // materialType 3 = небоскрёбы мегаполиса с процедурными светящимися окнами
        val fragmentShaderCode = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uCameraPos;
            uniform int uMaterialType;
            uniform float uAlphaMult;
            uniform float uTime;
            varying vec3 vWorldPos;
            varying vec3 vWorldNormal;
            varying vec4 vColor;

            float hash12(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            void main() {
                vec3 N = normalize(vWorldNormal);
                vec3 V = normalize(uCameraPos - vWorldPos);
                vec3 L = normalize(uLightDir);

                if (uMaterialType == 1) {
                    // Яркая LED-оптика с лёгким пульсирующим ореолом
                    gl_FragColor = vec4(vColor.rgb * 1.45, vColor.a * uAlphaMult);
                    return;
                }

                float NdotL = max(dot(N, L), 0.0);
                vec3 H = normalize(L + V);
                float NdotH = max(dot(N, H), 0.0);
                float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.4);

                if (uMaterialType == 2) {
                    // Мокрый зернистый асфальт с отражением фар и фонарей автобана
                    float dist = length(vWorldPos.xz);
                    float fog = clamp(1.0 - (dist - 14.0) / 42.0, 0.0, 1.0);
                    float grain = hash12(floor(vWorldPos.xz * 26.0)) * 0.035;
                    float puddle = smoothstep(0.45, 0.85, sin(vWorldPos.x * 0.45) * cos(vWorldPos.z * 0.85) * 0.5 + 0.5);

                    // Световая дорожка от фар на мокрой дороге
                    float headGlow = exp(-pow((vWorldPos.z) * 0.85, 2.0)) * smoothstep(1.2, 6.5, vWorldPos.x) * exp(-max(vWorldPos.x - 3.5, 0.0) * 0.22);
                    // Красный отблеск задних фонарей
                    float tailGlow = exp(-pow((vWorldPos.z) * 0.95, 2.0)) * smoothstep(-1.4, -5.5, vWorldPos.x) * exp(-max(-vWorldPos.x - 2.8, 0.0) * 0.28);

                    float roadSpec = pow(NdotH, 42.0) * (0.35 + puddle * 0.55);
                    vec3 baseRoad = vColor.rgb * (0.42 + 0.65 * NdotL) + vec3(grain);
                    baseRoad += vec3(0.24, 0.68, 0.98) * (roadSpec + headGlow * 0.55);
                    baseRoad += vec3(0.95, 0.16, 0.22) * (tailGlow * 0.42);

                    vec3 fogColor = vec3(0.015, 0.055, 0.135);
                    vec3 finalRoad = mix(fogColor, baseRoad, fog);
                    gl_FragColor = vec4(finalRoad, vColor.a * uAlphaMult);
                    return;
                }

                if (uMaterialType == 3) {
                    // Небоскрёбы ночного мегаполиса с светящимися окнами
                    vec2 winGrid = vec2(vWorldPos.x * 2.2 + vWorldPos.z * 1.4, vWorldPos.y * 2.8);
                    vec2 cell = fract(winGrid);
                    vec2 id = floor(winGrid);
                    float isWin = step(0.24, cell.x) * step(cell.x, 0.76) * step(0.28, cell.y) * step(cell.y, 0.72);
                    float rnd = hash12(id);
                    float lit = step(0.48, rnd) * isWin * step(0.4, vWorldPos.y);
                    vec3 winCol = mix(vec3(0.25, 0.75, 1.0), vec3(1.0, 0.86, 0.55), step(0.84, rnd));
                    vec3 bldg = vColor.rgb * (0.55 + 0.45 * NdotL) + winCol * lit * 0.75;
                    float dist = length(vWorldPos.xz);
                    float fog = clamp(1.0 - (dist - 16.0) / 44.0, 0.0, 1.0);
                    vec3 fogColor = vec3(0.015, 0.055, 0.135);
                    gl_FragColor = vec4(mix(fogColor, bldg, fog), 1.0);
                    return;
                }

                // Многослойный лак Clearcoat + металлическое зерно + отражение неба и асфальта
                vec3 R = reflect(-V, N);
                float envMix = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 groundCol = vec3(0.02, 0.05, 0.11);
                vec3 horizonCol = vec3(0.32, 0.78, 1.0);
                vec3 skyCol = vec3(0.06, 0.18, 0.40);
                vec3 envColor = mix(groundCol, horizonCol, smoothstep(0.36, 0.51, envMix));
                envColor = mix(envColor, skyCol, smoothstep(0.51, 0.94, envMix));

                // Пролетающий по кузову световой блик от уличных фонарей автобана
                float sweepPos = mod(uTime * 11.0, 12.0) - 6.0;
                float streetLampSweep = exp(-pow((vWorldPos.x - sweepPos) * 1.15, 2.0)) * max(N.y * 0.7 + abs(N.z) * 0.5, 0.0);

                float specPower = (vColor.a < 0.96) ? 110.0 : 64.0;
                float specIntensity = (vColor.a < 0.96) ? 1.40 : 0.95;
                float specular = pow(NdotH, specPower) * specIntensity;

                // Контровой неоновый свет (Rim Light)
                vec3 L2 = normalize(vec3(-0.45, 0.70, -0.75));
                vec3 H2 = normalize(L2 + V);
                float rimSpec = pow(max(dot(N, H2), 0.0), 44.0) * 0.65;

                vec3 ambient = vColor.rgb * 0.44;
                vec3 diffuse = vColor.rgb * NdotL * 0.66;
                vec3 reflection = envColor * (0.28 + 0.58 * fresnel);
                vec3 highlights = vec3(0.95, 0.98, 1.0) * (specular + streetLampSweep * 0.48)
                                + vec3(0.22, 0.76, 0.98) * rimSpec;

                vec3 finalColor = ambient + diffuse + reflection + highlights;
                gl_FragColor = vec4(finalColor, vColor.a * uAlphaMult);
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
        uLightDirLoc = GLES20.glGetUniformLocation(programId, "uLightDir")
        uCameraPosLoc = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uMaterialTypeLoc = GLES20.glGetUniformLocation(programId, "uMaterialType")
        uAlphaMultLoc = GLES20.glGetUniformLocation(programId, "uAlphaMult")
        uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")

        aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aNormalLoc = GLES20.glGetAttribLocation(programId, "aNormal")
        aColorLoc = GLES20.glGetAttribLocation(programId, "aColor")

        buildEnvironmentGeometry()
        ensureVehicleGeometry(currentBody)
        startTimeMs = SystemClock.elapsedRealtime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 40f, aspect, 0.2f, 95f)
    }

    override fun onDrawFrame(gl: GL10?) {
        ensureVehicleGeometry(currentBody)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(programId)

        val elapsedSec = (SystemClock.elapsedRealtime() - startTimeMs) / 1000f
        GLES20.glUniform1f(uTimeLoc, elapsedSec)

        // Кинематографический облёт камеры с низкого ракурса 3/4 спереди
        val orbitProgress = (elapsedSec / 2.5f).coerceIn(0f, 1f)
        val smoothOrbit = orbitProgress * orbitProgress * (3f - 2f * orbitProgress)
        val camAngleDeg = 42f - smoothOrbit * 28f + sin(elapsedSec * 1.5f) * 3.2f
        val camAngleRad = Math.toRadians(camAngleDeg.toDouble())
        val camDist = 5.45f + smoothOrbit * 0.45f
        val camX = (sin(camAngleRad) * camDist).toFloat()
        val camZ = (cos(camAngleRad) * camDist).toFloat()
        val camY = 1.22f + sin(elapsedSec * 2.2f) * 0.035f

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            0.18f, 0.60f, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        GLES20.glUniform3f(uLightDirLoc, 0.52f, 0.86f, 0.68f)
        GLES20.glUniform3f(uCameraPosLoc, camX, camY, camZ)

        // 1. Ночной автобан, отбойники, мачты освещения и небоскрёбы со светящимися окнами
        val roadScrollX = -((elapsedSec * 19.0f) % 6.0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, roadScrollX, 0f, 0f)
        drawMesh(roadMesh, materialType = 2, alpha = 1.0f)
        drawMesh(roadStripesMesh, materialType = 1, alpha = 0.90f)
        drawMesh(lightPolesMesh, materialType = 2, alpha = 1.0f)

        val cityScrollX = -((elapsedSec * 3.4f) % 30.0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cityScrollX, 0f, 0f)
        drawMesh(cityBuildingsMesh, materialType = 3, alpha = 1.0f)

        val bounceY = sin(elapsedSec * 15f) * 0.011f
        val pitchDeg = cos(elapsedSec * 7.5f) * 0.32f
        val wheelSpinDeg = -(elapsedSec * 980f) % 360f

        // 2. Зеркальное отражение в мокром асфальте
        drawVehicleAssembly(
            bounceY = -bounceY - 0.01f,
            pitchDeg = -pitchDeg,
            wheelSpinDeg = wheelSpinDeg,
            isReflection = true
        )

        // 3. Основной скульптурный 3D-автомобиль
        drawVehicleAssembly(
            bounceY = bounceY,
            pitchDeg = pitchDeg,
            wheelSpinDeg = wheelSpinDeg,
            isReflection = false
        )
    }

    private fun drawVehicleAssembly(
        bounceY: Float,
        pitchDeg: Float,
        wheelSpinDeg: Float,
        isReflection: Boolean
    ) {
        val alpha = if (isReflection) 0.24f else 1.0f

        Matrix.setIdentityM(modelMatrix, 0)
        if (isReflection) {
            Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
        }
        Matrix.translateM(modelMatrix, 0, 0f, bounceY, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)

        drawMesh(vehicleStaticMesh, materialType = 0, alpha = alpha)
        drawMesh(vehicleGlowMesh, materialType = 1, alpha = if (isReflection) 0.30f else 0.94f)

        for (mount in wheelPositions) {
            Matrix.setIdentityM(modelMatrix, 0)
            if (isReflection) {
                Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
            }
            Matrix.translateM(modelMatrix, 0, mount.x, mount.y + bounceY * 0.4f, mount.z)
            if (mount.z < 0f) {
                Matrix.rotateM(modelMatrix, 0, 180f, 0f, 1f, 0f)
            }
            Matrix.scaleM(modelMatrix, 0, mount.radius, mount.radius, mount.width)
            drawMesh(wheelTireRimMesh, materialType = 0, alpha = alpha)

            Matrix.rotateM(modelMatrix, 0, wheelSpinDeg, 0f, 0f, 1f)
            drawMesh(wheelSpokesMesh, materialType = 0, alpha = alpha)
        }
    }

    private fun drawMesh(mesh: MeshBuffer?, materialType: Int, alpha: Float) {
        val m = mesh ?: return
        if (m.vertexCount == 0) return

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMVPMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelMatrixLoc, 1, false, modelMatrix, 0)
        GLES20.glUniform1i(uMaterialTypeLoc, materialType)
        GLES20.glUniform1f(uAlphaMultLoc, alpha)

        val stride = 10 * 4
        m.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, stride, m.buffer)

        m.buffer.position(3)
        GLES20.glEnableVertexAttribArray(aNormalLoc)
        GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, stride, m.buffer)

        m.buffer.position(6)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glVertexAttribPointer(aColorLoc, 4, GLES20.GL_FLOAT, false, stride, m.buffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, m.vertexCount)
    }

    private fun ensureVehicleGeometry(bodyType: VehicleBodyType) {
        if (builtBody == bodyType && vehicleStaticMesh != null) return
        builtBody = bodyType

        val built = Vehicle3DMeshBuilder.buildVehicle(bodyType)
        vehicleStaticMesh = built.staticBody
        vehicleGlowMesh = built.emissiveLights
        wheelPositions = built.wheels

        if (wheelTireRimMesh == null || wheelSpokesMesh == null) {
            val (tireRim, spokes) = Vehicle3DMeshBuilder.buildWheelMeshes()
            wheelTireRimMesh = tireRim
            wheelSpokesMesh = spokes
        }
    }

    private fun buildEnvironmentGeometry() {
        val roadBuilder = MeshBuilder()
        roadBuilder.addBox(0f, -0.05f, 0f, 96f, 0.10f, 15f, 0.045f, 0.085f, 0.16f, 1f)
        roadBuilder.addBox(0f, 0.28f, -4.3f, 96f, 0.56f, 0.26f, 0.14f, 0.24f, 0.38f, 1f)
        roadBuilder.addBox(0f, 0.28f, 4.3f, 96f, 0.56f, 0.26f, 0.10f, 0.18f, 0.30f, 1f)
        roadMesh = roadBuilder.build()

        val stripeBuilder = MeshBuilder()
        for (i in -9..9) {
            val sx = i * 6.0f
            stripeBuilder.addBox(sx, 0.006f, -1.75f, 2.7f, 0.01f, 0.12f, 0.78f, 0.92f, 1.0f, 0.78f)
            stripeBuilder.addBox(sx, 0.006f, 1.75f, 2.9f, 0.01f, 0.14f, 0.88f, 0.96f, 1.0f, 0.88f)
        }
        stripeBuilder.addBox(0f, 0.45f, -4.15f, 96f, 0.05f, 0.05f, 0.22f, 0.74f, 0.97f, 0.88f)
        roadStripesMesh = stripeBuilder.build()

        val poleBuilder = MeshBuilder()
        for (i in -5..5) {
            val px = i * 12.0f
            poleBuilder.addBox(px, 2.3f, -4.6f, 0.14f, 4.6f, 0.14f, 0.15f, 0.22f, 0.34f, 1f)
            poleBuilder.addBox(px, 4.55f, -3.7f, 0.12f, 0.10f, 1.9f, 0.22f, 0.32f, 0.48f, 1f)
        }
        lightPolesMesh = poleBuilder.build()

        val cityBuilder = MeshBuilder()
        val specs = listOf(
            Triple(-26f, 2.8f, 7.2f),
            Triple(-20f, 3.4f, 10.6f),
            Triple(-14f, 2.5f, 6.2f),
            Triple(-8f, 3.8f, 12.4f),
            Triple(-2f, 2.9f, 8.2f),
            Triple(4f, 4.0f, 13.5f),
            Triple(10f, 2.7f, 6.8f),
            Triple(16f, 3.6f, 11.2f),
            Triple(22f, 3.1f, 8.8f),
            Triple(28f, 3.7f, 12.0f)
        )
        specs.forEachIndexed { idx, (bx, bw, bh) ->
            val zOff = -11.5f - (idx % 3) * 2.5f
            cityBuilder.addBox(bx, bh * 0.5f, zOff, bw, bh, 2.8f, 0.045f, 0.095f, 0.19f, 1f)
        }
        cityBuildingsMesh = cityBuilder.build()
    }

    private fun compileShader(type: Int, code: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
        }
    }
}

private data class WheelMount(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val width: Float
)

private data class BuiltVehicle3D(
    val staticBody: MeshBuffer,
    val emissiveLights: MeshBuffer,
    val wheels: List<WheelMount>
)

private class MeshBuffer(
    val buffer: FloatBuffer,
    val vertexCount: Int
)

private class MeshBuilder {
    private val data = ArrayList<Float>(6144)

    fun addTriangle(
        p1: FloatArray, p2: FloatArray, p3: FloatArray,
        r: Float, g: Float, b: Float, a: Float
    ) {
        val ux = p2[0] - p1[0]
        val uy = p2[1] - p1[1]
        val uz = p2[2] - p1[2]
        val vx = p3[0] - p1[0]
        val vy = p3[1] - p1[1]
        val vz = p3[2] - p1[2]

        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len
        ny /= len
        nz /= len

        pushVertex(p1, nx, ny, nz, r, g, b, a)
        pushVertex(p2, nx, ny, nz, r, g, b, a)
        pushVertex(p3, nx, ny, nz, r, g, b, a)
    }

    fun addQuad(
        p1: FloatArray, p2: FloatArray, p3: FloatArray, p4: FloatArray,
        r: Float, g: Float, b: Float, a: Float
    ) {
        addTriangle(p1, p2, p3, r, g, b, a)
        addTriangle(p1, p3, p4, r, g, b, a)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f

        val p000 = floatArrayOf(cx - hx, cy - hy, cz - hz)
        val p100 = floatArrayOf(cx + hx, cy - hy, cz - hz)
        val p110 = floatArrayOf(cx + hx, cy + hy, cz - hz)
        val p010 = floatArrayOf(cx - hx, cy + hy, cz - hz)

        val p001 = floatArrayOf(cx - hx, cy - hy, cz + hz)
        val p101 = floatArrayOf(cx + hx, cy - hy, cz + hz)
        val p111 = floatArrayOf(cx + hx, cy + hy, cz + hz)
        val p011 = floatArrayOf(cx - hx, cy + hy, cz + hz)

        addQuad(p001, p101, p111, p011, r, g, b, a)
        addQuad(p100, p000, p010, p110, r, g, b, a)
        addQuad(p011, p111, p110, p010, r, g, b, a)
        addQuad(p000, p100, p101, p001, r, g, b, a)
        addQuad(p101, p100, p110, p111, r, g, b, a)
        addQuad(p000, p001, p011, p010, r, g, b, a)
    }

    /**
     * Скульптурная 3D-экструзия с реальным завалом бортов (Tumblehome), сужением ширины по высоте
     * и выштампованной плечевой линией — формирует настоящую автомобильную пластику.
     */
    fun addSculptedExtrusion(
        pointsXY: List<Pair<Float, Float>>,
        zBottomHalf: Float,
        zTopHalf: Float,
        shoulderBoost: Float = 0.04f,
        r: Float, g: Float, b: Float, a: Float
    ) {
        if (pointsXY.size < 3) return
        val n = pointsXY.size
        var cx = 0f
        var cy = 0f
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        pointsXY.forEach { (x, y) ->
            cx += x
            cy += y
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        cx /= n
        cy /= n
        val spanY = (maxY - minY).coerceAtLeast(0.01f)

        var signedArea = 0f
        for (i in 0 until n) {
            val (x1, y1) = pointsXY[i]
            val (x2, y2) = pointsXY[(i + 1) % n]
            signedArea += (x1 * y2 - x2 * y1)
        }
        val pts = if (signedArea < 0f) pointsXY.asReversed() else pointsXY

        fun zHalfAt(y: Float): Float {
            val t = ((y - minY) / spanY).coerceIn(0f, 1f)
            val baseZ = zBottomHalf + (zTopHalf - zBottomHalf) * t
            val archCurve = sin(t * PI).toFloat() * shoulderBoost
            return (baseZ + archCurve).coerceAtLeast(0.02f)
        }

        val centerFront = floatArrayOf(cx, cy, zHalfAt(cy))
        val centerBack = floatArrayOf(cx, cy, -zHalfAt(cy))

        for (i in 0 until n) {
            val next = (i + 1) % n
            val (x1, y1) = pts[i]
            val (x2, y2) = pts[next]
            val z1 = zHalfAt(y1)
            val z2 = zHalfAt(y2)

            // Правый борт (+Z)
            addTriangle(
                centerFront,
                floatArrayOf(x1, y1, z1),
                floatArrayOf(x2, y2, z2),
                r, g, b, a
            )
            // Левый борт (-Z)
            addTriangle(
                centerBack,
                floatArrayOf(x2, y2, -z2),
                floatArrayOf(x1, y1, -z1),
                r, g, b, a
            )
            // Верхняя / передняя / задняя оболочка (капот, крыша, бамперы)
            addQuad(
                floatArrayOf(x1, y1, -z1),
                floatArrayOf(x2, y2, -z2),
                floatArrayOf(x2, y2, z2),
                floatArrayOf(x1, y1, z1),
                r, g, b, a
            )
        }
    }

    private fun pushVertex(
        p: FloatArray,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        data.add(p[0])
        data.add(p[1])
        data.add(p[2])
        data.add(nx)
        data.add(ny)
        data.add(nz)
        data.add(r)
        data.add(g)
        data.add(b)
        data.add(a)
    }

    fun build(): MeshBuffer {
        val floats = FloatArray(data.size)
        for (i in data.indices) floats[i] = data[i]
        val bb = ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer().apply {
            put(floats)
            position(0)
        }
        return MeshBuffer(fb, floats.size / 10)
    }
}

private object Vehicle3DMeshBuilder {

    fun buildWheelMeshes(): Pair<MeshBuffer, MeshBuffer> {
        val tireRim = MeshBuilder()
        val spokes = MeshBuilder()
        val segs = 32

        for (i in 0 until segs) {
            val a1 = (i * 2.0 * PI / segs).toFloat()
            val a2 = ((i + 1) * 2.0 * PI / segs).toFloat()
            val c1 = cos(a1)
            val s1 = sin(a1)
            val c2 = cos(a2)
            val s2 = sin(a2)

            val rOuter = 1.0f
            val rShoulder = 0.93f
            val rInner = 0.72f
            val zHalf = 0.48f
            val zShoulder = 0.43f

            // Беговая дорожка шины со скруглённым плечом
            tireRim.addQuad(
                floatArrayOf(c1 * rOuter, s1 * rOuter, -zShoulder),
                floatArrayOf(c2 * rOuter, s2 * rOuter, -zShoulder),
                floatArrayOf(c2 * rOuter, s2 * rOuter, zShoulder),
                floatArrayOf(c1 * rOuter, s1 * rOuter, zShoulder),
                0.055f, 0.075f, 0.11f, 1f
            )
            tireRim.addQuad(
                floatArrayOf(c1 * rOuter, s1 * rOuter, zShoulder),
                floatArrayOf(c2 * rOuter, s2 * rOuter, zShoulder),
                floatArrayOf(c2 * rShoulder, s2 * rShoulder, zHalf),
                floatArrayOf(c1 * rShoulder, s1 * rShoulder, zHalf),
                0.08f, 0.10f, 0.15f, 1f
            )
            tireRim.addQuad(
                floatArrayOf(c1 * rInner, s1 * rInner, zHalf),
                floatArrayOf(c2 * rInner, s2 * rInner, zHalf),
                floatArrayOf(c2 * rShoulder, s2 * rShoulder, zHalf),
                floatArrayOf(c1 * rShoulder, s1 * rShoulder, zHalf),
                0.095f, 0.12f, 0.17f, 1f
            )
            tireRim.addQuad(
                floatArrayOf(c2 * rInner, s2 * rInner, -zHalf),
                floatArrayOf(c1 * rInner, s1 * rInner, -zHalf),
                floatArrayOf(c1 * rOuter, s1 * rOuter, -zShoulder),
                floatArrayOf(c2 * rOuter, s2 * rOuter, -zShoulder),
                0.055f, 0.075f, 0.11f, 1f
            )
            // Вогнутый полированный обод (Concave Rim)
            tireRim.addQuad(
                floatArrayOf(c1 * rInner, s1 * rInner, 0.16f),
                floatArrayOf(c2 * rInner, s2 * rInner, 0.16f),
                floatArrayOf(c2 * rInner, s2 * rInner, zHalf),
                floatArrayOf(c1 * rInner, s1 * rInner, zHalf),
                0.86f, 0.91f, 0.97f, 1f
            )
            // Вентилируемый тормозной диск
            val rRotor = 0.57f
            tireRim.addTriangle(
                floatArrayOf(0f, 0f, 0.22f),
                floatArrayOf(c1 * rRotor, s1 * rRotor, 0.22f),
                floatArrayOf(c2 * rRotor, s2 * rRotor, 0.22f),
                0.44f, 0.50f, 0.58f, 1f
            )
        }

        // Многопоршневой тормозной суппорт
        tireRim.addBox(-0.38f, 0.26f, 0.29f, 0.25f, 0.36f, 0.16f, 0.12f, 0.68f, 0.96f, 1f)

        // 5 сдвоенных 3D Y-образных спиц
        for (p in 0 until 5) {
            val baseAng = Math.toRadians((p * 72.0)).toFloat()
            val leftAng = Math.toRadians((p * 72.0 - 13.0)).toFloat()
            val rightAng = Math.toRadians((p * 72.0 + 13.0)).toFloat()

            val sx = cos(baseAng) * 0.20f
            val sy = sin(baseAng) * 0.20f
            val lx = cos(leftAng) * 0.70f
            val ly = sin(leftAng) * 0.70f
            val rx = cos(rightAng) * 0.70f
            val ry = sin(rightAng) * 0.70f

            spokes.addQuad(
                floatArrayOf(sx - 0.03f, sy - 0.03f, 0.34f),
                floatArrayOf(lx - 0.025f, ly - 0.025f, 0.46f),
                floatArrayOf(lx + 0.025f, ly + 0.025f, 0.46f),
                floatArrayOf(sx + 0.03f, sy + 0.03f, 0.34f),
                0.96f, 0.98f, 1.0f, 1f
            )
            spokes.addQuad(
                floatArrayOf(sx - 0.03f, sy - 0.03f, 0.34f),
                floatArrayOf(rx - 0.025f, ry - 0.025f, 0.46f),
                floatArrayOf(rx + 0.025f, ry + 0.025f, 0.46f),
                floatArrayOf(sx + 0.03f, sy + 0.03f, 0.34f),
                0.92f, 0.96f, 1.0f, 1f
            )
        }
        spokes.addBox(0f, 0f, 0.36f, 0.27f, 0.27f, 0.14f, 0.08f, 0.12f, 0.20f, 1f)

        return tireRim.build() to spokes.build()
    }

    fun buildVehicle(bodyType: VehicleBodyType): BuiltVehicle3D {
        val body = MeshBuilder()
        val glow = MeshBuilder()

        val pr = 0.95f
        val pg = 0.97f
        val pb = 1.00f

        val gr = 0.07f
        val gg = 0.15f
        val gb = 0.26f
        val ga = 0.85f

        fun addFrontAndRearDetails(
            rearWheelX: Float,
            frontWheelX: Float,
            wheelY: Float,
            wheelR: Float,
            zHalf: Float,
            frontX: Float,
            frontLowY: Float,
            headY: Float,
            rearX: Float,
            tailY: Float,
            mirrorX: Float,
            mirrorY: Float
        ) {
            // Глубокие тёмные ниши колёсных арок + выштампованные расширители крыльев
            body.addBox(rearWheelX, wheelY + wheelR * 0.24f, 0f, wheelR * 2.26f, wheelR * 1.32f, zHalf * 1.92f, 0.02f, 0.03f, 0.05f, 1f)
            body.addBox(frontWheelX, wheelY + wheelR * 0.24f, 0f, wheelR * 2.26f, wheelR * 1.32f, zHalf * 1.92f, 0.02f, 0.03f, 0.05f, 1f)

            // Карбоновый передний сплиттер, боковые юбки и задний диффузор
            body.addBox((rearWheelX + frontWheelX) * 0.5f, wheelY - wheelR * 0.20f, 0f, (frontX - rearX) * 0.98f, 0.075f, zHalf * 1.98f, 0.04f, 0.06f, 0.10f, 1f)

            // Решётка радиатора с хромированной рамкой
            body.addBox(frontX + 0.01f, frontLowY + 0.12f, 0f, 0.04f, 0.18f, zHalf * 1.02f, 0.82f, 0.88f, 0.95f, 1f)
            body.addBox(frontX + 0.02f, frontLowY + 0.12f, 0f, 0.04f, 0.14f, zHalf * 0.94f, 0.04f, 0.06f, 0.10f, 1f)

            // Боковые воздухозаборники в переднем бампере
            body.addBox(frontX - 0.02f, frontLowY + 0.10f, zHalf * 0.72f, 0.08f, 0.13f, zHalf * 0.34f, 0.03f, 0.05f, 0.09f, 1f)
            body.addBox(frontX - 0.02f, frontLowY + 0.10f, -zHalf * 0.72f, 0.08f, 0.13f, zHalf * 0.34f, 0.03f, 0.05f, 0.09f, 1f)

            // Двойные хромированные патрубки выхлопа сзади
            body.addBox(rearX - 0.02f, wheelY - wheelR * 0.14f, zHalf * 0.56f, 0.10f, 0.065f, 0.16f, 0.85f, 0.90f, 0.96f, 1f)
            body.addBox(rearX - 0.02f, wheelY - wheelR * 0.14f, -zHalf * 0.56f, 0.10f, 0.065f, 0.16f, 0.85f, 0.90f, 0.96f, 1f)

            // Аэродинамические боковые зеркала
            body.addBox(mirrorX, mirrorY, zHalf + 0.08f, 0.19f, 0.085f, 0.18f, pr, pg, pb, 1f)
            body.addBox(mirrorX, mirrorY, -zHalf - 0.08f, 0.19f, 0.085f, 0.18f, pr, pg, pb, 1f)

            // Матричные LED-фары + световод ДХО + конусы света на дороге
            glow.addBox(frontX - 0.02f, headY, zHalf * 0.68f, 0.12f, 0.075f, 0.36f, 0.85f, 0.96f, 1.0f, 1f)
            glow.addBox(frontX - 0.02f, headY, -zHalf * 0.68f, 0.12f, 0.075f, 0.36f, 0.85f, 0.96f, 1.0f, 1f)

            glow.addQuad(
                floatArrayOf(frontX + 0.04f, headY - 0.02f, zHalf * 0.56f),
                floatArrayOf(frontX + 5.2f, 0.02f, zHalf * 1.42f),
                floatArrayOf(frontX + 5.2f, 0.02f, -zHalf * 1.42f),
                floatArrayOf(frontX + 0.04f, headY - 0.02f, -zHalf * 0.56f),
                0.45f, 0.84f, 1.0f, 0.24f
            )

            // Задние неоново-рубиновые LED-фонари
            glow.addBox(rearX + 0.01f, tailY, zHalf * 0.66f, 0.10f, 0.085f, 0.38f, 1.0f, 0.15f, 0.20f, 1f)
            glow.addBox(rearX + 0.01f, tailY, -zHalf * 0.66f, 0.10f, 0.085f, 0.38f, 1.0f, 0.15f, 0.20f, 1f)
        }

        val wheels = when (bodyType) {
            VehicleBodyType.MOTORCYCLE -> {
                val r = 0.34f
                body.addBox(0.0f, 0.52f, 0f, 0.95f, 0.36f, 0.34f, 0.08f, 0.10f, 0.15f, 1f)
                body.addSculptedExtrusion(
                    listOf(
                        -0.86f to 0.72f,
                        -0.30f to 0.64f,
                        0.05f to 0.89f,
                        0.46f to 0.87f,
                        0.84f to 0.68f,
                        0.56f to 0.38f,
                        -0.12f to 0.38f
                    ),
                    zBottomHalf = 0.14f, zTopHalf = 0.22f, shoulderBoost = 0.05f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(0.38f to 0.86f, 0.62f to 1.07f, 0.75f to 0.76f),
                    zBottomHalf = 0.16f, zTopHalf = 0.10f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                body.addBox(0.08f, 1.08f, 0f, 0.28f, 0.26f, 0.24f, 0.06f, 0.09f, 0.14f, 1f)
                body.addBox(0.64f, 0.56f, 0f, 0.10f, 0.52f, 0.24f, 0.95f, 0.75f, 0.20f, 1f)
                body.addBox(-0.58f, 0.48f, 0.20f, 0.65f, 0.10f, 0.10f, 0.78f, 0.84f, 0.92f, 1f)

                glow.addBox(0.84f, 0.68f, 0f, 0.08f, 0.08f, 0.16f, 0.85f, 0.96f, 1.0f, 1f)
                glow.addBox(-0.87f, 0.72f, 0f, 0.08f, 0.07f, 0.14f, 1.0f, 0.16f, 0.20f, 1f)

                listOf(
                    WheelMount(-0.72f, r, 0f, r, 0.22f),
                    WheelMount(0.74f, r, 0f, r, 0.18f)
                )
            }

            VehicleBodyType.SEDAN -> {
                val r = 0.34f
                val zH = 0.90f
                // Скульптурный нижний пояс с завалом и плечевой выштамповкой
                body.addSculptedExtrusion(
                    listOf(
                        -2.06f to 0.32f,
                        -2.02f to 0.74f,
                        -1.45f to 0.79f,
                        0.92f to 0.79f,
                        1.98f to 0.66f,
                        2.06f to 0.44f,
                        1.98f to 0.28f
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.90f, shoulderBoost = 0.05f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                // Сужающаяся кверху кабина (Tumblehome)
                body.addSculptedExtrusion(
                    listOf(
                        -1.42f to 0.78f,
                        -0.84f to 1.24f,
                        0.16f to 1.24f,
                        0.90f to 0.78f
                    ),
                    zBottomHalf = zH * 0.86f, zTopHalf = zH * 0.68f, shoulderBoost = 0.02f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.36f to 0.79f,
                        -0.81f to 1.20f,
                        0.14f to 1.20f,
                        0.85f to 0.79f
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.70f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.26f, 1.30f, r, r, zH, 2.04f, 0.32f, 0.58f, -2.05f, 0.68f, 0.66f, 0.82f)
                listOf(
                    WheelMount(-1.26f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(-1.26f, r, -zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, -zH * 0.94f, r, 0.28f)
                )
            }

            VehicleBodyType.COUPE -> {
                val r = 0.35f
                val zH = 0.94f
                body.addSculptedExtrusion(
                    listOf(
                        -2.04f to 0.30f,
                        -1.96f to 0.75f,
                        0.88f to 0.77f,
                        2.02f to 0.58f,
                        2.10f to 0.38f,
                        2.00f to 0.26f
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.90f, shoulderBoost = 0.06f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addBox(-0.35f, 0.92f, 0.38f, 0.24f, 0.32f, 0.26f, 0.08f, 0.11f, 0.18f, 1f)
                body.addBox(-0.35f, 0.92f, -0.38f, 0.24f, 0.32f, 0.26f, 0.08f, 0.11f, 0.18f, 1f)
                body.addSculptedExtrusion(
                    listOf(0.24f to 0.76f, 0.34f to 1.14f, 0.86f to 0.76f),
                    zBottomHalf = zH * 0.84f, zTopHalf = zH * 0.68f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.24f, 1.32f, r, r, zH, 2.08f, 0.28f, 0.52f, -2.02f, 0.68f, 0.62f, 0.80f)
                listOf(
                    WheelMount(-1.24f, r, zH * 0.95f, r, 0.32f),
                    WheelMount(-1.24f, r, -zH * 0.95f, r, 0.32f),
                    WheelMount(1.32f, r, zH * 0.95f, r, 0.30f),
                    WheelMount(1.32f, r, -zH * 0.95f, r, 0.30f)
                )
            }

            VehicleBodyType.HATCHBACK_5D -> {
                val r = 0.33f
                val zH = 0.88f
                body.addSculptedExtrusion(
                    listOf(
                        -1.84f to 0.32f,
                        -1.64f to 1.22f,
                        0.12f to 1.24f,
                        0.88f to 0.78f,
                        1.88f to 0.64f,
                        1.94f to 0.42f,
                        1.86f to 0.28f
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.72f, shoulderBoost = 0.06f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.48f to 0.80f,
                        -1.40f to 1.18f,
                        0.08f to 1.19f,
                        0.82f to 0.80f
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.74f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.14f, 1.22f, r, r, zH, 1.92f, 0.30f, 0.56f, -1.80f, 0.78f, 0.62f, 0.82f)
                listOf(
                    WheelMount(-1.14f, r, zH * 0.94f, r, 0.27f),
                    WheelMount(-1.14f, r, -zH * 0.94f, r, 0.27f),
                    WheelMount(1.22f, r, zH * 0.94f, r, 0.27f),
                    WheelMount(1.22f, r, -zH * 0.94f, r, 0.27f)
                )
            }

            VehicleBodyType.HATCHBACK_3D -> {
                val r = 0.34f
                val zH = 0.90f
                body.addSculptedExtrusion(
                    listOf(
                        -1.76f to 0.32f,
                        -1.50f to 1.20f,
                        0.18f to 1.22f,
                        0.92f to 0.76f,
                        1.88f to 0.62f,
                        1.94f to 0.40f,
                        1.86f to 0.28f
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.72f, shoulderBoost = 0.06f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.32f to 0.79f,
                        -1.15f to 1.16f,
                        0.14f to 1.18f,
                        0.86f to 0.79f
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.74f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                body.addBox(-1.54f, 1.22f, 0f, 0.24f, 0.05f, zH * 1.45f, 0.05f, 0.08f, 0.14f, 1f)
                addFrontAndRearDetails(-1.08f, 1.22f, r, r, zH, 1.92f, 0.30f, 0.55f, -1.72f, 0.78f, 0.66f, 0.82f)
                listOf(
                    WheelMount(-1.08f, r, zH * 0.95f, r, 0.29f),
                    WheelMount(-1.08f, r, -zH * 0.95f, r, 0.29f),
                    WheelMount(1.22f, r, zH * 0.95f, r, 0.29f),
                    WheelMount(1.22f, r, -zH * 0.95f, r, 0.29f)
                )
            }

            VehicleBodyType.WAGON -> {
                val r = 0.34f
                val zH = 0.90f
                body.addSculptedExtrusion(
                    listOf(
                        -2.06f to 0.32f,
                        -1.92f to 1.22f,
                        0.18f to 1.24f,
                        0.92f to 0.78f,
                        1.98f to 0.66f,
                        2.04f to 0.44f,
                        1.96f to 0.28f
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.72f, shoulderBoost = 0.06f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.80f to 0.80f,
                        -1.72f to 1.18f,
                        0.14f to 1.19f,
                        0.86f to 0.80f
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.74f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                body.addBox(-0.85f, 1.26f, zH * 0.62f, 1.85f, 0.04f, 0.05f, 0.85f, 0.90f, 0.96f, 1f)
                body.addBox(-0.85f, 1.26f, -zH * 0.62f, 1.85f, 0.04f, 0.05f, 0.85f, 0.90f, 0.96f, 1f)

                addFrontAndRearDetails(-1.28f, 1.30f, r, r, zH, 2.02f, 0.32f, 0.58f, -2.04f, 0.76f, 0.68f, 0.82f)
                listOf(
                    WheelMount(-1.28f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(-1.28f, r, -zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, -zH * 0.94f, r, 0.28f)
                )
            }

            VehicleBodyType.CROSSOVER -> {
                val r = 0.38f
                val zH = 0.94f
                body.addSculptedExtrusion(
                    listOf(
                        -1.96f to 0.38f,
                        -1.78f to 1.34f,
                        0.18f to 1.36f,
                        0.94f to 0.88f,
                        1.96f to 0.74f,
                        2.02f to 0.50f,
                        1.94f to 0.34f
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.74f, shoulderBoost = 0.06f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.64f to 0.90f,
                        -1.56f to 1.29f,
                        0.14f to 1.30f,
                        0.88f to 0.90f
                    ),
                    zBottomHalf = zH * 0.88f, zTopHalf = zH * 0.75f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.22f, 1.28f, r, r, zH, 2.00f, 0.38f, 0.66f, -1.94f, 0.84f, 0.68f, 0.92f)
                listOf(
                    WheelMount(-1.22f, r, zH * 0.95f, r, 0.30f),
                    WheelMount(-1.22f, r, -zH * 0.95f, r, 0.30f),
                    WheelMount(1.28f, r, zH * 0.95f, r, 0.30f),
                    WheelMount(1.28f, r, -zH * 0.95f, r, 0.30f)
                )
            }

            VehicleBodyType.SUV -> {
                val r = 0.42f
                val zH = 0.98f
                body.addSculptedExtrusion(
                    listOf(
                        -1.96f to 0.42f,
                        -1.88f to 1.48f,
                        0.26f to 1.48f,
                        0.92f to 0.96f,
                        2.00f to 0.90f,
                        2.04f to 0.44f
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.80f, shoulderBoost = 0.05f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.74f to 0.98f,
                        -1.70f to 1.40f,
                        0.22f to 1.40f,
                        0.86f to 0.98f
                    ),
                    zBottomHalf = zH * 0.90f, zTopHalf = zH * 0.81f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                body.addBox(-2.06f, 0.96f, 0f, 0.22f, 0.68f, 0.68f, pr, pg, pb, 1f)
                addFrontAndRearDetails(-1.22f, 1.32f, r, r, zH, 2.02f, 0.46f, 0.78f, -1.94f, 0.92f, 0.68f, 1.00f)
                listOf(
                    WheelMount(-1.22f, r, zH * 0.96f, r, 0.33f),
                    WheelMount(-1.22f, r, -zH * 0.96f, r, 0.33f),
                    WheelMount(1.32f, r, zH * 0.96f, r, 0.33f),
                    WheelMount(1.32f, r, -zH * 0.96f, r, 0.33f)
                )
            }

            VehicleBodyType.PICKUP -> {
                val r = 0.41f
                val zH = 0.96f
                body.addSculptedExtrusion(
                    listOf(
                        -2.08f to 0.42f,
                        -2.04f to 0.96f,
                        -0.64f to 0.96f,
                        -0.56f to 1.46f,
                        0.46f to 1.46f,
                        1.02f to 0.96f,
                        2.04f to 0.90f,
                        2.06f to 0.44f
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.82f, shoulderBoost = 0.05f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -0.46f to 0.98f,
                        -0.44f to 1.38f,
                        0.42f to 1.38f,
                        0.96f to 0.98f
                    ),
                    zBottomHalf = zH * 0.90f, zTopHalf = zH * 0.82f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                body.addBox(-0.68f, 1.22f, zH * 0.80f, 0.14f, 0.52f, 0.10f, 0.85f, 0.90f, 0.96f, 1f)
                body.addBox(-0.68f, 1.22f, -zH * 0.80f, 0.14f, 0.52f, 0.10f, 0.85f, 0.90f, 0.96f, 1f)

                addFrontAndRearDetails(-1.32f, 1.36f, r, r, zH, 2.04f, 0.46f, 0.78f, -2.06f, 0.84f, 0.78f, 1.00f)
                listOf(
                    WheelMount(-1.32f, r, zH * 0.96f, r, 0.32f),
                    WheelMount(-1.32f, r, -zH * 0.96f, r, 0.32f),
                    WheelMount(1.36f, r, zH * 0.96f, r, 0.32f),
                    WheelMount(1.36f, r, -zH * 0.96f, r, 0.32f)
                )
            }

            VehicleBodyType.MINIVAN -> {
                val r = 0.35f
                val zH = 0.94f
                body.addSculptedExtrusion(
                    listOf(
                        -2.02f to 0.34f,
                        -1.92f to 1.38f,
                        0.48f to 1.40f,
                        1.42f to 0.88f,
                        1.98f to 0.68f,
                        2.02f to 0.44f,
                        1.96f to 0.30f
                    ),
                    zBottomHalf = zH * 0.98f, zTopHalf = zH * 0.78f, shoulderBoost = 0.05f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        -1.78f to 0.88f,
                        -1.74f to 1.32f,
                        0.44f to 1.33f,
                        1.34f to 0.88f
                    ),
                    zBottomHalf = zH * 0.90f, zTopHalf = zH * 0.79f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.26f, 1.32f, r, r, zH, 2.00f, 0.34f, 0.62f, -1.98f, 0.84f, 1.06f, 0.90f)
                listOf(
                    WheelMount(-1.26f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(-1.26f, r, -zH * 0.94f, r, 0.28f),
                    WheelMount(1.32f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(1.32f, r, -zH * 0.94f, r, 0.28f)
                )
            }

            VehicleBodyType.CAMPER -> {
                val r = 0.36f
                val zH = 0.98f
                body.addSculptedExtrusion(
                    listOf(
                        -2.08f to 0.36f,
                        -2.08f to 1.72f,
                        1.18f to 1.72f,
                        1.38f to 1.44f,
                        0.96f to 1.38f,
                        1.52f to 0.92f,
                        2.04f to 0.78f,
                        2.06f to 0.36f
                    ),
                    zBottomHalf = zH, zTopHalf = zH * 0.90f, shoulderBoost = 0.03f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addBox(-1.25f, 1.24f, zH * 0.96f, 0.72f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addBox(-0.25f, 1.24f, zH * 0.96f, 0.68f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addBox(-1.25f, 1.24f, -zH * 0.96f, 0.72f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addBox(-0.25f, 1.24f, -zH * 0.96f, 0.68f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addSculptedExtrusion(
                    listOf(0.84f to 0.92f, 0.84f to 1.34f, 1.12f to 1.34f, 1.46f to 0.92f),
                    zBottomHalf = zH * 0.92f, zTopHalf = zH * 0.84f, shoulderBoost = 0.01f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.28f, 1.36f, r, r, zH, 2.04f, 0.38f, 0.66f, -2.08f, 0.76f, 1.24f, 0.96f)
                listOf(
                    WheelMount(-1.28f, r, zH * 0.94f, r, 0.29f),
                    WheelMount(-1.28f, r, -zH * 0.94f, r, 0.29f),
                    WheelMount(1.36f, r, zH * 0.94f, r, 0.29f),
                    WheelMount(1.36f, r, -zH * 0.94f, r, 0.29f)
                )
            }

            VehicleBodyType.TRACTOR_TRUCK -> {
                val r = 0.38f
                val zH = 0.98f
                body.addBox(-0.85f, 0.54f, 0f, 2.25f, 0.22f, 0.86f, 0.06f, 0.09f, 0.15f, 1f)
                body.addBox(-1.12f, 0.70f, 0f, 0.62f, 0.12f, 0.72f, 0.65f, 0.72f, 0.82f, 1f)
                body.addBox(0.10f, 0.52f, zH * 0.84f, 0.74f, 0.32f, 0.32f, 0.88f, 0.92f, 0.98f, 1f)
                body.addBox(0.10f, 0.52f, -zH * 0.84f, 0.74f, 0.32f, 0.32f, 0.88f, 0.92f, 0.98f, 1f)
                body.addSculptedExtrusion(
                    listOf(
                        0.12f to 0.44f,
                        0.12f to 1.84f,
                        1.26f to 1.84f,
                        1.74f to 1.54f,
                        1.98f to 0.92f,
                        1.98f to 0.42f
                    ),
                    zBottomHalf = zH, zTopHalf = zH * 0.86f, shoulderBoost = 0.04f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        0.76f to 1.00f,
                        0.76f to 1.48f,
                        1.64f to 1.48f,
                        1.90f to 1.00f
                    ),
                    zBottomHalf = zH * 0.94f, zTopHalf = zH * 0.88f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.45f, 1.42f, r, r, zH, 1.98f, 0.42f, 0.64f, -1.96f, 0.56f, 1.52f, 1.18f)
                listOf(
                    WheelMount(-1.55f, r, zH * 0.94f, r, 0.32f),
                    WheelMount(-1.55f, r, -zH * 0.94f, r, 0.32f),
                    WheelMount(-0.72f, r, zH * 0.94f, r, 0.32f),
                    WheelMount(-0.72f, r, -zH * 0.94f, r, 0.32f),
                    WheelMount(1.42f, r, zH * 0.94f, r, 0.30f),
                    WheelMount(1.42f, r, -zH * 0.94f, r, 0.30f)
                )
            }

            VehicleBodyType.CARGO_TRUCK -> {
                val r = 0.38f
                val zH = 0.98f
                body.addBox(-0.68f, 1.16f, 0f, 2.75f, 1.32f, zH * 2.02f, pr, pg, pb, 1f)
                body.addSculptedExtrusion(
                    listOf(
                        0.74f to 0.44f,
                        0.74f to 1.62f,
                        1.48f to 1.62f,
                        1.98f to 0.96f,
                        2.00f to 0.44f
                    ),
                    zBottomHalf = zH * 0.96f, zTopHalf = zH * 0.84f, shoulderBoost = 0.04f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                body.addSculptedExtrusion(
                    listOf(
                        0.98f to 1.00f,
                        0.98f to 1.48f,
                        1.44f to 1.48f,
                        1.88f to 1.00f
                    ),
                    zBottomHalf = zH * 0.92f, zTopHalf = zH * 0.86f, shoulderBoost = 0.02f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addFrontAndRearDetails(-1.42f, 1.42f, r, r, zH, 1.98f, 0.42f, 0.66f, -2.04f, 0.66f, 1.54f, 1.16f)
                listOf(
                    WheelMount(-1.48f, r, zH * 0.94f, r, 0.32f),
                    WheelMount(-1.48f, r, -zH * 0.94f, r, 0.32f),
                    WheelMount(-0.66f, r, zH * 0.94f, r, 0.32f),
                    WheelMount(-0.66f, r, -zH * 0.94f, r, 0.32f),
                    WheelMount(1.42f, r, zH * 0.94f, r, 0.30f),
                    WheelMount(1.42f, r, -zH * 0.94f, r, 0.30f)
                )
            }
        }

        return BuiltVehicle3D(
            staticBody = body.build(),
            emissiveLights = glow.build(),
            wheels = wheels
        )
    }
}

// =========================================================================================
// 2D-ПРЕВЬЮ КУЗОВА ДЛЯ НАСТРОЕК ВНЕШНЕГО ВИДА (SettingsTabsSecondary_2.kt)
// =========================================================================================

fun DrawScope.DrawDetailedVehicle(
    bodyType: VehicleBodyType,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    wheelRotation: Float,
    canvasWidth: Float,
    lightSweepPhase: Float = 0.55f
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

    val tintedGlassBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF050A14).copy(alpha = 0.92f),
            Color(0xFF132846).copy(alpha = 0.82f),
            Color(0xFF070E1A).copy(alpha = 0.94f)
        ),
        startY = top + height * 0.12f,
        endY = top + height * 0.54f
    )

    val chromeTrimColor = Color(0xFFF1F5F9).copy(alpha = 0.92f)
    val outerRimColor = Color(0xFFCBD5E1).copy(alpha = 0.85f)

    fun drawWheel(cx: Float, cy: Float, radius: Float) {
        drawCircle(color = Color(0xFF060A12), radius = radius * 1.14f, center = Offset(cx, cy))
        drawCircle(color = Color(0xFF0F172A), radius = radius, center = Offset(cx, cy))
        val rimR = radius * 0.72f
        drawCircle(color = Color(0xFF060A12), radius = rimR, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFFF8FAFC),
            radius = rimR,
            center = Offset(cx, cy),
            style = Stroke(width = 2.1f)
        )
        rotate(degrees = wheelRotation, pivot = Offset(cx, cy)) {
            for (i in 0 until 5) {
                val a1 = Math.toRadians((i * 72.0 - 11.0)).toFloat()
                val a2 = Math.toRadians((i * 72.0 + 11.0)).toFloat()
                drawLine(
                    color = Color.White,
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(a1) * (rimR - 1f), cy + sin(a1) * (rimR - 1f)),
                    strokeWidth = 1.9f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White,
                    start = Offset(cx, cy),
                    end = Offset(cx + cos(a2) * (rimR - 1f), cy + sin(a2) * (rimR - 1f)),
                    strokeWidth = 1.9f,
                    cap = StrokeCap.Round
                )
            }
        }
        drawCircle(color = Color(0xFF38BDF8), radius = rimR * 0.14f, center = Offset(cx, cy))
    }

    val wheelR = height * 0.22f
    val wheelY = top + height - wheelR
    val rearX = left + width * 0.22f
    val frontX = left + width * 0.80f

    val body = Path().apply {
        moveTo(left + width * 0.05f, top + height * 0.75f)
        lineTo(left + width * 0.07f, top + height * 0.46f)
        if (bodyType == VehicleBodyType.WAGON || bodyType == VehicleBodyType.CROSSOVER ||
            bodyType == VehicleBodyType.SUV || bodyType == VehicleBodyType.MINIVAN
        ) {
            lineTo(left + width * 0.10f, top + height * 0.20f)
            lineTo(left + width * 0.56f, top + height * 0.20f)
        } else {
            lineTo(left + width * 0.18f, top + height * 0.45f)
            lineTo(left + width * 0.34f, top + height * 0.22f)
            lineTo(left + width * 0.55f, top + height * 0.22f)
        }
        lineTo(left + width * 0.73f, top + height * 0.46f)
        lineTo(left + width * 0.96f, top + height * 0.56f)
        lineTo(left + width * 0.95f, top + height * 0.76f)
        close()
    }
    drawPath(body, brush = liquidPearlBrush)
    clipPath(body) {
        drawLine(
            color = Color.White,
            start = Offset(left + width * 0.08f, top + height * 0.50f),
            end = Offset(left + width * 0.92f, top + height * 0.51f),
            strokeWidth = 2.2f
        )
    }
    drawPath(body, color = outerRimColor, style = Stroke(width = 1.4f, join = StrokeJoin.Round))

    val glass = Path().apply {
        moveTo(left + width * 0.16f, top + height * 0.44f)
        lineTo(left + width * 0.32f, top + height * 0.25f)
        lineTo(left + width * 0.53f, top + height * 0.25f)
        lineTo(left + width * 0.69f, top + height * 0.44f)
        close()
    }
    drawPath(glass, brush = tintedGlassBrush)
    drawPath(glass, color = chromeTrimColor, style = Stroke(width = 1.3f))

    drawCircle(color = Color(0xFFEF4444), radius = 5f, center = Offset(left + width * 0.06f, top + height * 0.50f))
    drawCircle(color = Color(0xFF7DD3FC), radius = 5f, center = Offset(left + width * 0.93f, top + height * 0.58f))

    drawWheel(rearX, wheelY, wheelR)
    drawWheel(frontX, wheelY, wheelR)
}
