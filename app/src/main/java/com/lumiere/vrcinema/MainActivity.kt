package com.lumiere.vrcinema

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import com.lumiere.vrcinema.audio.AudioEngineMode
import com.lumiere.vrcinema.cinema.CinemaEnvironment
import com.lumiere.vrcinema.cinema.CinemaGLRenderer
import com.lumiere.vrcinema.media.CinemaMediaController
import com.lumiere.vrcinema.sensor.CalibrationRepository
import com.lumiere.vrcinema.sensor.VrHeadTracker
import com.lumiere.vrcinema.ui.GlassPanel
import com.lumiere.vrcinema.ui.LumiereColors
import com.lumiere.vrcinema.ui.SensorCalibrationSheet
import com.lumiere.vrcinema.ui.SpringGlassButton
import com.lumiere.vrcinema.ui.TheatreSettingsSheet
import com.lumiere.vrcinema.ui.VirtualMovementPad
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private lateinit var headTracker: VrHeadTracker
    private lateinit var calibrationRepo: CalibrationRepository
    private lateinit var mediaController: CinemaMediaController
    private lateinit var glRenderer: CinemaGLRenderer
    private var glSurfaceView: GLSurfaceView? = null
    private var displayManager: DisplayManager? = null
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            headTracker.displayRotation = display?.rotation ?: android.view.Surface.ROTATION_90
        }
    }

    private val openMediaLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            mediaController.openUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        headTracker = VrHeadTracker(this)
        calibrationRepo = CalibrationRepository(this)

        mediaController = CinemaMediaController(
            context = this,
            onSwitchToVideoTexture = { isVideo ->
                if (::glRenderer.isInitialized) {
                    glRenderer.useExternalVideoTexture = isVideo
                    glRenderer.proceduralScreen.audioMode = !isVideo
                }
            },
            onAudioTrackLoaded = { meta ->
                if (::glRenderer.isInitialized) {
                    glRenderer.proceduralScreen.setTrack(meta)
                }
            }
        )

        glRenderer = CinemaGLRenderer(
            headTracker = headTracker,
            onSurfaceReady = { surface ->
                runOnUiThread {
                    mediaController.attachVideoSurface(surface)
                }
            },
            onHeadOrientationUpdated = { yaw, pitch, _ ->
                mediaController.spatialAudioProcessor.headYawRad = yaw
                mediaController.spatialAudioProcessor.headPitchRad = pitch
                glRenderer.proceduralScreen.subBassEnergy = mediaController.spatialAudioProcessor.subBassEnergy
            }
        )

        intent?.data?.let { uri ->
            mediaController.openUri(uri)
        }

        setContent {
            LumiereCinemaScreen()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { uri -> mediaController.openUri(uri) }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
        headTracker.displayRotation = display?.rotation ?: android.view.Surface.ROTATION_90
        displayManager = (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.also {
            it.registerDisplayListener(displayListener, null)
        }
        headTracker.start()
        glSurfaceView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        displayManager?.unregisterDisplayListener(displayListener)
        headTracker.stop()
        glSurfaceView?.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaController.release()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    @Composable
    private fun LumiereCinemaScreen() {
        val scope = rememberCoroutineScope()
        val mediaState by mediaController.uiState.collectAsState()
        val calData by calibrationRepo.calibrationFlow.collectAsState(initial = headTracker.calibration)
        val autoCalState by headTracker.autoCalState.collectAsState()

        LaunchedEffect(calData) {
            headTracker.calibration = calData
        }

        var isVrMode by remember { mutableStateOf(false) }
        var hudVisible by remember { mutableStateOf(true) }
        var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

        var showTheatreSheet by remember { mutableStateOf(false) }
        var showCalibrationSheet by remember { mutableStateOf(false) }
        var showMovementPad by remember { mutableStateOf(false) }

        var activeEnv by remember { mutableStateOf(CinemaEnvironment.IMAX) }
        var reflectionIntensity by remember { mutableFloatStateOf(1.0f) }
        var houseLights by remember { mutableFloatStateOf(0.12f) }
        var cameraZoom by remember { mutableFloatStateOf(1.0f) }
        var screenCurve by remember { mutableFloatStateOf(0.35f) }
        var seatHeightOffset by remember { mutableFloatStateOf(0f) }
        var audioMode by remember { mutableStateOf(AudioEngineMode.HRTF) }
        var seatRow by remember { mutableIntStateOf(3) }
        var seatCol by remember { mutableIntStateOf(5) }
        var sensorLookEnabled by remember { mutableStateOf(true) }

        fun bumpInteraction() {
            lastInteractionMs = System.currentTimeMillis()
            hudVisible = true
        }

        // Poll media progress & handle HUD auto-hide
        LaunchedEffect(Unit) {
            while (true) {
                mediaController.tickProgress()
                if (!showTheatreSheet && !showCalibrationSheet && mediaState.isPlaying) {
                    val timeout = if (isVrMode) 3000L else 4800L
                    if (System.currentTimeMillis() - lastInteractionMs > timeout) {
                        hudVisible = false
                    }
                }
                delay(200L)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF030306))
        ) {
            // 1. Hardware-Accelerated 60-120fps OpenGL ES 3.0 Cinema Surface
            AndroidView(
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(3)
                        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                        setRenderer(glRenderer)
                        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                        preserveEGLContextOnPause = true
                        glSurfaceView = this
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isVrMode) {
                        detectTapGestures(
                            onTap = {
                                if (hudVisible && !showTheatreSheet && !showCalibrationSheet) {
                                    hudVisible = false
                                } else {
                                    bumpInteraction()
                                }
                            },
                            onDoubleTap = {
                                headTracker.recenter()
                                bumpInteraction()
                            }
                        )
                    }
                    .pointerInput(isVrMode) {
                        if (!isVrMode) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                headTracker.addTouchDelta(
                                    deltaYawRad = dragAmount.x * 0.0032f,
                                    deltaPitchRad = dragAmount.y * 0.0028f
                                )
                            }
                        }
                    }
            )

            // 2. Top Brand Pill (Cinema Mode only)
            AnimatedVisibility(
                visible = hudVisible && !isVrMode,
                enter = fadeIn(spring(stiffness = Spring.StiffnessMedium)),
                exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(18.dp)
            ) {
                GlassPanel(shape = CircleShape, backgroundColor = LumiereColors.GlassBgSubtle) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(LumiereColors.AccentAmber)
                        )
                        Text("Lumière", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x2860A5FA))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(mediaState.badge, color = LumiereColors.AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 3. Free Movement Virtual Joystick (Bottom-Left when enabled)
            AnimatedVisibility(
                visible = showMovementPad && !isVrMode,
                enter = fadeIn() + scaleIn(initialScale = 0.92f),
                exit = fadeOut() + scaleOut(targetScale = 0.92f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 22.dp, bottom = 24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VirtualMovementPad(
                        onMoveVector = { x, z ->
                            glRenderer.joyMoveX = x
                            glRenderer.joyMoveZ = z
                            bumpInteraction()
                        }
                    )
                    SpringGlassButton(
                        onClick = {
                            glRenderer.freeMoveX = 0f
                            glRenderer.freeMoveZ = 0f
                            bumpInteraction()
                        },
                        shape = CircleShape,
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Reset to Seat", color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 10.dp))
                    }
                }
            }

            // 4. Theatre & Lighting Popover
            AnimatedVisibility(
                visible = showTheatreSheet && !isVrMode,
                enter = fadeIn(spring(stiffness = 420f)) + scaleIn(initialScale = 0.93f, animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)),
                exit = fadeOut(spring(stiffness = 500f)) + scaleOut(targetScale = 0.94f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 20.dp, top = 16.dp, bottom = 16.dp)
            ) {
                TheatreSettingsSheet(
                    activeEnv = activeEnv,
                    reflectionIntensity = reflectionIntensity,
                    houseLights = houseLights,
                    cameraZoom = cameraZoom,
                    screenCurve = screenCurve,
                    seatHeightOffset = seatHeightOffset,
                    audioMode = audioMode,
                    seatRow = seatRow,
                    seatCol = seatCol,
                    onSelectEnv = { env ->
                        activeEnv = env
                        glRenderer.activeEnvironment = env
                        glRenderer.freeMoveX = 0f
                        glRenderer.freeMoveZ = 0f
                        bumpInteraction()
                    },
                    onReflectionChange = {
                        reflectionIntensity = it
                        glRenderer.reflectionIntensity = it
                    },
                    onHouseLightsChange = {
                        houseLights = it
                        glRenderer.houseLights = it
                    },
                    onCameraZoomChange = {
                        cameraZoom = it
                        glRenderer.cameraZoom = it
                    },
                    onScreenCurveChange = {
                        screenCurve = it
                        glRenderer.screenCurve = it
                    },
                    onSeatHeightChange = {
                        seatHeightOffset = it
                        glRenderer.seatHeightOffset = it
                    },
                    onAudioModeChange = { mode ->
                        audioMode = mode
                        mediaController.setAudioMode(mode)
                    },
                    onSelectSeat = { r, c ->
                        seatRow = r
                        seatCol = c
                        glRenderer.seatRow = r
                        glRenderer.seatCol = c
                        glRenderer.freeMoveX = 0f
                        glRenderer.freeMoveZ = 0f
                        bumpInteraction()
                    },
                    onClose = { showTheatreSheet = false }
                )
            }

            // 5. Sensor & VR Calibration Popover
            AnimatedVisibility(
                visible = showCalibrationSheet && !isVrMode,
                enter = fadeIn(spring(stiffness = 420f)) + scaleIn(initialScale = 0.93f, animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)),
                exit = fadeOut(spring(stiffness = 500f)) + scaleOut(targetScale = 0.94f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 20.dp, top = 16.dp, bottom = 16.dp)
            ) {
                SensorCalibrationSheet(
                    calibration = calData,
                    autoCalState = autoCalState,
                    onUpdateCalibration = { updated ->
                        headTracker.calibration = updated
                        scope.launch { calibrationRepo.save(updated) }
                    },
                    onStartAutoCalibration = {
                        headTracker.startAutoCalibration { saved ->
                            scope.launch { calibrationRepo.save(saved) }
                        }
                    },
                    onRecenter = { headTracker.recenter() },
                    onResetCalibration = {
                        scope.launch { calibrationRepo.reset() }
                    },
                    onClose = { showCalibrationSheet = false }
                )
            }

            // 6. Floating Spatial Control Dock (Cinema Mode)
            AnimatedVisibility(
                visible = hudVisible && !isVrMode && !showTheatreSheet && !showCalibrationSheet,
                enter = fadeIn(spring(stiffness = 420f)) + scaleIn(initialScale = 0.95f),
                exit = fadeOut(spring(stiffness = 480f)) + scaleOut(targetScale = 0.95f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
            ) {
                GlassPanel(
                    modifier = Modifier.width(640.dp),
                    shape = RoundedCornerShape(28.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Top Row: Metadata + Action Pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    mediaState.title,
                                    color = LumiereColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    mediaState.specs,
                                    color = LumiereColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                SpringGlassButton(
                                    onClick = {
                                        bumpInteraction()
                                        openMediaLauncher.launch(arrayOf("video/*", "audio/*"))
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Rounded.FolderOpen, contentDescription = "Open", tint = Color.White, modifier = Modifier.size(15.dp))
                                        Text("Media", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    }
                                }

                                SpringGlassButton(
                                    onClick = {
                                        showMovementPad = !showMovementPad
                                        bumpInteraction()
                                    },
                                    active = showMovementPad,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.OpenWith, contentDescription = "Free Move", tint = Color.White, modifier = Modifier.size(16.dp))
                                }

                                SpringGlassButton(
                                    onClick = {
                                        showCalibrationSheet = true
                                        showTheatreSheet = false
                                        bumpInteraction()
                                    },
                                    active = showCalibrationSheet,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Sensors, contentDescription = "Sensor Calibration", tint = Color.White, modifier = Modifier.size(16.dp))
                                }

                                SpringGlassButton(
                                    onClick = {
                                        showTheatreSheet = true
                                        showCalibrationSheet = false
                                        bumpInteraction()
                                    },
                                    active = showTheatreSheet,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = "Theatre", tint = Color.White, modifier = Modifier.size(16.dp))
                                }

                                SpringGlassButton(
                                    onClick = {
                                        isVrMode = true
                                        glRenderer.isVrMode = true
                                        headTracker.sensorTrackingEnabled = true
                                        sensorLookEnabled = true
                                        headTracker.recenter()
                                        showTheatreSheet = false
                                        showCalibrationSheet = false
                                        bumpInteraction()
                                    },
                                    active = true,
                                    shape = CircleShape,
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Rounded.Visibility, contentDescription = "VR Mode", tint = Color.White, modifier = Modifier.size(15.dp))
                                        Text("Enter VR", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        // Timeline Scrubber
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(formatTimeMs(mediaState.positionMs), color = LumiereColors.TextSecondary, fontSize = 11.sp)
                            Slider(
                                value = if (mediaState.durationMs > 0) mediaState.positionMs.toFloat() / mediaState.durationMs else 0f,
                                onValueChange = { frac ->
                                    mediaController.seekTo((frac * mediaState.durationMs).toLong())
                                    bumpInteraction()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(24.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = LumiereColors.AccentBlue,
                                    inactiveTrackColor = Color(0x33FFFFFF)
                                )
                            )
                            Text(formatTimeMs(mediaState.durationMs), color = LumiereColors.TextSecondary, fontSize = 11.sp)
                        }

                        // Transport Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.width(145.dp)
                            ) {
                                SpringGlassButton(
                                    onClick = {
                                        mediaController.toggleMute()
                                        bumpInteraction()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        if (mediaState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = "Mute",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Slider(
                                    value = mediaState.volume,
                                    onValueChange = {
                                        mediaController.setVolume(it)
                                        bumpInteraction()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(24.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color.White,
                                        activeTrackColor = Color.White,
                                        inactiveTrackColor = Color(0x33FFFFFF)
                                    )
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SpringGlassButton(
                                    onClick = {
                                        mediaController.seekBy(-10_000L)
                                        bumpInteraction()
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(18.dp))
                                }

                                SpringGlassButton(
                                    onClick = {
                                        val playing = mediaController.togglePlayPause()
                                        glRenderer.proceduralScreen.demoPlaying = playing
                                        bumpInteraction()
                                    },
                                    active = true,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        if (mediaState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                SpringGlassButton(
                                    onClick = {
                                        mediaController.seekBy(10_000L)
                                        bumpInteraction()
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.width(145.dp),
                                // align right
                            ) {
                                Spacer(Modifier.weight(1f))
                                SpringGlassButton(
                                    onClick = {
                                        sensorLookEnabled = !sensorLookEnabled
                                        headTracker.sensorTrackingEnabled = sensorLookEnabled
                                        bumpInteraction()
                                    },
                                    active = sensorLookEnabled,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Sensors, contentDescription = "Gyro Look", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                                SpringGlassButton(
                                    onClick = {
                                        headTracker.recenter()
                                        bumpInteraction()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Recenter", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 7. Minimal VR Mode Floating Pill (Auto-hides after 3s; tap anywhere in VR to show)
            AnimatedVisibility(
                visible = isVrMode && hudVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp)
            ) {
                GlassPanel(shape = CircleShape) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpringGlassButton(
                            onClick = {
                                val playing = mediaController.togglePlayPause()
                                glRenderer.proceduralScreen.demoPlaying = playing
                                bumpInteraction()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                if (mediaState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        SpringGlassButton(
                            onClick = {
                                headTracker.recenter()
                                bumpInteraction()
                            },
                            shape = CircleShape,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Recenter", tint = Color.White, modifier = Modifier.size(15.dp))
                                Text("Recenter", color = Color.White, fontSize = 11.sp)
                            }
                        }
                        SpringGlassButton(
                            onClick = {
                                isVrMode = false
                                glRenderer.isVrMode = false
                                bumpInteraction()
                            },
                            active = true,
                            shape = CircleShape,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Exit VR", tint = Color.White, modifier = Modifier.size(15.dp))
                                Text("Exit VR", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun formatTimeMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }
}
