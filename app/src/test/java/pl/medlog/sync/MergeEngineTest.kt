package pl.medlog.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.sync.backup.WireEvent
import pl.medlog.sync.merge.MergeEngine

class MergeEngineTest {

    private fun ev(id: String, createdAt: Long, device: String = "old") =
        WireEvent(id, device, createdAt, createdAt, "PLACEMENT_NOTE", "placement", "p1", "{}")

    private val local = MedlogSettings(patientName = "Lokalnie", updatedAt = 100)

    private fun plan(
        localIds: Set<String> = emptySet(),
        incoming: List<WireEvent> = emptyList(),
        localPhotos: Set<String> = emptySet(),
        incomingPhotos: Set<String> = emptySet(),
        incomingSettings: MedlogSettings? = null,
        localGtins: Map<String, String> = emptyMap(),
        incomingGtins: Map<String, String> = emptyMap(),
    ) = MergeEngine.plan(localIds, localPhotos, local, localGtins, incoming, incomingPhotos, incomingSettings, incomingGtins)

    @Test
    fun addsOnlyUnknownEvents_sortedAndDeduplicated() {
        val p = plan(
            localIds = setOf("a"),
            incoming = listOf(ev("c", 30), ev("a", 10), ev("b", 20), ev("b", 20), ev("d", 20)),
        )
        assertEquals(listOf("b", "d", "c"), p.newEvents.map { it.id })
        assertEquals(1, p.knownEvents)
    }

    @Test
    fun importingTheSameFileTwice_addsNothingTheSecondTime() {
        val incoming = listOf(ev("a", 1), ev("b", 2))
        val first = plan(incoming = incoming, incomingPhotos = setOf("h1"),
            incomingSettings = local.copy(updatedAt = 200), incomingGtins = mapOf("g" to "x"))
        val second = plan(
            localIds = first.newEvents.map { it.id }.toSet(),
            incoming = incoming,
            localPhotos = first.missingPhotos,
            incomingPhotos = setOf("h1"),
            incomingSettings = local.copy(updatedAt = 100),   // the first import made them equal
            localGtins = first.gtinLinksToAdd,
            incomingGtins = mapOf("g" to "x"),
        )
        assertTrue(second.isEmpty)
        assertEquals(2, second.knownEvents)
        assertEquals(1, second.knownPhotos)
    }

    @Test
    fun photos_missingOnlyWhenHashUnknown() {
        val p = plan(localPhotos = setOf("h1", "h2"), incomingPhotos = setOf("h2", "h3"))
        assertEquals(setOf("h3"), p.missingPhotos)
        assertEquals(1, p.knownPhotos)
    }

    @Test
    fun settings_lastWriterWins_tieKeepsLocal() {
        val newer = MedlogSettings(patientName = "Z kopii", updatedAt = 101)
        assertEquals(newer, plan(incomingSettings = newer).settingsToApply)
        assertNull(plan(incomingSettings = newer.copy(updatedAt = 100)).settingsToApply)
        assertNull(plan(incomingSettings = newer.copy(updatedAt = 50)).settingsToApply)
        assertNull(plan(incomingSettings = null).settingsToApply)
    }

    @Test
    fun gtinLinks_unionLocalWins() {
        val p = plan(localGtins = mapOf("g1" to "local"), incomingGtins = mapOf("g1" to "other", "g2" to "guardian4"))
        assertEquals(mapOf("g2" to "guardian4"), p.gtinLinksToAdd)
    }

    @Test
    fun importedEventsKeepTheirDeviceIdentity() {
        val p = plan(incoming = listOf(ev("a", 1, device = "S23")))
        assertEquals("S23", p.newEvents.single().deviceId)
        assertEquals(1L, p.newEvents.single().deviceSeq)
    }
}
