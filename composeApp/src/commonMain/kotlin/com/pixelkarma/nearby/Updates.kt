package com.pixelkarma.nearby

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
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

@Composable
internal fun UpdateButton(
    visible: Boolean,
    repository: String,
    currentVersion: String,
    platform: String,
    install: suspend (ReleaseAsset, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var upToDate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    if (!visible) return

    val available = release
    val downloading = busy && available != null
    val label = when {
        busy -> "Checking for updates…"
        failed && available != null -> "Couldn't update · Retry"
        failed -> "Couldn't check for updates · Retry"
        available != null -> "Update to ${available.tag.removePrefix("v")}"
        upToDate -> "Up to date"
        else -> "Check for updates"
    }
    Button(
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        enabled = !busy,
        onClick = {
            busy = true
            failed = false
            scope.launch {
                try {
                    if (available == null) {
                        require(repository.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")))
                        val latest = parseReleaseInfo(fetchLatestReleaseJson(repository))
                        release = latest.takeIf { isNewerVersion(it.tag, currentVersion) }
                        upToDate = release == null
                    } else {
                        val asset = checkNotNull(releaseAsset(available, platform))
                        val digest = checkNotNull(asset.digest)
                        require(digest.startsWith("sha256:"))
                        install(asset, digest)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        },
    ) {
        if (downloading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).semantics { contentDescription = "Updating" },
                color = ButtonDefaults.buttonColors().disabledContentColor,
                strokeWidth = 2.dp,
            )
        } else {
            Text(label)
        }
    }
}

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
