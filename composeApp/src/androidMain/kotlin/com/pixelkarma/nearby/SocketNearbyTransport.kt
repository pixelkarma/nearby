package com.pixelkarma.nearby

import java.io.BufferedInputStream
import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

actual fun createNearbyTransport(callbacks: NearbyCallbacks): NearbyTransport = SocketNearbyTransport(callbacks)

private class SocketNearbyTransport(private val callbacks: NearbyCallbacks) : NearbyTransport {
    private data class SeenPeer(val peer: Peer, var lastSeen: Long)
    private data class Incoming(
        val offer: FileOffer,
        val socket: Socket,
        val latch: CountDownLatch = CountDownLatch(1),
        val transferFinished: CountDownLatch = CountDownLatch(1),
        @Volatile var accepted: Boolean = false,
    )

    private val deviceId = UUID.randomUUID().toString()
    private val seen = ConcurrentHashMap<String, SeenPeer>()
    private val incoming = ConcurrentHashMap<String, Incoming>()
    @Volatile private var running = false
    @Volatile private var broadcasting = true
    @Volatile private var displayName = ""
    private var server: ServerSocket? = null
    private var discovery: DatagramSocket? = null

    override fun start(displayName: String) {
        if (running) { rename(displayName); return }
        this.displayName = displayName.trim().take(48)
        running = true
        try {
            server = ServerSocket(0)
            server!!.reuseAddress = true
            thread(name = "nearby-tcp-listener", isDaemon = true) {
                while (running) {
                    try { handle(server!!.accept()) } catch (_: Exception) { if (running) continue }
                }
            }
            discovery = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(java.net.InetSocketAddress(DISCOVERY_PORT))
            }
            thread(name = "nearby-discovery-listener", isDaemon = true) { listenForPeers() }
            thread(name = "nearby-discovery-beacon", isDaemon = true) { advertise() }
        } catch (error: Exception) {
            stop()
            throw error
        }
    }

    override fun rename(displayName: String) {
        this.displayName = displayName.trim().take(48)
    }

    override fun setBroadcasting(enabled: Boolean) {
        broadcasting = enabled
    }

    override fun sendMessage(peer: Peer, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        thread(name = "nearby-send-message", isDaemon = true) {
            try {
                Socket(peer.address, peer.port).use { socket ->
                    val frame = listOf("M", enc(deviceId), enc(displayName), server!!.localPort.toString(), enc(clean)).joinToString("\t") + "\n"
                    socket.getOutputStream().write(frame.toByteArray(StandardCharsets.UTF_8))
                    socket.getOutputStream().flush()
                }
            } catch (error: Exception) {
                callbacks.onError("Could not send to ${peer.name}")
            }
        }
    }

    override fun sendFile(peer: Peer, file: LocalFile) {
        val id = UUID.randomUUID().toString()
        thread(name = "nearby-send-file", isDaemon = true) {
            var sent = 0L
            try {
                Socket(peer.address, peer.port).use { socket ->
                    socket.soTimeout = 20 * 60 * 1000
                    val output = socket.getOutputStream()
                    val header = listOf("F", enc(deviceId), enc(displayName), server!!.localPort.toString(), enc(id), enc(cleanFileName(file.name)), file.size.toString()).joinToString("\t") + "\n"
                    output.write(header.toByteArray(StandardCharsets.UTF_8)); output.flush()
                    callbacks.onTransfer(TransferProgress(
                        id, peer.name, file.name, 0, file.size, false,
                        peerId = peer.id, awaitingAcceptance = true,
                    ))
                    val response = readLineBounded(socket.getInputStream())
                    if (response != "Y") throw IllegalStateException("Recipient declined the file")
                    callbacks.onTransfer(TransferProgress(id, peer.name, file.name, 0, file.size, false, peerId = peer.id))
                    file.copyChunks(ChunkWriter { bytes, count ->
                        require(count in 1..bytes.size && sent + count <= file.size) { "File size changed while sending" }
                        output.write(bytes, 0, count)
                        sent += count
                        callbacks.onTransfer(TransferProgress(id, peer.name, file.name, sent, file.size, false, peerId = peer.id))
                    })
                    require(sent == file.size) { "File size changed while sending" }
                    output.flush()
                }
                callbacks.onTransfer(TransferProgress(id, peer.name, file.name, sent, file.size, false, complete = true, peerId = peer.id, locate = file.locate, open = file.open))
            } catch (error: Exception) {
                callbacks.onTransfer(TransferProgress(id, peer.name, file.name, sent, file.size, false, error = error.message ?: "Transfer failed", peerId = peer.id))
            }
        }
    }

    override fun acceptFile(offerId: String, target: IncomingFileTarget) {
        val pending = incoming[offerId]
        if (pending == null) {
            runCatching { target.close() }
            callbacks.onError("This file offer has expired")
            return
        }
        pending.accepted = true
        pending.latch.countDown()
        thread(name = "nearby-receive-file", isDaemon = true) {
            val offer = pending.offer
            var received = 0L
            fun progress(complete: Boolean = false, error: String? = null) = TransferProgress(
                offerId, offer.peerName, offer.fileName, received, offer.size, incoming = true,
                complete = complete, error = error, peerId = offer.peerId,
                locate = target.locate.takeIf { complete },
                open = target.open.takeIf { complete },
            )
            try {
                Closeable { target.close() }.use {
                    val input = BufferedInputStream(pending.socket.getInputStream())
                    val output = pending.socket.getOutputStream()
                    output.write("Y\n".toByteArray(StandardCharsets.UTF_8))
                    output.flush()
                    val buffer = ByteArray(CHUNK_SIZE)
                    callbacks.onTransfer(progress())
                    while (received < offer.size) {
                        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), offer.size - received).toInt())
                        if (count < 0) throw IllegalStateException("Connection ended during transfer")
                        target.writer.write(buffer, count)
                        received += count
                        callbacks.onTransfer(progress())
                    }
                }
                callbacks.onTransfer(progress(complete = true))
            } catch (error: Exception) {
                callbacks.onTransfer(progress(error = error.message ?: "Transfer failed"))
            } finally {
                incoming.remove(offerId)
                try { pending.socket.close() } catch (_: Exception) { }
                pending.transferFinished.countDown()
            }
        }
    }

    override fun declineFile(offerId: String) {
        val pending = incoming.remove(offerId) ?: return
        pending.accepted = false
        pending.latch.countDown()
        try { pending.socket.close() } catch (_: Exception) { }
    }

    override fun stop() {
        running = false
        try { server?.close() } catch (_: Exception) { }
        try { discovery?.close() } catch (_: Exception) { }
        incoming.values.forEach { try { it.socket.close() } catch (_: Exception) { } }
        incoming.clear()
        seen.clear()
        callbacks.onPeers(emptyList())
    }

    private fun handle(socket: Socket) = thread(name = "nearby-connection", isDaemon = true) {
        try {
            socket.use { peerSocket ->
                peerSocket.soTimeout = 20 * 60 * 1000
                val fields = readLineBounded(peerSocket.getInputStream())?.split('\t') ?: return@use
                when (fields.firstOrNull()) {
                    "M" -> if (fields.size == 5) {
                        val port = fields[3].toIntOrNull()?.takeIf { it in 1..65535 } ?: return@use
                        val address = peerSocket.inetAddress.hostAddress ?: ""
                        val peer = Peer(dec(fields[1]), peerDisplayName(dec(fields[2]), peerSocket.inetAddress.hostName, address).take(48), address, port)
                        val text = dec(fields[4]).take(16_384)
                        callbacks.onMessage(peer, text)
                    }
                    "F" -> if (fields.size == 7) {
                        val port = fields[3].toIntOrNull()?.takeIf { it in 1..65535 } ?: return@use
                        val size = fields[6].toLongOrNull()?.takeIf { it >= 0 } ?: return@use
                        val peerId = dec(fields[1])
                        val address = peerSocket.inetAddress.hostAddress ?: ""
                        val peerName = peerDisplayName(dec(fields[2]), peerSocket.inetAddress.hostName, address).take(48)
                        val offerId = dec(fields[4])
                        val offer = FileOffer(offerId, peerId, peerName, address, port, cleanFileName(dec(fields[5])), size)
                        val pending = Incoming(offer, peerSocket)
                        incoming[offerId] = pending
                        callbacks.onFileOffer(offer)
                        pending.latch.await(20, TimeUnit.MINUTES)
                        if (!pending.accepted) {
                            try { peerSocket.getOutputStream().write("N\n".toByteArray(StandardCharsets.UTF_8)); peerSocket.getOutputStream().flush() } catch (_: Exception) { }
                            incoming.remove(offerId)
                        } else {
                            pending.transferFinished.await(20, TimeUnit.MINUTES)
                        }
                    }
                }
            }
        } catch (_: Exception) { try { socket.close() } catch (_: Exception) { } }
    }

    private fun listenForPeers() {
        val packetBuffer = ByteArray(2048)
        while (running) {
            try {
                val packet = DatagramPacket(packetBuffer, packetBuffer.size)
                discovery!!.receive(packet)
                val record = packet.data.copyOfRange(packet.offset, packet.offset + packet.length).toString(StandardCharsets.UTF_8).split('\t')
                if (record.size != 4 || record[0] != "N1") continue
                val id = dec(record[1])
                val port = record[2].toIntOrNull()?.takeIf { it in 1..65535 } ?: continue
                if (id == deviceId) continue
                val address = packet.address.hostAddress ?: continue
                val name = peerDisplayName(dec(record[3]), packet.address.hostName, address).take(48)
                val peer = Peer(id, name, address, port)
                seen[id] = SeenPeer(peer, System.currentTimeMillis())
                prunePeers()
            } catch (_: Exception) { if (running) continue }
        }
    }

    private fun advertise() {
        while (running) {
            try {
                val name = if (broadcasting) displayName else ""
                if (name.isNotBlank()) {
                    val payload = listOf("N1", enc(deviceId), server!!.localPort.toString(), enc(name)).joinToString("\t").toByteArray(StandardCharsets.UTF_8)
                    broadcastAddresses().forEach { address ->
                        try { discovery!!.send(DatagramPacket(payload, payload.size, address, DISCOVERY_PORT)) } catch (_: Exception) { }
                    }
                }
                prunePeers()
                Thread.sleep(BEACON_MS)
            } catch (_: InterruptedException) { return } catch (_: Exception) { if (running) continue }
        }
    }

    private fun prunePeers() {
        val now = System.currentTimeMillis()
        seen.entries.removeIf { now - it.value.lastSeen > PEER_TIMEOUT_MS }
        callbacks.onPeers(seen.values.map { it.peer }.sortedBy { it.name.lowercase() })
    }

    private fun broadcastAddresses(): Set<InetAddress> = runCatching {
        val addresses = NetworkInterface.getNetworkInterfaces().toList().flatMap { network ->
            if (!network.isUp || network.isLoopback) emptyList() else network.interfaceAddresses.mapNotNull { it.broadcast }
        }.toSet()
        addresses + InetAddress.getByName("255.255.255.255")
    }.getOrDefault(setOf(InetAddress.getByName("255.255.255.255")))

    private fun enc(value: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))
    private fun dec(value: String): String = String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)

    private fun cleanFileName(value: String): String = safeFileName(value)

    private fun readLineBounded(input: java.io.InputStream, limit: Int = 32 * 1024): String? {
        val bytes = java.io.ByteArrayOutputStream()
        while (bytes.size() <= limit) {
            val value = input.read()
            if (value < 0) return if (bytes.size() == 0) null else bytes.toString("UTF-8")
            if (value == '\n'.code) return bytes.toString("UTF-8").trimEnd('\r')
            bytes.write(value)
        }
        throw IllegalArgumentException("Request header is too large")
    }

    private companion object {
        const val DISCOVERY_PORT = 49321
        const val BEACON_MS = 1500L
        const val PEER_TIMEOUT_MS = 6000L
        const val CHUNK_SIZE = 64 * 1024
    }
}
