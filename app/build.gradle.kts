import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val isolatedDeviceTest = providers.gradleProperty("f04DeviceTest").orNull == "true"

android {
    namespace = "com.glebskorobogatov.subscriptiontracker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.glebskorobogatov.subscriptiontracker"
        minSdk = 31
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 1
        versionName = "0.1"
    }

    // Optional separate sandbox for F-04 system/device testing; release identity is unchanged.
    buildTypes.getByName("debug") {
        if (isolatedDeviceTest) {
            applicationIdSuffix = ".f04test"
            manifestPlaceholders["debugAppLabel"] = "@string/f04_test_app_name"
        } else {
            manifestPlaceholders["debugAppLabel"] = "@string/app_name"
        }
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro",
        )
    }
    if (isolatedDeviceTest) {
        buildTypes.create("f04Owner") {
            initWith(buildTypes.getByName("release"))
            applicationIdSuffix = ".f04test"
            isDebuggable = false
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Read-only preflight uses the unchanged Room snapshots as its historical source of truth.
    sourceSets.getByName("main").assets.srcDir("schemas")
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
    sourceSets.getByName("debug").res.srcDir("src/f04Shared/res")
    if (isolatedDeviceTest) sourceSets.getByName("f04Owner").res.srcDir("src/f04Shared/res")

    // Give the JVM smoke test the actual manifest and string resources.
    sourceSets.getByName("test").resources.apply {
        srcDir("src/main")
        include("AndroidManifest.xml", "res/values/strings.xml", "res/values/notifications.xml")
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            output.versionName.set("1.0.0")
            output.versionCode.set(2)
        }
    }
    if (isolatedDeviceTest) {
        onVariants(selector().all()) { variant ->
            if (variant.buildType != "debug" && variant.buildType != "f04Owner") return@onVariants
            variant.outputs.forEach { output ->
                output.versionName.set("0.7-f04-test")
                output.versionCode.set(7)
            }
        }
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.work.runtime)
    androidTestImplementation(libs.work.testing)
    androidTestImplementation(libs.uiautomator)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    testImplementation(libs.coroutines.test)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.androidx.compose.icons)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.test)
    // Override Compose UI Test's Espresso version for Android 17 input initialization.
    androidTestImplementation(libs.androidx.test.espresso.core)
    debugImplementation(libs.androidx.compose.test.manifest)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.junit)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    debugImplementation(libs.androidx.compose.tooling.preview)
    debugImplementation(libs.androidx.compose.tooling)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
}
