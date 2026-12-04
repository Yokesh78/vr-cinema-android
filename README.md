# Lumière VR Cinema (Android)

Native, hardware-accelerated Android VR Cinema application built with **Kotlin**, **Jetpack Compose**, **OpenGL ES 3.0**, and **Media3 ExoPlayer**.

## Features
- **4 Immersive Environments**: IMAX Theatre, Forest Campfire, VIP Lounge, and Neon Wave with real-time 4-pass GPU wall reflections & diffuse GI bounce.
- **Inbuilt Sensor-Based VR Mode**: Side-by-side stereoscopic rendering with configurable IPD (`54–74 mm`) and toggleable optical barrel distortion.
- **200Hz+ Gimbal-Lock-Free Head Tracking**: Direct 4×4 rotation matrix / quaternion fusion (`Game Rotation Vector`, `Rotation Vector`, or `Raw Gyro + Accel Fusion`).
- **Self & Manual Sensor Calibration**: One-tap stationary gyro bias auto-calibration + manual yaw drift trim, yaw/pitch/roll offsets, sensitivity, and smoothing.
- **12-Channel IMAX Spatial Audio DSP**: Low-latency (`35–65 ms`) head-tracked binaural ITD/ILD, head-shadowing, sub-bass chest punch, vocal clarity, and IMAX hall early reflections.
- **4K Video & Hi-Res Audio**: Zero-copy `SurfaceTexture` hardware video decoding + Apple Music-style visualizer for FLAC/WAV/MP3/M4A/OGG/OPUS.
- **Movement & Camera**: Auditorium seat map (Front / Sweet Spot / Balcony + 6×11 grid), virtual movement joystick, and Camera Zoom (`0.60×–2.20×`).

## Build
Open `vr-cinema-android` in Android Studio or run:
```bash
./gradlew assembleDebug
```
