plugins {
    id("com.android.library")
}

val fdroidBuild = providers.gradleProperty("fdroidBuild").orNull == "true"

android {
    namespace = "com.nekospeak.tts.data"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 26
        buildConfigField("boolean", "FDROID_BUILD", fdroidBuild.toString())
    }
    buildFeatures.buildConfig = true
    if (fdroidBuild) sourceSets["main"].assets.setSrcDirs(emptyList<String>())
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isReturnDefaultValues = true
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(libs.gson)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}
