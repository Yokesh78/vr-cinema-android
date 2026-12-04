package com.lumiere.vrcinema.cinema

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import com.lumiere.vrcinema.sensor.VrHeadTracker
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class CinemaGLRenderer(
    private val headTracker: VrHeadTracker,
    private val onSurfaceReady: (Surface) -> Unit,
    private val onHeadOrientationUpdated: (yawRad: Float, pitchRad: Float, rollRad: Float) -> Unit
) : GLSurfaceView.Renderer {

    // Configurable state (updated from UI thread via @Volatile)
    @Volatile var activeEnvironment: CinemaEnvironment = CinemaEnvironment.IMAX
    @Volatile var isVrMode: Boolean = false
    @Volatile var reflectionIntensity: Float = 1.0f
    @Volatile var houseLights: Float = 0.12f
    @Volatile var cameraZoom: Float = 1.0f
    @Volatile var screenCurve: Float = 0.35f
        set(value) {
            if (kotlin.math.abs(field - value) > 0.005f) {
                field = value
                curveDirty = true
            }
        }
    @Volatile private var curveDirty = false

    @Volatile var seatRow: Int = 3
    @Volatile var seatCol: Int = 5
    @Volatile var seatHeightOffset: Float = 0f
    @Volatile var freeMoveX: Float = 0f
    @Volatile var freeMoveZ: Float = 0f

    // Locomotion velocity from virtual joystick (-1..1)
    @Volatile var joyMoveX: Float = 0f
    @Volatile var joyMoveZ: Float = 0f

    // Video vs Demo/Music texture state
    @Volatile var useExternalVideoTexture: Boolean = false
    @Volatile private var videoFrameAvailable: Boolean = false
    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var oesTextureId: Int = 0
    private val texMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    val proceduralScreen = ProceduralScreenRenderer()

    // Shader programs
    private var progScreenOes = 0
    private var progScreen2D = 0
    private var progBlurOes = 0
    private var progBlur2D = 0
    private var progLit = 0
    private var progAdditive = 0
    private var progVrDistort = 0

    // FBOs for 4-pass Reflection & GI Pipeline
    private var fboSpecA = 0; private var texSpecA = 0
    private var fboSpecB = 0; private var texSpecB = 0
    private var fboGiA = 0; private var texGiA = 0
    private var fboGiB = 0; private var texGiB = 0

    // FBO for VR Optical Barrel Distortion post-process
    private var fboVrStereo = 0; private var texVrStereo = 0; private var rboVrDepth = 0

    private var quadMesh: GpuMesh? = null
    private var scenes: Map<CinemaEnvironment, CinemaSceneData> = emptyMap()

    // Spring-smoothed camera position
    private var camPosX = 0f
    private var camPosY = 2.35f
    private var camPosZ = 1.4f
    private var lastFrameNs = 0L

    private var surfaceWidth = 1920
    private var surfaceHeight = 1080

    // Pre-allocated matrices & vectors (zero GC in render loop)
    private val yawPitchOut = FloatArray(2)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val eyeViewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        progScreenOes = ShaderUtils.createProgram(CinemaShaders.SCREEN_VS, CinemaShaders.SCREEN_OES_FS)
        progScreen2D = ShaderUtils.createProgram(CinemaShaders.SCREEN_VS, CinemaShaders.SCREEN_2D_FS)
        progBlurOes = ShaderUtils.createProgram(CinemaShaders.QUAD_VS, CinemaShaders.BLUR_OES_FS)
        progBlur2D = ShaderUtils.createProgram(CinemaShaders.QUAD_VS, CinemaShaders.BLUR_2D_FS)
        progLit = ShaderUtils.createProgram(CinemaShaders.LIT_VS, CinemaShaders.LIT_FS)
        progAdditive = ShaderUtils.createProgram(CinemaShaders.ADDITIVE_VS, CinemaShaders.ADDITIVE_FS)
        progVrDistort = ShaderUtils.createProgram(CinemaShaders.QUAD_VS, CinemaShaders.VR_DISTORT_FS)

        quadMesh = MeshFactory.createFullscreenQuad()
        scenes = CinemaSceneFactory.buildAll()
        proceduralScreen.initGl()

        // Create External OES texture & SurfaceTexture for Media3 ExoPlayer
        oesTextureId = ShaderUtils.createExternalOesTexture()
        val st = SurfaceTexture(oesTextureId)
        st.setOnFrameAvailableListener { videoFrameAvailable = true }
        videoSurfaceTexture = st
        val surf = Surface(st)
        videoSurface = surf
        onSurfaceReady(surf)

        // Setup Reflection & GI FBOs (128x72 specular, 32x18 wide GI)
        createBlurFbos()

        val initialSeat = AuditoriumSeats.seatWorldPosition(seatRow, seatCol, activeEnvironment)
        camPosX = initialSeat[0]
        camPosY = initialSeat[1]
        camPosZ = initialSeat[2]
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        createVrStereoFbo(surfaceWidth, surfaceHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastFrameNs = nowNs

        // 1. Update video or procedural screen texture
        if (useExternalVideoTexture) {
            if (videoFrameAvailable) {
                videoFrameAvailable = false
                videoSurfaceTexture?.let {
                    it.updateTexImage()
                    it.getTransformMatrix(texMatrix)
                }
            }
        } else {
            proceduralScreen.updateAndUpload(dt)
        }

        // 2. Build gimbal-lock-free head view matrix & update locomotion
        headTracker.buildViewMatrix(camPosX, camPosY, camPosZ, isVrMode, viewMatrix, yawPitchOut)
        val yaw = yawPitchOut[0]
        val pitch = yawPitchOut[1]
        onHeadOrientationUpdated(yaw, pitch, 0f)

        // Free-walk joystick locomotion aligned with head yaw
        if (kotlin.math.abs(joyMoveX) > 0.01f || kotlin.math.abs(joyMoveZ) > 0.01f) {
            val speed = headTracker.calibration.movementSpeed * dt
            val fwdX = -sin(yaw)
            val fwdZ = -cos(yaw)
            val rightX = cos(yaw)
            val rightZ = -sin(yaw)
            freeMoveX = (freeMoveX + (rightX * joyMoveX + fwdX * joyMoveZ) * speed).coerceIn(-9f, 9f)
            freeMoveZ = (freeMoveZ + (rightZ * joyMoveX + fwdZ * joyMoveZ) * speed).coerceIn(-10f, 10f)
        }

        val env = activeEnvironment
        val scene = scenes[env] ?: return
        if (curveDirty) {
            curveDirty = false
            scene.updateScreenCurve(screenCurve)
        }

        // Smooth camera position toward seat + free movement + height offset
        val seatPos = AuditoriumSeats.seatWorldPosition(seatRow, seatCol, env)
        val targetX = seatPos[0] + freeMoveX
        val targetY = seatPos[1] + seatHeightOffset
        val targetZ = seatPos[2] + freeMoveZ
        val posLerp = (1f - Math.pow(0.001, dt.toDouble()).toFloat()).coerceIn(0.05f, 1f)
        camPosX += (targetX - camPosX) * posLerp
        camPosY += (targetY - camPosY) * posLerp
        camPosZ += (targetZ - camPosZ) * posLerp

        // Campfire flicker for Forest
        if (env == CinemaEnvironment.FOREST) {
            val t = nowNs * 1e-9f
            scene.accentLightIntensity = 3.6f + sin(t * 11f) * 0.45f + cos(t * 17f) * 0.25f
        }

        // 3. GPU 4-Pass Screen Reflection & GI Pipeline
        runReflectionPipeline()

        // 4. Render Cinema / VR View
        val cal = headTracker.calibration
        if (isVrMode) {
            if (cal.lensDistortionEnabled && fboVrStereo != 0) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboVrStereo)
                renderStereoEyes(scene, cal.ipdMm * 0.001f)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                renderVrBarrelDistortion()
            } else {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                renderStereoEyes(scene, cal.ipdMm * 0.001f)
            }
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES30.glClearColor(env.bgR, env.bgG, env.bgB, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            val aspect = surfaceWidth.toFloat() / surfaceHeight.toFloat()
            val fov = (62f / cameraZoom.coerceIn(0.6f, 2.2f)).coerceIn(24f, 95f)
            Matrix.perspectiveM(projMatrix, 0, fov, aspect, 0.1f, 90f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
            renderSceneGeometry(scene, camPosX, camPosY, camPosZ)
        }
    }

    private fun renderStereoEyes(scene: CinemaSceneData, ipdMeters: Float) {
        val env = scene.env
        val halfW = surfaceWidth / 2
        val aspect = halfW.toFloat() / surfaceHeight.toFloat()

        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glClearColor(env.bgR, env.bgG, env.bgB, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val vrFov = (82f / cameraZoom.coerceIn(0.6f, 2.2f)).coerceIn(32f, 105f)
        Matrix.perspectiveM(projMatrix, 0, vrFov, aspect, 0.1f, 90f)
        val halfIpd = ipdMeters * 0.5f

        // Eye translation in view-space is simply shifting X by +halfIpd (Left) or -halfIpd (Right)
        // Left Eye
        GLES30.glViewport(0, 0, halfW, surfaceHeight)
        System.arraycopy(viewMatrix, 0, eyeViewMatrix, 0, 16)
        eyeViewMatrix[12] += halfIpd
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, eyeViewMatrix, 0)
        renderSceneGeometry(scene, camPosX, camPosY, camPosZ)

        // Right Eye
        GLES30.glViewport(halfW, 0, surfaceWidth - halfW, surfaceHeight)
        System.arraycopy(viewMatrix, 0, eyeViewMatrix, 0, 16)
        eyeViewMatrix[12] -= halfIpd
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, eyeViewMatrix, 0)
        renderSceneGeometry(scene, camPosX, camPosY, camPosZ)
    }

    private fun renderVrBarrelDistortion() {
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        GLES30.glUseProgram(progVrDistort)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texVrStereo)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progVrDistort, "uStereoTex"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progVrDistort, "uDistortionK1"), -0.22f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progVrDistort, "uDistortionK2"), 0.08f)
        quadMesh?.draw()
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun renderSceneGeometry(scene: CinemaSceneData, cx: Float, cy: Float, cz: Float) {
        val env = scene.env

        // 1. Draw Lit Theatre/Environment Geometry with Real-time Reflections & GI
        GLES30.glUseProgram(progLit)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texSpecB)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progLit, "uReflectionMap"), 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGiB)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progLit, "uGiMap"), 1)

        GLES30.glUniform1f(GLES30.glGetUniformLocation(progLit, "uReflectionIntensity"), reflectionIntensity)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progLit, "uHouseLights"), houseLights)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(progLit, "uCameraPos"), cx, cy, cz)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(progLit, "uScreenCenter"), env.screenCenterX, env.screenCenterY, env.screenCenterZ)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progLit, "uScreenHalfSize"), env.screenHalfW, env.screenHalfH)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(progLit, "uAccentLightPos"), scene.accentLightPos[0], scene.accentLightPos[1], scene.accentLightPos[2])
        GLES30.glUniform3f(GLES30.glGetUniformLocation(progLit, "uAccentLightColor"), scene.accentLightColor[0], scene.accentLightColor[1], scene.accentLightColor[2])
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progLit, "uAccentLightIntensity"), scene.accentLightIntensity)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(progLit, "uFogColor"), env.bgR, env.bgG, env.bgB)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progLit, "uFogDensity"), scene.fogDensity)

        val locMvp = GLES30.glGetUniformLocation(progLit, "uMvp")
        val locModel = GLES30.glGetUniformLocation(progLit, "uModel")
        val locBase = GLES30.glGetUniformLocation(progLit, "uBaseColor")
        val locEmissive = GLES30.glGetUniformLocation(progLit, "uEmissive")
        val locRough = GLES30.glGetUniformLocation(progLit, "uRoughness")
        val locBounce = GLES30.glGetUniformLocation(progLit, "uBounceStrength")
        val locSpec = GLES30.glGetUniformLocation(progLit, "uSpecularStrength")

        for (batch in scene.batches) {
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, batch.modelMatrix, 0)
            GLES30.glUniformMatrix4fv(locMvp, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(locModel, 1, false, batch.modelMatrix, 0)
            GLES30.glUniform3f(locBase, batch.baseR, batch.baseG, batch.baseB)
            GLES30.glUniform3f(locEmissive, batch.emissiveR, batch.emissiveG, batch.emissiveB)
            GLES30.glUniform1f(locRough, batch.roughness)
            GLES30.glUniform1f(locBounce, batch.bounceStrength)
            GLES30.glUniform1f(locSpec, batch.specularStrength)
            batch.mesh.draw()
        }

        // 2. Draw Curved Cinema Screen
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, scene.screenModelMatrix, 0)
        if (useExternalVideoTexture) {
            GLES30.glUseProgram(progScreenOes)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progScreenOes, "uMvp"), 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progScreenOes, "uTexMatrix"), 1, false, texMatrix, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(progScreenOes, "uTexOes"), 0)
        } else {
            GLES30.glUseProgram(progScreen2D)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progScreen2D, "uMvp"), 1, false, mvpMatrix, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, proceduralScreen.textureId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(progScreen2D, "uTex2D"), 0)
        }
        scene.screenMesh.draw()

        // 3. Additive Projector Beam / Campfire Flames
        if (scene.additiveBatches.isNotEmpty()) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            GLES30.glUseProgram(progAdditive)
            for (ab in scene.additiveBatches) {
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, ab.modelMatrix, 0)
                GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progAdditive, "uMvp"), 1, false, mvpMatrix, 0)
                GLES30.glUniform3f(GLES30.glGetUniformLocation(progAdditive, "uColor"), ab.r, ab.g, ab.b)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(progAdditive, "uAlpha"), ab.alpha)
                ab.mesh.draw()
            }
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private fun runReflectionPipeline() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)

        // Pass 1: Source -> SpecA (128x72)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboSpecA)
        GLES30.glViewport(0, 0, 128, 72)
        if (useExternalVideoTexture) {
            GLES30.glUseProgram(progBlurOes)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(progBlurOes, "uTexOes"), 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progBlurOes, "uTexMatrix"), 1, false, texMatrix, 0)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlurOes, "uDirection"), 1.8f, 0f)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlurOes, "uResolution"), 128f, 72f)
        } else {
            GLES30.glUseProgram(progBlur2D)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, proceduralScreen.textureId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(progBlur2D, "uTex2D"), 0)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uDirection"), 1.8f, 0f)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uResolution"), 128f, 72f)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(progBlur2D, "uFlipY"), 1f)
        }
        quadMesh?.draw()

        // Pass 2: SpecA -> SpecB (128x72)
        GLES30.glUseProgram(progBlur2D)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboSpecB)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texSpecA)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progBlur2D, "uTex2D"), 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uDirection"), 0f, 1.8f)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uResolution"), 128f, 72f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progBlur2D, "uFlipY"), 0f)
        quadMesh?.draw()

        // Pass 3: SpecB -> GiA (32x18)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboGiA)
        GLES30.glViewport(0, 0, 32, 18)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texSpecB)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uDirection"), 2.4f, 0f)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uResolution"), 32f, 18f)
        quadMesh?.draw()

        // Pass 4: GiA -> GiB (32x18)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboGiB)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGiA)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progBlur2D, "uDirection"), 0f, 2.4f)
        quadMesh?.draw()

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun createBlurFbos() {
        fun makeFbo(w: Int, h: Int): Pair<Int, Int> {
            val fbo = IntArray(1)
            GLES30.glGenFramebuffers(1, fbo, 0)
            val tex = ShaderUtils.createRgbaTexture(w, h)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            return fbo[0] to tex
        }
        makeFbo(128, 72).also { fboSpecA = it.first; texSpecA = it.second }
        makeFbo(128, 72).also { fboSpecB = it.first; texSpecB = it.second }
        makeFbo(32, 18).also { fboGiA = it.first; texGiA = it.second }
        makeFbo(32, 18).also { fboGiB = it.first; texGiB = it.second }
    }

    private fun createVrStereoFbo(w: Int, h: Int) {
        if (fboVrStereo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboVrStereo), 0)
            GLES30.glDeleteTextures(1, intArrayOf(texVrStereo), 0)
            GLES30.glDeleteRenderbuffers(1, intArrayOf(rboVrDepth), 0)
        }
        val fbo = IntArray(1)
        val rbo = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenRenderbuffers(1, rbo, 0)
        texVrStereo = ShaderUtils.createRgbaTexture(w, h)

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rbo[0])
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, w, h)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texVrStereo, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, rbo[0])
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        fboVrStereo = fbo[0]
        rboVrDepth = rbo[0]
    }
}
