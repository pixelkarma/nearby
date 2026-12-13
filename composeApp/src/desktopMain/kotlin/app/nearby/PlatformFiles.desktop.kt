package app.nearby

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import javax.swing.JFileChooser

@Composable
actual fun ChooseFileButton(onSelected: (LocalFile) -> Unit) {
    Button(onClick = {
        val chooser = JFileChooser()
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            val file = chooser.selectedFile
            onSelected(LocalFile(file.name, file.length()) { writer ->
                file.inputStream().buffered().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        writer.write(buffer, count)
                    }
                }
            })
        }
    }) { Text("Choose file") }
}

@Composable
actual fun AcceptFileButton(offer: FileOffer, onTarget: (IncomingFileTarget) -> Unit) {
    Button(onClick = {
        val chooser = JFileChooser().apply {
            dialogTitle = "Save received file"
            selectedFile = java.io.File(offer.fileName)
            fileSelectionMode = JFileChooser.FILES_ONLY
        }
        if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
            val output = chooser.selectedFile.outputStream().buffered()
            onTarget(IncomingFileTarget(
                writer = ChunkWriter { bytes, count -> output.write(bytes, 0, count) },
                close = { output.close() },
            ))
        }
    }) { Text("Accept") }
}

