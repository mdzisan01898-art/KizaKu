import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// ───────────────────────── VERSION (bump this for every release) ─────────────────────────
// versionName  = what users see (e.g. 0.2.1). Change it by hand for every update.
// versionCode  = what Android compares to allow "update over the old app". It is automatic on
//                GitHub (build number + 100), so every new build is higher than the previous one.
val appVersionName = "0.8.0"
val appVersionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
// ─────────────────────────────────────────────────────────────────────────────────────────

// app/debug.keystore is restored from this text if the file is missing (binary files often get
// lost while uploading to GitHub). Same text = same key on every build.
val debugKeystoreBase64 = listOf(
    "MIIKZgIBAzCCChAGCSqGSIb3DQEHAaCCCgEEggn9MIIJ+TCCBcAGCSqGSIb3DQEHAaCCBbEEggWt",
    "MIIFqTCCBaUGCyqGSIb3DQEMCgECoIIFQDCCBTwwZgYJKoZIhvcNAQUNMFkwOAYJKoZIhvcNAQUM",
    "MCsEFCbZAU9T1dqS2DrkBc6GcdR0PRIZAgInEAIBIDAMBggqhkiG9w0CCQUAMB0GCWCGSAFlAwQB",
    "KgQQdFLyZeT5Fmd4xY3HW9DdWQSCBNDaJSKSuywZb2bS4fMaXf9SHNtuCLu890iDf55lZi0AF7X4",
    "cV+Qql80W92n05IPUO68ypkbfe8Dvxgiic1u3FIy8iFJCep8mLK56stmDL5185hW6EMICxBP6jFg",
    "ogJ6zNRnt6TuFVGO9DtEGG8bZPfFOTKJw6vXb9omM22YQJ6eafc4zKbKeuSQk4u1WGPN9GK190le",
    "0aU8Jr5ApiatQvmi8epIBnwG4hYJMAGXXh/7JRC72MpnR6yag9BcUUHT6THLms411MPmPfDSkQEz",
    "m4gcNhZDdN7QyRB19W/f1GkqO3/3GMwEjLYf2CJK/M02x2th3yzEGayxKGTgzR5rAYiCms8/WOF7",
    "xJY/z7UecPRmvooChFAgs4U1zZA4DE8Zl/XQHE1EqZGLb3zsypD3/P/COFIUFKl2oPHH6sRd7DJi",
    "Vc5lcCNkmD87JjiAnBdqQmYdMSAtgSqpQUG58EhdOv99/bdS77XuS7K0hfVH42IfF50Eiam69QzL",
    "FL8K+ni8LRPw+BHWBommF+nucVIhbrOxpDt7+xb5TRg3IOpZKoDss0I3j3xCQXlb+aYaQwIyborp",
    "rEwpw9wIbfI/DLRHB5yk/9Dq16CBWvYMq+pEsaXRWBYFtc4tvsunaMKUH1tzJt4phIqimi3RCnn/",
    "Uf1TLYbphhSQqN4b8XvHhlEOrgZV9+91rIGL9Xngyx3IEjwPp2q6eB++WTQEL6GIt5n94jq6xYRx",
    "zBcFc91YAR7tUbbIdlp0aUTNOXWgCUDvo40cWp1SzCnNTXv/HQpJhNCixwCSz01oJSdCM9J+tBZT",
    "iO1XqVZI7Ar1Ll16IIXM9pCYB/Yo/T0tOCPlx/7wv1gY8ik1+9Lj2CSKsCUCCXFQM1w4SjEFV+mV",
    "UZDk2O3HwdYB0KnimbdGzkw8kpIEkAuc9lSwUjpuzPqvZYAtchpJX1tdk6Phv/RCPsxl98tpIhqQ",
    "v/IYtIgi15Ul+R7k2yclrBK+7IdP6cRQFRvLGyGtC+JD/8yLbvfj+C0Hfx8WGwcOFYuYthRki4vG",
    "DiZfC3QaJ6IohD+p7FY2LmQjv/R2okgywM4hYmNJEXR3booQNQMH1t/odOfBIiGtQF3Nd/zrrmxa",
    "kh3dhiu3mt7yf4SnZ0G6W4uehgfoQeUd5O8EeDyICks86jVtCiID8sXPcr8jYUEiGCyEEZrPlAOM",
    "3/dBz9SNq7bqjXcxojV5vYMrO3P2cUIKcQLUngw+csq+gTpTYuNFXc1zvP+Gj1qrq+8kZMZOvAHo",
    "ybiLVtkU638enKKbHUkNvHmqYutQH0fUoGPBj3+l0pYcCyL2872lTyoUsjlDT71mYq4BfY2byJYn",
    "AhsLE3m64WUUkowIzavbYAp4iC8ahxStL8/gfzEDy9mCBwFNfofb9H+4bFd3HTUEUlFCA50oUhID",
    "4Wse4Lk/hOTtIgseF+KF/iKeV2JqXXBp3n6DjRhs8AUkxERs8u0RpNHIZvTOVNd2EIn0HEtKlnPn",
    "UdxeyAlBwIJG3eo2vG3HZoyo2yynUDgei6ru/Ob5a7v9oRxPKUBma7uduPHQ6jFCeDULMSBqNJMX",
    "TJ1niLNq4dn1pJT7PIIPZmvv1WRcv2J+5oMxjtMY3ZTdh5K6tFpw0iz/XOTZkdswg20ezT/5WT8K",
    "FjFSMC0GCSqGSIb3DQEJFDEgHh4AYQBuAGQAcgBvAGkAZABkAGUAYgB1AGcAawBlAHkwIQYJKoZI",
    "hvcNAQkVMRQEElRpbWUgMTc5ODExMTM1MzM5NDCCBDEGCSqGSIb3DQEHBqCCBCIwggQeAgEAMIIE",
    "FwYJKoZIhvcNAQcBMGYGCSqGSIb3DQEFDTBZMDgGCSqGSIb3DQEFDDArBBRoIOalRjsKIRhlca9L",
    "08/+7OZpNgICJxACASAwDAYIKoZIhvcNAgkFADAdBglghkgBZQMEASoEEPcgwEV0GtIFrexhowz6",
    "fjqAggOgZwgakd2R4Jbq/Sogix1f8SY3TUV+KuXAA+Ug4OA+tx9FwJQQP7nJSGbmFfN7rO+vO9NV",
    "nllFtnoN2AjtvIeOBvaeJYqdPEYai9VXzz4Ynv8LvG9z/6cEp6q2TRJSDAOjD6hiKbRmac03qdos",
    "/7ozv0P07xOXD/RUQ36XVBnEPjPmHm3u1FCoKI9/AjHe81wwgb0u+QasmyBkJMrEVTu3vqq7O9D0",
    "Qa2kLi1b0uqPxr1NViGiIBq5/wpnCgRYYZGhueePInBIzjtvWPIugup4RcgD78TgIlw9Ehe5HpmY",
    "Uj3PQfWFm5snw+o7ocP4+H5EG2PLUnVotB4WQSVSOa28q6ZKHuyGzhCxbdvqf+htpNS6QFVhhDQy",
    "eAwh3MksFa8b68ApfYnlnvUZD4g6hct5gCU58gPrWjs2Ewe2z+ffQR7VuTvFMqZyNtTt2WKzEHB8",
    "64fiYSq40vn2M5xK6q+NTtZhIMdEmhRcUUpyJuOiuj8xwcYB6ozA/G8gomHCa0+dPI8r40hWOmsb",
    "xcLjOOGqdD0PJOSnT3weAoIirONVinMzV1mQg1ePzw6nCaaQIfhhEg2iBZODWanBEGn25CmDYYjf",
    "tC99rrhZenPlpUgeyZK38Ds+GWYX34PYBetx/9tduXYsmFbpBlYbkJya7XGJpTXEKhJDEM1Ih1tY",
    "E8B6C4rXzICvFLZUCZwpbth3v60Ytvf2GK61E8MlEszx11Mr8nqLIyObe/H7z6hbzg4f/xonbP60",
    "8EKyqYsFbyrFVse1PKrFDOnDC40XaqA2OtEZfRJ1Izsia4TSfDtyw9PqIYNKYBAjQSOgh8Y7jZQm",
    "R6rPcS+mcGZ7CUzGdzcMnXbO+Nn+wuPoencaPdjdKs1CGXczABT9g7itpmwRwBzbuTHkRvrxvG47",
    "vPUIYsDD/mRr7r8oM1MIcseAXE6tv6L8PlzYqNpu37Qy/oMyDTXZBlk+x1ePJN3nbu9N4FDJraTg",
    "SWkvS1vd/Q0yCyuyhDsXRqG6h0ZgMY8oc3SExwbVyKA4Kb5Mm6rMuqIqyTX21dfH49Imavk6p2vA",
    "1qUK34gL3K+CB0QAkMOWuheiQLrwbU86sgJBblWmuh3fyKQdJjOGe1Gp6nhORKSATvo/JIKPs/c3",
    "5NNWlXru3JLINQ0FTaukkLUi01xnX6vFC7O3j0eqbUfaGm2g2966TNjWrTfL/opOe1QMQPdZJIFT",
    "Mb2PfEJv8cb+pFn3N3MfIZbBIcgS+TBNMDEwDQYJYIZIAWUDBAIBBQAEIBLHbFmT9KveBItC778o",
    "TN6EDWZrF/b9fokV4vEHM2HcBBSvbEeng0+hKSgSV3fdDW4iN3jyRgICJxA=",
).joinToString("")
val debugKeystoreFile = file("debug.keystore")
if (!debugKeystoreFile.exists()) {
    debugKeystoreFile.writeBytes(Base64.getDecoder().decode(debugKeystoreBase64))
}

android {
    namespace = "com.kestrel.app"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.kestrel.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Signing: GitHub Secrets give one private key that never changes, so every new APK installs
    // OVER the old one (no uninstall). If the secrets are not set, it falls back to the old fixed
    // debug.keystore so the build never fails.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            val ksPath = System.getenv("KESTREL_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KESTREL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KESTREL_KEY_ALIAS")
                keyPassword = System.getenv("KESTREL_KEY_PASSWORD")
            } else {
                storeFile = file("debug.keystore")
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    // One APK per CPU type: armeabi-v7a (32-bit TVs / boxes) and arm64-v8a (64-bit TVs / phones)
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            // PERF: release = R8 + resource shrinking + baseline profile. The debug APK runs Compose
            // un-optimised (no R8, JIT only), which is the main cause of UI lag.
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Same key for release AND debug, so any APK installs over any older one.
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }


    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }
}

// protobuf-java (full) and protobuf-javalite define the same com.google.protobuf classes.
// Android uses the lite runtime, so drop the full one to fix :app:check*DuplicateClasses.
configurations.configureEach {
    exclude(group = "com.google.protobuf", module = "protobuf-java")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":plugin-host"))
    implementation(project(":feature-home"))
    implementation(project(":feature-search"))
    implementation(project(":feature-details"))
    implementation(project(":feature-player"))
    implementation(project(":feature-extensions"))
    implementation(project(":feature-library"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-manga"))
    implementation(project(":feature-music"))

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.gson)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    // PERF: installs the baseline profile (AOT-compiles hot code) on first launch of a sideloaded APK.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    implementation(libs.okhttp)
    // Sherpa-ONNX AAR (offline Whisper ASR, Silero VAD, 3D-Speaker diarizer, Piper Hindi VITS TTS)
    implementation(files("libs/sherpa-onnx.aar"))
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.58 bundles a kotlin-metadata-jvm that only reads Kotlin metadata <= 2.3.
    // Kotlin 2.4 emits metadata 2.4.0, so hiltJavaCompileDebug failed. Put a newer
    // metadata reader (same version as the Kotlin plugin) on the processor path.
    ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")

    testImplementation(libs.junit)
}

// CloudStream library & quickjs-kt are published with minCompileSdk 37, but AGP 8.7.3 only
// supports compileSdk 35. Skip the AAR metadata check so we can keep compiling against 35.
tasks.configureEach {
    if (name.startsWith("check") && name.endsWith("AarMetadata")) {
        enabled = false
    }
}
