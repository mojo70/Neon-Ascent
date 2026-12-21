import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("com.google.dagger.hilt.android")
    id("com.google.devtools.ksp")
    id("androidx.room")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        load(FileInputStream(localPropertiesFile))
    }
}

android {
    namespace = "com.neon.ascent"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.neon.ascent"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        fun sanitizeKey(key: String): String = if (key.isBlank() || key.startsWith("YOUR_")) "" else key

        val weatherKey = sanitizeKey(localProperties.getProperty("openweather.api.key") ?: "")
        val geminiKey = sanitizeKey(localProperties.getProperty("gemini.api.key") ?: "")
        val finnhubKey = sanitizeKey(localProperties.getProperty("finnhub.api.key") ?: "")

        buildConfigField("String", "OPENWEATHER_API_KEY", "\"$weatherKey\"")
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
        buildConfigField("String", "FINNHUB_API_KEY", "\"$finnhubKey\"")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // Disable PNG crunching for debug builds
            isCrunchPngs = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

room {
    schemaDirectory(layout.projectDirectory.dir("schemas"))
    generateKotlin = true
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx)
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation(libs.androidx.activity.compose)

    // Material Components (required for XML themes)
    implementation("com.google.android.material:material:1.12.0")

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // SQLCipher for Room encryption
    implementation(libs.sqlcipher)
    implementation("androidx.sqlite:sqlite-ktx:2.4.0")

    // Retrofit/OkHttp
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Coil & QR Code
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3")

    // Health Connect
    implementation(libs.androidx.health.connect.client)

    // DataStore & Security
    implementation("androidx.datastore:datastore-preferences:1.1.2")
    implementation(libs.androidx.security.crypto)

    // Biometrics
    implementation("androidx.biometric:biometric:1.2.0-alpha05")

    // Location & Play Services
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("androidx.work:work-testing:2.9.1")
    testImplementation("org.mockito:mockito-core:5.12.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.4.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // CameraX
    val cameraxVersion = "1.4.0"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("androidx.camera:camera-extensions:$cameraxVersion")
    
    // Guava (Required for CameraX ListenableFuture)
    implementation("com.google.guava:guava:33.2.1-android")


    
    // LiteRT LLM (Local Gemma)
    implementation(project(":core:ai-litert"))
    implementation(project(":core:lore"))
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":feature:biohacking"))
    implementation(project(":feature:goals"))
    implementation(project(":feature:habits"))
    implementation(project(":feature:health"))
    implementation(project(":feature:notifications"))
    implementation(project(":feature:terminal"))
    implementation(project(":feature:workout"))
    implementation(project(":feature:codex"))
    implementation(project(":feature:glucose"))
    // implementation("com.google.ai.edge.litertlm:litertlm-android:0.10.0")

    // Google AI SDK (Cloud-based Gemini)
    implementation("com.google.ai.client.generativeai:generativeai:0.9.0")

    // Text Recognition & Barcode Scanning
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    // ObjectBox (Vector DB)
    implementation(libs.objectbox)

    // ONNX Runtime
    implementation(libs.onnxruntime)

    // PDF Parsing
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    // EPUB Parsing
    implementation("com.positiondev.epublib:epublib-core:3.1") {
        exclude(group = "org.slf4j")
        exclude(group = "xmlpull")
        exclude(group = "net.sf.kxml")
        exclude(module = "kxml2")
    }
    implementation("org.jsoup:jsoup:1.18.1")
    
    // Google Fonts
    implementation("androidx.compose.ui:ui-text-google-fonts:1.7.6")
}

// Workaround for Room Gradle Plugin Always-Run task warning
tasks.withType<androidx.room.gradle.RoomSchemaCopyTask>().configureEach {
    outputs.dir(layout.projectDirectory.dir("schemas")).withPropertyName("schemaDirectory")
}
