import org.gradle.testing.jacoco.plugins.JacocoTaskExtension

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("androidx.room")
    id("androidx.baselineprofile")
    id("io.github.takahirom.roborazzi")
    jacoco
}

android {
    namespace = "com.workmate.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.workmate.app"
        minSdk = 26                       // Android 8.0: java.time, notification channels, adaptive icons
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
        vectorDrawables { useSupportLibrary = true }
        // Certificate pins for the live server, e.g. -Pworkmate.certPins="api.example.com=sha256/AAA...;api.example.com=sha256/BBB..."
        buildConfigField("String", "CERT_PINS", "\"${providers.gradleProperty("workmate.certPins").getOrElse("")}\"")
    }

    // Two environments. "mock" ships an in-app demo backend so the APK works anywhere, offline included.
    flavorDimensions += "backend"
    productFlavors {
        create("mock") {
            dimension = "backend"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            buildConfigField("String", "BASE_URL", "\"https://api.workmate.mock/\"")
            buildConfigField("boolean", "DEMO_MODE", "true")
            resValue("string", "app_name", "WorkMate Demo")
        }
        create("live") {
            dimension = "backend"
            // Point the live build at a deployed server with -Pworkmate.baseUrl=https://your-server/
            buildConfigField("String", "BASE_URL", "\"${providers.gradleProperty("workmate.baseUrl").getOrElse("https://api.workmate.example.com/")}\"")
            buildConfigField("boolean", "DEMO_MODE", "false")
            resValue("string", "app_name", "WorkMate")
        }
    }

    buildTypes {
        getByName("debug") {
            enableUnitTestCoverage = true
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")    // demo only: lets CI publish an installable APK
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

// Robolectric loads app classes through its own class loader; without this JaCoCo
// would not count anything the integration tests execute.
tasks.withType<Test>().configureEach {
    extensions.configure<JacocoTaskExtension> {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}

// The generated profile is shared by both flavors (src/main/generated/baselineProfiles)
baselineProfile {
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
}

// Room's Gradle plugin exports the schema per variant without the flavors racing on one file
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":shared"))
    testImplementation(testFixtures(project(":shared")))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.fragment:fragment-ktx:1.8.1")            // BiometricPrompt needs a FragmentActivity
    implementation("androidx.appcompat:appcompat:1.7.0")              // per-app language (Hindi/English)
    implementation("androidx.glance:glance-appwidget:1.1.0")          // home-screen widget
    implementation("androidx.exifinterface:exifinterface:1.3.7")      // upright receipt photos
    implementation("com.google.mlkit:text-recognition:16.0.1")        // on-device receipt OCR (bundled model, works offline)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
    implementation("androidx.profileinstaller:profileinstaller:1.3.1") // applies the baseline profile at install
    debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-process:2.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    implementation("com.google.dagger:hilt-android:2.51.1")
    ksp("com.google.dagger:hilt-android-compiler:2.51.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("androidx.biometric:biometric:1.1.0")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("app.cash.turbine:turbine:1.1.0")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit-ktx:1.2.1")
    testImplementation("androidx.work:work-testing:2.9.0")
    testImplementation("com.google.dagger:hilt-android-testing:2.51.1")
    kspTest("com.google.dagger:hilt-android-compiler:2.51.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.26.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.26.0")
    baselineProfile(project(":baselineprofile"))
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.1")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.test.services:storage:1.5.0")
    androidTestUtil("androidx.test.services:test-services:1.5.0")
}
