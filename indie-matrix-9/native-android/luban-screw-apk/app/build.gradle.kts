import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProps = Properties().apply {
    val propsFile = rootProject.file("keystore/keystore.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.indiematrix.lubanscrew"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.indiematrix.lubanscrew"
        minSdk = 24
        targetSdk = 34
        versionCode = 200
        versionName = "2.0.0"
    }

    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "channel"
    productFlavors {
        create("cn") {
            dimension = "channel"
            applicationId = "com.indiematrix.lubanscrew"
            buildConfigField("String", "CHANNEL_FLAVOR", "\"cn\"")
            buildConfigField("String", "DEFAULT_LANG", "\"zh\"")
        }
        create("global") {
            dimension = "channel"
            applicationId = "com.indiematrix.mortisescrew"
            buildConfigField("String", "CHANNEL_FLAVOR", "\"global\"")
            buildConfigField("String", "DEFAULT_LANG", "\"en\"")
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    val releaseKeystore = file("../keystore/lubanscrew-release.jks")
    val releaseStorePassword = System.getenv("LUBANSCREW_STORE_PASSWORD") ?: keystoreProps.getProperty("storePassword") ?: ""
    val releaseKeyAlias = System.getenv("LUBANSCREW_KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias") ?: ""
    val releaseKeyPassword = System.getenv("LUBANSCREW_KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword") ?: ""
    val hasReleaseSigning = releaseKeystore.exists() &&
        releaseStorePassword.isNotEmpty() &&
        releaseKeyAlias.isNotEmpty() &&
        releaseKeyPassword.isNotEmpty()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-ktx:1.9.0")
}

val syncWebAssets by tasks.registering(Exec::class) {
    workingDir = rootProject.projectDir
    commandLine("bash", "sync-assets.sh")
}

tasks.named("preBuild") {
    dependsOn(syncWebAssets)
}
