plugins {
    id("com.android.application") version "9.2.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

android {
    namespace = "com.bugenzhao.mnga"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = providers.gradleProperty("applicationIdOverride").orElse("local.mnga.login").get()
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "0.9.3"
    }

    val pilotKeystore = providers.gradleProperty("pilotKeystore")
    val signPreviewRelease = providers.gradleProperty("signPreviewRelease").map(String::toBoolean).getOrElse(false)
    require(!signPreviewRelease || (defaultConfig.applicationId == "local.bunga.preview" && !pilotKeystore.isPresent)) {
        "signPreviewRelease requires applicationIdOverride=local.bunga.preview and no pilotKeystore"
    }
    if (pilotKeystore.isPresent) {
        signingConfigs.create("pilot") {
            storeFile = file(pilotKeystore.get())
            storePassword = providers.environmentVariable("NGA_PILOT_SIGNING_PASSWORD").get()
            keyPassword = storePassword
            keyAlias = "eval"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName(if (signPreviewRelease) "debug" else "pilot")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        debug {
            signingConfigs.findByName("pilot")?.let { signingConfig = it }
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.animation:animation-graphics")
    implementation("androidx.compose.ui:ui-util")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("dev.chrisbanes.haze:haze:2.1.0")
    implementation("dev.chrisbanes.haze:haze-blur:2.1.0")
    implementation("dev.chrisbanes.haze:haze-glass:2.1.0")
    implementation("androidx.compose.material:material")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("androidx.emoji2:emoji2-bundled:1.7.0")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("io.coil-kt.coil3:coil-gif:3.6.3")
    implementation("io.github.panpf.zoomimage:zoomimage-compose-coil3:1.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
}
