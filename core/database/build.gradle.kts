plugins {
    id("kouhi.android.library")
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.kouhinata.kouhi.core.database"

    sourceSets {
        getByName("main") {
            resources.srcDir("schema")
        }
        getByName("test") {
            resources.srcDir("tests/fixtures")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    api(libs.room.runtime)
    api(libs.coroutines.android)
    implementation(libs.annotation)
    ksp(libs.room.compiler)
    testImplementation(libs.sqlite.bundled) {
        exclude(group = "androidx.sqlite")
    }
}
