plugins {
    id("kouhi.android.library")
}

android {
    namespace = "io.github.kouhinata.kouhi.core.player"
}

dependencies {
    api(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.dash)
    implementation(libs.annotation)
    implementation(libs.annotation.experimental)
}
