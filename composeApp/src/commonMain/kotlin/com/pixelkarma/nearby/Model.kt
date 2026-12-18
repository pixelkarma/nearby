package com.pixelkarma.nearby

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class Peer(val id: String, val name: String, val address: String, val port: Int)

data class ChatMessage(
    val peerId: String,
    val text: String,
    val sentByMe: Boolean,
)

data class FileOffer(
    val id: String,
    val peerId: String,
    val peerName: String,
    val address: String,
    val port: Int,
    val fileName: String,
    val size: Long,
)

data class TransferProgress(
    val id: String,
    val peerName: String,
    val fileName: String,
    val transferred: Long,
    val total: Long,
    val incoming: Boolean,
    val complete: Boolean = false,
    val error: String? = null,
    val peerId: String = "",
    val locate: (() -> Unit)? = null,
    val open: (() -> Unit)? = null,
    val awaitingAcceptance: Boolean = false,
)

fun interface ChunkWriter {
    fun write(bytes: ByteArray, count: Int)
}

data class LocalFile(
    val name: String,
    val size: Long,
    val locate: (() -> Unit)? = null,
    val open: (() -> Unit)? = null,
    val copyChunks: (ChunkWriter) -> Unit,
)

data class IncomingFileTarget(
    val writer: ChunkWriter,
    val close: () -> Unit,
    val open: () -> Unit,
    val locate: (() -> Unit)? = null,
)

interface NearbyCallbacks {
    fun onPeers(peers: List<Peer>)
    fun onMessage(peer: Peer, text: String)
    fun onFileOffer(offer: FileOffer)
    fun onTransfer(progress: TransferProgress)
    fun onError(message: String)
}

interface NearbyTransport {
    fun start(displayName: String)
    fun rename(displayName: String)
    fun setBroadcasting(enabled: Boolean)
    fun sendMessage(peer: Peer, text: String)
    fun sendFile(peer: Peer, file: LocalFile)
    fun acceptFile(offerId: String, target: IncomingFileTarget)
    fun declineFile(offerId: String)
    fun stop()
}

expect fun createNearbyTransport(callbacks: NearbyCallbacks): NearbyTransport
expect fun machineName(): String

fun displayNameOrMachineName(name: String, machine: String): String =
    (name.trim().ifBlank { machine.trim().ifBlank { "unknown" } }).take(48)

fun peerDisplayName(name: String, hostName: String, hostAddress: String): String =
    name.trim().takeIf(String::isNotBlank)
        ?: hostName.trim().takeIf { it.isNotBlank() && it != hostAddress }
        ?: "unknown"

fun transferProgress(transfer: TransferProgress): Float =
    if (transfer.total <= 0) {
        if (transfer.complete) 1f else 0f
    } else {
        (transfer.transferred.coerceIn(0, transfer.total).toDouble() / transfer.total).toFloat()
    }

fun aggregateTransferProgress(transfers: List<TransferProgress>): Float {
    val total = transfers.sumOf { it.total.coerceAtLeast(0).toDouble() }
    if (total == 0.0) return if (transfers.isNotEmpty() && transfers.all(TransferProgress::complete)) 1f else 0f
    val transferred = transfers.sumOf { transfer ->
        transfer.transferred.coerceIn(0, transfer.total.coerceAtLeast(0)).toDouble()
    }
    return (transferred / total).coerceIn(0.0, 1.0).toFloat()
}

fun safeFileName(value: String): String = value
    .substringAfterLast('/')
    .substringAfterLast('\\')
    .filterNot { it.isISOControl() }
    .take(240)
    .let { if (it.isBlank() || it == "." || it == "..") "File" else it }

data class NearbyState(
    val displayName: String = "",
    val peers: List<Peer> = emptyList(),
    val selectedPeerId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val offers: List<FileOffer> = emptyList(),
    val transfers: List<TransferProgress> = emptyList(),
    val notice: String? = null,
) {
    val selectedPeer: Peer? get() = peers.firstOrNull { it.id == selectedPeerId }

    fun messagesFor(peerId: String): List<ChatMessage> = messages.filter { it.peerId == peerId }
}

/** State is deliberately in memory only. Recreating this object starts with an empty chat. */
class NearbyStore(initialName: String = "") {
    var state: NearbyState by mutableStateOf(NearbyState(displayName = initialName))
        private set

    fun setDisplayName(value: String) {
        state = state.copy(displayName = value.take(48))
    }

    fun updatePeers(peers: List<Peer>) {
        state = state.copy(
            peers = peers.distinctBy(Peer::id),
            selectedPeerId = state.selectedPeerId?.takeIf { id -> peers.any { it.id == id } },
        )
    }

    fun addPeer(peer: Peer) {
        updatePeers(state.peers.filterNot { it.id == peer.id } + peer)
    }

    fun openChat(peerId: String) {
        if (state.peers.any { it.id == peerId }) state = state.copy(selectedPeerId = peerId)
    }

    fun receiveMessage(peerId: String, text: String): Boolean =
        addMessage(peerId, text, sentByMe = false)

    fun addOffer(offer: FileOffer) {
        state = state.copy(offers = state.offers.filterNot { it.id == offer.id } + offer)
    }

    fun removeOffer(offerId: String) {
        state = state.copy(offers = state.offers.filterNot { it.id == offerId })
    }

    fun setTransfer(progress: TransferProgress) {
        val transfers = state.transfers
        val index = transfers.indexOfFirst { it.id == progress.id }
        state = state.copy(transfers = if (index < 0) transfers + progress else transfers.toMutableList().apply {
            this[index] = progress
        })
    }

    fun clearTransfer(id: String) {
        state = state.copy(transfers = state.transfers.filterNot { it.id == id })
    }

    fun setNotice(value: String?) {
        state = state.copy(notice = value)
    }

    fun closeChat() {
        state = state.copy(selectedPeerId = null)
    }

    fun addMessage(peerId: String, text: String, sentByMe: Boolean): Boolean {
        val clean = text.trim()
        if (clean.isEmpty() || state.peers.none { it.id == peerId }) return false
        state = state.copy(messages = state.messages + ChatMessage(peerId, clean, sentByMe))
        return true
    }
}

