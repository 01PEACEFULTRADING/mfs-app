plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// MFS Money Mitra: three installable apps (client, employee, admin) that open the hosted Money Mitra web app.
android {
    namespace = "com.mallepu.mitra"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mallepu.mitra"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "1.3.0"
        buildConfigField("String", "BASE_URL", "\"https://01peacefultrading.github.io/mfs-app/\"")
    }

    flavorDimensions += "role"
    productFlavors {
        create("client") {
            dimension = "role"
            applicationId = "com.mallepu.mitra"
            resValue("string", "app_name", "MFS Mitra")
            buildConfigField("String", "START", "\"#home\"")
        }
        create("employee") {
            dimension = "role"
            applicationId = "com.mallepu.mitra.employee"
            versionNameSuffix = "-employee"
            resValue("string", "app_name", "MFS Mitra Employee")
            buildConfigField("String", "START", "\"#emp\"")
        }
        create("admin") {
            dimension = "role"
            applicationId = "com.mallepu.mitra.admin"
            versionNameSuffix = "-admin"
            resValue("string", "app_name", "MFS Mitra Admin")
            buildConfigField("String", "START", "\"#admin\"")
        }
    }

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
