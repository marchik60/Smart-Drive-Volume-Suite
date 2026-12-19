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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
            // Настоящий 3D-рендер OpenGL ES 2.0 с облётом камеры и перспективой
            CinematicOpenGL3DView(
                bodyType = bodyType,
                modifier = Modifier.fillMaxSize()
            )

            // Мягкая верхняя и нижняя виньетка для идеальной читаемости HUD поверх 3D-сцены
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF01040B).copy(alpha = 0.86f),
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
                                Color(0xFF01040B).copy(alpha = 0.82f)
                            )
                        )
                    )
            )

            // Верхний HUD с логотипом, горизонтальным бейджем версии и статусом лимитатора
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
// НАТИВНЫЙ 3D-ДВИЖОК НА OPENGL ES 2.0 (ПРОЦЕДУРНЫЕ 3D-МЕШИ, ШЕЙДЕРЫ, ОБЛЁТ КАМЕРЫ, ОТРАЖЕНИЯ)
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
        GLES20.glClearColor(0.008f, 0.018f, 0.048f, 1.0f)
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

        // PBR-подобный шейдер с френелем, отражением неба/асфальта и неоновыми бликами
        val fragmentShaderCode = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uCameraPos;
            uniform int uMaterialType; // 0 = car paint/metal, 1 = emissive/neon, 2 = road/env
            uniform float uAlphaMult;
            varying vec3 vWorldPos;
            varying vec3 vWorldNormal;
            varying vec4 vColor;

            void main() {
                vec3 N = normalize(vWorldNormal);
                vec3 V = normalize(uCameraPos - vWorldPos);
                vec3 L = normalize(uLightDir);

                if (uMaterialType == 1) {
                    // Самосветящиеся LED-фары, неон, стоп-сигналы и конусы света
                    gl_FragColor = vec4(vColor.rgb * 1.35, vColor.a * uAlphaMult);
                    return;
                }

                float NdotL = max(dot(N, L), 0.0);
                vec3 H = normalize(L + V);
                float NdotH = max(dot(N, H), 0.0);

                // Отражение среды: сверху холодное неоново-голубое небо, снизу тёмный асфальт
                vec3 R = reflect(-V, N);
                float envMix = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 groundCol = vec3(0.03, 0.06, 0.12);
                vec3 horizonCol = vec3(0.22, 0.65, 0.95);
                vec3 skyCol = vec3(0.06, 0.16, 0.34);
                vec3 envColor = mix(groundCol, horizonCol, smoothstep(0.35, 0.52, envMix));
                envColor = mix(envColor, skyCol, smoothstep(0.52, 0.95, envMix));

                // Френелевский блик на скользящих углах кузова
                float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.2);

                if (uMaterialType == 2) {
                    // Мокрый асфальт и ночной город с затуханием в туман горизонта
                    float dist = length(vWorldPos.xz);
                    float fog = clamp(1.0 - (dist - 12.0) / 38.0, 0.0, 1.0);
                    float roadSpec = pow(NdotH, 32.0) * 0.45;
                    vec3 roadCol = vColor.rgb * (0.45 + 0.65 * NdotL) + vec3(0.15, 0.45, 0.75) * roadSpec;
                    vec3 fogColor = vec3(0.02, 0.07, 0.16);
                    vec3 finalEnv = mix(fogColor, roadCol, fog);
                    gl_FragColor = vec4(finalEnv, vColor.a * uAlphaMult);
                    return;
                }

                // Многослойный автомобильный перламутр / кованый металл / тонированное стекло
                float specPower = (vColor.a < 0.96) ? 96.0 : 54.0;
                float specIntensity = (vColor.a < 0.96) ? 1.25 : 0.85;
                float specular = pow(NdotH, specPower) * specIntensity;

                // Второй боковой неоновый источник от фонарей автобана
                vec3 L2 = normalize(vec3(-0.4, 0.65, -0.7));
                vec3 H2 = normalize(L2 + V);
                float rimSpec = pow(max(dot(N, H2), 0.0), 40.0) * 0.55;

                vec3 ambient = vColor.rgb * 0.42;
                vec3 diffuse = vColor.rgb * NdotL * 0.68;
                vec3 reflection = envColor * (0.28 + 0.55 * fresnel);
                vec3 highlights = vec3(0.92, 0.97, 1.0) * specular + vec3(0.22, 0.74, 0.97) * rimSpec;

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
        Matrix.perspectiveM(projectionMatrix, 0, 42f, aspect, 0.2f, 90f)
    }

    override fun onDrawFrame(gl: GL10?) {
        ensureVehicleGeometry(currentBody)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(programId)

        val elapsedSec = (SystemClock.elapsedRealtime() - startTimeMs) / 1000f

        // Кинематографический облёт камеры: старт с низкого ракурса 3/4 спереди и плавный переход в динамический профиль
        val orbitProgress = (elapsedSec / 2.6f).coerceIn(0f, 1f)
        val smoothOrbit = orbitProgress * orbitProgress * (3f - 2f * orbitProgress)
        val camAngleDeg = 38f - smoothOrbit * 26f + sin(elapsedSec * 1.4f) * 3.5f
        val camAngleRad = Math.toRadians(camAngleDeg.toDouble())
        val camDist = 5.6f + smoothOrbit * 0.45f
        val camX = (sin(camAngleRad) * camDist).toFloat()
        val camZ = (cos(camAngleRad) * camDist).toFloat()
        val camY = 1.28f + sin(elapsedSec * 2.1f) * 0.04f

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            0.15f, 0.62f, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        GLES20.glUniform3f(uLightDirLoc, 0.55f, 0.85f, 0.65f)
        GLES20.glUniform3f(uCameraPosLoc, camX, camY, camZ)

        // 1. Ночной автобан, отбойники, фонарные мачты и небоскрёбы мегаполиса
        val roadScrollX = -((elapsedSec * 18.0f) % 6.0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, roadScrollX, 0f, 0f)
        drawMesh(roadMesh, materialType = 2, alpha = 1.0f)
        drawMesh(roadStripesMesh, materialType = 1, alpha = 0.88f)
        drawMesh(lightPolesMesh, materialType = 2, alpha = 1.0f)

        val cityScrollX = -((elapsedSec * 3.2f) % 24.0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cityScrollX, 0f, 0f)
        drawMesh(cityBuildingsMesh, materialType = 2, alpha = 1.0f)

        // Высокочастотная вибрация подвески на скорости
        val bounceY = sin(elapsedSec * 14f) * 0.012f
        val pitchDeg = cos(elapsedSec * 7f) * 0.35f
        val wheelSpinDeg = -(elapsedSec * 920f) % 360f

        // 2. Зеркальное отражение автомобиля и колёс в мокром асфальте (Y инвертирован)
        drawVehicleAssembly(
            bounceY = -bounceY - 0.01f,
            pitchDeg = -pitchDeg,
            wheelSpinDeg = wheelSpinDeg,
            isReflection = true
        )

        // 3. Основной 3D-автомобиль, кованые диски, тормозные суппорты и LED-оптика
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
        val alpha = if (isReflection) 0.22f else 1.0f

        Matrix.setIdentityM(modelMatrix, 0)
        if (isReflection) {
            Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)
        }
        Matrix.translateM(modelMatrix, 0, 0f, bounceY, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)

        // Основной 3D-кузов (перламутр + тонированные стёкла + салон + арки)
        drawMesh(vehicleStaticMesh, materialType = 0, alpha = alpha)

        // Самосветящиеся 3D LED-фары, задние фонари и лучи света на дороге
        drawMesh(vehicleGlowMesh, materialType = 1, alpha = if (isReflection) 0.28f else 0.92f)

        // 3D-колёса с вращающимися Y-спицами и фиксированными суппортами
        for (mount in wheelPositions) {
            // Неподвижные шина, обод, тормозной ротор и суппорт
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

            // Вращающиеся сдвоенные Y-спицы и ступичные болты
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

        val stride = 10 * 4 // 3 pos + 3 normal + 4 color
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
        // 1. Полотно ночного автобана и отбойники
        val roadBuilder = MeshBuilder()
        // Асфальт
        roadBuilder.addBox(
            cx = 0f, cy = -0.05f, cz = 0f,
            sx = 90f, sy = 0.10f, sz = 14f,
            r = 0.04f, g = 0.08f, b = 0.15f, a = 1f
        )
        // Центральный и дальний отбойники
        roadBuilder.addBox(
            cx = 0f, cy = 0.28f, cz = -4.2f,
            sx = 90f, sy = 0.56f, sz = 0.25f,
            r = 0.14f, g = 0.24f, b = 0.38f, a = 1f
        )
        roadBuilder.addBox(
            cx = 0f, cy = 0.28f, cz = 4.2f,
            sx = 90f, sy = 0.56f, sz = 0.25f,
            r = 0.10f, g = 0.18f, b = 0.30f, a = 1f
        )
        roadMesh = roadBuilder.build()

        // 2. Светящаяся дорожная разметка и неоновая полоса отбойника
        val stripeBuilder = MeshBuilder()
        for (i in -8..8) {
            val sx = i * 6.0f
            stripeBuilder.addBox(
                cx = sx, cy = 0.006f, cz = -1.75f,
                sx = 2.6f, sy = 0.01f, sz = 0.12f,
                r = 0.75f, g = 0.90f, b = 1.0f, a = 0.75f
            )
            stripeBuilder.addBox(
                cx = sx, cy = 0.006f, cz = 1.75f,
                sx = 2.8f, sy = 0.01f, sz = 0.14f,
                r = 0.85f, g = 0.95f, b = 1.0f, a = 0.85f
            )
        }
        // Неоновая линия вдоль отбойника
        stripeBuilder.addBox(
            cx = 0f, cy = 0.45f, cz = -4.05f,
            sx = 90f, sy = 0.05f, sz = 0.05f,
            r = 0.22f, g = 0.74f, b = 0.97f, a = 0.85f
        )
        roadStripesMesh = stripeBuilder.build()

        // 3. Фонарные мачты вдоль автобана
        val poleBuilder = MeshBuilder()
        for (i in -5..5) {
            val px = i * 12.0f
            poleBuilder.addBox(
                cx = px, cy = 2.3f, cz = -4.5f,
                sx = 0.14f, sy = 4.6f, sz = 0.14f,
                r = 0.15f, g = 0.22f, b = 0.34f, a = 1f
            )
            poleBuilder.addBox(
                cx = px, cy = 4.55f, cz = -3.6f,
                sx = 0.12f, sy = 0.10f, sz = 1.9f,
                r = 0.20f, g = 0.30f, b = 0.45f, a = 1f
            )
        }
        lightPolesMesh = poleBuilder.build()

        // 4. Небоскрёбы ночного мегаполиса на заднем плане
        val cityBuilder = MeshBuilder()
        val specs = listOf(
            Triple(-22f, 2.6f, 6.5f),
            Triple(-16f, 3.2f, 9.8f),
            Triple(-10f, 2.4f, 5.8f),
            Triple(-4f, 3.6f, 11.5f),
            Triple(2f, 2.8f, 7.6f),
            Triple(8f, 3.8f, 12.8f),
            Triple(14f, 2.5f, 6.4f),
            Triple(20f, 3.4f, 10.2f),
            Triple(26f, 2.9f, 8.0f)
        )
        specs.forEachIndexed { idx, (bx, bw, bh) ->
            val zOff = -11f - (idx % 3) * 2.4f
            cityBuilder.addBox(
                cx = bx, cy = bh * 0.5f, cz = zOff,
                sx = bw, sy = bh, sz = 2.6f,
                r = 0.04f, g = 0.09f, b = 0.18f, a = 1f
            )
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
    private val data = ArrayList<Float>(4096)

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
        val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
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

        // +Z (правый борт)
        addQuad(p001, p101, p111, p011, r, g, b, a)
        // -Z (левый борт)
        addQuad(p100, p000, p010, p110, r, g, b, a)
        // +Y (верх)
        addQuad(p011, p111, p110, p010, r, g, b, a)
        // -Y (низ)
        addQuad(p000, p100, p101, p001, r, g, b, a)
        // +X (перед)
        addQuad(p101, p100, p110, p111, r, g, b, a)
        // -X (зад)
        addQuad(p000, p001, p011, p010, r, g, b, a)
    }

    /**
     * Выдавливает 2D-профиль (список точек XY по часовой или против часовой стрелки) в объёмный 3D-меш по оси Z
     * с фаской на боковинах для реалистичных световых переломов кузова.
     */
    fun addExtrudedProfile(
        pointsXY: List<Pair<Float, Float>>,
        zHalf: Float,
        bevelZ: Float = 0.06f,
        bevelInset: Float = 0.03f,
        r: Float, g: Float, b: Float, a: Float
    ) {
        if (pointsXY.size < 3) return
        val n = pointsXY.size
        var cx = 0f
        var cy = 0f
        pointsXY.forEach { (x, y) ->
            cx += x
            cy += y
        }
        cx /= n
        cy /= n

        // Убеждаемся, что обход против часовой стрелки (CCW) в плоскости XY
        var signedArea = 0f
        for (i in 0 until n) {
            val (x1, y1) = pointsXY[i]
            val (x2, y2) = pointsXY[(i + 1) % n]
            signedArea += (x1 * y2 - x2 * y1)
        }
        val pts = if (signedArea < 0f) pointsXY.asReversed() else pointsXY

        val innerZ = (zHalf - bevelZ).coerceAtLeast(0.01f)
        val outerPts = pts.map { (x, y) ->
            val dx = cx - x
            val dy = cy - y
            val d = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
            (x + (dx / d) * bevelInset) to (y + (dy / d) * bevelInset)
        }

        // Передняя (+Z) и задняя (-Z) крышки с фаской
        val centerFront = floatArrayOf(cx, cy, zHalf)
        val centerBack = floatArrayOf(cx, cy, -zHalf)

        for (i in 0 until n) {
            val next = (i + 1) % n
            val (x1, y1) = pts[i]
            val (x2, y2) = pts[next]
            val (ox1, oy1) = outerPts[i]
            val (ox2, oy2) = outerPts[next]

            // Крышка +Z
            addTriangle(
                centerFront,
                floatArrayOf(ox1, oy1, zHalf),
                floatArrayOf(ox2, oy2, zHalf),
                r, g, b, a
            )
            // Скос фаски +Z
            addQuad(
                floatArrayOf(x1, y1, innerZ),
                floatArrayOf(x2, y2, innerZ),
                floatArrayOf(ox2, oy2, zHalf),
                floatArrayOf(ox1, oy1, zHalf),
                r, g, b, a
            )

            // Крышка -Z
            addTriangle(
                centerBack,
                floatArrayOf(ox2, oy2, -zHalf),
                floatArrayOf(ox1, oy1, -zHalf),
                r, g, b, a
            )
            // Скос фаски -Z
            addQuad(
                floatArrayOf(x2, y2, -innerZ),
                floatArrayOf(x1, y1, -innerZ),
                floatArrayOf(ox1, oy1, -zHalf),
                floatArrayOf(ox2, oy2, -zHalf),
                r, g, b, a
            )

            // Центральный торец (крыша / капот / бампер)
            addQuad(
                floatArrayOf(x1, y1, -innerZ),
                floatArrayOf(x2, y2, -innerZ),
                floatArrayOf(x2, y2, innerZ),
                floatArrayOf(x1, y1, innerZ),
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
        val segs = 28

        // 1. Объёмная низкопрофильная шина (радиус 1.0, ширина по Z от -0.5 до +0.5)
        for (i in 0 until segs) {
            val a1 = (i * 2.0 * PI / segs).toFloat()
            val a2 = ((i + 1) * 2.0 * PI / segs).toFloat()
            val c1 = cos(a1)
            val s1 = sin(a1)
            val c2 = cos(a2)
            val s2 = sin(a2)

            val rOuter = 1.0f
            val rInner = 0.72f
            val zHalf = 0.48f

            // Беговая дорожка шины
            tireRim.addQuad(
                floatArrayOf(c1 * rOuter, s1 * rOuter, -zHalf),
                floatArrayOf(c2 * rOuter, s2 * rOuter, -zHalf),
                floatArrayOf(c2 * rOuter, s2 * rOuter, zHalf),
                floatArrayOf(c1 * rOuter, s1 * rOuter, zHalf),
                0.06f, 0.08f, 0.11f, 1f
            )
            // Внешняя боковина шины (+Z)
            tireRim.addQuad(
                floatArrayOf(c1 * rInner, s1 * rInner, zHalf),
                floatArrayOf(c2 * rInner, s2 * rInner, zHalf),
                floatArrayOf(c2 * rOuter, s2 * rOuter, zHalf),
                floatArrayOf(c1 * rOuter, s1 * rOuter, zHalf),
                0.09f, 0.11f, 0.16f, 1f
            )
            // Внутренняя боковина шины (-Z)
            tireRim.addQuad(
                floatArrayOf(c2 * rInner, s2 * rInner, -zHalf),
                floatArrayOf(c1 * rInner, s1 * rInner, -zHalf),
                floatArrayOf(c1 * rOuter, s1 * rOuter, -zHalf),
                floatArrayOf(c2 * rOuter, s2 * rOuter, -zHalf),
                0.06f, 0.08f, 0.11f, 1f
            )
            // Внутренняя чаша диска и полированный обод
            tireRim.addQuad(
                floatArrayOf(c1 * rInner, s1 * rInner, 0.18f),
                floatArrayOf(c2 * rInner, s2 * rInner, 0.18f),
                floatArrayOf(c2 * rInner, s2 * rInner, zHalf),
                floatArrayOf(c1 * rInner, s1 * rInner, zHalf),
                0.85f, 0.90f, 0.96f, 1f
            )
            // Тормозной диск (вентилируемый ротор)
            val rRotor = 0.56f
            tireRim.addTriangle(
                floatArrayOf(0f, 0f, 0.24f),
                floatArrayOf(c1 * rRotor, s1 * rRotor, 0.24f),
                floatArrayOf(c2 * rRotor, s2 * rRotor, 0.24f),
                0.42f, 0.48f, 0.56f, 1f
            )
        }

        // 2. Гоночный тормозной суппорт (Caliper)
        tireRim.addBox(
            cx = -0.38f, cy = 0.26f, cz = 0.30f,
            sx = 0.24f, sy = 0.34f, sz = 0.16f,
            r = 0.12f, g = 0.68f, b = 0.96f, a = 1f
        )

        // 3. 5 сдвоенных 3D Y-образных спиц (вращаются)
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

            // Левая ветвь Y-спицы
            spokes.addQuad(
                floatArrayOf(sx - 0.03f, sy - 0.03f, 0.36f),
                floatArrayOf(lx - 0.025f, ly - 0.025f, 0.46f),
                floatArrayOf(lx + 0.025f, ly + 0.025f, 0.46f),
                floatArrayOf(sx + 0.03f, sy + 0.03f, 0.36f),
                0.96f, 0.98f, 1.0f, 1f
            )
            // Правая ветвь Y-спицы
            spokes.addQuad(
                floatArrayOf(sx - 0.03f, sy - 0.03f, 0.36f),
                floatArrayOf(rx - 0.025f, ry - 0.025f, 0.46f),
                floatArrayOf(rx + 0.025f, ry + 0.025f, 0.46f),
                floatArrayOf(sx + 0.03f, sy + 0.03f, 0.36f),
                0.92f, 0.96f, 1.0f, 1f
            )
        }
        // Центральный колпачок ступицы
        spokes.addBox(
            cx = 0f, cy = 0f, cz = 0.38f,
            sx = 0.26f, sy = 0.26f, sz = 0.14f,
            r = 0.08f, g = 0.12f, b = 0.20f, a = 1f
        )

        return tireRim.build() to spokes.build()
    }

    fun buildVehicle(bodyType: VehicleBodyType): BuiltVehicle3D {
        val body = MeshBuilder()
        val glow = MeshBuilder()

        // Перламутрово-белый студийный цвет кузова
        val pr = 0.95f
        val pg = 0.97f
        val pb = 1.00f

        // Тонированное стекло с глубоким сине-графитовым оттенком
        val gr = 0.08f
        val gg = 0.16f
        val gb = 0.28f
        val ga = 0.84f

        fun addArchAndLights(
            rearWheelX: Float,
            frontWheelX: Float,
            wheelY: Float,
            wheelR: Float,
            zHalf: Float,
            headX: Float,
            headY: Float,
            tailX: Float,
            tailY: Float,
            mirrorX: Float,
            mirrorY: Float
        ) {
            // Тёмные внутренние ниши колёсных арок (Wheel Wells)
            body.addBox(rearWheelX, wheelY + wheelR * 0.25f, 0f, wheelR * 2.25f, wheelR * 1.3f, zHalf * 1.94f, 0.02f, 0.03f, 0.05f, 1f)
            body.addBox(frontWheelX, wheelY + wheelR * 0.25f, 0f, wheelR * 2.25f, wheelR * 1.3f, zHalf * 1.94f, 0.02f, 0.03f, 0.05f, 1f)

            // Чёрный аэродинамический сплиттер и пороги
            body.addBox((rearWheelX + frontWheelX) * 0.5f, wheelY - wheelR * 0.18f, 0f, (frontWheelX - rearWheelX) * 1.45f, 0.08f, zHalf * 1.98f, 0.04f, 0.06f, 0.10f, 1f)

            // Боковые 3D-зеркала на стойках
            body.addBox(mirrorX, mirrorY, zHalf + 0.10f, 0.18f, 0.09f, 0.18f, pr, pg, pb, 1f)
            body.addBox(mirrorX, mirrorY, -zHalf - 0.10f, 0.18f, 0.09f, 0.18f, pr, pg, pb, 1f)

            // Передние матричные LED-фары (левая и правая) + 3D-конусы света на асфальте
            glow.addBox(headX, headY, zHalf * 0.68f, 0.12f, 0.08f, 0.34f, 0.85f, 0.96f, 1.0f, 1f)
            glow.addBox(headX, headY, -zHalf * 0.68f, 0.12f, 0.08f, 0.34f, 0.85f, 0.96f, 1.0f, 1f)

            // Объёмные конусы ближнего света на дороге
            glow.addQuad(
                floatArrayOf(headX + 0.05f, headY - 0.02f, zHalf * 0.55f),
                floatArrayOf(headX + 4.8f, 0.02f, zHalf * 1.35f),
                floatArrayOf(headX + 4.8f, 0.02f, -zHalf * 1.35f),
                floatArrayOf(headX + 0.05f, headY - 0.02f, -zHalf * 0.55f),
                0.45f, 0.82f, 1.0f, 0.22f
            )

            // Задние неоново-красные LED-фонари
            glow.addBox(tailX, tailY, zHalf * 0.66f, 0.10f, 0.09f, 0.36f, 1.0f, 0.16f, 0.20f, 1f)
            glow.addBox(tailX, tailY, -zHalf * 0.66f, 0.10f, 0.09f, 0.36f, 1.0f, 0.16f, 0.20f, 1f)
        }

        val wheels = when (bodyType) {
            VehicleBodyType.MOTORCYCLE -> {
                val r = 0.34f
                // Рама и двигатель спортбайка
                body.addBox(0.0f, 0.52f, 0f, 0.95f, 0.36f, 0.34f, 0.08f, 0.10f, 0.15f, 1f)
                // Обтекатель
                body.addExtrudedProfile(
                    listOf(
                        -0.85f to 0.72f,
                        -0.30f to 0.64f,
                        0.05f to 0.88f,
                        0.45f to 0.86f,
                        0.82f to 0.68f,
                        0.56f to 0.38f,
                        -0.12f to 0.38f
                    ),
                    zHalf = 0.22f, bevelZ = 0.06f, bevelInset = 0.03f,
                    r = pr, g = pg, b = pb, a = 1f
                )
                // Ветровой щиток и шлем пилота
                body.addExtrudedProfile(
                    listOf(0.38f to 0.86f, 0.62f to 1.06f, 0.74f to 0.76f),
                    zHalf = 0.16f, r = gr, g = gg, b = gb, a = ga
                )
                body.addBox(0.08f, 1.08f, 0f, 0.28f, 0.26f, 0.24f, 0.06f, 0.09f, 0.14f, 1f)
                // Вилка и глушитель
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
                val zH = 0.88f
                // Нижний силовой корпус седана
                body.addExtrudedProfile(
                    listOf(
                        -2.05f to 0.32f,
                        -2.02f to 0.74f,
                        -1.45f to 0.78f,
                        0.92f to 0.78f,
                        1.98f to 0.66f,
                        2.05f to 0.44f,
                        1.98f to 0.28f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                // Стойки и крыша
                body.addExtrudedProfile(
                    listOf(
                        -1.42f to 0.78f,
                        -0.84f to 1.24f,
                        0.16f to 1.24f,
                        0.90f to 0.78f
                    ),
                    zHalf = zH * 0.84f, r = pr, g = pg, b = pb, a = 1f
                )
                // Панорамное остекление
                body.addExtrudedProfile(
                    listOf(
                        -1.36f to 0.79f,
                        -0.81f to 1.20f,
                        0.14f to 1.20f,
                        0.85f to 0.79f
                    ),
                    zHalf = zH * 0.86f, bevelZ = 0.03f, bevelInset = 0.01f,
                    r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.26f, 1.30f, r, r, zH, 2.02f, 0.58f, -2.04f, 0.68f, 0.66f, 0.82f)
                listOf(
                    WheelMount(-1.26f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(-1.26f, r, -zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, -zH * 0.94f, r, 0.28f)
                )
            }

            VehicleBodyType.COUPE -> {
                val r = 0.35f
                val zH = 0.92f
                // Низкий широкий супер-родстер / кабриолет
                body.addExtrudedProfile(
                    listOf(
                        -2.02f to 0.30f,
                        -1.95f to 0.74f,
                        0.88f to 0.76f,
                        2.02f to 0.58f,
                        2.08f to 0.38f,
                        2.00f to 0.26f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                // Спортивные ковши и дуги безопасности в открытом кокпите
                body.addBox(-0.35f, 0.92f, 0.38f, 0.24f, 0.32f, 0.26f, 0.08f, 0.11f, 0.18f, 1f)
                body.addBox(-0.35f, 0.92f, -0.38f, 0.24f, 0.32f, 0.26f, 0.08f, 0.11f, 0.18f, 1f)
                // Наклонное лобовое стекло
                body.addExtrudedProfile(
                    listOf(0.24f to 0.76f, 0.34f to 1.14f, 0.86f to 0.76f),
                    zHalf = zH * 0.82f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.24f, 1.32f, r, r, zH, 2.04f, 0.52f, -1.98f, 0.68f, 0.62f, 0.80f)
                listOf(
                    WheelMount(-1.24f, r, zH * 0.95f, r, 0.32f),
                    WheelMount(-1.24f, r, -zH * 0.95f, r, 0.32f),
                    WheelMount(1.32f, r, zH * 0.95f, r, 0.30f),
                    WheelMount(1.32f, r, -zH * 0.95f, r, 0.30f)
                )
            }

            VehicleBodyType.HATCHBACK_5D -> {
                val r = 0.33f
                val zH = 0.86f
                body.addExtrudedProfile(
                    listOf(
                        -1.82f to 0.32f,
                        -1.64f to 1.22f,
                        0.12f to 1.24f,
                        0.88f to 0.78f,
                        1.88f to 0.64f,
                        1.94f to 0.42f,
                        1.86f to 0.28f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -1.48f to 0.80f,
                        -1.40f to 1.18f,
                        0.08f to 1.19f,
                        0.82f to 0.80f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.14f, 1.22f, r, r, zH, 1.90f, 0.56f, -1.76f, 0.78f, 0.62f, 0.82f)
                listOf(
                    WheelMount(-1.14f, r, zH * 0.94f, r, 0.27f),
                    WheelMount(-1.14f, r, -zH * 0.94f, r, 0.27f),
                    WheelMount(1.22f, r, zH * 0.94f, r, 0.27f),
                    WheelMount(1.22f, r, -zH * 0.94f, r, 0.27f)
                )
            }

            VehicleBodyType.HATCHBACK_3D -> {
                val r = 0.34f
                val zH = 0.88f
                body.addExtrudedProfile(
                    listOf(
                        -1.74f to 0.32f,
                        -1.50f to 1.20f,
                        0.18f to 1.22f,
                        0.92f to 0.76f,
                        1.88f to 0.62f,
                        1.94f to 0.40f,
                        1.86f to 0.28f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -1.32f to 0.79f,
                        -1.15f to 1.16f,
                        0.14f to 1.18f,
                        0.86f to 0.79f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                // Спойлер над задней дверью
                body.addBox(-1.54f, 1.22f, 0f, 0.24f, 0.05f, zH * 1.65f, 0.05f, 0.08f, 0.14f, 1f)
                addArchAndLights(-1.08f, 1.22f, r, r, zH, 1.90f, 0.55f, -1.68f, 0.78f, 0.66f, 0.82f)
                listOf(
                    WheelMount(-1.08f, r, zH * 0.95f, r, 0.29f),
                    WheelMount(-1.08f, r, -zH * 0.95f, r, 0.29f),
                    WheelMount(1.22f, r, zH * 0.95f, r, 0.29f),
                    WheelMount(1.22f, r, -zH * 0.95f, r, 0.29f)
                )
            }

            VehicleBodyType.WAGON -> {
                val r = 0.34f
                val zH = 0.88f
                body.addExtrudedProfile(
                    listOf(
                        -2.06f to 0.32f,
                        -1.92f to 1.22f,
                        0.18f to 1.24f,
                        0.92f to 0.78f,
                        1.98f to 0.66f,
                        2.04f to 0.44f,
                        1.96f to 0.28f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -1.80f to 0.80f,
                        -1.72f to 1.18f,
                        0.14f to 1.19f,
                        0.86f to 0.80f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                // Рейлинги
                body.addBox(-0.85f, 1.27f, zH * 0.68f, 1.85f, 0.04f, 0.05f, 0.85f, 0.90f, 0.96f, 1f)
                body.addBox(-0.85f, 1.27f, -zH * 0.68f, 1.85f, 0.04f, 0.05f, 0.85f, 0.90f, 0.96f, 1f)

                addArchAndLights(-1.28f, 1.30f, r, r, zH, 2.00f, 0.58f, -2.02f, 0.76f, 0.68f, 0.82f)
                listOf(
                    WheelMount(-1.28f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(-1.28f, r, -zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, zH * 0.94f, r, 0.28f),
                    WheelMount(1.30f, r, -zH * 0.94f, r, 0.28f)
                )
            }

            VehicleBodyType.CROSSOVER -> {
                val r = 0.38f
                val zH = 0.92f
                body.addExtrudedProfile(
                    listOf(
                        -1.96f to 0.38f,
                        -1.78f to 1.34f,
                        0.18f to 1.36f,
                        0.94f to 0.88f,
                        1.96f to 0.74f,
                        2.02f to 0.50f,
                        1.94f to 0.34f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -1.64f to 0.90f,
                        -1.56f to 1.29f,
                        0.14f to 1.30f,
                        0.88f to 0.90f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.22f, 1.28f, r, r, zH, 1.98f, 0.66f, -1.92f, 0.84f, 0.68f, 0.92f)
                listOf(
                    WheelMount(-1.22f, r, zH * 0.95f, r, 0.30f),
                    WheelMount(-1.22f, r, -zH * 0.95f, r, 0.30f),
                    WheelMount(1.28f, r, zH * 0.95f, r, 0.30f),
                    WheelMount(1.28f, r, -zH * 0.95f, r, 0.30f)
                )
            }

            VehicleBodyType.SUV -> {
                val r = 0.42f
                val zH = 0.96f
                body.addExtrudedProfile(
                    listOf(
                        -1.96f to 0.42f,
                        -1.88f to 1.48f,
                        0.26f to 1.48f,
                        0.92f to 0.96f,
                        2.00f to 0.90f,
                        2.04f to 0.44f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -1.74f to 0.98f,
                        -1.70f to 1.40f,
                        0.22f to 1.40f,
                        0.86f to 0.98f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                // Кофр запасного колеса сзади
                body.addBox(-2.06f, 0.96f, 0f, 0.22f, 0.68f, 0.68f, pr, pg, pb, 1f)
                addArchAndLights(-1.22f, 1.32f, r, r, zH, 2.02f, 0.78f, -1.94f, 0.92f, 0.68f, 1.00f)
                listOf(
                    WheelMount(-1.22f, r, zH * 0.96f, r, 0.33f),
                    WheelMount(-1.22f, r, -zH * 0.96f, r, 0.33f),
                    WheelMount(1.32f, r, zH * 0.96f, r, 0.33f),
                    WheelMount(1.32f, r, -zH * 0.96f, r, 0.33f)
                )
            }

            VehicleBodyType.PICKUP -> {
                val r = 0.41f
                val zH = 0.95f
                body.addExtrudedProfile(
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
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -0.46f to 0.98f,
                        -0.44f to 1.38f,
                        0.42f to 1.38f,
                        0.96f to 0.98f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                // Дуга безопасности
                body.addBox(-0.68f, 1.22f, zH * 0.82f, 0.14f, 0.52f, 0.10f, 0.85f, 0.90f, 0.96f, 1f)
                body.addBox(-0.68f, 1.22f, -zH * 0.82f, 0.14f, 0.52f, 0.10f, 0.85f, 0.90f, 0.96f, 1f)

                addArchAndLights(-1.32f, 1.36f, r, r, zH, 2.04f, 0.78f, -2.06f, 0.84f, 0.78f, 1.00f)
                listOf(
                    WheelMount(-1.32f, r, zH * 0.96f, r, 0.32f),
                    WheelMount(-1.32f, r, -zH * 0.96f, r, 0.32f),
                    WheelMount(1.36f, r, zH * 0.96f, r, 0.32f),
                    WheelMount(1.36f, r, -zH * 0.96f, r, 0.32f)
                )
            }

            VehicleBodyType.MINIVAN -> {
                val r = 0.35f
                val zH = 0.92f
                body.addExtrudedProfile(
                    listOf(
                        -2.02f to 0.34f,
                        -1.92f to 1.38f,
                        0.48f to 1.40f,
                        1.42f to 0.88f,
                        1.98f to 0.68f,
                        2.02f to 0.44f,
                        1.96f to 0.30f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        -1.78f to 0.88f,
                        -1.74f to 1.32f,
                        0.44f to 1.33f,
                        1.34f to 0.88f
                    ),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.26f, 1.32f, r, r, zH, 2.00f, 0.62f, -1.98f, 0.84f, 1.06f, 0.90f)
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
                body.addExtrudedProfile(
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
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                // Жилые окна и кабина
                body.addBox(-1.25f, 1.24f, zH + 0.01f, 0.72f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addBox(-0.25f, 1.24f, zH + 0.01f, 0.68f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addBox(-1.25f, 1.24f, -zH - 0.01f, 0.72f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addBox(-0.25f, 1.24f, -zH - 0.01f, 0.68f, 0.36f, 0.04f, gr, gg, gb, ga)
                body.addExtrudedProfile(
                    listOf(0.84f to 0.92f, 0.84f to 1.34f, 1.12f to 1.34f, 1.46f to 0.92f),
                    zHalf = zH * 0.88f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.28f, 1.36f, r, r, zH, 2.04f, 0.66f, -2.08f, 0.76f, 1.24f, 0.96f)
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
                // Рама и седло
                body.addBox(-0.85f, 0.54f, 0f, 2.25f, 0.22f, 0.86f, 0.06f, 0.09f, 0.15f, 1f)
                body.addBox(-1.12f, 0.70f, 0f, 0.62f, 0.12f, 0.72f, 0.65f, 0.72f, 0.82f, 1f)
                // Топливные баки
                body.addBox(0.10f, 0.52f, zH * 0.84f, 0.74f, 0.32f, 0.32f, 0.88f, 0.92f, 0.98f, 1f)
                body.addBox(0.10f, 0.52f, -zH * 0.84f, 0.74f, 0.32f, 0.32f, 0.88f, 0.92f, 0.98f, 1f)
                // Кабина тягача
                body.addExtrudedProfile(
                    listOf(
                        0.12f to 0.44f,
                        0.12f to 1.84f,
                        1.26f to 1.84f,
                        1.74f to 1.54f,
                        1.98f to 0.92f,
                        1.98f to 0.42f
                    ),
                    zHalf = zH, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        0.76f to 1.00f,
                        0.76f to 1.48f,
                        1.64f to 1.48f,
                        1.90f to 1.00f
                    ),
                    zHalf = zH * 0.92f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.45f, 1.42f, r, r, zH, 1.98f, 0.64f, -1.96f, 0.56f, 1.52f, 1.18f)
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
                // Фургон
                body.addBox(-0.68f, 1.16f, 0f, 2.75f, 1.32f, zH * 2.02f, pr, pg, pb, 1f)
                // Кабина
                body.addExtrudedProfile(
                    listOf(
                        0.74f to 0.44f,
                        0.74f to 1.62f,
                        1.48f to 1.62f,
                        1.98f to 0.96f,
                        2.00f to 0.44f
                    ),
                    zHalf = zH * 0.96f, r = pr, g = pg, b = pb, a = 1f
                )
                body.addExtrudedProfile(
                    listOf(
                        0.98f to 1.00f,
                        0.98f to 1.48f,
                        1.44f to 1.48f,
                        1.88f to 1.00f
                    ),
                    zHalf = zH * 0.90f, r = gr, g = gg, b = gb, a = ga
                )
                addArchAndLights(-1.42f, 1.42f, r, r, zH, 1.98f, 0.66f, -2.04f, 0.66f, 1.54f, 1.16f)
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
