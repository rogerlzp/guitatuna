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

val sdkDirPath: String? = Properties().apply {
    val localProps = rootProject.file("local.properties")
    if (localProps.exists()) {
        localProps.inputStream().use { load(it) }
    }
}.getProperty("sdk.dir")?.trim()?.takeIf { it.isNotEmpty() } ?: System.getenv("ANDROID_HOME")

val hasAndroid35Sdk: Boolean = sdkDirPath?.let { File(it, "platforms/android-35").isDirectory } == true
val resolvedSdkLevel: Int = 35

android {
    namespace = "com.daishu.makamtuner"
    compileSdk = (findProperty("compileSdk") as? String)?.toIntOrNull() ?: resolvedSdkLevel

    defaultConfig {
        applicationId = "com.daishu.makamtuner"
        minSdk = 24
        targetSdk = (findProperty("targetSdk") as? String)?.toIntOrNull() ?: resolvedSdkLevel
        versionCode = 1
        versionName = "1.0.0-beta1"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        val storeFilePath = resolveSigningValue("storeFile", "MAKAM_KEYSTORE_PATH")
        val storePasswordVal = resolveSigningValue("storePassword", "MAKAM_KEYSTORE_PASSWORD")
        val keyAliasVal = resolveSigningValue("keyAlias", "MAKAM_KEY_ALIAS")
        val keyPasswordVal = resolveSigningValue("keyPassword", "MAKAM_KEY_PASSWORD")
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
            val debugOpsUrl = (findProperty("opsHubUrl") as? String) ?: ""
            buildConfigField("String", "OPS_HUB_URL", "\"$debugOpsUrl\"")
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
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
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
    implementation("com.android.billingclient:billing-ktx:7.1.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
