plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// google-services.json 是可选的：未放置时跳过插件，App 仍可构建并依靠轮询工作。
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// 发布签名从环境变量读取：四项全部设置才签名；全部未设置时 assembleRelease 保持未签名（本地默认）。
val releaseSigningEnvNames = listOf(
    "ESIM_KEYSTORE_PATH",
    "ESIM_KEYSTORE_PASSWORD",
    "ESIM_KEY_ALIAS",
    "ESIM_KEY_PASSWORD",
)
val releaseSigningValues = releaseSigningEnvNames.associateWith { name ->
    System.getenv(name)?.takeIf { it.isNotBlank() }
}
val providedReleaseSigning = releaseSigningValues.filterValues { it != null }
val hasReleaseSigning = providedReleaseSigning.size == releaseSigningEnvNames.size
if (providedReleaseSigning.isNotEmpty() && !hasReleaseSigning) {
    val missing = releaseSigningEnvNames.filter { releaseSigningValues[it] == null }
    throw org.gradle.api.GradleException(
        "发布签名配置不完整：请同时设置 ${releaseSigningEnvNames.joinToString(", ")}（缺少 ${missing.joinToString(", ")}）",
    )
}
val releaseKeystoreFile = releaseSigningValues["ESIM_KEYSTORE_PATH"]?.let { file(it) }
if (hasReleaseSigning && releaseKeystoreFile?.exists() != true) {
    throw org.gradle.api.GradleException("发布签名 keystore 文件不存在：${releaseSigningValues["ESIM_KEYSTORE_PATH"]}")
}

android {
    namespace = "io.github.wzc666.esimkeeper"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.wzc666.esimkeeper"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseSigningValues["ESIM_KEYSTORE_PASSWORD"]
                keyAlias = releaseSigningValues["ESIM_KEY_ALIAS"]
                keyPassword = releaseSigningValues["ESIM_KEY_PASSWORD"]
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.sqlite.framework)
    implementation(libs.androidx.compose.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.firebase.messaging)
}
