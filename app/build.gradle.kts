import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// 读取签名配置（keystore.properties 不入库；正式发布必须存在，避免静默回退 debug 签名）
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKeystore = keystoreProperties.isNotEmpty()
val allowDebugSigningForRelease =
    providers.gradleProperty("allowDebugSigningForRelease").orNull == "true"

android {
    namespace = "io.github.fernbyte2.pomora"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.fernbyte2.pomora"
        minSdk = 26
        targetSdk = 37
        // debug 不对外发布，沿用改造前的旧编号；release 的编号在下方 androidComponents 里覆盖。
        versionCode = 26
        versionName = "1.4.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // keystore.properties 存在才注册 release 签名；否则回退 debug 签名避免配置阶段报错。
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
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
            signingConfig = if (keystoreProperties.isNotEmpty()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        // 关于页要显示真实版本号（BuildConfig.VERSION_NAME）
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

kotlin {
    jvmToolchain(21)
}

// 正式发布版的编号从这里起算：defaultConfig 里保留的是 debug 的旧编号，
// release 变体在配置阶段被覆盖，两套互不影响。
androidComponents {
    onVariants { variant ->
        if (variant.buildType == "release") {
            variant.outputs.forEach { output ->
                // 发布编号必须严格递增：v1.0.2=3、v1.0.3=4、v1.1.0=5、v1.2.0=6、v1.3.0=7、v1.4.0=8，故本次 v1.5.0 为 9。
                // 任务书写的是 (8)，沿用了旧路线图基线；若复用 8 会与已发布的 v1.4.0 冲突。
                output.versionCode?.set(9)
                output.versionName?.set("1.5.0")
            }
        }
    }
}

// 缺少 keystore.properties 时阻止静默产出 debug 签名的 release 包；本地验证可显式传
// -PallowDebugSigningForRelease=true 放行。
tasks.matching { it.name in setOf("assembleRelease", "bundleRelease", "packageRelease") }
    .configureEach {
        val hasKeystore = hasReleaseKeystore
        val allowDebug = allowDebugSigningForRelease
        doFirst {
            if (!hasKeystore && !allowDebug) {
                throw GradleException(
                    "Missing keystore.properties for release build. " +
                        "Provide keystore.properties or pass -PallowDebugSigningForRelease=true for local verification."
                )
            }
        }
    }

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Miuix (pure Android artifacts)
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    // 设置项组件（ArrowPreference / SwitchPreference / WindowDropdownPreference / SliderPreference）
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-nav-android:0.9.4")
    // 超椭圆裁切与背景（关于页 100dp 图标 squircleClip 等，对齐 HyperMusicCover）
    implementation("top.yukonga.miuix.kmp:miuix-squircle-android:0.9.4")
    // miuix-blur 的 AAR 声明 minSdk 33；运行时按 SDK_INT 分支，低版本降级为实色。
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.4")

    // Compose BOM (aligned with Compose Multiplatform 1.12 used by Miuix 0.9.4)
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.animation:animation")

    // Core & lifecycle
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.activity:activity-compose:1.13.0")

    // Room
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.6")

    // Kotlin serialization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Testing
    testImplementation("junit:junit:4.13.2")
    // Room 迁移测试（MigrationTestHelper 读取 app/schemas 下的历史 schema）
    androidTestImplementation("androidx.room:room-testing:2.7.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // 内存泄漏检测（仅 debug，release 不带）
    debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")
}

