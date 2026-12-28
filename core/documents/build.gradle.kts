plugins {
    id("kouhi.android.library")
}

android {
    namespace = "io.github.kouhinata.kouhi.core.documents"
}

dependencies {
    api(project(":core:model"))
    api(libs.coroutines.android)
    implementation(libs.annotation)
    implementation(libs.pdfbox)
    implementation(libs.jsoup)
}
