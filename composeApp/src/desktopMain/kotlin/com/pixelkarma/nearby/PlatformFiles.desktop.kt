package com.pixelkarma.nearby

import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File
import java.net.URI
import java.util.prefs.Preferences
import javax.swing.JFileChooser

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal actual fun Modifier.fileDropTarget(onFile: (LocalFile) -> Unit): Modifier {
    val reportError = LocalFileError.current
    val send by rememberUpdatedState<(File) -> Unit>({ onFile(it.asLocalFile(reportError)) })
    var hovering by remember { mutableStateOf(false) }
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { hovering = true }
            override fun onExited(event: DragAndDropEvent) { hovering = false }
            override fun onEnded(event: DragAndDropEvent) { hovering = false }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val data = event.dragData() as? DragData.FilesList ?: return false
                val files = data.readFiles().mapNotNull { uri ->
                    runCatching { File(URI(uri)) }.getOrNull()?.takeIf { it.isFile && it.canRead() }
                }
                files.forEach(send)
                return files.isNotEmpty()
            }
        }
    }
    val highlight = if (hovering) {
        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
    } else Modifier
    return then(highlight).dragAndDropTarget(
        shouldStartDragAndDrop = { it.dragData() is DragData.FilesList },
        target = target,
    )
}

@Composable
actual fun ChooseFileButton(onSelected: (LocalFile) -> Unit) {
    // Keep the saved picker folder across the package rename.
    val preferences = remember { Preferences.userRoot().node("/app/nearby") }
    val reportError = LocalFileError.current
    Button(onClick = {
        val lastFolder = preferences.get("attachment_folder", "")?.let(::File)?.takeIf(File::isDirectory)
        chooseDesktopFile("Choose file", directory = lastFolder)?.let { file ->
            file.parentFile?.let { preferences.put("attachment_folder", it.absolutePath) }
            onSelected(file.asLocalFile(reportError))
        }
    }, modifier = Modifier.semantics { contentDescription = "Choose file" }) { Text("📎") }
}

private fun File.asLocalFile(reportError: (String) -> Unit): LocalFile = LocalFile(
    name = name,
    size = length(),
    open = { runFileAction(reportError) { Desktop.getDesktop().open(this) } },
    locate = { runFileAction(reportError) { openInFileManager(this) } },
) { writer ->
    inputStream().buffered().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            writer.write(buffer, count)
        }
    }
}

@Composable
actual fun AcceptFileButton(offer: FileOffer, onTarget: (IncomingFileTarget) -> Unit) {
    val reportError = LocalFileError.current
    Button(onClick = {
        val file = chooseDesktopFile("Save received file", suggestedName = offer.fileName) ?: return@Button
        runFileAction(reportError) {
            val output = file.outputStream().buffered()
            onTarget(IncomingFileTarget(
                writer = ChunkWriter { bytes, count -> output.write(bytes, 0, count) },
                close = { output.close() },
                open = { runFileAction(reportError) { Desktop.getDesktop().open(file) } },
                locate = { runFileAction(reportError) { openInFileManager(file) } },
            ))
        }
    }) { Text("Accept") }
}

private fun chooseDesktopFile(title: String, directory: File? = null, suggestedName: String? = null): File? {
    val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
    if (System.getProperty("os.name").startsWith("Mac")) {
        val mode = if (suggestedName == null) FileDialog.LOAD else FileDialog.SAVE
        val dialog = FileDialog(owner as? Frame, title, mode)
        try {
            dialog.directory = directory?.absolutePath
            dialog.file = suggestedName
            dialog.isVisible = true
            return dialog.files.firstOrNull()
        } finally {
            dialog.dispose()
        }
    }

    val chooser = JFileChooser(directory).apply {
        dialogTitle = title
        if (suggestedName != null) selectedFile = File(suggestedName)
    }
    val result = if (suggestedName == null) chooser.showOpenDialog(owner) else chooser.showSaveDialog(owner)
    return chooser.selectedFile.takeIf { result == JFileChooser.APPROVE_OPTION }
}

private fun openInFileManager(file: File) {
    val os = System.getProperty("os.name").lowercase()
    val command = when {
        os.contains("mac") -> listOf("open", "-R", file.absolutePath)
        os.contains("win") -> listOf("explorer.exe", "/select,${file.absolutePath}")
        else -> listOf("xdg-open", file.parentFile?.absolutePath ?: file.absolutePath)
    }
    runCatching { ProcessBuilder(command).start() }
        .onFailure { Desktop.getDesktop().open(file.parentFile ?: file) }
}


private fun runFileAction(reportError: (String) -> Unit, action: () -> Unit) {
    runCatching(action).onFailure {
        reportError(it.message ?: "Could not access this file")
    }
}
