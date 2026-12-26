plugins {
    id("kouhi.android.library")
}

android {
    namespace = "io.github.kouhinata.kouhi.core.repository"
}

dependencies {
    testImplementation(libs.coroutines.android)
}
