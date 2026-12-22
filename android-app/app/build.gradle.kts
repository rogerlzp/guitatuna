import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProps = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use { load(it) }
    }
}

fun resolveSigningValue(propKey: String, envKey: String): String {
    return (keystoreProps.getProperty(propKey) ?: System.getenv(envKey) ?: "").trim()
}

android {
    namespace = "com.guitatuna.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.daishu.tuner"
        minSdk = 24
        targetSdk = 36
        versionCode = 17
        versionName = "4.1.0-rc1"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17 -O3 -ffast-math"
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        val storeFilePath = resolveSigningValue("storeFile", "DAISHU_KEYSTORE_PATH")
        val storePasswordVal = resolveSigningValue("storePassword", "DAISHU_KEYSTORE_PASSWORD")
        val keyAliasVal = resolveSigningValue("keyAlias", "DAISHU_KEY_ALIAS")
        val keyPasswordVal = resolveSigningValue("keyPassword", "DAISHU_KEY_PASSWORD")
        val keystoreFile = storeFilePath.takeIf { it.isNotEmpty() }?.let { path ->
            val direct = File(path)
            if (direct.isAbsolute) direct else rootProject.file(path)
        }
        if (keystoreFile != null && keystoreFile.exists() &&
            storePasswordVal.isNotEmpty() && keyAliasVal.isNotEmpty() && keyPasswordVal.isNotEmpty()
        ) {
            create("release") {
                storeFile = keystoreFile
                storePassword = storePasswordVal
                keyAlias = keyAliasVal
                keyPassword = keyPasswordVal
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "OPS_HUB_URL", "\"http://192.168.124.2:8000\"")
            buildConfigField("boolean", "ENABLE_DEV_TOOLS", "true")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val releaseOpsUrl = (findProperty("opsHubUrl") as? String) ?: ""
            buildConfigField("String", "OPS_HUB_URL", "\"$releaseOpsUrl\"")
            buildConfigField("boolean", "ENABLE_DEV_TOOLS", "false")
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
        prefab = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.oboe:oboe:1.9.3")
    implementation("androidx.work:work-runtime:2.9.1")
    implementation("androidx.lifecycle:lifecycle-livedata:2.8.2")
    implementation("androidx.lifecycle:lifecycle-service:2.8.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
