package app.nearby

import androidx.compose.runtime.Composable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ReleaseAsset(val name: String, val url: String, val digest: String?)

data class ReleaseInfo(
    val tag: String,
    val url: String,
    val notes: String,
    val assets: List<ReleaseAsset>,
)

expect suspend fun fetchLatestReleaseJson(repository: String): String
expect suspend fun downloadVerifiedAsset(url: String, digest: String, destination: String)

@Composable
expect fun UpdateControl(visible: Boolean)

fun parseReleaseInfo(json: String): ReleaseInfo {
    val root = Json.parseToJsonElement(json).jsonObject
    val assets = root["assets"]?.jsonArray.orEmpty().map { element ->
        val asset = element.jsonObject
        ReleaseAsset(
            name = asset["name"]?.jsonPrimitive?.content.orEmpty(),
            url = asset["browser_download_url"]?.jsonPrimitive?.content.orEmpty(),
            digest = asset["digest"]?.jsonPrimitive?.content,
        )
    }
    return ReleaseInfo(
        tag = root["tag_name"]?.jsonPrimitive?.content.orEmpty(),
        url = root["html_url"]?.jsonPrimitive?.content.orEmpty(),
        notes = root["body"]?.jsonPrimitive?.content.orEmpty(),
        assets = assets,
    )
}

fun isNewerVersion(candidate: String, installed: String): Boolean {
    val left = versionParts(candidate) ?: return false
    val right = versionParts(installed) ?: return false
    for (index in 0 until maxOf(left.size, right.size)) {
        val a = left.getOrElse(index) { 0 }
        val b = right.getOrElse(index) { 0 }
        if (a != b) return a > b
    }
    return false
}

fun releaseAsset(release: ReleaseInfo, platform: String): ReleaseAsset? {
    val version = release.tag.removePrefix("v")
    val expected = "Nearby-$platform-v$version.${if (platform == "android") "apk" else "dmg"}"
    return release.assets.firstOrNull { it.name == expected }
}

private fun versionParts(value: String): List<Int>? {
    val clean = value.removePrefix("v")
    val components = clean.split('.')
    if (components.size != 3) return null
    return components.map { it.toIntOrNull()?.takeIf { part -> part >= 0 } ?: return null }
}
