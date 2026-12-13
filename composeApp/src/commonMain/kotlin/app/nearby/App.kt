package app.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun NearbyApp() {
    NearbyTheme {
        val localMachineName = remember { machineName() }
        val store = remember { NearbyStore(displayNameOrMachineName("", localMachineName)) }
        val transport = remember {
            createNearbyTransport(object : NearbyCallbacks {
                override fun onPeers(peers: List<Peer>) = store.updatePeers(peers)
                override fun onMessage(peer: Peer, text: String) {
                    store.addPeer(peer)
                    store.receiveMessage(peer.id, text)
                }
                override fun onFileOffer(offer: FileOffer) {
                    store.addPeer(Peer(offer.peerId, offer.peerName, offer.address, offer.port))
                    store.addOffer(offer)
                }
                override fun onTransfer(progress: TransferProgress) = store.setTransfer(progress)
                override fun onError(message: String) = store.setNotice(message)
            })
        }
        var showSettings by remember { mutableStateOf(false) }
        var isBroadcasting by remember { mutableStateOf(true) }
        var draftName by remember { mutableStateOf("") }
        var draftMessage by remember { mutableStateOf("") }
        val state = store.state
        val peer = state.selectedPeer

        LaunchedEffect(transport, state.displayName, isBroadcasting) {
            runCatching {
                transport.start(state.displayName)
                transport.setBroadcasting(isBroadcasting)
            }
                .onFailure { store.setNotice("Could not start local network access") }
        }
        DisposableEffect(transport) { onDispose { transport.stop() } }
        LaunchedEffect(state.transfers) {
            val finished = state.transfers.filter { it.complete || it.error != null }
            if (finished.isNotEmpty()) {
                delay(2500)
                finished.forEach { store.clearTransfer(it.id) }
            }
        }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp)) {
                state.offers.forEach { offer ->
                    FileOfferRow(
                        offer = offer,
                        onAccept = { target ->
                            store.removeOffer(offer.id)
                            transport.acceptFile(offer.id, target.writer) { target.close() }
                        },
                        onDecline = { transport.declineFile(offer.id); store.removeOffer(offer.id) },
                    )
                }
                state.notice?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                if (peer == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (showSettings) "Settings" else "Nearby",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (showSettings) {
                            TextButton(onClick = { showSettings = false }) { Text("Back") }
                        } else {
                            TextButton(
                                onClick = {
                                    draftName = state.displayName
                                    showSettings = true
                                },
                                modifier = Modifier.semantics { contentDescription = "Settings" },
                            ) { Text("⚙", style = MaterialTheme.typography.titleLarge) }
                            Switch(
                                checked = isBroadcasting,
                                onCheckedChange = { isBroadcasting = it },
                                modifier = Modifier.semantics { contentDescription = "Broadcasting" },
                            )
                        }
                    }

                    if (showSettings) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = draftName,
                                onValueChange = { draftName = it.take(48) },
                                label = { Text("Your name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { showSettings = false }) { Text("Cancel") }
                                Button(onClick = {
                                    store.setDisplayName(displayNameOrMachineName(draftName, localMachineName))
                                    showSettings = false
                                }) { Text("Save") }
                            }
                            Spacer(Modifier.size(8.dp))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Your name is", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            Text(state.displayName, style = MaterialTheme.typography.bodyLarge)
                        }
                        Spacer(Modifier.size(12.dp))
                        if (state.transfers.isNotEmpty()) {
                            TransferSummary(state.transfers)
                            Spacer(Modifier.size(12.dp))
                        }
                        if (state.peers.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("No users found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(Modifier.weight(1f)) {
                                items(state.peers, key = Peer::id) { item ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable { store.openChat(item.id) }
                                            .padding(vertical = 16.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { store.closeChat(); draftMessage = "" }) { Text("Back") }
                        Text(peer.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (state.transfers.isNotEmpty()) {
                        Spacer(Modifier.size(8.dp))
                        TransferSummary(state.transfers)
                    }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.messagesFor(peer.id)) { message ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = if (message.sentByMe) Arrangement.End else Arrangement.Start,
                            ) {
                                Text(
                                    message.text,
                                    Modifier.background(
                                        if (message.sentByMe) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(16.dp),
                                    ).padding(horizontal = 14.dp, vertical = 10.dp),
                                    color = if (message.sentByMe) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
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
                        ChooseFileButton { file -> transport.sendFile(peer, file) }
                        Button(onClick = {
                            val text = draftMessage.trim()
                            if (store.addMessage(peer.id, text, true)) {
                                store.setNotice(null)
                                transport.sendMessage(peer, text)
                                draftMessage = ""
                            }
                        }, enabled = draftMessage.isNotBlank()) { Text("Send") }
                    }
                }
                UpdateControl(visible = peer == null && showSettings)
            }
        }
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
private fun TransferSummary(transfers: List<TransferProgress>) {
    var expanded by remember { mutableStateOf(false) }
    val activeCount = transfers.count { !it.complete && it.error == null }
    val progress = aggregateTransferProgress(transfers)

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (activeCount) {
                        0 -> "Transfers"
                        1 -> "1 active transfer"
                        else -> "$activeCount active transfers"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(if (expanded) "⌃" else "⌄", style = MaterialTheme.typography.titleMedium)
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface,
            )
            if (expanded) {
                transfers.forEach { transfer -> TransferDetailRow(transfer) }
            }
        }
    }
}

@Composable
private fun TransferDetailRow(transfer: TransferProgress) {
    val label = when {
        transfer.error != null -> transfer.fileName
        transfer.complete -> "${transfer.fileName} complete"
        else -> "${if (transfer.incoming) "Receiving" else "Sending"} ${transfer.fileName}"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        if (transfer.error != null) {
            Text(transfer.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        } else if (!transfer.complete) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { transferProgress(transfer) },
                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
                Text("${percent(transfer)}%", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun percent(transfer: TransferProgress): Int =
    (transferProgress(transfer) * 100).toInt()

private fun formatBytes(size: Long): String = when {
    size >= 1_000_000_000 -> "${size / 1_000_000_000} GB"
    size >= 1_000_000 -> "${size / 1_000_000} MB"
    size >= 1_000 -> "${size / 1_000} KB"
    else -> "$size B"
}
