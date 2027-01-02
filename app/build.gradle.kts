plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.tomer.ontheway"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.tomer.ontheway"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.1.1"

    }

    androidResources {
        // Hebrew is the default/base locale (SPEC.md section 10); English is the only extra
        // locale shipped so far, more can be added later without touching code.
        localeFilters += listOf("en")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // The downloadable APK is signed with this machine's own debug key: it is the one registered
            // in Google Cloud, and a different key could not update an app that is already installed.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))
    implementation(project(":feature:packages"))
    implementation(project(":feature:suggestions"))
    implementation(project(":feature:details"))
    implementation(project(":feature:archive"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:onboarding"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.hilt.work)

    implementation(libs.coil.compose)
    implementation(libs.coil.svg)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(libs.truth)
}

tasks.withType<Test> {
    useJUnitPlatform()
}
