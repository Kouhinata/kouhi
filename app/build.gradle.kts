plugins {
    id("kouhi.android.application")
    id("kouhi.hilt")
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.kouhinata.kouhi"
    defaultConfig {
        applicationId = "io.github.kouhinata.kouhi"
        versionCode = 1
        versionName = "0.0.1"
    }
    signingConfigs {
        val keystoreFile = System.getenv("KEYSTORE_FILE")
        if (!keystoreFile.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:documents"))
    implementation(project(":core:player"))
    implementation(project(":feature:detail"))
    implementation(project(":feature:library"))
    implementation(project(":feature:reader"))
    implementation(project(":feature:settings"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.layout)
    implementation(libs.androidx.activity.compose)
    implementation(libs.hilt.lifecycle.viewmodel.compose)
}
