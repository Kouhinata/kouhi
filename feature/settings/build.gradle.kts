plugins {
    id("kouhi.android.library")
    id("kouhi.hilt")
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.kouhinata.kouhi.feature.settings"
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:database"))
    implementation(project(":core:documents"))
    implementation(project(":core:repository"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.layout)
    implementation(libs.compose.text)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.coroutines.android)
    implementation(libs.annotation)
}
