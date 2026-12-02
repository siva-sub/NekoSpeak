plugins {
    id("com.android.library")
}

val fdroidBuild = providers.gradleProperty("fdroidBuild").orNull == "true"
val jniInput = rootProject.file(if (fdroidBuild) "build/fdroid/jniLibs" else "app/src/main/jniLibs")

android {
    if (fdroidBuild) ndkVersion = "28.2.13676358"
    namespace = "com.nekospeak.tts.nativebridge"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 26
        // Match the existing shipping APK split targets; keep the prebuilt x86 inputs unchanged.
        externalNativeBuild.cmake.abiFilters += if (fdroidBuild) setOf("arm64-v8a") else setOf("arm64-v8a", "armeabi-v7a")
        externalNativeBuild.cmake.arguments += "-DNEKO_JNI_INPUT=${jniInput.absolutePath}"
        if (fdroidBuild) externalNativeBuild.cmake.arguments += "-DNEKO_REQUIRE_SOURCE_INPUTS=ON"
    }
    // Keep the vendored source and verified binaries in place for the standalone build scripts.
    externalNativeBuild.cmake.path = rootProject.file("app/src/main/cpp/CMakeLists.txt")
    sourceSets["main"].jniLibs.setSrcDirs(listOf(jniInput))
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
