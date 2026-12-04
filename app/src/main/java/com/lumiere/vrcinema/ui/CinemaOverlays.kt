package com.lumiere.vrcinema.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumiere.vrcinema.audio.AudioEngineMode
import com.lumiere.vrcinema.cinema.AuditoriumSeats
import com.lumiere.vrcinema.cinema.CinemaEnvironment
import com.lumiere.vrcinema.cinema.SeatPreset
import com.lumiere.vrcinema.sensor.AutoCalibrationState
import com.lumiere.vrcinema.sensor.SensorCalibrationData
import com.lumiere.vrcinema.sensor.SensorSource
import kotlin.math.roundToInt

@Composable
fun TheatreSettingsSheet(
    activeEnv: CinemaEnvironment,
    reflectionIntensity: Float,
    houseLights: Float,
    cameraZoom: Float,
    screenCurve: Float,
    seatHeightOffset: Float,
    audioMode: AudioEngineMode,
    seatRow: Int,
    seatCol: Int,
    onSelectEnv: (CinemaEnvironment) -> Unit,
    onReflectionChange: (Float) -> Unit,
    onHouseLightsChange: (Float) -> Unit,
    onCameraZoomChange: (Float) -> Unit,
    onScreenCurveChange: (Float) -> Unit,
    onSeatHeightChange: (Float) -> Unit,
    onAudioModeChange: (AudioEngineMode) -> Unit,
    onSelectSeat: (row: Int, col: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassPanel(
        modifier = modifier.width(370.dp),
        shape = RoundedCornerShape(28.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Theatre & Lighting",
                    color = LumiereColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                SpringGlassButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }

            GlassSliderRow(
                label = "Wall Reflections",
                valueText = "${(reflectionIntensity * 100).roundToInt()}%",
                value = reflectionIntensity,
                valueRange = 0f..1.5f,
                onValueChange = onReflectionChange
            )

            GlassSliderRow(
                label = "House Lights",
                valueText = "${(houseLights * 100).roundToInt()}%",
                value = houseLights,
                valueRange = 0f..1f,
                onValueChange = onHouseLightsChange
            )

            GlassSliderRow(
                label = "Camera Zoom",
                valueText = String.format("%.2f×", cameraZoom),
                value = cameraZoom,
                valueRange = 0.6f..2.2f,
                onValueChange = onCameraZoomChange
            )

            GlassSliderRow(
                label = "Screen Curve",
                valueText = "${(screenCurve * 100).roundToInt()}%",
                value = screenCurve,
                valueRange = 0f..1f,
                onValueChange = onScreenCurveChange
            )

            // Environment 2x2 Grid
            Text("Environment", color = LumiereColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            val envs = CinemaEnvironment.entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (rowIdx in 0..1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (colIdx in 0..1) {
                            val env = envs[rowIdx * 2 + colIdx]
                            val selected = env == activeEnv
                            SpringGlassButton(
                                onClick = { onSelectEnv(env) },
                                active = selected,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                            ) {
                                Text(
                                    env.title,
                                    color = if (selected) Color.White else LumiereColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            GlassSliderRow(
                label = "Seat Height",
                valueText = String.format("%.1f m", seatHeightOffset),
                value = seatHeightOffset,
                valueRange = -1.0f..1.5f,
                onValueChange = onSeatHeightChange
            )

            // Audio Engine
            Text("Audio Engine", color = LumiereColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AudioEngineMode.entries.forEach { mode ->
                    val selected = mode == audioMode
                    SpringGlassButton(
                        onClick = { onAudioModeChange(mode) },
                        active = selected,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Text(
                            mode.label,
                            color = if (selected) Color.White else LumiereColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Auditorium Seat Map
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Choose Seat", color = LumiereColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    AuditoriumSeats.seatLabel(seatRow, seatCol),
                    color = LumiereColors.AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x44000000))
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(LumiereColors.AccentCyan.copy(alpha = 0.7f))
                )
                Spacer(Modifier.height(4.dp))
                for (r in 0 until AuditoriumSeats.ROWS) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (c in 0 until AuditoriumSeats.COLS) {
                            if (c == 2 || c == 8) {
                                Spacer(Modifier.width(6.dp))
                            } else {
                                val isSelected = r == seatRow && c == seatCol
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (isSelected) LumiereColors.AccentBlue
                                            else Color(0x33FFFFFF)
                                        )
                                        .clickable { onSelectSeat(r, c) }
                                )
                            }
                        }
                    }
                }
            }

            // Quick Row Presets
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SeatPreset.entries.forEach { preset ->
                    val selected = seatRow == preset.row && seatCol == preset.col
                    SpringGlassButton(
                        onClick = { onSelectSeat(preset.row, preset.col) },
                        active = selected,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Text(
                            preset.label,
                            color = if (selected) Color.White else LumiereColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SensorCalibrationSheet(
    calibration: SensorCalibrationData,
    autoCalState: AutoCalibrationState,
    onUpdateCalibration: (SensorCalibrationData) -> Unit,
    onStartAutoCalibration: () -> Unit,
    onRecenter: () -> Unit,
    onResetCalibration: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassPanel(
        modifier = modifier.width(390.dp),
        shape = RoundedCornerShape(28.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Sensors, contentDescription = null, tint = LumiereColors.AccentCyan, modifier = Modifier.size(18.dp))
                    Text("VR Sensor & Optics Calibration", color = LumiereColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                SpringGlassButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }

            // Self-Calibration Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x38000000))
                    .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Self-Calibration (Auto Gyro Bias)", color = LumiereColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Place phone on a flat surface or hold completely still for 2 seconds to measure & zero gyroscope drift.",
                    color = LumiereColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )

                when (autoCalState) {
                    is AutoCalibrationState.Running -> {
                        LinearProgressIndicator(
                            progress = { autoCalState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = LumiereColors.AccentBlue,
                            trackColor = Color(0x33FFFFFF)
                        )
                        Text(
                            "Sampling sensors… ${(autoCalState.progress * 100).roundToInt()}% · Stability ${(autoCalState.stability * 100).roundToInt()}%",
                            color = LumiereColors.AccentCyan,
                            fontSize = 11.sp
                        )
                    }
                    is AutoCalibrationState.Completed -> {
                        Text(
                            String.format(
                                "Calibrated! Bias: (%.4f, %.4f, %.4f) rad/s · Stability %d%%",
                                autoCalState.biasX, autoCalState.biasY, autoCalState.biasZ,
                                (autoCalState.stability * 100).roundToInt()
                            ),
                            color = Color(0xFF4ADE80),
                            fontSize = 11.sp
                        )
                    }
                    is AutoCalibrationState.Failed -> {
                        Text(autoCalState.reason, color = Color(0xFFF87171), fontSize = 11.sp)
                    }
                    AutoCalibrationState.Idle -> {
                        Text(
                            String.format(
                                "Current Gyro Bias: (%.4f, %.4f, %.4f) rad/s",
                                calibration.gyroBiasX, calibration.gyroBiasY, calibration.gyroBiasZ
                            ),
                            color = LumiereColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SpringGlassButton(
                        onClick = onStartAutoCalibration,
                        active = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Text("Auto-Calibrate", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    SpringGlassButton(
                        onClick = onRecenter,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Text("Recenter", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // Sensor Source Selector
            Text("Sensor Fusion Engine", color = LumiereColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SensorSource.entries.forEach { src ->
                    val selected = calibration.sensorSource == src
                    SpringGlassButton(
                        onClick = { onUpdateCalibration(calibration.copy(sensorSource = src)) },
                        active = selected,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(src.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            if (selected) {
                                Text("ACTIVE", color = LumiereColors.AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Manual Calibration Sliders
            Text("Manual Calibration & Optics", color = LumiereColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

            GlassSliderRow(
                label = "Manual Yaw Drift Trim",
                valueText = String.format("%+.2f °/s", calibration.manualYawDriftDegPerSec),
                value = calibration.manualYawDriftDegPerSec,
                valueRange = -2.0f..2.0f,
                onValueChange = { onUpdateCalibration(calibration.copy(manualYawDriftDegPerSec = it)) }
            )

            GlassSliderRow(
                label = "Yaw Offset (Horizontal)",
                valueText = String.format("%+.1f°", calibration.manualYawTrimDeg),
                value = calibration.manualYawTrimDeg,
                valueRange = -20f..20f,
                onValueChange = { onUpdateCalibration(calibration.copy(manualYawTrimDeg = it)) }
            )

            GlassSliderRow(
                label = "Pitch Offset (Vertical)",
                valueText = String.format("%+.1f°", calibration.manualPitchTrimDeg),
                value = calibration.manualPitchTrimDeg,
                valueRange = -20f..20f,
                onValueChange = { onUpdateCalibration(calibration.copy(manualPitchTrimDeg = it)) }
            )

            GlassSliderRow(
                label = "Roll Offset (Horizon Level)",
                valueText = String.format("%+.1f°", calibration.manualRollTrimDeg),
                value = calibration.manualRollTrimDeg,
                valueRange = -15f..15f,
                onValueChange = { onUpdateCalibration(calibration.copy(manualRollTrimDeg = it)) }
            )

            GlassSliderRow(
                label = "Head Tracking Sensitivity",
                valueText = String.format("%.2f×", calibration.sensitivity),
                value = calibration.sensitivity,
                valueRange = 0.5f..2.0f,
                onValueChange = { onUpdateCalibration(calibration.copy(sensitivity = it)) }
            )

            GlassSliderRow(
                label = "Motion Smoothing (0 = Raw Zero-Lag)",
                valueText = "${(calibration.smoothing * 100).roundToInt()}%",
                value = calibration.smoothing,
                valueRange = 0f..0.75f,
                onValueChange = { onUpdateCalibration(calibration.copy(smoothing = it)) }
            )

            GlassSliderRow(
                label = "VR Eye Separation (IPD)",
                valueText = "${calibration.ipdMm.roundToInt()} mm",
                value = calibration.ipdMm,
                valueRange = 54f..74f,
                onValueChange = { onUpdateCalibration(calibration.copy(ipdMm = it)) }
            )

            GlassSliderRow(
                label = "Free Walk Speed",
                valueText = String.format("%.1f m/s", calibration.movementSpeed),
                value = calibration.movementSpeed,
                valueRange = 1.0f..6.0f,
                onValueChange = { onUpdateCalibration(calibration.copy(movementSpeed = it)) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("VR Lens Barrel Distortion", color = LumiereColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("On for VR headsets · Off for flat SBS / AR glasses", color = LumiereColors.TextSecondary, fontSize = 10.sp)
                }
                Switch(
                    checked = calibration.lensDistortionEnabled,
                    onCheckedChange = { onUpdateCalibration(calibration.copy(lensDistortionEnabled = it)) },
                    colors = SwitchDefaults.colors(checkedTrackColor = LumiereColors.AccentBlue)
                )
            }

            SpringGlassButton(
                onClick = onResetCalibration,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = LumiereColors.TextSecondary, modifier = Modifier.size(15.dp))
                    Text("Reset Calibration to Default", color = LumiereColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}
