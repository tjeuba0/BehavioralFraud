import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Load local.properties
val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.poc.behavioralfraud"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.poc.behavioralfraud"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0-POC"

        // Backend base URL from local.properties
        buildConfigField(
            "String",
            "BACKEND_BASE_URL",
            "\"${localProperties.getProperty("BACKEND_BASE_URL", "http://10.0.2.2:8000")}\""
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    // TASK-035 — `study` flavor carries the raw-session upload path (behavioral
    // study instrumentation). `production` ships a no-op sink: the upload code
    // path does not exist in production-feel builds (privacy gate by source set).
    flavorDimensions += "mode"
    productFlavors {
        create("production") {
            dimension = "mode"
            buildConfigField("boolean", "STUDY_MODE", "false")
        }
        create("study") {
            dimension = "mode"
            applicationIdSuffix = ".study"
            versionNameSuffix = "-study"
            buildConfigField("boolean", "STUDY_MODE", "true")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.activity:activity-compose:1.9.0")

    // Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Lifecycle + ViewModel
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")

    // OkHttp for API calls
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Gson for JSON
    implementation("com.google.code.gson:gson:2.11.0")

    // DataStore for local storage
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Test
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("io.mockk:mockk:1.13.8")

    // Debug
    debugImplementation("androidx.compose.ui:ui-tooling")
}
