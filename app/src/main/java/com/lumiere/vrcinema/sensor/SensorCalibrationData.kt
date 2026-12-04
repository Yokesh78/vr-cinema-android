package com.lumiere.vrcinema.sensor

enum class SensorSource(val label: String, val description: String) {
    GAME_ROTATION_VECTOR(
        "Game Rotation (6-Axis)",
        "Gyro + Accel fusion without compass interference (Recommended)"
    ),
    ROTATION_VECTOR(
        "Rotation Vector (9-Axis)",
        "Includes magnetometer for absolute north-locked yaw"
    ),
    CUSTOM_GYRO_ACCEL(
        "Raw Gyro + Accel Fusion",
        "Direct calibrated gyroscope integration with gravity leveling"
    )
}

data class SensorCalibrationData(
    val sensorSource: SensorSource = SensorSource.GAME_ROTATION_VECTOR,
    val gyroBiasX: Float = 0f,
    val gyroBiasY: Float = 0f,
    val gyroBiasZ: Float = 0f,
    val manualYawTrimDeg: Float = 0f,
    val manualPitchTrimDeg: Float = 0f,
    val manualRollTrimDeg: Float = 0f,
    val manualYawDriftDegPerSec: Float = 0f,
    val sensitivity: Float = 1.0f,
    val smoothing: Float = 0.08f,
    val ipdMm: Float = 63.0f,
    val lensDistortionEnabled: Boolean = true,
    val movementSpeed: Float = 2.8f,
    val lastCalibratedTimestamp: Long = 0L
)

sealed class AutoCalibrationState {
    data object Idle : AutoCalibrationState()
    data class Running(val progress: Float, val stability: Float) : AutoCalibrationState()
    data class Completed(val biasX: Float, val biasY: Float, val biasZ: Float, val stability: Float) : AutoCalibrationState()
    data class Failed(val reason: String) : AutoCalibrationState()
}
