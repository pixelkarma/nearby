package app.nearby

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.nearby.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Composable
actual fun UpdateControl(visible: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { context.getSharedPreferences("nearby_settings", android.content.Context.MODE_PRIVATE) }
    var autoCheck by remember { mutableStateOf(preferences.getBoolean("auto_check_updates", false)) }
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    suspend fun checkForUpdates() {
        busy = true
        status = "Checking for updates…"
        val result = runCatching {
            val repository = BuildConfig.GITHUB_REPOSITORY
            require(repository.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) { "Updates are not configured" }
            parseReleaseInfo(fetchLatestReleaseJson(repository))
        }
        result.onSuccess { latest ->
            if (isNewerVersion(latest.tag, BuildConfig.VERSION_NAME)) {
                release = latest
                status = "Update ${latest.tag} available"
            } else {
                release = null
                status = "Up to date"
            }
        }.onFailure { status = it.message ?: "Could not check for updates" }
        busy = false
    }

    LaunchedEffect(autoCheck) {
        if (autoCheck) checkForUpdates()
    }

    if (visible) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Auto-check updates", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Switch(
                checked = autoCheck,
                onCheckedChange = { enabled ->
                    autoCheck = enabled
                    preferences.edit().putBoolean("auto_check_updates", enabled).apply()
                },
                enabled = !busy,
            )
        }
        val available = release
        Button(enabled = !busy, onClick = {
            scope.launch {
                if (available == null) {
                    checkForUpdates()
                } else {
                    busy = true
                    status = "Downloading update…"
                    val outcome = runCatching {
                        val asset = releaseAsset(available, "android") ?: error("Android update asset is missing")
                        val digest = asset.digest ?: error("Update checksum is missing")
                        require(digest.startsWith("sha256:")) { "Update checksum format is unsupported" }
                        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
                        val apk = File(folder, asset.name)
                        downloadVerifiedAsset(asset.url, digest, apk.absolutePath)
                        apk
                    }
                    outcome.onSuccess { apk ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                            status = "Allow installs from Nearby in Settings, then tap Update"
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                            )
                        } else {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, "application/vnd.android.package-archive")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(intent)
                            status = "Confirm the update in Android"
                        }
                    }.onFailure { status = it.message ?: "Could not download update" }
                    busy = false
                }
            }
        }) { Text(if (available == null) "Check for updates" else "Update") }
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

actual suspend fun fetchLatestReleaseJson(repository: String): String = withContext(Dispatchers.IO) {
    val connection = URL("https://api.github.com/repos/$repository/releases/latest").openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("X-GitHub-Api-Version", "2026-03-10")
    try {
        if (connection.responseCode !in 200..299) error("GitHub returned ${connection.responseCode}")
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

actual suspend fun downloadVerifiedAsset(url: String, digest: String, destination: String) = withContext(Dispatchers.IO) {
    val expected = digest.removePrefix("sha256:").lowercase()
    require(expected.matches(Regex("[0-9a-f]{64}"))) { "Update checksum is invalid" }
    val outputFile = File(destination)
    outputFile.parentFile?.mkdirs()
    val partial = File(outputFile.parentFile, outputFile.name + ".part")
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 60_000
    connection.instanceFollowRedirects = true
    val hasher = MessageDigest.getInstance("SHA-256")
    try {
        if (connection.responseCode !in 200..299) error("Download returned ${connection.responseCode}")
        connection.inputStream.use { input ->
            FileOutputStream(partial).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    hasher.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        }
        val actual = hasher.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        require(actual == expected) { "Update checksum did not match" }
        if (outputFile.exists()) outputFile.delete()
        check(partial.renameTo(outputFile)) { "Could not save the update" }
    } catch (error: Exception) {
        partial.delete()
        throw error
    } finally {
        connection.disconnect()
    }
}
