import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")

if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
}

val storeFile = keystoreProperties["storeFile"]?.let { file(it) }

val releaseSigningConfigured =
    keystorePropertiesFile.exists() &&
        keystoreProperties["keyAlias"] != null &&
        keystoreProperties["keyPassword"] != null &&
        storeFile != null &&
        storeFile.exists() &&
        keystoreProperties["storePassword"] != null

val releaseSigningRequired = project.hasProperty("releaseSigningRequired") &&
    project.property("releaseSigningRequired").toString().toBoolean()

if (releaseSigningRequired && !releaseSigningConfigured) {
    throw GradleException(
        "Release signing is required but release keystore is not properly configured in android/key.properties."
    )
}

val cratesDir = rootProject.projectDir.parentFile.resolve("crates")
val debugJniOutputDir = layout.buildDirectory.dir("generated/jniLibs/debug").get().asFile
val releaseJniOutputDir = layout.buildDirectory.dir("generated/jniLibs/release").get().asFile
val uniffiOutputDir = layout.buildDirectory.dir("generated/source/uniffi/main/kotlin").get().asFile

android {
    namespace = "com.flame26.vaultzero"
    compileSdk = 36

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.flame26.vaultzero"
        minSdk = 21
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // VaultZero intentionally targets 64-bit mobile & emulator architectures (see ADR-0001).
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            java.directories.clear()
            kotlin.directories.add(file("src/main/kotlin").absolutePath)
            kotlin.directories.add(uniffiOutputDir.absolutePath)
        }
        getByName("debug") {
            jniLibs.directories.add(debugJniOutputDir.absolutePath)
        }
        getByName("release") {
            jniLibs.directories.add(releaseJniOutputDir.absolutePath)
        }
        getByName("test") {
            kotlin.directories.add(file("src/test/kotlin").absolutePath)
        }
        getByName("androidTest") {
            kotlin.directories.add(file("src/androidTest/kotlin").absolutePath)
        }
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
                this.storeFile = storeFile
                storePassword = keystoreProperties["storePassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (releaseSigningConfigured) {
                signingConfigs.getByName("release")
            } else {
                null
            }
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ""
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.jna.android) {
        artifact {
            type = "aar"
        }
    }

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.jna.jvm)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

// ==============================================================================
// Rust / Cargo / UniFFI Build Integration
// ==============================================================================

val cargoHomeDir: File = System.getenv("CARGO_HOME")?.let { File(it) }
    ?: File(System.getProperty("user.home"), ".cargo")
val cargoBinDir = File(cargoHomeDir, "bin")

fun findExecutable(name: String): String {
    val fromCargoBin = File(cargoBinDir, name)
    if (fromCargoBin.exists() && fromCargoBin.canExecute()) {
        return fromCargoBin.absolutePath
    }
    val pathEnv = System.getenv("PATH") ?: ""
    for (dir in pathEnv.split(File.pathSeparator)) {
        val f = File(dir, name)
        if (f.exists() && f.canExecute()) {
            return f.absolutePath
        }
    }
    return name
}

fun resolveNdkDirectory(): File? {
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        val props = Properties()
        localPropsFile.inputStream().use { props.load(it) }
        val ndkProp = props.getProperty("ndk.dir")
        if (!ndkProp.isNullOrBlank()) {
            val d = File(ndkProp)
            if (d.exists()) return d
        }
    }
    val envNdk = System.getenv("ANDROID_NDK_ROOT") ?: System.getenv("ANDROID_NDK_HOME")
    if (!envNdk.isNullOrBlank()) {
        val d = File(envNdk)
        if (d.exists()) return d
    }
    var sdkDir: File? = null
    if (localPropsFile.exists()) {
        val props = Properties()
        localPropsFile.inputStream().use { props.load(it) }
        val s = props.getProperty("sdk.dir")
        if (!s.isNullOrBlank()) {
            sdkDir = File(s)
        }
    }
    if (sdkDir == null) {
        val envSdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        if (!envSdk.isNullOrBlank()) {
            sdkDir = File(envSdk)
        }
    }
    if (sdkDir != null && sdkDir.exists()) {
        val ndkParent = File(sdkDir, "ndk")
        if (ndkParent.exists() && ndkParent.isDirectory) {
            val ndkVersions = ndkParent.listFiles()?.filter { it.isDirectory }?.sorted()
            if (!ndkVersions.isNullOrEmpty()) {
                return ndkVersions.last()
            }
        }
    }
    return null
}

fun hostSharedLibraryFileName(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("mac") || os.contains("darwin") -> "libvault_core.dylib"
        os.contains("win") -> "vault_core.dll"
        else -> "libvault_core.so"
    }
}

val hostTargetDebugDir = File(cratesDir, "target/debug")
val hostSharedLib = File(hostTargetDebugDir, hostSharedLibraryFileName())

val checkRustToolchain = tasks.register("checkRustToolchain") {
    group = "rust"
    description = "Verifies Rust toolchain, required Android targets, and Android NDK."

    doLast {
        val cargoExec = findExecutable("cargo")
        val rustupExec = findExecutable("rustup")
        val ndkDir = resolveNdkDirectory()
            ?: throw GradleException(
                "Android NDK not found. Configure ndk.dir in local.properties or set ANDROID_NDK_HOME."
            )
        logger.lifecycle("VaultCore build: Using Android NDK at ${ndkDir.absolutePath}")
        logger.lifecycle("VaultCore build: Using Cargo at $cargoExec")

        val cargoProcess = ProcessBuilder(cargoExec, "--version").start()
        val cargoOut = cargoProcess.inputStream.bufferedReader().readText().trim()
        if (cargoProcess.waitFor() != 0) {
            throw GradleException("Failed to run cargo: $cargoOut")
        }
        logger.lifecycle("VaultCore build: $cargoOut")

        val rustupProcess = ProcessBuilder(rustupExec, "target", "list", "--installed").start()
        val installedTargets = rustupProcess.inputStream.bufferedReader().readText()
        if (rustupProcess.waitFor() != 0) {
            throw GradleException("Failed to query installed rust targets using $rustupExec")
        }

        val requiredTargets = listOf("aarch64-linux-android", "x86_64-linux-android")
        for (target in requiredTargets) {
            if (!installedTargets.contains(target)) {
                throw GradleException(
                    "Missing required Rust target '$target'. Install via: rustup target install $target"
                )
            }
        }
        logger.lifecycle("VaultCore build: Verified required Rust targets: $requiredTargets")
    }
}

val buildCargoHost = tasks.register<Exec>("buildCargoHost") {
    group = "rust"
    description = "Compiles crates/vault_core for the host OS (for UniFFI bindgen and JVM FFI tests)."
    workingDir(cratesDir)

    val cargoExec = findExecutable("cargo")
    val currentPath = System.getenv("PATH") ?: ""
    val updatedPath = if (cargoBinDir.exists()) "${cargoBinDir.absolutePath}${File.pathSeparator}$currentPath" else currentPath

    environment("PATH", updatedPath)
    environment("CARGO_HOME", cargoHomeDir.absolutePath)

    commandLine(cargoExec, "build", "-p", "vault_core")

    inputs.files(
        fileTree(cratesDir) {
            exclude("target/**", "**/.*")
        }
    ).withPropertyName("cratesSources").withPathSensitivity(PathSensitivity.RELATIVE)

    outputs.file(hostSharedLib).withPropertyName("hostSharedLib")
}

fun registerCargoNdkTask(taskName: String, release: Boolean, outputDir: File) =
    tasks.register<Exec>(taskName) {
        group = "rust"
        description = "Compiles crates/vault_core for active Android ABIs (${if (release) "release" else "debug"})."
        dependsOn(checkRustToolchain)
        workingDir(cratesDir)

        val cargoExec = findExecutable("cargo")
        val ndkDir = resolveNdkDirectory()
        val currentPath = System.getenv("PATH") ?: ""
        val updatedPath = if (cargoBinDir.exists()) "${cargoBinDir.absolutePath}${File.pathSeparator}$currentPath" else currentPath

        environment("PATH", updatedPath)
        environment("CARGO_HOME", cargoHomeDir.absolutePath)
        if (ndkDir != null) {
            environment("ANDROID_NDK_HOME", ndkDir.absolutePath)
            environment("ANDROID_NDK_ROOT", ndkDir.absolutePath)
        }

        val cargoArgs = mutableListOf(
            cargoExec,
            "ndk",
            "-t", "arm64-v8a",
            "-t", "x86_64",
            "-P", "21",
            "-o", outputDir.absolutePath,
            "build",
            "-p", "vault_core"
        )
        if (release) {
            cargoArgs.add("--release")
        }
        commandLine(cargoArgs)

        inputs.files(
            fileTree(cratesDir) {
                exclude("target/**", "**/.*")
            }
        ).withPropertyName("cratesSources").withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.property("isRelease", release)

        outputs.dir(outputDir).withPropertyName("jniLibsOutputDir")
        outputs.file(File(outputDir, "arm64-v8a/libvault_core.so")).withPropertyName("arm64Lib")
        outputs.file(File(outputDir, "x86_64/libvault_core.so")).withPropertyName("x86_64Lib")

        doFirst {
            outputDir.mkdirs()
        }
    }

val buildCargoNdkDebug = registerCargoNdkTask("buildCargoNdkDebug", release = false, outputDir = debugJniOutputDir)
val buildCargoNdkRelease = registerCargoNdkTask("buildCargoNdkRelease", release = true, outputDir = releaseJniOutputDir)

val generateUniFFIBindings = tasks.register<Exec>("generateUniFFIBindings") {
    group = "rust"
    description = "Generates Kotlin UniFFI bindings from the compiled VaultCore library."
    dependsOn(buildCargoHost)
    workingDir(cratesDir)

    val cargoExec = findExecutable("cargo")
    val currentPath = System.getenv("PATH") ?: ""
    val updatedPath = if (cargoBinDir.exists()) "${cargoBinDir.absolutePath}${File.pathSeparator}$currentPath" else currentPath

    environment("PATH", updatedPath)
    environment("CARGO_HOME", cargoHomeDir.absolutePath)

    commandLine(
        cargoExec,
        "run",
        "--manifest-path", File(cratesDir, "vault_core/Cargo.toml").absolutePath,
        "--features=cli",
        "--bin", "uniffi-bindgen",
        "--",
        "generate",
        "--library", hostSharedLib.absolutePath,
        "--language", "kotlin",
        "--out-dir", uniffiOutputDir.absolutePath,
        "--no-format"
    )

    inputs.file(hostSharedLib).withPropertyName("nativeLibrary").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        fileTree(cratesDir) {
            exclude("target/**", "**/.*")
        }
    ).withPropertyName("cratesSources").withPathSensitivity(PathSensitivity.RELATIVE)

    outputs.dir(uniffiOutputDir).withPropertyName("uniffiOutputDir")
    outputs.file(File(uniffiOutputDir, "uniffi/vault_core/vault_core.kt")).withPropertyName("generatedKotlinFile")

    doFirst {
        uniffiOutputDir.mkdirs()
    }
}

tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach {
    dependsOn(generateUniFFIBindings)
}

tasks.matching {
    it.name.contains("Debug", ignoreCase = false) &&
        (it.name.contains("NativeLibs", ignoreCase = true) ||
            it.name.contains("JniLib", ignoreCase = true) ||
            it.name.startsWith("assemble"))
}.configureEach {
    dependsOn(buildCargoNdkDebug)
}

tasks.matching {
    it.name.contains("Release", ignoreCase = false) &&
        (it.name.contains("NativeLibs", ignoreCase = true) ||
            it.name.contains("JniLib", ignoreCase = true) ||
            it.name.startsWith("assemble"))
}.configureEach {
    dependsOn(buildCargoNdkRelease)
}

tasks.matching { it.name.contains("UnitTest", ignoreCase = true) }.configureEach {
    dependsOn(generateUniFFIBindings)
}

tasks.withType<Test>().configureEach {
    dependsOn(buildCargoHost)
    systemProperty("jna.library.path", hostTargetDebugDir.absolutePath)
    systemProperty("java.library.path", hostTargetDebugDir.absolutePath)
    testLogging {
        events("passed", "skipped", "failed")
    }
}
