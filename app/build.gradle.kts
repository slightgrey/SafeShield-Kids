import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing comes from keystore.properties (git-ignored). If it's missing,
// release builds are produced unsigned instead of failing.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.vincelayte.kidshield"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.vincelayte.kidshield"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.0"
        // `-Pscreenshots=true`: release-signed build without FLAG_SECURE, for store screenshots only. Never publish it.
        buildConfigField("boolean", "SCREENSHOTS", (project.findProperty("screenshots") == "true").toString())
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
