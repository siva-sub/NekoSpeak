plugins {
    id("com.android.library")
}

android {
    namespace = "com.nekospeak.tts.engines"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isReturnDefaultValues = true
    // Existing parity corpora and Android assets are shared, not copied into the runtime library.
    sourceSets["test"].resources.srcDir(rootProject.file("app/src/test/resources"))
    testOptions.unitTests.all { it.workingDir(rootProject.file("app")) }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(project(":audio"))
    implementation(project(":g2p"))
    implementation(project(":data"))
    implementation(project(":native"))
    implementation(project(":runtime-onnx"))
    implementation(libs.gson)
    implementation(libs.coroutines.android)
    implementation(libs.jtransforms)
    testImplementation(libs.junit)
}