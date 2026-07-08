ProCameraApp 📸

ProCameraApp is a high-performance, feature-rich Android camera application designed for creators who need professional-grade manual control and cinematic tools. Built using the modern CameraX jetpack library and ML Kit, it bridges the gap between simple point-and-shoot apps and professional cinematography tools.

🚀 Key Features

🛠 Professional Manual Controls (PRO Mode)
Manual Exposure: Independent control over ISO (100–3200) and Shutter Speed (up to 1/4000s) using the Camera2Interop API.
Exposure Compensation: Fine-tune brightness levels with a dedicated slider.
White Balance: Quick presets for Auto, Sunny, Cloudy, and Indoor lighting.
Focus Lock: Tap-to-focus with a long-press feature to lock focus (Manual Focus mode) for consistent cinematic shots.

🎥 Advanced Video Recording

High Frame Rate (HFR): Supports 24, 30, 60, and 120 FPS recording at 1080p and 720p (hardware dependent).
Time-Lapse Recording: Create stunning time-lapse videos with Fast, Normal, Slow, and Custom interval modes.
Seamless Clip Merging: Record multiple clips back-to-back, even switching cameras; the app automatically normalizes and merges them into a single high-quality MP4 file using the EpMedia (FFmpeg) engine.
Stabilization Engine: Toggle between Steady (OIS/EIS) and Ultra Steady modes to ensure buttery smooth footage.
In-App Player: A specialized video player to review high-FPS footage immediately after recording.

🤖 AI & Composition Tools

Smart Face Tracking: Real-time face detection via Google ML Kit that automatically prioritizes focus and exposure on subjects.
Cinematic Overlays: Choose from various professional grids:
Rule of Thirds
Phi Grid & Fibonacci Spiral
Golden Triangle & Diagonal Phi
Horizon Leveler: Uses the device's accelerometer to provide a real-time "Straighten" guide, ensuring your shots are never tilted.

🎨 Modern UI/UX

Animated Panels: Smooth, slide-in settings and PRO panels to keep the viewfinder clutter-free.
Instant Zoom: Quick-toggle buttons for 1x and 2x zoom, plus smooth pinch-to-zoom gestures.
Dark Mode Interface: A sleek, "stealth" UI designed for low-light shooting environments.

🛠 Tech Stack

Language: Java
Camera API: Jetpack CameraX + Camera2 Interop
AI/ML: Google ML Kit (Face Detection)
Media Processing: EpMedia (FFmpeg wrapper) for robust video processing and concatenation
UI: ConstraintLayout, Custom Canvas Drawing, Material Design 3
