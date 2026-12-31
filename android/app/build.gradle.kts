plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.alzawy.launcher"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.alzawy.launcher"
        minSdk = 26
        targetSdk = 35
        // Di CI diisi github.run_number supaya bisa update bertahap; build lokal default 7.
        versionCode = (System.getenv("VERSION_CODE")?.toIntOrNull() ?: 7)
        versionName = "0.7.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    // Rilis ditandatangani kalau KEYSTORE_FILE di-set (CI mengisinya dari GitHub Secrets)
    signingConfigs {
        create("release") {
            System.getenv("KEYSTORE_FILE")?.let {
                storeFile = file(it)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release { if (System.getenv("KEYSTORE_FILE") != null) signingConfig = signingConfigs.getByName("release") }
    }
    lint { checkReleaseBuilds = false }
    androidResources { noCompress += "xz" } // arsip runtime sudah terkompresi
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")
}

// Kompilasi Rust core -> jniLibs/arm64-v8a/libalzawy_core.so (butuh: cargo install cargo-ndk, ANDROID_NDK_HOME)
val cargoBuild by tasks.registering(Exec::class) {
    workingDir = rootProject.file("rust-core")
    commandLine("cargo", "ndk", "-t", "arm64-v8a", "-o", layout.projectDirectory.dir("src/main/jniLibs").asFile.path, "build", "--release")
}
// JRE 25 (dan libjvm-nya) butuh libc++_shared.so, tidak ada di sistem Android: disertakan dari NDK ke APK
val copyCppShared by tasks.registering(Copy::class) {
    val ndk = System.getenv("ANDROID_NDK_HOME") ?: System.getenv("ANDROID_NDK_ROOT") ?: ""
    onlyIf { ndk.isNotEmpty() }
    from("$ndk/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so")
    into(layout.projectDirectory.dir("src/main/jniLibs/arm64-v8a"))
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(cargoBuild, copyCppShared) }
