plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.wepo2021.office"
    compileSdk = 36

    defaultConfig {
        // 与线上已发布的旧版保持同一 applicationId 与签名密钥，确保老用户可原地覆盖升级
        applicationId = "org.wepo2021.app"
        minSdk = 26
        targetSdk = 36
        // 延续线上一贯的日期流水号并高于最后发布版本 2026122005，老版本客户端才会识别到更新
        versionCode = 2026122408
        versionName = "3.4.8"

        vectorDrawables { useSupportLibrary = true }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // 发布签名从环境变量读取，密钥文件与口令都不进仓库。
    signingConfigs {
        val storePath = System.getenv("WEPO_STORE_FILE")
        if (!storePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(storePath)
                storePassword = System.getenv("WEPO_STORE_PASSWORD")
                keyAlias = System.getenv("WEPO_KEY_ALIAS") ?: "wepo"
                keyPassword = System.getenv("WEPO_KEY_PASSWORD") ?: System.getenv("WEPO_STORE_PASSWORD")
                // 同时启用 v1/v2/v3 签名方案：兼容部分厂商安装器只识别 JAR v1 签名的场景
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // 模拟器/调试包只带 x86_64 内核，控制 APK 体积；真机发布包使用 arm64-v8a
            ndk { abiFilters += listOf("x86_64") }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ndk { abiFilters += listOf("arm64-v8a") }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":navigation"))
    implementation(project(":design-system"))
    implementation(project(":core"))
    implementation(project(":feature:accel"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.work.runtime)

    debugImplementation(libs.compose.ui.tooling)
}
