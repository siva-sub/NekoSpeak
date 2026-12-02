plugins {
    id("com.android.library")
}

val fdroidBuild = providers.gradleProperty("fdroidBuild").orNull == "true"

android {
    sourceSets["main"].kotlin.srcDir(if (fdroidBuild) "src/fdroid/java" else "src/withMlKit/java")
    namespace = "com.nekospeak.tts.service"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isReturnDefaultValues = true
    buildFeatures { buildConfig = true }
}

if (!fdroidBuild) apply(from = "src/withMlKit/dependency.gradle.kts")

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":audio"))
    implementation(project(":native"))
    implementation(project(":engines"))
    implementation(project(":runtime-onnx"))
    implementation(libs.androidx.core)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}