package pl.medlog.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Gs1ParserTest {

    private val GS = Char(0x1D).toString()

    @Test
    fun `guardian4 test box - fixed AIs then lot then internal`() {
        // (01)00763000523794(17)270729(10)HG9PQLL(91)M003366C001/4(92)7005929J106
        val raw = "010076300052379417270729" + "10HG9PQLL" + GS + "91M003366C001/4" + GS + "927005929J106"
        val r = Gs1Parser.parse(raw)
        assertEquals("00763000523794", r.gtin)
        assertEquals("HG9PQLL", r.lot)
        assertEquals("2027-07-29", r.expiryDate)
        assertNull(r.serial)
    }

    @Test
    fun `symbology identifier is stripped`() {
        val raw = "]d2" + "010076300052379417270729" + "10HG9PQLL"
        val r = Gs1Parser.parse(raw)
        assertEquals("00763000523794", r.gtin)
        assertEquals("HG9PQLL", r.lot)
    }

    @Test
    fun `infusion set with serial and production date`() {
        // (01)...(11)260101(17)271231(10)ABC123(21)SN0007
        val raw = "0100763000000000" + "11260101" + "17271231" +
            "10ABC123" + GS + "21SN0007"
        val r = Gs1Parser.parse(raw)
        assertEquals("ABC123", r.lot)
        assertEquals("SN0007", r.serial)
        assertEquals("2026-01-01", r.productionDate)
        assertEquals("2027-12-31", r.expiryDate)
    }

    @Test
    fun `day 00 means end of month`() {
        val raw = "0100763000000000" + "17270700"
        val r = Gs1Parser.parse(raw)
        assertEquals("2027-07-31", r.expiryDate)
    }

    @Test
    fun `lot without trailing GS at end of string`() {
        val raw = "010076300052379417270729" + "10HG9PQLL"
        val r = Gs1Parser.parse(raw)
        assertEquals("HG9PQLL", r.lot)
    }

    @Test
    fun `garbage input yields empty result`() {
        val r = Gs1Parser.parse("hello world")
        assert(r.isEmpty)
    }
}
