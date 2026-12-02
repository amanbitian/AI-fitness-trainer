plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val deviceAbi = providers.gradleProperty("deviceAbi").orNull
if (deviceAbi != null) {
    require(deviceAbi in setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")) {
        "Unsupported Android ABI: $deviceAbi"
    }
    layout.buildDirectory.set(layout.projectDirectory.dir("build/$deviceAbi"))
}

android {
    namespace = "com.fitnesstrainer.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.fitnesstrainer.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 14
        versionName = "0.4.6"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (deviceAbi != null) ndk { abiFilters += deviceAbi }
    }
    buildFeatures { compose = true }
    androidResources {
        noCompress += listOf("task", "tflite")
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui:1.7.8")
    implementation("androidx.compose.foundation:foundation:1.7.8")
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("com.google.mediapipe:tasks-vision:0.10.32")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("junit:junit:4.13.2")
}
