package app.nearby

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun ChooseFileButton(onSelected: (LocalFile) -> Unit)

@Composable
expect fun AcceptFileButton(offer: FileOffer, onTarget: (IncomingFileTarget) -> Unit)

@Composable
internal expect fun Modifier.fileDropTarget(onFile: (LocalFile) -> Unit): Modifier
