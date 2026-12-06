import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("jacoco")
}

val fdroidBuild = providers.gradleProperty("fdroidBuild").orNull == "true"

android {
    if (fdroidBuild) ndkVersion = "28.2.13676358"
    namespace = "com.nekospeak.tts"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.nekospeak.tts"
        if (fdroidBuild) ndk.abiFilters += "arm64-v8a"
        minSdk = 26
        targetSdk = 35
        versionCode = 26
        versionName = "1.5.9"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

    }

    splits {
        abi {
            isEnable = !fdroidBuild
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true // Also generate a universal APK
        }
    }

    // :native builds the JNI bridges and packages the existing prebuilt binaries.
    sourceSets["main"].jniLibs.setSrcDirs(emptyList<String>())
    if (fdroidBuild) {
        val freeAssets = layout.buildDirectory.dir("generated/fdroidAssets")
        val prepare = tasks.register<Sync>("prepareFdroidAssets") {
            into(freeAssets)
            from("src/main/assets") {
                include("paradee/config.json", "paradee/onnx/paradee_int8.onnx", "licenses/paradee/**")
                include("misaki/data/us_gold.json", "misaki/data/us_silver.json",
                        "misaki/data/gb_gold.json", "misaki/data/gb_silver.json")
            }
            from(rootProject.file("build/fdroid/assets")) {
                include("espeak-ng-data/**", "open_jtalk_dic/**", "licenses/**")
            }
            from("src/fdroid/assets")
        }
        sourceSets["main"].assets.setSrcDirs(listOf(freeAssets))
        tasks.named("preBuild").configure { dependsOn(prepare) }
        for (name in listOf("debug", "release")) {
            sourceSets[name].manifest.srcFile("src/fdroid/AndroidManifest.xml")
        }
    }
    // Matcha is an unregistered experiment; its LiteRT API requires Play AI Delivery.
    if (!fdroidBuild) {
        for (name in listOf("main", "test", "androidTest")) {
            sourceSets[name].kotlin.srcDir("src/withLiteRt/$name/kotlin")
        }
    }

    signingConfigs {
        if (!fdroidBuild) create("release") {
            val privateProperties = Properties().apply {
                rootProject.file(".gradle/nekospeak-signing.properties").takeIf { it.isFile }
                    ?.inputStream()?.use { load(it) }
            }
            fun credential(key: String, env: String) = providers.environmentVariable(env).orNull ?: privateProperties.getProperty(key)
            val keystoreFile = file(providers.environmentVariable("NEKOSPEAK_KEYSTORE").orElse("release.keystore").get())
            if (keystoreFile.isFile) {
                storeFile = keystoreFile
                storePassword = credential("storePassword", "NEKOSPEAK_STORE_PASSWORD")
                keyAlias = credential("keyAlias", "NEKOSPEAK_KEY_ALIAS")
                keyPassword = credential("keyPassword", "NEKOSPEAK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Opt-in USB verification never overwrites the user’s active development TTS engine.
            applicationIdSuffix = if (providers.gradleProperty("handsetQa").orNull == "true") ".handsetqa" else ".dev"
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }

        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (fdroidBuild) proguardFiles("src/fdroid/proguard-rules.pro")
            if (!fdroidBuild && signingConfigs.getByName("release").storeFile?.isFile == true) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // The signed Reverb PIE is launched from the read-only native library directory.
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

if (!fdroidBuild) apply(from = "src/withLiteRt/dependency.gradle.kts")

dependencies {
    implementation(project(":core"))
    implementation(project(":g2p"))
    implementation(project(":audio"))
    implementation(project(":data"))
    implementation(project(":native"))

    // ONNX Runtime Android
    implementation(project(":runtime-onnx"))
    implementation(project(":engines"))
    implementation(project(":service"))

    // AndroidX Core
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.appcompat)

    // Keep Compose UI, Material and test artifacts on the same BOM.
    implementation(platform(libs.compose.bom))
    androidTestImplementation(platform(libs.compose.bom))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.navigation.compose)

    // Material Design
    implementation(libs.material)

    // Coroutines
    implementation(libs.coroutines.android)

    // JSON
    implementation(libs.gson)

    // JTransforms FFT library for GTCRN denoising STFT/iSTFT
    implementation(libs.jtransforms)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.espresso)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Open JTalk dictionary pre-compilation task
tasks.register("compileOpenJtalkDict") {
    group = "assets"
    description = "Pre-compile MeCab dictionary to binary format for faster loading on Android"

    doLast {
        val dictDir = file("src/main/assets/open_jtalk_dic")

        // Check if already compiled
        if (dictDir.exists() && File(dictDir, "sys.dic").exists() && File(dictDir, "matrix.bin").exists()) {
            println("Dictionary already compiled at: ${dictDir.absolutePath}")
            return@doLast
        }

        // Create output directory
        dictDir.mkdirs()

        // For now, document that precompiled files should be provided
        // The actual compilation requires mecab-dict-index on build server
        println("═══════════════════════════════════════════════════════════")
        println("NOTE: Open JTalk dictionary needs to be pre-compiled")
        println("═══════════════════════════════════════════════════════════")
        println("")
        println("Required files in: ${dictDir.absolutePath}")
        println("  - sys.dic (system dictionary)")
        println("  - matrix.bin (connection cost matrix)")
        println("  - char.bin (character categories)")
        println("  - unk.dic (unknown word dictionary)")
        println("")
        println("OPTIONS:")
        println("")
        println("1. Run on build server with MeCab installed:")
        println("   scripts/compile_openjtalk_dict.sh")
        println("")
        println("2. Copy precompiled files:")
        println("   cp precompiled/open_jtalk_dic/* ${dictDir.absolutePath}/")
        println("")
        println("3. Manual compilation:")
        println("   mecab-dict-index -d src/main/assets/open_jtalk-1.11/mecab-naist-jdic \\")
        println("                    -o ${dictDir.absolutePath} \\")
        println("                    -f utf-8 -t utf-8")
        println("")
        println("FALLBACK: App will extract CSV dictionary at runtime (slower)")
        println("═══════════════════════════════════════════════════════════")
    }
}

// JaCoCo test coverage report task
// TEST-04: Coverage metrics for G2P and TTS engine validation
tasks.register("testCoverageReport", JacocoReport::class) {
    group = "verification"
    description = "Generates code coverage report for unit and instrumented tests"

    dependsOn("testDebugUnitTest", "connectedDebugAndroidTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
        html.outputLocation.set(file("$buildDir/reports/coverage"))
    }

    sourceDirectories.setFrom(files("src/main/java"))
    classDirectories.setFrom(
        fileTree("$buildDir/intermediates/classes/debug") {
            exclude(
                "**/R.class",
                "**/R\$*.class",
                "**/BuildConfig.*",
                "**/BuildConfig\$*.*",
            )
        },
    )
    executionData.setFrom(
        fileTree(buildDir) {
            include("**/*.exec", "**/*.ec")
        },
    )

    doLast {
        println("═══════════════════════════════════════════════════════════")
        println("JaCoCo Coverage Report Generated")
        println("═══════════════════════════════════════════════════════════")
        println("")
        println("Open in browser: file://${file("$buildDir/reports/coverage/index.html")}")
        println("")
        println("XML report (CI integration): $buildDir/reports/jacoco/testCoverageReport/testCoverageReport.xml")
        println("═══════════════════════════════════════════════════════════")
    }
}

// Ensure coverage generates after connected tests complete
tasks.configureEach {
    if (name == "connectedDebugAndroidTest") {
        finalizedBy("testCoverageReport")
    }
}

// Alternative task name matching the RESEARCH.md pattern
tasks.register("testCoverage", JacocoReport::class) {
    group = "verification"
    description = "Alias for testCoverageReport - generates coverage metrics"

    dependsOn("testDebugUnitTest")
    dependsOn("connectedDebugAndroidTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
        html.outputLocation.set(file("$buildDir/reports/coverage"))
    }

    sourceDirectories.setFrom(files("src/main/java"))
    classDirectories.setFrom(
        fileTree("$buildDir/intermediates/classes/debug") {
            exclude(
                "**/R.class",
                "**/R\$*.class",
                "**/BuildConfig.*",
            )
        },
    )
    executionData.setFrom(
        fileTree(buildDir) {
            include("**/*.exec", "**/*.ec")
        },
    )

    doLast {
        println("Coverage report: file://${file("$buildDir/reports/coverage/index.html")}")
    }
}
