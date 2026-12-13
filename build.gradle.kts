plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    id("org.jetbrains.compose") version "1.8.2" apply false
}

val nearbyVersion = providers.gradleProperty("nearbyVersion")
    .orElse(providers.fileContents(layout.projectDirectory.file("VERSION")).asText.map(String::trim))
    .get()
val nearbyRepository = providers.gradleProperty("nearbyRepository")
    .orElse("pixelkarma/nearby")
    .get()

extra["nearbyVersion"] = nearbyVersion
extra["nearbyRepository"] = nearbyRepository

