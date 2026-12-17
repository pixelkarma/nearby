package app.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboardManager
import kotlinx.coroutines.launch

@Composable
internal expect fun SettingsBackHandler(enabled: Boolean, onBack: () -> Unit)

@Composable
internal expect fun KeepScreenOnSetting(visible: Boolean)

private enum class MainTab { People, Transfers, Settings }

@Composable
fun NearbyApp() {
    NearbyTheme {
        val clipboard = LocalClipboardManager.current
        val localMachineName = remember { machineName() }
        val store = remember { NearbyStore(displayNameOrMachineName("", localMachineName)) }
        val scope = rememberCoroutineScope()
        val transport = remember {
            createNearbyTransport(object : NearbyCallbacks {
                override fun onPeers(peers: List<Peer>) {
                    scope.launch { store.updatePeers(peers) }
                }

                override fun onMessage(peer: Peer, text: String) {
                    scope.launch {
                        store.addPeer(peer)
                        store.receiveMessage(peer.id, text)
                    }
                }

                override fun onFileOffer(offer: FileOffer) {
                    scope.launch {
                        store.addPeer(Peer(offer.peerId, offer.peerName, offer.address, offer.port))
                        store.addOffer(offer)
                    }
                }

                override fun onTransfer(progress: TransferProgress) {
                    scope.launch { store.setTransfer(progress) }
                }

                override fun onError(message: String) {
                    scope.launch { store.setNotice(message) }
                }
            })
        }
        var tab by remember { mutableStateOf(MainTab.People) }
        var grid by remember { mutableStateOf(true) }
        val showSettings = tab == MainTab.Settings
        var isBroadcasting by remember { mutableStateOf(true) }
        var draftName by remember { mutableStateOf("") }
        val closeSettings = {
            store.setDisplayName(displayNameOrMachineName(draftName, localMachineName))
            tab = MainTab.People
        }
        SettingsBackHandler(enabled = showSettings, onBack = closeSettings)

        var draftMessage by remember { mutableStateOf("") }
        val state = store.state
        val peer = state.selectedPeer
        val chatMessages = peer?.let { state.messagesFor(it.id) }.orEmpty()
        val chatOffers = peer?.let { selected -> state.offers.filter { it.peerId == selected.id } }.orEmpty()
        val chatTransfers = peer?.let { selected -> state.transfers.filter { it.peerId == selected.id } }.orEmpty()
        val chatListState = rememberLazyListState()
        val acceptFile: (FileOffer, IncomingFileTarget) -> Unit = { offer, target ->
            store.removeOffer(offer.id)
            transport.acceptFile(offer.id, target)
        }
        val declineFile: (FileOffer) -> Unit = { offer ->
            transport.declineFile(offer.id)
            store.removeOffer(offer.id)
        }
        val offerContent: @Composable (FileOffer) -> Unit = { offer ->
            FileOfferRow(offer, { acceptFile(offer, it) }, { declineFile(offer) })
        }

        LaunchedEffect(transport, state.displayName, isBroadcasting) {
            runCatching {
                transport.start(state.displayName)
                transport.setBroadcasting(isBroadcasting)
            }
                .onFailure { store.setNotice("Could not start local network access") }
        }
        DisposableEffect(transport) { onDispose { transport.stop() } }
        LaunchedEffect(peer?.id, chatMessages.size, chatOffers.size, chatTransfers.size) {
            val itemCount = chatMessages.size + chatOffers.size + chatTransfers.size
            if (peer != null && itemCount > 0) {
                chatListState.animateScrollToItem(itemCount - 1)
            }
        }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .padding(20.dp),
            ) {
                if (peer == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showSettings) {
                            IconButton(
                                onClick = closeSettings,
                                modifier = Modifier.semantics { contentDescription = "Back" },
                            ) { Text("‹", style = MaterialTheme.typography.headlineMedium) }
                        }
                        Text("Nearby", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.size(12.dp))
                        Text(
                            state.displayName,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.size(12.dp))
                        Switch(
                            checked = isBroadcasting,
                            onCheckedChange = { isBroadcasting = it },
                            modifier = Modifier.semantics { contentDescription = "Broadcasting" },
                        )
                    }
                    TabRow(selectedTabIndex = tab.ordinal) {
                        MainTab.entries.forEach { destination ->
                            Tab(
                                selected = destination == tab,
                                onClick = {
                                    if (destination != tab) {
                                        if (showSettings) closeSettings()
                                        if (destination == MainTab.Settings) draftName = store.state.displayName
                                        tab = destination
                                    }
                                },
                                text = {
                                    val label = if (destination == MainTab.Transfers && state.offers.isNotEmpty()) {
                                        "Transfers (${state.offers.size})"
                                    } else destination.name
                                    Text(label, maxLines = 1)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.size(12.dp))
                }
                UpdateControl(visible = showSettings)
                if (showSettings) {
                    Spacer(Modifier.size(16.dp))
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it.take(48) },
                        label = { Text("Your name") },
                        singleLine = true,
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                    )
                }
                KeepScreenOnSetting(visible = showSettings)
                if (showSettings) return@Column

                state.notice?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                if (peer == null) {
                    if (tab == MainTab.Transfers) {
                        TransferList(state.transfers, state.offers, offerContent)
                    } else {
                        PeopleList(
                            peers = state.peers,
                            offers = state.offers,
                            offerContent = offerContent,
                            grid = grid,
                            toggleLayout = { grid = !grid },
                            openChat = store::openChat,
                            sendFile = transport::sendFile,
                        )
                    }
                } else {
                    Column(Modifier.fillMaxSize().fileDropTarget { transport.sendFile(peer, it) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { store.closeChat(); draftMessage = "" }) { Text("Back") }
                            Text(peer.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        }
                        LazyColumn(
                            state = chatListState,
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                        ) {
                            items(chatMessages) { message ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (message.sentByMe) Arrangement.End else Arrangement.Start,
                                ) {
                                    Text(
                                        message.text,
                                        Modifier.combinedClickable(
                                            onClick = {},
                                            onLongClickLabel = "Copy message",
                                            onLongClick = { clipboard.setText(AnnotatedString(message.text)) },
                                        ).background(
                                            if (message.sentByMe) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surfaceVariant,
                                            RoundedCornerShape(16.dp),
                                        ).padding(horizontal = 14.dp, vertical = 10.dp),
                                        color = if (message.sentByMe) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            items(chatOffers, key = { "offer:${it.id}" }) { offer ->
                                IncomingFileBubble(
                                    offer = offer,
                                    onAccept = { acceptFile(offer, it) },
                                    onDecline = { declineFile(offer) },
                                )
                            }
                            items(chatTransfers, key = { "transfer:${it.id}" }) { transfer ->
                                ChatTransferBubble(transfer)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draftMessage,
                                onValueChange = { draftMessage = it },
                                placeholder = { Text("Message") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = {
                                    val text = draftMessage.trim()
                                    if (store.addMessage(peer.id, text, true)) {
                                        store.setNotice(null)
                                        transport.sendMessage(peer, text)
                                        draftMessage = ""
                                    }
                                }),
                                modifier = Modifier.weight(1f),
                            )
                            Button(onClick = {
                                val text = draftMessage.trim()
                                if (store.addMessage(peer.id, text, true)) {
                                    store.setNotice(null)
                                    transport.sendMessage(peer, text)
                                    draftMessage = ""
                                }
                            }, enabled = draftMessage.isNotBlank()) { Text("Send") }
                            ChooseFileButton { file -> transport.sendFile(peer, file) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeopleList(
    peers: List<Peer>,
    offers: List<FileOffer>,
    offerContent: @Composable (FileOffer) -> Unit,
    grid: Boolean,
    toggleLayout: () -> Unit,
    openChat: (String) -> Unit,
    sendFile: (Peer, LocalFile) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            IconButton(
                onClick = toggleLayout,
                modifier = Modifier.semantics {
                    contentDescription = if (grid) "Switch to list view" else "Switch to grid view"
                },
            ) { Text(if (grid) "☷" else "▦", style = MaterialTheme.typography.headlineSmall) }
        }
        if (peers.isEmpty() && offers.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No one nearby wants you to see them...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(132.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(offers, key = { "offer:${it.id}" }, span = { GridItemSpan(maxLineSpan) }) {
                    offerContent(it)
                }
                items(peers, key = { "peer:${it.id}" }) { peer ->
                    PersonTile(peer, true, { openChat(peer.id) }, { sendFile(peer, it) })
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(offers, key = { "offer:${it.id}" }) { offerContent(it) }
                items(peers, key = { "peer:${it.id}" }) { peer ->
                    PersonTile(peer, false, { openChat(peer.id) }, { sendFile(peer, it) })
                }
            }
        }
    }
}

@Composable
private fun PersonTile(peer: Peer, grid: Boolean, onClick: () -> Unit, onFile: (LocalFile) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier.fillMaxWidth()
            .then(if (grid) Modifier.aspectRatio(1f) else Modifier)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .fileDropTarget(onFile)
            .clickable(onClick = onClick)
            .padding(16.dp),
        contentAlignment = if (grid) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            peer.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            textAlign = if (grid) TextAlign.Center else TextAlign.Start,
            maxLines = if (grid) 3 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FileOfferRow(offer: FileOffer, onAccept: (IncomingFileTarget) -> Unit, onDecline: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("${offer.peerName} sent ${offer.fileName}", fontWeight = FontWeight.Medium)
        Text(formatBytes(offer.size), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AcceptFileButton(offer, onAccept)
            TextButton(onClick = onDecline) { Text("Decline") }
        }
    }
}

@Composable
private fun IncomingFileBubble(
    offer: FileOffer,
    onAccept: (IncomingFileTarget) -> Unit,
    onDecline: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp)) {
            Column(
                Modifier.widthIn(max = 280.dp).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(offer.fileName, style = MaterialTheme.typography.titleSmall)
                Text("${offer.peerName} · ${formatBytes(offer.size)}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AcceptFileButton(offer, onAccept)
                    TextButton(onClick = onDecline) { Text("Decline") }
                }
            }
        }
    }
}

@Composable
private fun ChatTransferBubble(transfer: TransferProgress) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (transfer.incoming) Arrangement.Start else Arrangement.End,
    ) {
        Surface(
            color = if (transfer.incoming) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(
                Modifier.widthIn(max = 280.dp).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(transfer.fileName, style = MaterialTheme.typography.titleSmall)
                when {
                    transfer.error != null -> Text(
                        transfer.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    transfer.complete -> {
                        Text(
                            if (transfer.incoming) formatBytes(transfer.total) else "Sent",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TransferFileActions(transfer)
                    }
                    else -> {
                        LinearProgressIndicator(
                            progress = { transferProgress(transfer) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surface,
                        )
                        Text(
                            "${transferStatus(transfer)} · ${percent(transfer)}%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferList(
    transfers: List<TransferProgress>,
    offers: List<FileOffer>,
    offerContent: @Composable (FileOffer) -> Unit,
) {
    if (transfers.isEmpty() && offers.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No transfers yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(offers, key = { "offer:${it.id}" }) { offerContent(it) }
        items(transfers.asReversed(), key = { "transfer:${it.id}" }) { transfer ->
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(transfer.fileName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${if (transfer.incoming) "From" else "To"} ${transfer.peerName} · ${transferStatus(transfer)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(
                            progress = { transferProgress(transfer) },
                            modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                        )
                        Text("${percent(transfer)}%", style = MaterialTheme.typography.bodySmall)
                    }
                    if (transfer.complete) TransferFileActions(transfer)
                }
            }
        }
    }
}

@Composable
private fun TransferFileActions(transfer: TransferProgress) {
    if (transfer.open == null && transfer.locate == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        transfer.open?.let { TextButton(onClick = it) { Text("Open") } }
        transfer.locate?.let { TextButton(onClick = it) { Text("Show in file browser") } }
    }
}

private fun transferStatus(transfer: TransferProgress): String = when {
    transfer.error != null -> transfer.error
    transfer.complete -> if (transfer.incoming) "Received" else "Sent"
    transfer.awaitingAcceptance -> "Waiting for acceptance"
    transfer.incoming -> "Receiving"
    else -> "Sending"
}

private fun percent(transfer: TransferProgress): Int =
    (transferProgress(transfer) * 100).toInt()

private fun formatBytes(size: Long): String = when {
    size >= 1_000_000_000 -> "${size / 1_000_000_000} GB"
    size >= 1_000_000 -> "${size / 1_000_000} MB"
    size >= 1_000 -> "${size / 1_000} KB"
    else -> "$size B"
}
