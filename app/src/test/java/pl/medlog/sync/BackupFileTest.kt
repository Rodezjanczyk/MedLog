package pl.medlog.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.sync.backup.BackupContents
import pl.medlog.sync.backup.BackupError
import pl.medlog.sync.backup.BackupException
import pl.medlog.sync.backup.BackupFile
import pl.medlog.sync.backup.WireEvent
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.time.LocalDateTime

class BackupFileTest {

    @get:Rule val tmp = TemporaryFolder()

    private val password = "kopiaMedlog2026".toCharArray()
    private val photoA = "box label photo".toByteArray()
    private val photoB = ByteArray(300_000) { (it * 31).toByte() }
    private val hashA = BackupFile.sha256Hex(photoA)
    private val hashB = BackupFile.sha256Hex(photoB)

    private val events = listOf(
        WireEvent("01J0A", "dev1", 1, 1_000, "PLACEMENT_APPLIED", "placement", "p1",
            """{"model":"Guardian 4 Sensor","lot":"HG9PQLL","photoHashes":["$hashA"]}"""),
        WireEvent("01J0B", "dev1", 2, 2_000, "PLACEMENT_FAILED", "placement", "p1",
            """{"at":2000,"symptom":"Brak odczytów — „SENSOR UPDATING”","deviceMessage":null}"""),
    )
    private val contents = BackupContents(
        createdAt = 5_000, appVersionCode = 3, sourceDeviceId = "dev1", events = events,
        settings = MedlogSettings(patientName = "Jan Żółkiewski", pumpSerial = "NG123", updatedAt = 4_000),
        gtinLinks = mapOf("00763000523794" to "guardian4"),
        photoHashes = setOf(hashA, hashB),
    )

    /** Low iteration count keeps the tests fast; the default (210 000) is checked separately. */
    private fun backupBytes(c: BackupContents = contents, iterations: Int = 1_000): ByteArray =
        ByteArrayOutputStream().also { out ->
            BackupFile.write(out, password, c, photo = { h ->
                when (h) { hashA -> photoA.inputStream(); hashB -> photoB.inputStream(); else -> null }
            }, iterations = iterations, random = SecureRandom())
        }.toByteArray()

    private fun read(bytes: ByteArray, pw: CharArray = password, dir: File = tmp.newFolder()) =
        BackupFile.read(bytes.inputStream(), pw, dir)

    private fun assertFails(error: BackupError, block: () -> Unit) {
        try {
            block()
            fail("expected $error")
        } catch (e: BackupException) {
            assertEquals(error, e.error)
        }
    }

    @Test
    fun roundTrip_keepsEverything() {
        val result = read(backupBytes())
        val c = result.contents
        assertEquals(events, c.events)
        assertEquals(contents.settings, c.settings)
        assertEquals(contents.gtinLinks, c.gtinLinks)
        assertEquals(setOf(hashA, hashB), c.photoHashes)
        assertEquals("dev1", c.sourceDeviceId)
        assertArrayEquals(photoA, File(result.photosDir, "$hashA.jpg").readBytes())
        assertArrayEquals(photoB, File(result.photosDir, "$hashB.jpg").readBytes())
    }

    @Test
    fun missingPhotoFile_isLeftOut() {
        val bytes = backupBytes(contents.copy(photoHashes = setOf(hashA, "f".repeat(64))))
        assertEquals(setOf(hashA), read(bytes).contents.photoHashes)
    }

    @Test
    fun noSettings_roundTripsAsNull() {
        assertEquals(null, read(backupBytes(contents.copy(settings = null))).contents.settings)
    }

    @Test
    fun ciphertextHidesContent() {
        val text = String(backupBytes(), Charsets.ISO_8859_1)
        assertFalse(text.contains("HG9PQLL"))
        assertFalse(text.contains("Guardian"))
        assertTrue(text.startsWith("MEDLOG"))
    }

    @Test
    fun defaultIsPbkdf2With210kIterations() {
        val bytes = backupBytes(iterations = BackupFile.ITERATIONS)
        val header = String(bytes, Charsets.UTF_8)
        assertTrue(header.contains("\"iterations\":210000"))
        assertTrue(header.contains("PBKDF2WithHmacSHA256"))
        assertEquals(events, read(bytes).contents.events)
    }

    @Test
    fun wrongPassword_failsAndLeavesNothingBehind() {
        val dir = tmp.newFolder()
        assertFails(BackupError.WRONG_PASSWORD_OR_CORRUPT) { read(backupBytes(), "zle-haslo".toCharArray(), dir) }
        assertFalse(File(dir, "photos").exists())
    }

    @Test
    fun truncatedFile_fails() {
        val bytes = backupBytes()
        assertFails(BackupError.WRONG_PASSWORD_OR_CORRUPT) { read(bytes.copyOf(bytes.size - 100)) }
        assertFails(BackupError.WRONG_PASSWORD_OR_CORRUPT) { read(bytes.copyOf(bytes.size / 2)) }
    }

    @Test
    fun flippedCiphertextOrHeaderByte_fails() {
        val bytes = backupBytes()
        assertFails(BackupError.WRONG_PASSWORD_OR_CORRUPT) {
            read(bytes.copyOf().also { it[it.size - 500] = (it[it.size - 500] + 1).toByte() })
        }
        // createdAt in the plaintext header is authenticated (GCM AAD): editing it breaks the file.
        val s = String(bytes, Charsets.ISO_8859_1).replaceFirst("\"createdAt\":5000", "\"createdAt\":6000")
        assertFails(BackupError.WRONG_PASSWORD_OR_CORRUPT) { read(s.toByteArray(Charsets.ISO_8859_1)) }
    }

    @Test
    fun otherFiles_areNotBackups() {
        assertFails(BackupError.NOT_A_BACKUP) { read("%PDF-1.7 hello".toByteArray()) }
        assertFails(BackupError.NOT_A_BACKUP) { read(ByteArray(3)) }
    }

    @Test
    fun newerContainerVersion_isRefusedWithClearError() {
        val bytes = backupBytes().copyOf().also { it[6] = 2 }
        assertFails(BackupError.NEWER_FORMAT) { read(bytes) }
    }

    @Test
    fun fileName() {
        assertEquals("medlog-2026-10-25-2110.medlog", BackupFile.fileName(LocalDateTime.of(2026, 10, 25, 21, 10)))
    }

    @Test
    fun roundTrip_keepsEquipmentSettings() {
        val s = MedlogSettings(
            setupDone = true,
            sensorProfileIds = setOf("simplera", "instinct"),
            setProfileIds = setOf("mioadvance"),
            setSites = setOf(pl.medlog.data.model.BodySite.ABDOMEN_LEFT),
            sensorSites = setOf(pl.medlog.data.model.BodySite.ARM_RIGHT),
            sensorReminders = true, trackReservoirs = true, setWarranty = true, updatedAt = 9_000,
        )
        assertEquals(s, read(backupBytes(contents.copy(settings = s))).contents.settings)
    }
}
