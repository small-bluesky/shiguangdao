import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 本地密钥与地址：local.properties 不入库（.gitignore）
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.shiguangdao.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shiguangdao.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        // 模拟器经 10.0.2.2 连本机 Ktor；真机改 local.properties 的 API_BASE_URL
        buildConfigField("String", "API_BASE_URL", "\"${localProps.getProperty("API_BASE_URL", "http://10.0.2.2:8080")}\"")
        manifestPlaceholders["AMAP_ANDROID_KEY"] = localProps.getProperty("AMAP_ANDROID_KEY", "")
        // 高德 3D 地图只带 arm 的 so；不限定的话 x86_64 模拟器会按 x86_64 装，地图引擎加载不到 so（12-20 sgd2 实测）
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        // 调试签名放在项目内 tools/signing（不入库），高德 Android Key 绑的就是这把的 SHA1；
        // 别的机器没有这个文件时，用 Android 默认的调试签名
        getByName("debug") {
            val projectKeystore = rootProject.file("tools/signing/debug.keystore")
            if (projectKeystore.exists()) storeFile = projectKeystore
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        buildConfig = true
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process) // ProcessLifecycleOwner ON_START 剪贴板读取（技术文档 §3.3）
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.amap.map3d) // 版本锁定见 gradle/libs.versions.toml [versions].amap3d
    testImplementation(libs.kotlin.test)

}