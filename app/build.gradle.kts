plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val releaseCode = providers.gradleProperty("releaseVersionCode").orNull?.toIntOrNull() ?: 1
android {
    namespace = "mv.haluvi.queue"
    compileSdk = 35
    defaultConfig {
        applicationId = "mv.haluvi.queue"
        minSdk = 26
        targetSdk = 35
        versionCode = releaseCode
        versionName = "1.0.$releaseCode"
        manifestPlaceholders["appLabel"] = "Haluvi Queue"
    }

    val keyStorePath = System.getenv("ANDROID_KEYSTORE_PATH")
    if (!keyStorePath.isNullOrBlank()) {
        signingConfigs {
            create("permanentRelease") {
                storeFile = file(keyStorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: "release"
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
        buildTypes {
            getByName("release") { signingConfig = signingConfigs.getByName("permanentRelease") }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core:1.15.0")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("org.jsoup:jsoup:1.18.3")
    testImplementation("junit:junit:4.13.2")
}
