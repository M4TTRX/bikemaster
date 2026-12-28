import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

fun resolveBuildProp(name: String, defaultValue: String = ""): String {
    return (System.getenv(name) ?: localProps.getProperty(name) ?: defaultValue)
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
}

val releaseSigningProps = Properties().apply {
    val propsFile = rootProject.file("release-signing.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use(::load)
    }
}

fun signingProp(propKey: String, envKey: String): String? =
    releaseSigningProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = signingProp("storeFile", "VELO_KEYSTORE_PATH")
val releaseStorePassword = signingProp("storePassword", "VELO_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingProp("keyAlias", "VELO_KEY_ALIAS")
val releaseKeyPassword = signingProp("keyPassword", "VELO_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFilePath != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

android {
    namespace = "com.velo.app"
    compileSdk = 36

    defaultConfig {
        // applicationId must match :wear exactly for Google Play Services Wearable Data Layer
        // routing (capabilities, messages, data items). Do not change without updating :wear.
        applicationId = "com.velo.app"
        minSdk = 26
        targetSdk = 36
        versionCode = libs.versions.versionCode.get().toInt()
        versionName = libs.versions.versionName.get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "DATADOG_CLIENT_TOKEN", "\"${resolveBuildProp("DATADOG_CLIENT_TOKEN")}\"")
        buildConfigField("String", "DATADOG_ENV", "\"${resolveBuildProp("DATADOG_ENV", "dev")}\"")
        buildConfigField("String", "DATADOG_SITE", "\"${resolveBuildProp("DATADOG_SITE", "EU1")}\"")
        ndk {
            debugSymbolLevel = "SYMBOL_TABLE"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        jniLibs {
            // Keep native libs uncompressed so Android 15+/16+ can memory-map 16 KB-aligned ELF segments directly.
            useLegacyPackaging = false
        }
    }
}

kotlin {
    jvmToolchain(17)
}

configurations.all {
    exclude(group = "androidx.fragment", module = "fragment")
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.play.services.location)
    implementation(libs.play.services.wearable)
    implementation(libs.androidx.wear.remote.interactions)
    implementation(libs.androidx.health.connect)
    implementation(libs.guava)
    implementation(libs.nordic.ble)
    implementation(libs.nordic.ble.ktx)
    implementation(libs.maplibre.android.sdk)
    implementation(libs.datadog.logs)

    testImplementation(libs.junit)
    testImplementation(libs.kotest.property)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi.core)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
