import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 签名配置：优先读 keystore.properties，其次读环境变量。
// 两者都没有时 release 退回 debug 签名，保证 assembleRelease 不会因为缺密钥而失败
// （代价是产物不能用于正式分发，README 里已说明）。
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun signingProp(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: System.getenv(env)

android {
    namespace = "com.water.pure"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.water.pure"
        // 兼容到 Android 7.0（API 24），覆盖国内 >99% 在用设备。
        // 低于 7.0 的版本份额极小且无安全更新，不再支持。
        minSdk = 24
        // 适配 Android 16：targetSdk 36 避免旧行为兼容模式导致的启动崩溃
        targetSdk = 36
        // 2.3.0：Gitee Releases 版本自动检测更新、软件更新抽屉与安全域名校验
        // 2.4.0：本地通知、桌面小组件、手动补水、诊断信息、快捷方式与磁贴
        // 2.5.0：内置更新（应用内下载 + 签名校验 + 系统安装器）
        versionCode = 15
        versionName = "2.5.0"
    }

    signingConfigs {
        val storePath = signingProp("storeFile", "PW_STORE_FILE")
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingProp("storePassword", "PW_STORE_PASSWORD")
                keyAlias = signingProp("keyAlias", "PW_KEY_ALIAS")
                keyPassword = signingProp("keyPassword", "PW_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 有 keystore 用 release 签名；没有就按环境变量决定报错或退回 debug 签名
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning == null) {
                if (System.getenv("PW_REQUIRE_RELEASE_SIGNING") == "true") {
                    throw org.gradle.api.GradleException(
                        "PW_REQUIRE_RELEASE_SIGNING=true 但未找到 release keystore 配置（keystore.properties 或 PW_STORE_* 环境变量）",
                    )
                }
                logger.warn(
                    "[PureWater] 未配置 release 签名密钥，release 构建将回退为 debug 签名（仅可用于验证，请勿正式分发）",
                )
            }
            signingConfig = releaseSigning ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // 启用 core library desugaring：让低版本设备也能用 Java 8+ API
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "kotlin/**",
            "**.bin",
            "kotlin-tooling-metadata.json",
            "DebugProbesKt.bin",
        )
    }

    lint {
        // 基线文件由 `./gradlew :app:lintBaseline` 生成并随仓库提交。
        // 这样既不会因为历史遗留告警卡住发布，也不会让新问题静默溜进来
        // （新问题会出现在报告里，CI 可按报告阻断）。
        baseline = file("lint-baseline.xml")
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }

    testOptions {
        // 纯 JVM 单测里调用 android.* 桩方法时返回默认值而不是抛异常
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // 升级到 2025 版 BOM：包含 Material3 Expressive、稳定的 edge-to-edge 支持
    val composeBom = platform("androidx.compose:compose-bom:2025.01.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")

    // Java 8+ API 向下兼容（低版本设备）
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Token 加密使用自实现 Keystore AES-GCM（见 TokenStore.kt）
    // 已移除 androidx.security:security-crypto:1.1.0-alpha06 —— 该 alpha 版内部 Tink
    // 在 Android 14+ 存在 Keystore 兼容性问题，是启动闪退的高发原因

    // 网络
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    // 显式声明 OkHttp 4：Retrofit 2.11 默认只带 3.14.9，
    // 而 HeaderInterceptor 用的是 OkHttp 4 的 Kotlin 扩展 API（toRequestBody / toMediaType）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // 使用 Gson 而非 Moshi：Moshi 的 KotlinJsonAdapterFactory 依赖 kotlin-reflect，
    // R8 混淆后元数据被破坏会在 Application 初始化阶段崩溃（黑屏闪退）。
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.google.code.gson:gson:2.11.0")

    // 桌面小组件（Glance）：只渲染本机快照，不发起网络请求
    implementation("androidx.glance:glance-appwidget:1.1.1")

    // 扫码（ZXing：镜像源中 CameraX/ML Kit 不可用，ZXing 体积更小且已验证）
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
}
