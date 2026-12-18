plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

val nearbyVersion = rootProject.extra["nearbyVersion"] as String
val nearbyRepository = rootProject.extra["nearbyRepository"] as String
val versionParts = nearbyVersion.split(".").map(String::toInt)
require(versionParts.size == 3 && versionParts.all { it in 0..999 }) {
    "nearbyVersion must use MAJOR.MINOR.PATCH (each part 0–999)"
}
val androidVersionCode = versionParts[0] * 1_000_000 + versionParts[1] * 1_000 + versionParts[2]

tasks.withType<ProcessResources>().configureEach {
    // The replacement values are otherwise invisible to Gradle's task cache.
    // Without these inputs, a package built for a new release can keep the
    // previous version in nearby.properties and report that release forever.
    inputs.property("nearbyVersion", nearbyVersion)
    inputs.property("nearbyRepository", nearbyRepository)
    filesMatching("nearby.properties") {
        expand("nearbyVersion" to nearbyVersion, "nearbyRepository" to nearbyRepository)
    }
}

kotlin {
    androidTarget()
    jvm("desktop")

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
            }
        }
        val commonTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
        val androidMain by getting {
            dependencies {
                implementation("androidx.activity:activity-compose:1.10.1")
                implementation("androidx.core:core:1.15.0")
            }
        }
        val desktopMain by getting {
            dependencies { implementation(compose.desktop.currentOs) }
        }
    }
}

android {
    namespace = "com.pixelkarma.nearby"
    compileSdk = 35

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.pixelkarma.nearby"
        minSdk = 26
        targetSdk = 35
        versionCode = androidVersionCode
        versionName = nearbyVersion
        buildConfigField("String", "GITHUB_REPOSITORY", "\"$nearbyRepository\"")
    }

    buildFeatures { buildConfig = true }
}

compose.desktop {
    application {
        mainClass = "com.pixelkarma.nearby.MainKt"
        nativeDistributions {
            packageName = "Nearby"
            packageVersion = "1.0.0"
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg)
            macOS {
                bundleID = "com.pixelkarma.nearby"
                iconFile.set(project.file("src/desktopMain/resources/nearby.icns"))
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>Nearby uses your local network to find nearby devices and transfer files and messages.</string>
                    """.trimIndent()
                }
            }
        }
    }
}

