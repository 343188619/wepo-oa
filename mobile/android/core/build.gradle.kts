plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "org.wepo2021.office.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        val oaBase = (project.findProperty("wepo.oaBase") as String?) ?: "https://oa.wepo2021.org"
        val gaBase = (project.findProperty("wepo.gaBase") as String?) ?: "https://ga.wepo2021.org"
        buildConfigField("String", "OA_BASE", "\"$oaBase\"")
        buildConfigField("String", "GA_BASE", "\"$gaBase\"")
        buildConfigField("String", "APP_VERSION", "\"3.4.7\"")
        buildConfigField("int", "APP_VERSION_CODE", "2026122407")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.android)
    api(libs.okhttp)
    api(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.process)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
