import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The Android app's own approved client. Public, not a secret: the app uses PKCE.
val oauthClientId = "a9851d3c-6ed2-49fc-9872-1cd576875c17"

// Release signing comes from keystore.properties (never committed) or the environment.
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}
fun signingValue(name: String): String? =
    signing.getProperty(name) ?: providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.georgehalltuition.library"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.georgehalltuition.library"
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 35
        versionCode = providers.environmentVariable("GHL_VERSION_CODE").orNull?.toInt() ?: 1
        versionName = "1.0.$versionCode"
        // Phones and tablets, plus Chromebooks.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        buildConfigField("String", "OAUTH_CLIENT_ID", "\"$oauthClientId\"")
        buildConfigField("String", "API_BASE", "\"https://library.georgehalltuition.com/api/app/v1\"")
    }

    signingConfigs {
        signingValue("GHL_KEYSTORE_FILE")?.let { path ->
            create("release") {
                storeFile = rootProject.file(path)
                storePassword = signingValue("GHL_KEYSTORE_PASSWORD")
                keyAlias = signingValue("GHL_KEY_ALIAS")
                keyPassword = signingValue("GHL_KEY_PASSWORD") ?: signingValue("GHL_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "3g"
            it.maxParallelForks = 2
            if (project.hasProperty("screenshots")) {
                it.systemProperty("screenshots", rootProject.file("docs/screenshots").path)
                it.outputs.upToDateWhen { false }
            }
        }
    }
    lint { warningsAsErrors = false }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlcipher)
    implementation(libs.work)
    implementation(libs.datastore)
    implementation(libs.browser)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.pdfium)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    debugImplementation(libs.compose.test.manifest)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
