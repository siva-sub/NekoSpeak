plugins {
    id("com.android.library")
}

android {
    namespace = "com.nekospeak.tts.nativebridge"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 26
        // Match the existing shipping APK split targets; keep the prebuilt x86 inputs unchanged.
        externalNativeBuild.cmake.abiFilters += setOf("arm64-v8a", "armeabi-v7a")
    }
    // Keep the vendored source and verified binaries in place for the standalone build scripts.
    externalNativeBuild.cmake.path = rootProject.file("app/src/main/cpp/CMakeLists.txt")
    sourceSets["main"].jniLibs.srcDir(rootProject.file("app/src/main/jniLibs"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isReturnDefaultValues = true
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":g2p"))
    testImplementation(libs.junit)
}
