package app.nearby

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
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
actual fun ChooseFileButton(onSelected: (LocalFile) -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching { selectedFile(context, uri) }
                .onSuccess(onSelected)
                .onFailure { Toast.makeText(context, "Could not read this file", Toast.LENGTH_SHORT).show() }
        }
    }
    Button(
        onClick = { launcher.launch("*/*") },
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
                locate = {
                    context.startActivity(
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri),
                    )
                },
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
    return LocalFile(name, size) { writer ->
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

