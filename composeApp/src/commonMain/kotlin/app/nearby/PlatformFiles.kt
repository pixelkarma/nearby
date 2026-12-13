package app.nearby

import androidx.compose.runtime.Composable

@Composable
expect fun ChooseFileButton(onSelected: (LocalFile) -> Unit)

@Composable
expect fun AcceptFileButton(offer: FileOffer, onTarget: (IncomingFileTarget) -> Unit)

internal expect val receivedFileActionLabel: String
