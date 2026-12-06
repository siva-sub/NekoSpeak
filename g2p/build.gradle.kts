plugins { kotlin("jvm") }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Run the same checked-in corpora as the Android-backed parity suite. No runtime assets are copied.
sourceSets.test { resources.srcDir(rootProject.file("app/src/test/resources")) }
tasks.test { workingDir(rootProject.file("app")) }

dependencies {
    implementation(libs.gson)
    implementation(libs.coroutines.core)
    testImplementation(libs.junit)
}
