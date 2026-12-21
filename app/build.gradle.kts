plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mallepu.peacefultrading"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mallepu.peacefultrading"
        minSdk = 24
        targetSdk = 34
        versionCode = 12
        versionName = "1.9.0"
    }

    // Two apps from one project: the client app and the owner's admin app.
    flavorDimensions += "role"
    productFlavors {
        create("client") {
            dimension = "role"
            applicationId = "com.mallepu.peacefultrading"
            buildConfigField("boolean", "IS_ADMIN", "false")
            buildConfigField("String", "ALGO_KEY", "\"\"")
        }
        create("admin") {
            dimension = "role"
            applicationId = "com.mallepu.peacefultrading.admin"
            versionNameSuffix = "-admin"
            buildConfigField("boolean", "IS_ADMIN", "true")
            // key for the MFS email system (welcome + monthly emails); from the GitHub secret ALGO_KEY
            buildConfigField("String", "ALGO_KEY", "\"" + (System.getenv("ALGO_KEY") ?: "").filter { it.isLetterOrDigit() || it == '-' || it == '_' } + "\"")
        }
    }

    // Permanent release key (from GitHub secrets). Without it, release falls back to the debug key.
    val ksPath = System.getenv("MFS_KEYSTORE_PATH")
    val ksPass = System.getenv("MFS_KEYSTORE_PASSWORD")
    val hasKey = !ksPath.isNullOrBlank() && file(ksPath).exists() && !ksPass.isNullOrBlank()
    signingConfigs {
        if (hasKey) {
            create("mfs") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = "mfs"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasKey) signingConfigs.getByName("mfs") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.lifecycle:lifecycle-process:2.8.4")
    implementation("org.jsoup:jsoup:1.17.2")
}
