package com.pixelkarma.nearby

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.io.OutputStream

@Composable
internal actual fun Modifier.fileDropTarget(onFile: (LocalFile) -> Unit): Modifier = this

@Composable
actual fun ChooseFileButton(onSelected: (LocalFile) -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("nearby_settings", Context.MODE_PRIVATE)
    }
    val contract = remember(preferences) {
        object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent =
                super.createIntent(context, input).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    preferences.getString("attachment_document_uri", null)?.let { previous ->
                        putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(previous))
                    }
                }
        }
    }
    val launcher = rememberLauncherForActivityResult(contract) { uri ->
        if (uri != null) {
            runCatching { selectedFile(context, uri) }
                .onSuccess { file ->
                    preferences.edit().putString("attachment_document_uri", uri.toString()).apply()
                    onSelected(file)
                }
                .onFailure { Toast.makeText(context, "Could not read this file", Toast.LENGTH_SHORT).show() }
        }
    }
    Button(
        onClick = { launcher.launch(arrayOf("*/*")) },
        modifier = Modifier.semantics { contentDescription = "Choose file" },
    ) { Text("📎") }
}

@Composable
actual fun AcceptFileButton(offer: FileOffer, onTarget: (IncomingFileTarget) -> Unit) {
    val context = LocalContext.current
    val resolver = remember(context) { context.contentResolver }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            var output: OutputStream? = null
            onTarget(IncomingFileTarget(
                writer = ChunkWriter { bytes, count ->
                    val stream = output ?: resolver.openOutputStream(uri, "w")
                        ?: error("Unable to save the selected file")
                    output = stream
                    stream.write(bytes, 0, count)
                },
                close = { output?.close() },
                open = { openDocument(context, uri, offer.fileName) },
            ))
        }
    }
    Button(onClick = { launcher.launch(offer.fileName) }) { Text("Accept") }
}

private fun selectedFile(context: Context, uri: Uri): LocalFile {
    val resolver = context.contentResolver
    var name = "File"
    var size = -1L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameColumn >= 0) name = cursor.getString(nameColumn) ?: name
            if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
        }
    }
    require(size >= 0) { "File size is unavailable" }
    return LocalFile(name, size, open = { openDocument(context, uri, name) }) { writer ->
        resolver.openInputStream(uri)?.buffered()?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                writer.write(buffer, count)
            }
        } ?: error("Unable to read the selected file")
    }
}


private fun openDocument(context: Context, uri: Uri, name: String) {
    try {
        val extension = name.substringAfterLast('.', "").lowercase()
        val type = context.contentResolver.getType(uri)?.takeUnless { it == "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "Could not access this file", Toast.LENGTH_SHORT).show()
    }
}
