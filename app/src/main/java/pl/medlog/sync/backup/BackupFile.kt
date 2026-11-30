package pl.medlog.sync.backup

import org.json.JSONObject
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.data.settings.SettingsCodec
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The encrypted `.medlog` backup file. JDK / `javax.crypto` only, no dependencies.
 *
 * ```
 * "MEDLOG" 0x01                  magic + container version
 * int32 (big-endian) N           header length
 * N bytes                        header JSON, plaintext: format, KDF params, salt, nonce, createdAt
 * rest                           AES-256-GCM(zip archive), AAD = everything above
 * ```
 * The key is PBKDF2-HMAC-SHA256 (210 000 iterations) of the password. The zip holds
 * `manifest.json`, `events.jsonl` (one event per line), `settings.json`, `gtins.json` and
 * `photos/<sha256>.jpg`. Reading is fail-closed: nothing is parsed until the GCM tag verified,
 * so a wrong password and a damaged / truncated file both end in [BackupError.WRONG_PASSWORD_OR_CORRUPT].
 */
object BackupFile {

    const val FORMAT = 1
    const val ITERATIONS = 210_000
    private val MAGIC = byteArrayOf('M'.code.toByte(), 'E'.code.toByte(), 'D'.code.toByte(),
        'L'.code.toByte(), 'O'.code.toByte(), 'G'.code.toByte(), 1)
    private const val MAX_HEADER = 16 * 1024
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val PHOTO_ENTRY = Regex("photos/([0-9a-f]{64})\\.jpg")

    /**
     * Writes [contents] encrypted with [password] to [out] (closed at the end). [photo] opens
     * the bytes for a hash, or returns null if the file is gone (then it is left out).
     */
    fun write(
        out: OutputStream,
        password: CharArray,
        contents: BackupContents,
        photo: (String) -> InputStream?,
        iterations: Int = ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ) {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = JSONObject().apply {
            put("format", FORMAT)
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", iterations)
            put("salt", b64(salt))
            put("cipher", "AES/GCM/NoPadding")
            put("nonce", b64(nonce))
            put("createdAt", contents.createdAt)
            put("appVersionCode", contents.appVersionCode)
        }.toString().toByteArray(Charsets.UTF_8)
        val prefix = MAGIC + intBytes(header.size) + header

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD(prefix)
        }
        out.write(prefix)
        ZipOutputStream(CipherOutputStream(out, cipher)).use { zip ->
            val included = mutableSetOf<String>()
            for (hash in contents.photoHashes.sorted()) {
                val input = photo(hash) ?: continue
                zip.putNextEntry(ZipEntry("photos/$hash.jpg"))
                input.use { it.copyTo(zip) }
                zip.closeEntry()
                included += hash
            }
            zip.text("events.jsonl", contents.events.joinToString("\n") { eventJson(it).toString() })
            zip.text("settings.json", contents.settings?.let(::settingsJson)?.toString() ?: "null")
            zip.text("gtins.json", JSONObject(contents.gtinLinks).toString())
            zip.text("manifest.json", JSONObject().apply {
                put("format", FORMAT)
                put("createdAt", contents.createdAt)
                put("appVersionCode", contents.appVersionCode)
                put("sourceDeviceId", contents.sourceDeviceId)
                put("events", contents.events.size)
                put("photos", included.size)
            }.toString())
        }
    }

    /** Result of [read]: photos were extracted to [photosDir] as `<sha256>.jpg`, each hash verified. */
    data class ReadResult(val contents: BackupContents, val photosDir: File)

    /**
     * Decrypts and unpacks a backup into [workDir] (cleared first; needs ~2× the file size free).
     * Throws [BackupException].
     */
    fun read(input: InputStream, password: CharArray, workDir: File): ReadResult {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        try {
            data.readFully(magic)
        } catch (e: EOFException) {
            throw BackupException(BackupError.NOT_A_BACKUP)
        }
        if (!magic.copyOf(MAGIC.size - 1).contentEquals(MAGIC.copyOf(MAGIC.size - 1))) {
            throw BackupException(BackupError.NOT_A_BACKUP)
        }
        if (magic.last() > MAGIC.last()) throw BackupException(BackupError.NEWER_FORMAT)
        val headerLen = try { data.readInt() } catch (e: EOFException) { throw BackupException(BackupError.CORRUPT) }
        if (headerLen !in 1..MAX_HEADER) throw BackupException(BackupError.CORRUPT)
        val headerBytes = ByteArray(headerLen)
        try { data.readFully(headerBytes) } catch (e: EOFException) { throw BackupException(BackupError.CORRUPT) }
        val header = runCatching { JSONObject(String(headerBytes, Charsets.UTF_8)) }
            .getOrElse { throw BackupException(BackupError.CORRUPT) }
        if (header.optInt("format", 0) > FORMAT) throw BackupException(BackupError.NEWER_FORMAT)

        val cipher = try {
            val salt = Base64.getDecoder().decode(header.getString("salt"))
            val nonce = Base64.getDecoder().decode(header.getString("nonce"))
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, deriveKey(password, salt, header.getInt("iterations")), GCMParameterSpec(TAG_BITS, nonce))
                updateAAD(magic + intBytes(headerLen) + headerBytes)
            }
        } catch (e: Exception) {
            throw BackupException(BackupError.CORRUPT)
        }

        workDir.deleteRecursively()
        workDir.mkdirs()
        val zipFile = File(workDir, "payload.zip")
        try {
            zipFile.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = data.read(buf)
                    if (n < 0) break
                    cipher.update(buf, 0, n)?.let(out::write)
                }
                out.write(cipher.doFinal())
            }
        } catch (e: AEADBadTagException) {
            workDir.deleteRecursively()
            throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
        } catch (e: GeneralSecurityException) {
            workDir.deleteRecursively()
            throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
        }

        return try {
            unpack(zipFile, File(workDir, "photos"))
        } catch (e: BackupException) {
            workDir.deleteRecursively()
            throw e
        } catch (e: Exception) {
            workDir.deleteRecursively()
            throw BackupException(BackupError.CORRUPT)
        } finally {
            zipFile.delete()
        }
    }

    private fun unpack(zipFile: File, photosDir: File): ReadResult {
        photosDir.mkdirs()
        ZipFile(zipFile).use { zip ->
            fun text(name: String): String =
                zip.getEntry(name)?.let { e -> zip.getInputStream(e).use { String(it.readBytes(), Charsets.UTF_8) } }
                    ?: throw BackupException(BackupError.CORRUPT)

            val manifest = JSONObject(text("manifest.json"))
            if (manifest.optInt("format", 0) > FORMAT) throw BackupException(BackupError.NEWER_FORMAT)
            val events = text("events.jsonl").lineSequence().filter { it.isNotBlank() }.map { line ->
                val o = JSONObject(line)
                WireEvent(
                    id = o.getString("id"),
                    deviceId = o.getString("deviceId"),
                    deviceSeq = o.getLong("deviceSeq"),
                    createdAt = o.getLong("createdAt"),
                    type = o.getString("type"),
                    entityType = o.getString("entityType"),
                    entityId = o.getString("entityId"),
                    payloadJson = o.getString("payloadJson"),
                )
            }.toList()
            val settingsText = text("settings.json")
            val settings = if (settingsText.trim() == "null") null else parseSettings(JSONObject(settingsText))
            val gtinJson = JSONObject(text("gtins.json"))
            val gtins = gtinJson.keys().asSequence().associateWith { gtinJson.getString(it) }

            // Only well-formed photo entries are extracted, under their verified hash —
            // no other names ever reach the file system (no zip-slip).
            val hashes = mutableSetOf<String>()
            for (entry in zip.entries()) {
                val hash = PHOTO_ENTRY.matchEntire(entry.name)?.groupValues?.get(1) ?: continue
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                if (sha256Hex(bytes) != hash) throw BackupException(BackupError.CORRUPT)
                File(photosDir, "$hash.jpg").writeBytes(bytes)
                hashes += hash
            }

            return ReadResult(
                BackupContents(
                    createdAt = manifest.getLong("createdAt"),
                    appVersionCode = manifest.optInt("appVersionCode", 0),
                    sourceDeviceId = manifest.optString("sourceDeviceId", ""),
                    events = events,
                    settings = settings,
                    gtinLinks = gtins,
                    photoHashes = hashes,
                ),
                photosDir,
            )
        }
    }

    /** Suggested file name: `medlog-2026-10-25-2110.medlog`. */
    fun fileName(localDateTime: java.time.LocalDateTime): String =
        "medlog-" + localDateTime.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")) + ".medlog"

    // --- encoding helpers ---

    private fun eventJson(e: WireEvent) = JSONObject().apply {
        put("id", e.id)
        put("deviceId", e.deviceId)
        put("deviceSeq", e.deviceSeq)
        put("createdAt", e.createdAt)
        put("type", e.type)
        put("entityType", e.entityType)
        put("entityId", e.entityId)
        put("payloadJson", e.payloadJson)
    }

    private fun settingsJson(s: MedlogSettings) = JSONObject().apply {
        put("patientName", s.patientName)
        put("pumpModel", s.pumpModel)
        put("pumpSerial", s.pumpSerial)
        put("reminderHour", s.reminderHour)
        put("quietStartHour", s.quietStartHour)
        put("quietEndHour", s.quietEndHour)
        put("setupDone", s.setupDone)
        put("sensorProfileIds", SettingsCodec.joinIds(s.sensorProfileIds))
        put("setProfileIds", SettingsCodec.joinIds(s.setProfileIds))
        put("setSites", SettingsCodec.joinSites(s.setSites))
        put("sensorSites", SettingsCodec.joinSites(s.sensorSites))
        put("sensorReminders", s.sensorReminders)
        put("setWarranty", s.setWarranty)
        put("trackReservoirs", s.trackReservoirs)
        put("updatedAt", s.updatedAt)
    }

    /** Missing keys fall back to defaults, so files from older versions stay readable. */
    private fun parseSettings(o: JSONObject): MedlogSettings {
        val d = MedlogSettings()
        return MedlogSettings(
            patientName = o.optString("patientName", d.patientName),
            pumpModel = o.optString("pumpModel", d.pumpModel),
            pumpSerial = o.optString("pumpSerial", d.pumpSerial),
            reminderHour = o.optInt("reminderHour", d.reminderHour),
            quietStartHour = o.optInt("quietStartHour", d.quietStartHour),
            quietEndHour = o.optInt("quietEndHour", d.quietEndHour),
            setupDone = o.optBoolean("setupDone", d.setupDone),
            sensorProfileIds = if (o.has("sensorProfileIds")) SettingsCodec.ids(o.getString("sensorProfileIds")) else d.sensorProfileIds,
            setProfileIds = if (o.has("setProfileIds")) SettingsCodec.ids(o.getString("setProfileIds")) else d.setProfileIds,
            setSites = if (o.has("setSites")) SettingsCodec.sites(o.getString("setSites")) else d.setSites,
            sensorSites = if (o.has("sensorSites")) SettingsCodec.sites(o.getString("sensorSites")) else d.sensorSites,
            sensorReminders = o.optBoolean("sensorReminders", d.sensorReminders),
            setWarranty = o.optBoolean("setWarranty", d.setWarranty),
            trackReservoirs = o.optBoolean("trackReservoirs", d.trackReservoirs),
            updatedAt = o.optLong("updatedAt", 0L),
        )
    }

    private fun ZipOutputStream.text(name: String, s: String) {
        putNextEntry(ZipEntry(name))
        write(s.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(key, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun intBytes(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

    internal fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

enum class BackupError(val plMessage: String) {
    NOT_A_BACKUP("To nie jest plik kopii MedLog."),
    NEWER_FORMAT("Ta kopia pochodzi z nowszej wersji MedLog — zaktualizuj aplikację."),
    WRONG_PASSWORD_OR_CORRUPT("Błędne hasło albo plik jest uszkodzony."),
    CORRUPT("Plik kopii jest uszkodzony."),
}

class BackupException(val error: BackupError) : Exception(error.plMessage)
