import java.util.Properties

plugins {
    id("com.android.application")
    // AGP 9.0 起内置 Kotlin 支持，org.jetbrains.kotlin.android 已废弃且会报错，不能加。
    id("org.jetbrains.kotlin.plugin.compose")
}

// 签名信息优先读环境变量，其次读本地 local.properties（两者都不进仓库）。
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun signingValue(env: String, key: String): String? =
    System.getenv(env) ?: localProps.getProperty(key)

val keystorePath = signingValue("FACERELAY_KEYSTORE", "facerelay.keystore")

android {
    // 包名按域名反写：facetool.handemu.com → com.handemu.facetool
    namespace = "com.handemu.facetool"
    // compileSdk 必须 >= 37：Miuix 0.9.4 的 AAR 声明 minCompileSdk=37（其字节码为 Java 21）。
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.handemu.facetool"
        minSdk = 33
        targetSdk = 35
<<<<<<< HEAD
        versionCode = 31
        versionName = "1.3.5"
=======
        versionCode = 30
        versionName = "1.3.3"
>>>>>>> c6455af (build(miuix): 升到 0.9.5-rc08（图标迁 symbol 体系）)
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = signingValue("FACERELAY_STORE_PASS", "facerelay.storePassword")
                keyAlias = signingValue("FACERELAY_KEY_ALIAS", "facerelay.keyAlias") ?: "demufacetool"
                keyPassword = signingValue("FACERELAY_KEY_PASS", "facerelay.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 默认开启：未压缩的 release 两个 dex 就有 24 MB。
            // 若需临时跳过（例如排查 R8 裁错类），用 FACERELAY_NO_MINIFY=1。
            isMinifyEnabled = System.getenv("FACERELAY_NO_MINIFY") != "1"
            isShrinkResources = isMinifyEnabled
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystorePath != null && file(keystorePath).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        // Miuix 0.9.4 字节码是 Java 21（major 65），必须 JDK 21 + AGP 9 才能正确脱糖。
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // Shizuku 用户服务要自己声明 moe.shizuku.server.IUserService，必须打开 aidl 编译
        aidl = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    // 图标全部来自 Miuix，不再引入 Material 图标库（material-icons-extended 会带进几十 MB 矢量资源）

    // Miuix —— HyperOS 设计规范组件库
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc08")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.5-rc08")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.5-rc08")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:0.9.5-rc08")

    // Miuix 弹窗/菜单内部引用 androidx.navigationevent，缺了直接编译不过；
    // 且其弹窗被提升到根 Scaffold 的独立 composition，读不到 dispatcher 会闪退，
    // 需要在 MiuixTheme 内兜底提供一个空 dispatcher。
    implementation("androidx.navigationevent:navigationevent:1.1.2")
    implementation("androidx.navigationevent:navigationevent-compose:1.1.2")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Shizuku：借 shell 身份执行命令（uid 2000），无需 root
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
