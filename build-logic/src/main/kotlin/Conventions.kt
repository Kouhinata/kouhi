import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension

private const val MIN_SDK = 26
private const val COMPILE_SDK = 37
private const val COMPILE_SDK_MINOR = 1
private const val TARGET_SDK = 37
private const val RUNNER = "androidx.test.runner.AndroidJUnitRunner"

private fun Project.lib(name: String) =
    extensions.getByType(VersionCatalogsExtension::class.java).named("libs").findLibrary(name).get()

private fun Project.testDependencies() {
    dependencies.add("testImplementation", lib("junit"))
    dependencies.add("androidTestImplementation", lib("androidx-test-runner"))
    dependencies.add("androidTestImplementation", lib("androidx-test-junit"))
}

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")
        extensions.configure(ApplicationExtension::class.java) {
            compileSdk { version = release(COMPILE_SDK) { minorApiLevel = COMPILE_SDK_MINOR } }
            defaultConfig {
                minSdk = MIN_SDK
                targetSdk = TARGET_SDK
                testInstrumentationRunner = RUNNER
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            // Bouncy Castle (through PdfBox) ships this file in several jars.
            packaging.resources.excludes.add("META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        }
        testDependencies()
    }
}

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        extensions.configure(LibraryExtension::class.java) {
            compileSdk { version = release(COMPILE_SDK) { minorApiLevel = COMPILE_SDK_MINOR } }
            defaultConfig {
                minSdk = MIN_SDK
                testInstrumentationRunner = RUNNER
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            // Bouncy Castle (through PdfBox) ships this file in several jars.
            packaging.resources.excludes.add("META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        }
        testDependencies()
    }
}

/** The one place that wires Hilt and KSP, for any module that declares bindings. */
class HiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.google.devtools.ksp")
        pluginManager.apply("com.google.dagger.hilt.android")
        dependencies.add("implementation", lib("hilt-android"))
        dependencies.add("ksp", lib("hilt-compiler"))
        Unit
    }
}
