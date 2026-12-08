plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.twonest.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.twonest.dy"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.20.0-m2"
    }

    // 固定签名：CI 每次构建都用同一把密钥，升级安装不会因签名不一致被拒。
    // 口令写在仓库里 —— 这是个人自用包的做法，公开仓库请改成 Secrets 注入。
    signingConfigs {
        create("stable") {
            storeFile = rootProject.file("keystore/twonest.p12")
            storeType = "PKCS12"
            storePassword = "twonest123"
            keyAlias = "twonest"
            keyPassword = "twonest123"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("stable")
        }

        release {
            // 目标是 16MB 以内：R8 + 资源压缩，体积能砍掉一半
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("stable")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}
