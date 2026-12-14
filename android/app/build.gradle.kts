import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val liteRtVersion = "1.4.2"

android {
    namespace = "com.suncheck.edge"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.suncheck.edge"
        minSdk = 24
        targetSdk = 35
        versionCode = 9
        versionName = "5.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "LITERT_VERSION", "\"$liteRtVersion\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
}

kotlin.compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.google.ai.edge.litert:litert:$liteRtVersion")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

val checkResearchAssets by tasks.registering {
    val assetDir = layout.projectDirectory.dir("src/main/assets/suncheck")
    val required = listOf("solar_int8.tflite", "solar_fp32.tflite", "model_meta.json",
        "golden_vectors.json", "replay.csv", "metrics.json", "comparison.json", "solar_qat.tflite")
    doLast {
        val voltage = groovy.json.JsonSlurper().parse(assetDir.file("voltage.json").asFile) as Map<*, *>
        val voltageHash = MessageDigest.getInstance("SHA-256").digest(assetDir.file("voltage_int8.tflite").asFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        check(voltageHash == voltage["sha256"]) { "Run ml/voltage.py to regenerate the panel voltage model." }
        val light = groovy.json.JsonSlurper().parse(assetDir.file("light.json").asFile) as Map<*, *>
        val lightHash = MessageDigest.getInstance("SHA-256").digest(assetDir.file("light_int8.tflite").asFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        check(lightHash == light["sha256"]) { "Run SunCheck_TinyML.ipynb to regenerate the light model." }
        val missing = required.filterNot { assetDir.file(it).asFile.isFile }
        check(missing.isEmpty()) { "Generate the real SunCheck assets with ml/generate_demo_assets.py. Missing: $missing" }
        val metadata = groovy.json.JsonSlurper().parse(assetDir.file("model_meta.json").asFile) as Map<*, *>
        check(metadata["provenance"] == "KAGGLE_PLANT_1")
        val hashes = metadata["asset_hashes"] as Map<*, *>
        for (name in required - "model_meta.json") {
            val bytes = assetDir.file(name).asFile.readBytes()
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            check(hash == hashes[name]) { "SunCheck asset failed verification: $name" }
        }
    }
}

tasks.named("preBuild") { dependsOn(checkResearchAssets) }
