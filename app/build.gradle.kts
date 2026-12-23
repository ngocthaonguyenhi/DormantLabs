plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "vn.dormant.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.dormant.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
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
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

val buildRustJniLibs by tasks.registering {
    group = "rust"
    description = "Compiles rust-core into Android JNI shared libraries via cargo-ndk (16KB page aligned for Android 15+)."

    val rustDir = layout.projectDirectory.dir("../rust-core").asFile
    val jniLibsDir = layout.projectDirectory.dir("src/main/jniLibs").asFile

    inputs.dir(rustDir.resolve("src"))
    inputs.file(rustDir.resolve("Cargo.toml"))
    outputs.dir(jniLibsDir)

    doLast {
        val strictMode = System.getenv("FORCE_RUST_BUILD") == "1"
        val hasCargoNdk = runCatching {
            ProcessBuilder("cargo", "ndk", "--version")
                .redirectErrorStream(true)
                .start()
                .waitFor() == 0
        }.getOrDefault(false)

        if (hasCargoNdk) {
            logger.lifecycle("Building rust-core JNI libraries with cargo-ndk...")
            val pb = ProcessBuilder(
                "cargo", "ndk",
                "-t", "arm64-v8a",
                "-t", "armeabi-v7a",
                "-t", "x86_64",
                "-o", jniLibsDir.absolutePath,
                "build", "--release"
            ).directory(rustDir).inheritIO()
            pb.environment()["RUSTFLAGS"] = "-C link-arg=-Wl,-z,max-page-size=16384"
            val exitCode = pb.start().waitFor()
            if (exitCode != 0) {
                throw GradleException("cargo-ndk failed with exit code $exitCode")
            }
        } else if (strictMode) {
            throw GradleException(
                "cargo-ndk is required when FORCE_RUST_BUILD=1. Install via: cargo install cargo-ndk"
            )
        } else {
            logger.warn(
                "cargo-ndk not detected in PATH; skipping native Rust rebuild (using existing jniLibs or Kotlin fallback). " +
                    "Run ./scripts/build-rust.sh or install cargo-ndk to compile libfrostify_core.so."
            )
        }
    }
}

tasks.named("preBuild") {
    dependsOn(buildRustJniLibs)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    // Shizuku API & Provider (Android 11 - 15+ official UserService integration)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    debugImplementation(libs.androidx.ui.tooling)
}
