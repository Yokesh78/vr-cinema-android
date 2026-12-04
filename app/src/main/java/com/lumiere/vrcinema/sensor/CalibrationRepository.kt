package com.lumiere.vrcinema.sensor

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.calibrationDataStore by preferencesDataStore(name = "lumiere_sensor_calibration")

class CalibrationRepository(private val context: Context) {

    private object Keys {
        val SENSOR_SOURCE = stringPreferencesKey("sensor_source")
        val GYRO_BIAS_X = floatPreferencesKey("gyro_bias_x")
        val GYRO_BIAS_Y = floatPreferencesKey("gyro_bias_y")
        val GYRO_BIAS_Z = floatPreferencesKey("gyro_bias_z")
        val MANUAL_YAW_TRIM = floatPreferencesKey("manual_yaw_trim")
        val MANUAL_PITCH_TRIM = floatPreferencesKey("manual_pitch_trim")
        val MANUAL_ROLL_TRIM = floatPreferencesKey("manual_roll_trim")
        val MANUAL_YAW_DRIFT = floatPreferencesKey("manual_yaw_drift")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val SMOOTHING = floatPreferencesKey("smoothing")
        val IPD_MM = floatPreferencesKey("ipd_mm")
        val LENS_DISTORTION = booleanPreferencesKey("lens_distortion")
        val MOVEMENT_SPEED = floatPreferencesKey("movement_speed")
        val LAST_CALIBRATED = longPreferencesKey("last_calibrated")
    }

    val calibrationFlow: Flow<SensorCalibrationData> = context.calibrationDataStore.data.map { prefs ->
        val sourceName = prefs[Keys.SENSOR_SOURCE] ?: SensorSource.GAME_ROTATION_VECTOR.name
        val source = runCatching { SensorSource.valueOf(sourceName) }
            .getOrDefault(SensorSource.GAME_ROTATION_VECTOR)

        SensorCalibrationData(
            sensorSource = source,
            gyroBiasX = prefs[Keys.GYRO_BIAS_X] ?: 0f,
            gyroBiasY = prefs[Keys.GYRO_BIAS_Y] ?: 0f,
            gyroBiasZ = prefs[Keys.GYRO_BIAS_Z] ?: 0f,
            manualYawTrimDeg = prefs[Keys.MANUAL_YAW_TRIM] ?: 0f,
            manualPitchTrimDeg = prefs[Keys.MANUAL_PITCH_TRIM] ?: 0f,
            manualRollTrimDeg = prefs[Keys.MANUAL_ROLL_TRIM] ?: 0f,
            manualYawDriftDegPerSec = prefs[Keys.MANUAL_YAW_DRIFT] ?: 0f,
            sensitivity = prefs[Keys.SENSITIVITY] ?: 1.0f,
            smoothing = prefs[Keys.SMOOTHING] ?: 0.08f,
            ipdMm = prefs[Keys.IPD_MM] ?: 63.0f,
            lensDistortionEnabled = prefs[Keys.LENS_DISTORTION] ?: true,
            movementSpeed = prefs[Keys.MOVEMENT_SPEED] ?: 2.8f,
            lastCalibratedTimestamp = prefs[Keys.LAST_CALIBRATED] ?: 0L
        )
    }

    suspend fun save(data: SensorCalibrationData) {
        context.calibrationDataStore.edit { prefs ->
            prefs[Keys.SENSOR_SOURCE] = data.sensorSource.name
            prefs[Keys.GYRO_BIAS_X] = data.gyroBiasX
            prefs[Keys.GYRO_BIAS_Y] = data.gyroBiasY
            prefs[Keys.GYRO_BIAS_Z] = data.gyroBiasZ
            prefs[Keys.MANUAL_YAW_TRIM] = data.manualYawTrimDeg
            prefs[Keys.MANUAL_PITCH_TRIM] = data.manualPitchTrimDeg
            prefs[Keys.MANUAL_ROLL_TRIM] = data.manualRollTrimDeg
            prefs[Keys.MANUAL_YAW_DRIFT] = data.manualYawDriftDegPerSec
            prefs[Keys.SENSITIVITY] = data.sensitivity
            prefs[Keys.SMOOTHING] = data.smoothing
            prefs[Keys.IPD_MM] = data.ipdMm
            prefs[Keys.LENS_DISTORTION] = data.lensDistortionEnabled
            prefs[Keys.MOVEMENT_SPEED] = data.movementSpeed
            prefs[Keys.LAST_CALIBRATED] = data.lastCalibratedTimestamp
        }
    }

    suspend fun reset() {
        save(SensorCalibrationData())
    }
}
