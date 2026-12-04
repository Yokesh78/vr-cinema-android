package com.lumiere.vrcinema.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.Matrix
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Gimbal-lock-free, 200Hz+ VR Head Tracker using direct 4x4 Rotation Matrices & Quaternions.
 *
 * Coordinate pipeline (zero Euler singularities):
 *   v_cam = R_manual * R_display * R_ws * R_worldAlign * R_y(-refYaw + touchYaw + drift) * v_world
 *
 * - SensorManager.getRotationMatrixFromVector gives R_sw (Sensor -> Android World).
 * - R_ws = transpose(R_sw) maps Android World -> Sensor.
 * - R_worldAlign = R_x(+90°) maps OpenGL Cinema World (+Y Up, -Z Forward) -> Android World (+Z Up, +Y North).
 * - R_display maps Sensor -> Landscape Camera (+90° for ROTATION_90, -90° for ROTATION_270).
 */
class VrHeadTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gameRotSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val rotSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    @Volatile
    var calibration: SensorCalibrationData = SensorCalibrationData()

    @Volatile
    var displayRotation: Int = Surface.ROTATION_90

    @Volatile
    var sensorTrackingEnabled: Boolean = true

    private val _autoCalState = MutableStateFlow<AutoCalibrationState>(AutoCalibrationState.Idle)
    val autoCalState: StateFlow<AutoCalibrationState> = _autoCalState.asStateFlow()

    // Lock-protected latest sensor-to-world 4x4 matrix (column-major OpenGL order)
    private val sensorLock = Any()
    private val latestRws = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val smoothedRws = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private var hasInitialSensor = false

    // Recenter & Touch Orbit
    @Volatile private var refYawRad = 0f
    @Volatile private var needsRecenter = true
    @Volatile private var touchYawRad = 0f
    @Volatile private var touchPitchRad = 0f
    private var driftAccumulatedRad = 0f
    private var lastFrameNs = 0L

    // Custom Gyro + Accel Quaternion state [w, x, y, z]
    private var qW = 1f; private var qX = 0f; private var qY = 0f; private var qZ = 0f
    private var lastGyroNs = 0L
    private val accelVec = FloatArray(3)
    private var hasAccel = false

    // Auto-calibration sampling state
    private var isCalibrating = false
    private var calSampleCount = 0
    private val calTargetSamples = 140
    private var calSumX = 0.0
    private var calSumY = 0.0
    private var calSumZ = 0.0
    private var calSqSum = 0.0
    private var onAutoCalComplete: ((SensorCalibrationData) -> Unit)? = null

    // Pre-allocated scratch matrices (zero GC in sensor/render loops)
    private val rotVecMatrix = FloatArray(16)
    private val customRotMatrix = FloatArray(16)
    private val tempM1 = FloatArray(16)
    private val tempM2 = FloatArray(16)
    private val displayM = FloatArray(16)
    private val worldAlignM = FloatArray(16).apply {
        Matrix.setIdentityM(this, 0)
        Matrix.rotateM(this, 0, 90f, 1f, 0f, 0f)
    }

    fun start() {
        val delay = SensorManager.SENSOR_DELAY_FASTEST
        gameRotSensor?.let { sensorManager.registerListener(this, it, delay) }
        rotSensor?.let { sensorManager.registerListener(this, it, delay) }
        gyroSensor?.let { sensorManager.registerListener(this, it, delay) }
        accelSensor?.let { sensorManager.registerListener(this, it, delay) }
        lastFrameNs = System.nanoTime()
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun recenter() {
        needsRecenter = true
        touchYawRad = 0f
        touchPitchRad = 0f
        driftAccumulatedRad = 0f
    }

    fun addTouchDelta(deltaYawRad: Float, deltaPitchRad: Float) {
        touchYawRad = wrapAngle(touchYawRad + deltaYawRad)
        touchPitchRad = (touchPitchRad + deltaPitchRad).coerceIn(-1.25f, 1.25f)
    }

    fun startAutoCalibration(onComplete: (SensorCalibrationData) -> Unit) {
        if (gyroSensor == null) {
            _autoCalState.value = AutoCalibrationState.Failed("Gyroscope hardware not found on this device.")
            return
        }
        onAutoCalComplete = onComplete
        calSampleCount = 0
        calSumX = 0.0
        calSumY = 0.0
        calSumZ = 0.0
        calSqSum = 0.0
        isCalibrating = true
        _autoCalState.value = AutoCalibrationState.Running(0f, 1f)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                accelVec[0] = event.values[0]
                accelVec[1] = event.values[1]
                accelVec[2] = event.values[2]
                hasAccel = true
            }

            Sensor.TYPE_GYROSCOPE -> {
                handleGyroscope(event)
            }

            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                if (calibration.sensorSource == SensorSource.GAME_ROTATION_VECTOR) {
                    updateFromRotationVector(event.values)
                }
            }

            Sensor.TYPE_ROTATION_VECTOR -> {
                if (calibration.sensorSource == SensorSource.ROTATION_VECTOR ||
                    (calibration.sensorSource == SensorSource.GAME_ROTATION_VECTOR && gameRotSensor == null)
                ) {
                    updateFromRotationVector(event.values)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateFromRotationVector(values: FloatArray) {
        SensorManager.getRotationMatrixFromVector(rotVecMatrix, values)
        synchronized(sensorLock) {
            // getRotationMatrixFromVector writes row-major R_sw, which in OpenGL
            // column-major memory is already R_ws = transpose(R_sw).
            System.arraycopy(rotVecMatrix, 0, latestRws, 0, 16)
            if (!hasInitialSensor) {
                System.arraycopy(latestRws, 0, smoothedRws, 0, 16)
                hasInitialSensor = true
            }
        }
    }

    private fun handleGyroscope(event: SensorEvent) {
        val gx = event.values[0]
        val gy = event.values[1]
        val gz = event.values[2]

        if (isCalibrating) {
            calSumX += gx
            calSumY += gy
            calSumZ += gz
            calSqSum += (gx * gx + gy * gy + gz * gz)
            calSampleCount++

            val progress = (calSampleCount.toFloat() / calTargetSamples).coerceIn(0f, 1f)
            val meanSq = calSqSum / calSampleCount
            val mx = calSumX / calSampleCount
            val my = calSumY / calSampleCount
            val mz = calSumZ / calSampleCount
            val variance = (meanSq - (mx * mx + my * my + mz * mz)).coerceAtLeast(0.0)
            val stdDev = sqrt(variance).toFloat()
            val stability = (1f - (stdDev / 0.08f)).coerceIn(0f, 1f)

            _autoCalState.value = AutoCalibrationState.Running(progress, stability)

            if (calSampleCount >= calTargetSamples) {
                isCalibrating = false
                if (stdDev > 0.12f) {
                    _autoCalState.value = AutoCalibrationState.Failed(
                        "Device moved too much during calibration. Place on a flat surface and retry."
                    )
                } else {
                    val bx = mx.toFloat()
                    val by = my.toFloat()
                    val bz = mz.toFloat()
                    val updated = calibration.copy(
                        gyroBiasX = bx,
                        gyroBiasY = by,
                        gyroBiasZ = bz,
                        lastCalibratedTimestamp = System.currentTimeMillis()
                    )
                    calibration = updated
                    driftAccumulatedRad = 0f
                    _autoCalState.value = AutoCalibrationState.Completed(bx, by, bz, stability)
                    onAutoCalComplete?.invoke(updated)
                }
            }
        }

        if (calibration.sensorSource == SensorSource.CUSTOM_GYRO_ACCEL ||
            (gameRotSensor == null && rotSensor == null)
        ) {
            val now = event.timestamp
            if (lastGyroNs != 0L) {
                val dt = ((now - lastGyroNs) * 1e-9f).coerceIn(0f, 0.05f)
                val cal = calibration
                val wx = gx - cal.gyroBiasX
                val wy = gy - cal.gyroBiasY
                val wz = gz - cal.gyroBiasZ

                // Integrate quaternion q' = 0.5 * q * (0, wx, wy, wz)
                val halfDt = 0.5f * dt
                val dw = (-qX * wx - qY * wy - qZ * wz) * halfDt
                val dx = (qW * wx + qY * wz - qZ * wy) * halfDt
                val dy = (qW * wy - qX * wz + qZ * wx) * halfDt
                val dz = (qW * wz + qX * wy - qY * wx) * halfDt
                qW += dw; qX += dx; qY += dy; qZ += dz
                val norm = sqrt(qW * qW + qX * qX + qY * qY + qZ * qZ).coerceAtLeast(1e-6f)
                qW /= norm; qX /= norm; qY /= norm; qZ /= norm

                // Convert quaternion to R_ws (world -> sensor)
                quaternionToMatrix(qW, qX, qY, qZ, customRotMatrix)
                synchronized(sensorLock) {
                    Matrix.transposeM(latestRws, 0, customRotMatrix, 0)
                    if (!hasInitialSensor) {
                        System.arraycopy(latestRws, 0, smoothedRws, 0, 16)
                        hasInitialSensor = true
                    }
                }
            }
            lastGyroNs = now
        }
    }

    /**
     * Writes the complete, gimbal-lock-free 4x4 View Matrix (including camera translation)
     * into [outViewMatrix], and writes current [yaw, pitch] into [outYawPitch] for spatial audio.
     */
    fun buildViewMatrix(
        camX: Float,
        camY: Float,
        camZ: Float,
        isVrMode: Boolean,
        outViewMatrix: FloatArray,
        outYawPitch: FloatArray
    ) {
        val nowNs = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastFrameNs = nowNs

        val cal = calibration
        val driftRadPerSec = Math.toRadians(cal.manualYawDriftDegPerSec.toDouble()).toFloat()
        driftAccumulatedRad = wrapAngle(driftAccumulatedRad + driftRadPerSec * dt)

        // 1. Display rotation matrix (Sensor -> Landscape Camera)
        Matrix.setIdentityM(displayM, 0)
        when (displayRotation) {
            Surface.ROTATION_90 -> Matrix.rotateM(displayM, 0, 90f, 0f, 0f, 1f)
            Surface.ROTATION_270 -> Matrix.rotateM(displayM, 0, -90f, 0f, 0f, 1f)
            Surface.ROTATION_180 -> Matrix.rotateM(displayM, 0, 180f, 0f, 0f, 1f)
            else -> Unit
        }

        if (sensorTrackingEnabled && hasInitialSensor) {
            synchronized(sensorLock) {
                val smooth = cal.smoothing.coerceIn(0f, 0.85f)
                if (smooth <= 0.01f) {
                    System.arraycopy(latestRws, 0, smoothedRws, 0, 16)
                } else {
                    val alpha = (1f - Math.pow(smooth.toDouble(), (dt * 60f).toDouble()).toFloat()).coerceIn(0.08f, 1f)
                    for (i in 0 until 16) {
                        smoothedRws[i] += (latestRws[i] - smoothedRws[i]) * alpha
                    }
                    orthonormalize3x3(smoothedRws)
                }
            }

            // tempM1 = R_display * R_ws * R_worldAlign
            Matrix.multiplyMM(tempM2, 0, smoothedRws, 0, worldAlignM, 0)
            Matrix.multiplyMM(tempM1, 0, displayM, 0, tempM2, 0)

            // Extract horizontal forward vector in Cinema World:
            // row 2 of tempM1 is Camera +Z in Cinema World, so -row2 is Camera Forward!
            val fwdX = -tempM1[2]
            val fwdY = -tempM1[6]
            val fwdZ = -tempM1[10]
            val currentYaw = atan2(-fwdX, -fwdZ)

            if (needsRecenter) {
                refYawRad = currentYaw
                needsRecenter = false
            }

            // Apply Recenter yaw, touch yaw, and manual yaw drift/trim around Cinema +Y (gravity vertical)
            val totalWorldYawDeg = Math.toDegrees(
                (-refYawRad + touchYawRad + driftAccumulatedRad + Math.toRadians(cal.manualYawTrimDeg.toDouble())).toDouble()
            ).toFloat()

            // Manual pitch & roll trims in Camera space
            Matrix.setIdentityM(tempM2, 0)
            Matrix.rotateM(tempM2, 0, -cal.manualRollTrimDeg, 0f, 0f, 1f)
            Matrix.rotateM(tempM2, 0, -(cal.manualPitchTrimDeg + Math.toDegrees(touchPitchRad.toDouble()).toFloat()), 1f, 0f, 0f)

            // Combine: outView = R_manual * tempM1 * R_y(totalWorldYawDeg) * T(-camPos)
            Matrix.multiplyMM(outViewMatrix, 0, tempM2, 0, tempM1, 0)
            Matrix.rotateM(outViewMatrix, 0, -totalWorldYawDeg, 0f, 1f, 0f)
            Matrix.translateM(outViewMatrix, 0, -camX, -camY, -camZ)

            // Output yaw/pitch for spatial audio
            outYawPitch[0] = wrapAngle(currentYaw - refYawRad + touchYawRad)
            outYawPitch[1] = atan2(fwdY, sqrt(fwdX * fwdX + fwdZ * fwdZ))
        } else {
            // Pure touch-orbit mode
            val yawDeg = Math.toDegrees(touchYawRad.toDouble()).toFloat() + cal.manualYawTrimDeg
            val pitchDeg = Math.toDegrees(touchPitchRad.toDouble()).toFloat() + cal.manualPitchTrimDeg
            Matrix.setIdentityM(outViewMatrix, 0)
            Matrix.rotateM(outViewMatrix, 0, -cal.manualRollTrimDeg, 0f, 0f, 1f)
            Matrix.rotateM(outViewMatrix, 0, -pitchDeg, 1f, 0f, 0f)
            Matrix.rotateM(outViewMatrix, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.translateM(outViewMatrix, 0, -camX, -camY, -camZ)

            outYawPitch[0] = touchYawRad
            outYawPitch[1] = touchPitchRad
        }
    }

    private fun quaternionToMatrix(w: Float, x: Float, y: Float, z: Float, out: FloatArray) {
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z

        Matrix.setIdentityM(out, 0)
        out[0] = 1f - 2f * (yy + zz); out[4] = 2f * (xy - wz);      out[8]  = 2f * (xz + wy)
        out[1] = 2f * (xy + wz);      out[5] = 1f - 2f * (xx + zz); out[9]  = 2f * (yz - wx)
        out[2] = 2f * (xz - wy);      out[6] = 2f * (yz + wx);      out[10] = 1f - 2f * (xx + yy)
    }

    private fun orthonormalize3x3(m: FloatArray) {
        // Gram-Schmidt on columns 0, 1, 2
        val c0Len = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]).coerceAtLeast(1e-6f)
        m[0] /= c0Len; m[1] /= c0Len; m[2] /= c0Len

        val dot01 = m[0] * m[4] + m[1] * m[5] + m[2] * m[6]
        m[4] -= dot01 * m[0]; m[5] -= dot01 * m[1]; m[6] -= dot01 * m[2]
        val c1Len = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6]).coerceAtLeast(1e-6f)
        m[4] /= c1Len; m[5] /= c1Len; m[6] /= c1Len

        m[8] = m[1] * m[6] - m[2] * m[5]
        m[9] = m[2] * m[4] - m[0] * m[6]
        m[10] = m[0] * m[5] - m[1] * m[4]
    }

    private fun wrapAngle(angle: Float): Float {
        var a = angle
        val twoPi = (2.0 * PI).toFloat()
        while (a > PI.toFloat()) a -= twoPi
        while (a < -PI.toFloat()) a += twoPi
        return a
    }
}
