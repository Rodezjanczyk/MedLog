package pl.medlog.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.medlog.data.model.BodySite

class SettingsCodecTest {
    @Test fun idsRoundTrip() {
        val ids = setOf("quickset", "guardian4", "simplera")
        assertEquals(ids, SettingsCodec.ids(SettingsCodec.joinIds(ids)))
        assertEquals(emptySet<String>(), SettingsCodec.ids(""))
        assertEquals(setOf("a", "b"), SettingsCodec.ids(" a , ,b "))
    }

    @Test fun sitesRoundTripAndUnknownDropped() {
        val sites = setOf(BodySite.ARM_LEFT, BodySite.THIGH_RIGHT)
        assertEquals(sites, SettingsCodec.sites(SettingsCodec.joinSites(sites)))
        assertEquals(setOf(BodySite.ARM_LEFT), SettingsCodec.sites("ARM_LEFT,BACK_OF_KNEE"))
    }

    @Test fun defaultsAreOwnerSetup() {
        val d = MedlogSettings()
        assertEquals(setOf("guardian4"), d.sensorProfileIds)
        assertEquals(setOf("quickset"), d.setProfileIds)
        assertEquals(false, d.sensorReminders)
        assertEquals(false, d.trackReservoirs)
        assertEquals(false, d.setWarranty)
    }
}
