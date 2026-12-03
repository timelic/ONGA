plugins {
    id("com.android.application") version "9.2.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

val nativeOutput = layout.dir(providers.gradleProperty("nativeOutputPath")
    .map { file(it) }
    .orElse(rootProject.layout.projectDirectory.dir("native-generated").asFile))
val preparedNative = providers.gradleProperty("usePreparedNative").map(String::toBoolean).orElse(false)
val buildNative = tasks.register<Exec>("buildNative") {
    val nativeProject = rootProject.layout.projectDirectory.dir("native")
    val script = nativeProject.file("build-android.sh")
    inputs.files(fileTree(nativeProject) { exclude("**/build/**", "**/.DS_Store") })
    outputs.dir(nativeOutput.map { it.dir("java") })
    outputs.dir(nativeOutput.map { it.dir("jniLibs") })
    onlyIf { !preparedNative.get() }
    commandLine("bash", script.asFile.absolutePath, nativeOutput.get().asFile.absolutePath)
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
        versionCode = 4
        versionName = "0.3.0"
        ndk.abiFilters += "arm64-v8a"
    }

    val pilotKeystore = providers.gradleProperty("pilotKeystore")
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
            signingConfig = signingConfigs.findByName("pilot")
            isMinifyEnabled = false
        }
        debug {
            signingConfigs.findByName("pilot")?.let { signingConfig = it }
        }
    }

    buildFeatures { compose = true }

    sourceSets.named("main") {
        java.srcDir(nativeOutput.get().dir("java").asFile)
        jniLibs.srcDir(nativeOutput.get().dir("jniLibs").asFile)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.named("preBuild") {
    dependsOn(buildNative)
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
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.google.protobuf:protobuf-javalite:4.29.3")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
}
