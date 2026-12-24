plugins {
    id("kouhi.android.library")
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.kouhinata.kouhi.core.design"
    buildFeatures { compose = true }
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui.text)
}
