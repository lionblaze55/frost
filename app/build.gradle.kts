import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signing = Properties().apply {
    val f = rootProject.file("signing/signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.frost.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.frost.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = 92
        versionName = "2.10.1"
    }

    signingConfigs {
        if (signing.containsKey("storeFile")) create("frost") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signing.containsKey("storeFile")) signingConfig = signingConfigs.getByName("frost")
        }
        debug { applicationIdSuffix = ".debug" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    lint {
        // a launcher has to list every app
        disable += "QueryAllPackagesPermission"
        // Frost is English-only for now. To translate it, move the UI text into res/values/strings.xml and remove these.
        disable += listOf("SetTextI18n", "HardcodedText")
        // The round icon is the same square tile as the normal icon: launchers cut it to their own shape.
        disable += "IconLauncherShape"
        // (The portrait lock and the back-callback flag are deliberate too; they're marked in AndroidManifest.xml.)
    }
}

