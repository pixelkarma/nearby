package com.pixelkarma.nearby

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearbyStoreTest {
    @Test
    fun chatStartsEmptyAndDoesNotSurviveAStoreRecreation() {
        val first = NearbyStore("Sam")
        first.updatePeers(listOf(Peer("peer-1", "Alex", "192.168.1.4", 49322)))
        first.addMessage("peer-1", " hello ", sentByMe = true)

        val nextRun = NearbyStore("Sam")

        assertTrue(first.state.messages.isNotEmpty())
        assertTrue(nextRun.state.messages.isEmpty())
    }

    @Test
    fun messagesAreTrimmedAndEmptyMessagesAreRejected() {
        val store = storeWithPeer()

        assertFalse(store.addMessage("peer-1", "   ", sentByMe = true))
        assertTrue(store.addMessage("peer-1", "  hi  ", sentByMe = false))
        assertEquals("hi", store.state.messages.single().text)
    }

    @Test
    fun removingPeerClosesItsChat() {
        val store = storeWithPeer()
        store.openChat("peer-1")

        store.updatePeers(emptyList())

        assertNull(store.state.selectedPeerId)
    }

    @Test
    fun displayNameIsLimitedToFortyEightCharacters() {
        val store = NearbyStore()
        store.setDisplayName("x".repeat(60))

        assertEquals(48, store.state.displayName.length)
    }

    @Test
    fun blankDisplayNameFallsBackToMachineNameOrUnknown() {
        assertEquals("MacBook", displayNameOrMachineName("", "MacBook"))
        assertEquals("unknown", displayNameOrMachineName("  ", "  "))
        assertEquals("laptop.local", peerDisplayName("", "laptop.local", "192.168.1.4"))
        assertEquals("unknown", peerDisplayName("", "192.168.1.4", "192.168.1.4"))
    }

    @Test
    fun aggregateTransferProgressIsWeightedByFileSize() {
        val progress = aggregateTransferProgress(
            listOf(
                TransferProgress("one", "Alex", "small.txt", 25, 100, incoming = true),
                TransferProgress("two", "Alex", "large.bin", 75, 300, incoming = false),
            ),
        )

        assertEquals(0.25f, progress)
    }

    @Test
    fun transferUpdatesPreserveListOrderAndCompletedEntries() {
        val store = NearbyStore()
        val first = TransferProgress("first", "Alex", "first.txt", 0, 10, false, awaitingAcceptance = true)
        val second = TransferProgress("second", "Alex", "second.txt", 20, 20, true, complete = true)
        store.setTransfer(first)
        store.setTransfer(second)

        val finished = first.copy(transferred = 10, complete = true, awaitingAcceptance = false)
        store.setTransfer(finished)

        assertEquals(listOf(finished, second), store.state.transfers)
    }

    @Test
    fun messagesAreScopedToTheSelectedPeer() {
        val store = NearbyStore().apply {
            updatePeers(
                listOf(
                    Peer("one", "Alex", "192.168.1.4", 4001),
                    Peer("two", "Maya", "192.168.1.5", 4002),
                ),
            )
        }
        store.addMessage("one", "hello", sentByMe = true)
        store.addMessage("two", "hi", sentByMe = false)

        assertEquals(listOf("hello"), store.state.messagesFor("one").map(ChatMessage::text))
        assertEquals(listOf("hi"), store.state.messagesFor("two").map(ChatMessage::text))
    }

    @Test
    fun decliningAnOfferRemovesItFromCurrentState() {
        val store = NearbyStore()
        val offer = FileOffer("offer-1", "peer-1", "Alex", "192.168.1.4", 4001, "notes.txt", 12)
        store.addOffer(offer)
        store.removeOffer(offer.id)

        assertTrue(store.state.offers.isEmpty())
    }

    @Test
    fun receivedMessagesAndTransferStateAreNotPersisted() {
        val running = storeWithPeer()
        running.receiveMessage("peer-1", "temporary")
        running.setTransfer(TransferProgress("file-1", "Alex", "notes.txt", 12, 12, true, complete = true))

        val restarted = NearbyStore()

        assertTrue(restarted.state.messages.isEmpty())
        assertTrue(restarted.state.transfers.isEmpty())
        assertTrue(restarted.state.offers.isEmpty())
    }

    @Test
    fun fileNamesCannotEscapeTheChosenDestination() {
        assertEquals("notes.txt", safeFileName("../../notes.txt"))
        assertEquals("File", safeFileName(".."))
        assertEquals("report.txt", safeFileName("report\n.txt"))
    }

    private fun storeWithPeer() = NearbyStore().apply {
        updatePeers(listOf(Peer("peer-1", "Alex", "192.168.1.4", 49322)))
    }
}

class UpdatesTest {
    @Test
    fun newerPatchVersionsAreDetected() {
        assertTrue(isNewerVersion("v0.0.2", "0.0.1"))
        assertFalse(isNewerVersion("v0.1.0", "0.1.0"))
        assertFalse(isNewerVersion("v0.0.9", "0.1.0"))
        assertFalse(isNewerVersion("latest", "0.1.0"))
    }

    @Test
    fun platformAssetNameMatchesReleaseTag() {
        val release = ReleaseInfo(
            tag = "v0.1.2",
            url = "https://github.com/pixelkarma/nearby/releases/tag/v0.1.2",
            notes = "",
            assets = listOf(
                ReleaseAsset("Nearby-android-v0.1.2.apk", "https://example/apk", "sha256:test"),
                ReleaseAsset("Nearby-macos-v0.1.2.dmg", "https://example/dmg", "sha256:test"),
            ),
        )

        assertEquals("Nearby-android-v0.1.2.apk", releaseAsset(release, "android")?.name)
        assertEquals("Nearby-macos-v0.1.2.dmg", releaseAsset(release, "macos")?.name)
    }

    @Test
    fun githubReleaseResponseIsParsedForAssetsAndVersion() {
        val release = parseReleaseInfo(
            """{"tag_name":"v0.1.2","html_url":"https://github.com/pixelkarma/nearby/releases/tag/v0.1.2","body":"Notes","assets":[{"name":"Nearby-android-v0.1.2.apk","browser_download_url":"https://example/apk","digest":"sha256:abc"}]}""",
        )

        assertEquals("v0.1.2", release.tag)
        assertEquals("Notes", release.notes)
        assertEquals("sha256:abc", release.assets.single().digest)
    }
}

