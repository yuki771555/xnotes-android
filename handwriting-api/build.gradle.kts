plugins {
    alias(libs.plugins.kotlin.jvm)
}

// The handwriting contract (Issue #17) is a plain Kotlin JVM library, deliberately: no Android
// plugin, no Android SDK on the compile classpath, and no engine dependency. :app depends on it, and
// the engine module (:handwriting-mlkit, later) will too, so the module has to build and test with
// neither of them present — that is what lets the F-Droid flavour ship without ML Kit, and what lets
// these tests run as ordinary JUnit rather than on a device. Keep it that way: the first Android
// type that lands here pulls the module (and every test of it) back onto the Android plugin.
kotlin {
    compilerOptions {
        // Matches :app's compileOptions, so the contract's bytecode is the same everywhere it is
        // linked, and :handwriting-mlkit can stay on one target.
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation(libs.junit)
}
