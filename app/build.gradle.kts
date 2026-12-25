plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun quotedBuildConfig(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val googleOAuthClientId = providers.gradleProperty("ytOAuthClientId").orNull
    ?: System.getenv("YT_OAUTH_CLIENT_ID").orEmpty()
val googleOAuthClientSecret = providers.gradleProperty("ytOAuthClientSecret").orNull
    ?: System.getenv("YT_OAUTH_CLIENT_SECRET").orEmpty()

val keystoreFile = rootProject.file("weartube.keystore")

android {
    namespace = "com.wateruse.weartube"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.wateruse.weartube"
        minSdk = 30
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        buildConfigField("String", "GOOGLE_OAUTH_CLIENT_ID", quotedBuildConfig(googleOAuthClientId))
        buildConfigField("String", "GOOGLE_OAUTH_CLIENT_SECRET", quotedBuildConfig(googleOAuthClientSecret))
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = "android"
                keyAlias = "weartube"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.wear.compose:compose-material:1.6.2")
    implementation("androidx.wear.compose:compose-foundation:1.6.2")
    implementation("androidx.wear.compose:compose-navigation:1.6.2")
    implementation("androidx.compose.ui:ui:1.12.0")
    implementation("androidx.compose.foundation:foundation:1.12.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    implementation("androidx.media3:media3-exoplayer:1.11.0")
    implementation("androidx.media3:media3-session:1.11.0")
    implementation("androidx.media3:media3-ui:1.11.0")

    implementation("io.coil-kt.coil3:coil-compose:3.5.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.5.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("io.github.yuroyami:kiteaudio-codec-android:0.4.0")

    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.wear:wear-input:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
