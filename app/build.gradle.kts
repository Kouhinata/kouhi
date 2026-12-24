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
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:documents"))
    implementation(project(":core:player"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.layout)
    implementation(libs.androidx.activity.compose)
}
