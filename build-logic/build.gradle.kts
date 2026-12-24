plugins {
    `kotlin-dsl`
}

dependencies {
    compileOnly(libs.android.gradle)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "kouhi.android.application"
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "kouhi.android.library"
            implementationClass = "AndroidLibraryConventionPlugin"
        }
        register("hilt") {
            id = "kouhi.hilt"
            implementationClass = "HiltConventionPlugin"
        }
    }
}
