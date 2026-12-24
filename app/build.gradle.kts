plugins {
    id("kouhi.android.application")
    id("kouhi.hilt")
}

android {
    namespace = "io.github.kouhinata.kouhi"
    defaultConfig {
        applicationId = "io.github.kouhinata.kouhi"
        versionCode = 1
        versionName = "0.0.1"
    }
}

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:documents"))
    implementation(project(":core:player"))
}
