# ProCameraApp 📸

An Android camera application for creators who want manual control and cinematic tools. Built in Java with CameraX, Camera2 Interop, OpenGL ES and Google ML Kit.

## Features

Availability of some features depends on the device's camera hardware.

### Capture modes
- **Photo:** JPEG, RAW (DNG) or RAW + JPEG, multiple aspect ratios, self timer, flash and HDR options
- **Video:** up to 4K, 24 / 30 / 60 FPS, clips merged into one file
- **Pro:** manual ISO, shutter speed, white balance and focus
- **Cinema:** background blur using selfie segmentation, with 3D film LUTs
- **Slow motion:** 60 / 120 / 240 FPS
- **Time-lapse:** selectable interval, clip length, exposure smoothing and display dimming

### Monitoring and composition
- RGB histogram and waveform scopes
- Focus peaking and zebra stripes
- Grid guides (Rule of Thirds, Phi Grid, Fibonacci, Golden Triangle, Diagonal Phi)
- Frame guides, horizon level and center mark

### Color, audio and stabilization
- Film looks applied through an OpenGL ES 3D LUT pipeline
- Internal or external / Bluetooth microphone, with an on-screen VU meter
- OIS and EIS stabilization

### AI
- Face tracking with Google ML Kit Face Detection
- Subject separation with Google ML Kit Selfie Segmentation

## Tech Stack

| Area | Technology |
|---|---|
| Language | Java 11 |
| Camera | Jetpack CameraX 1.5.0, Camera2 |
| Graphics | OpenGL ES, custom Canvas views |
| AI/ML | Google ML Kit |
| Media | MediaCodec, MediaMuxer, MediaRecorder |
| UI | Material Components, ConstraintLayout |

## Getting Started

Requirements: Android Studio, Android SDK 35, and a device running Android 8.0 (API 26) or later.

```bash
git clone https://github.com/Harithkeshan/Camera_1.0.git
cd Camera_1.0
./gradlew assembleDebug
./gradlew installDebug
```

## Author

**Harith Keshan**
