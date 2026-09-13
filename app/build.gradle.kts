plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.harithkeshan.procamera"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.harithkeshan.procamera"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)

    // CameraX
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-video:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("androidx.camera:camera-extensions:1.4.1")
    
    // ExifInterface
    implementation("androidx.exifinterface:exifinterface:1.3.6")

    // Slow motion metadata
    implementation("com.googlecode.mp4parser:isoparser:1.1.22")
    
    // ML Kit Face Detection & Selfie Segmentation
    implementation("com.google.mlkit:face-detection:16.1.5")
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta4")
    
    // FFmpeg
    implementation("com.github.yangjie10930:EpMedia:v1.0.1")

    // ExoPlayer (Media3)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
}

