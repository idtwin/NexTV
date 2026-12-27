import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.nextv"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        val rawVersionCode = (providers.gradleProperty("NEXTV_VERSION_CODE").orNull
            ?: System.getenv("NEXTV_VERSION_CODE"))?.trim()?.toIntOrNull()
        val rawVersionName = (providers.gradleProperty("NEXTV_VERSION_NAME").orNull
            ?: System.getenv("NEXTV_VERSION_NAME"))?.trim()?.takeIf { it.isNotEmpty() }
        val rawUpdateRepo = (providers.gradleProperty("NEXTV_UPDATE_GITHUB_REPO").orNull
            ?: System.getenv("NEXTV_UPDATE_GITHUB_REPO"))?.trim().orEmpty()
        val escapedUpdateRepo = rawUpdateRepo
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")

        applicationId = "com.nextv"
        minSdk = 26
        targetSdk = 36
        versionCode = rawVersionCode ?: 1
        versionName = rawVersionName ?: "0.1.0"
        buildConfigField("String", "UPDATE_GITHUB_REPO", "\"$escapedUpdateRepo\"")
    }

    signingConfigs {
        val keystorePropsFile = rootProject.file("keystore.properties")
        val keystoreProps = Properties().apply {
            if (keystorePropsFile.exists()) {
                keystorePropsFile.inputStream().use { load(it) }
            }
        }

        val rawStoreFile = (keystoreProps.getProperty("storeFile")
            ?: providers.gradleProperty("NEXTV_KEYSTORE_PATH").orNull
            ?: System.getenv("NEXTV_KEYSTORE_PATH"))?.trim().orEmpty()
        val storePassword = keystoreProps.getProperty("storePassword")
            ?: providers.gradleProperty("NEXTV_KEYSTORE_PASSWORD").orNull
            ?: System.getenv("NEXTV_KEYSTORE_PASSWORD").orEmpty()
        val keyAlias = (keystoreProps.getProperty("keyAlias")
            ?: providers.gradleProperty("NEXTV_KEY_ALIAS").orNull
            ?: System.getenv("NEXTV_KEY_ALIAS"))?.trim().orEmpty()
        val keyPassword = keystoreProps.getProperty("keyPassword")
            ?: providers.gradleProperty("NEXTV_KEY_PASSWORD").orNull
            ?: System.getenv("NEXTV_KEY_PASSWORD").orEmpty()
        val resolvedStoreFile = rawStoreFile.takeIf { it.isNotEmpty() }?.let { rootProject.file(it) }

        if (resolvedStoreFile != null && resolvedStoreFile.exists() && storePassword.isNotEmpty() && keyAlias.isNotEmpty()) {
            create("release") {
                storeFile = resolvedStoreFile
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword.ifEmpty { storePassword }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        unitTests.isIncludeAndroidResources = true
    }
}

configurations.configureEach {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-metadata-jvm:2.5.0")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.tv.foundation)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.androidx.datastore)
    implementation(libs.androidx.datastore.tink)
    implementation(libs.tink.android)
    implementation(libs.zxing.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.androidx.media3.ui.compose.material3)
    implementation(libs.androidx.media3.common.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.ktor.client.mock)
}
