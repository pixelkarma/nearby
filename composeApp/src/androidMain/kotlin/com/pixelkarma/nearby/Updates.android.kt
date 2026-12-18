package com.pixelkarma.nearby

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Composable
actual fun UpdateControl(visible: Boolean) {
    val context = LocalContext.current
    var permissionResult by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val requestInstallPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permissionResult?.complete(context.packageManager.canRequestPackageInstalls())
    }
    UpdateButton(visible, BuildConfig.GITHUB_REPOSITORY, BuildConfig.VERSION_NAME, "android") { asset, digest ->
        if (!context.packageManager.canRequestPackageInstalls()) {
            val result = CompletableDeferred<Boolean>()
            permissionResult = result
            try {
                requestInstallPermission.launch(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                )
                if (!result.await()) return@UpdateButton
            } finally {
                permissionResult = null
            }
        }

        val apk = File(File(context.cacheDir, "updates"), asset.name)
        downloadVerifiedAsset(asset.url, digest, apk.absolutePath)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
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
