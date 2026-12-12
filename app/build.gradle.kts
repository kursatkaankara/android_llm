import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Values injected by CI (see .github/workflows/android.yml); sensible defaults for local builds.
val appVersionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
val appVersionName = (findProperty("versionName") as String?) ?: "1.0.0-dev"

// Optional directory that contains `models/<name>.gguf`. When given, the model
// is packaged (uncompressed) into the APK and works fully offline out of the box.
val bundledModelDir = (findProperty("bundledModelDir") as String?)?.let { rootProject.file(it) }

// Release signing: environment variables (CI secrets) or the public CI key.
val signingStoreFile = System.getenv("SIGNING_STORE_FILE")?.let { file(it) }
    ?: rootProject.file("keystore/localllm-public.jks")
val signingStorePassword = System.getenv("SIGNING_STORE_PASSWORD") ?: "localllm-public"
val signingKeyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "localllm"
val signingKeyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: "localllm-public"

android {
    namespace = "io.github.kursatkaankara.localllm"
    compileSdk = 36
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "io.github.kursatkaankara.localllm"
        minSdk = 28
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        ndk {
            // 64-bit ARM covers practically every phone that can run an LLM.
            abiFilters += "arm64-v8a"
        }

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DCMAKE_BUILD_TYPE=Release",
                )
                // Use a local llama.cpp checkout instead of downloading it: -PllamaCppDir=/path
                (findProperty("llamaCppDir") as String?)?.let { arguments += "-DLLAMA_CPP_DIR=$it" }
                // e.g. NATIVE_COMPILER_LAUNCHER=ccache to speed up repeated CI builds
                System.getenv("NATIVE_COMPILER_LAUNCHER")?.takeIf { it.isNotBlank() }?.let {
                    arguments += listOf("-DCMAKE_C_COMPILER_LAUNCHER=$it", "-DCMAKE_CXX_COMPILER_LAUNCHER=$it")
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    signingConfigs {
        create("release") {
            storeFile = signingStoreFile
            storePassword = signingStorePassword
            keyAlias = signingKeyAlias
            keyPassword = signingKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    sourceSets {
        getByName("main") {
            if (bundledModelDir != null) {
                assets.srcDir(bundledModelDir)
            }
        }
    }

    androidResources {
        // Model files must stay uncompressed so they can be read (and mmap'ed) in place.
        noCompress += "gguf"
    }

    packaging {
        jniLibs {
            // Extract native libraries to disk: ggml picks the best CPU backend
            // variant at runtime by scanning the native library directory.
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
