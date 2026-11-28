plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Renders the Compose screens on the JVM for screenshots (./gradlew :app:recordPaparazziDebug).
    alias(libs.plugins.paparazzi)
}

android {
    namespace = "io.github.dansparker.coasthint"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.dansparker.coasthint"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.location)
    implementation(project(":roaddb"))
    // SQLite with R-Tree; the platform SQLite on Android is built without it.
    implementation(libs.androidx.sqlite.bundled)
    implementation("${libs.osmand.aidl.get()}@aar")
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    // Real org.json for unit tests; android.jar only has stubs.
    testImplementation(libs.org.json)
    testRuntimeOnly(libs.junit.platform.launcher)
    // Paparazzi screenshot tests use JUnit 4.
    testRuntimeOnly(libs.junit.vintage.engine)
}
