plugins {
    id("kouhi.android.library")
}

android {
    namespace = "io.github.kouhinata.kouhi.core.reader"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:documents"))
    api(project(":core:database"))
    api(libs.coroutines.android)
}
