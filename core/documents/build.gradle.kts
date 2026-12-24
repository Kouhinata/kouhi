plugins {
    id("kouhi.android.library")
}

android {
    namespace = "io.github.kouhinata.kouhi.core.documents"
}

dependencies {
    api(libs.coroutines.android)
    implementation(libs.annotation)
    implementation(libs.pdfbox)
}
