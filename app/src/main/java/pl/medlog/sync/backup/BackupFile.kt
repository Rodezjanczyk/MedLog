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
 * Container version 2 (written since 1.0.1):
 * ```
 * "MEDLOG" 0x02                  magic + container version
 * int32 (big-endian) N           header length
 * N bytes                        header JSON, plaintext: format, KDF params, salt, nonce, chunkSize, createdAt
 * frames until the final one:    byte flag (1 = final) · int32 L · L bytes AES-256-GCM(≤ chunkSize plaintext)
 * ```
 * The zip is encrypted in chunks because Android's GCM is one-shot: it buffers everything until
 * `doFinal`, so one big GCM message needs 2–3× the backup size in RAM (OOM with many photos).
 * Each chunk has nonce = base nonce XOR chunk index and AAD = SHA-256(magic+header) · index · flag,
 * so chunks cannot be reordered, dropped, cut off (the final flag is required) or moved between files.
 *
 * Container version 1 (1.0.0 and older): the whole zip as ONE GCM message, AAD = magic+header.
 * Still read, never written.
 *
 * The key is PBKDF2-HMAC-SHA256 (210 000 iterations) of the password. The zip holds
 * `manifest.json`, `events.jsonl` (one event per line), `settings.json`, `gtins.json` and
 * `photos/<sha256>.jpg`. Reading is fail-closed: nothing is parsed until every chunk verified,
 * so a wrong password and a damaged / truncated file both end in [BackupError.WRONG_PASSWORD_OR_CORRUPT].
 */
object BackupFile {

    const val FORMAT = 2
    const val ITERATIONS = 210_000
    const val CHUNK_SIZE = 1 shl 20

    /**
     * Upper limit for the count read from a file header: the header is not verified until the key
     * exists, so a crafted file could otherwise keep the phone busy for hours. Raising
     * [ITERATIONS] above this needs a new container version (older apps would call it damaged).
     */
    const val MAX_ITERATIONS = 2_000_000
    private const val CONTAINER_V1: Byte = 1
    private const val CONTAINER_V2: Byte = 2
    private val MAGIC_PREFIX = "MEDLOG".toByteArray(Charsets.US_ASCII)
    private const val MAX_HEADER = 16 * 1024
    private const val MAX_CHUNK = 16 shl 20
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8
    private val PHOTO_ENTRY = Regex("photos/([0-9a-f]{64})\\.jpg")

    /**
     * Writes [contents] encrypted with [password] to [out] (closed at the end). [photo] opens
     * the bytes for a hash, or returns null if the file is gone (then it is left out).
     * Memory use is about one [chunkSize], whatever the backup size.
     */
    fun write(
        out: OutputStream,
        password: CharArray,
        contents: BackupContents,
        photo: (String) -> InputStream?,
        iterations: Int = ITERATIONS,
        random: SecureRandom = SecureRandom(),
        chunkSize: Int = CHUNK_SIZE,
    ) {
        require(chunkSize in 1..MAX_CHUNK)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = headerJson(FORMAT, iterations, salt, nonce, contents).apply {
            put("chunkSize", chunkSize)
        }.toString().toByteArray(Charsets.UTF_8)
        val prefix = MAGIC_PREFIX + CONTAINER_V2 + intBytes(header.size) + header
        out.write(prefix)
        val encryptor = ChunkEncryptor(out, deriveKey(password, salt, iterations), nonce, sha256(prefix), chunkSize)
        ZipOutputStream(encryptor).use { zip -> writeZip(zip, contents, photo) }
    }

    /** Container version 1 writer, kept only so tests can prove old files still import. */
    internal fun writeLegacyV1(
        out: OutputStream,
        password: CharArray,
        contents: BackupContents,
        photo: (String) -> InputStream?,
        iterations: Int,
        random: SecureRandom = SecureRandom(),
    ) {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = headerJson(1, iterations, salt, nonce, contents).toString().toByteArray(Charsets.UTF_8)
        val prefix = MAGIC_PREFIX + CONTAINER_V1 + intBytes(header.size) + header
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD(prefix)
        }
        out.write(prefix)
        ZipOutputStream(CipherOutputStream(out, cipher)).use { zip -> writeZip(zip, contents, photo, format = 1) }
    }

    private fun headerJson(format: Int, iterations: Int, salt: ByteArray, nonce: ByteArray, contents: BackupContents) =
        JSONObject().apply {
            put("format", format)
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", iterations)
            put("salt", b64(salt))
            put("cipher", "AES/GCM/NoPadding")
            put("nonce", b64(nonce))
            put("createdAt", contents.createdAt)
            put("appVersionCode", contents.appVersionCode)
        }

    private fun writeZip(zip: ZipOutputStream, contents: BackupContents, photo: (String) -> InputStream?, format: Int = FORMAT) {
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
            put("format", format)
            put("createdAt", contents.createdAt)
            put("appVersionCode", contents.appVersionCode)
            put("sourceDeviceId", contents.sourceDeviceId)
            put("events", contents.events.size)
            put("photos", included.size)
        }.toString())
    }

    /** Encrypts what is written to it in [chunkSize] pieces; [close] writes the final chunk and closes [out]. */
    private class ChunkEncryptor(
        private val out: OutputStream,
        private val key: SecretKeySpec,
        private val baseNonce: ByteArray,
        private val prefixHash: ByteArray,
        chunkSize: Int,
    ) : OutputStream() {
        private val buf = ByteArray(chunkSize)
        private var pos = 0
        private var index = 0L
        private var closed = false
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        override fun write(b: Int) {
            if (pos == buf.size) emit(final = false)
            buf[pos++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var o = off
            var left = len
            while (left > 0) {
                if (pos == buf.size) emit(final = false)
                val n = minOf(left, buf.size - pos)
                System.arraycopy(b, o, buf, pos, n)
                pos += n
                o += n
                left -= n
            }
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            try {
                emit(final = true)
            } finally {
                out.close()
            }
        }

        private fun emit(final: Boolean) {
            val flag: Byte = if (final) 1 else 0
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, chunkNonce(baseNonce, index)))
            cipher.updateAAD(chunkAad(prefixHash, index, flag))
            val ct = cipher.doFinal(buf, 0, pos)
            out.write(byteArrayOf(flag))
            out.write(intBytes(ct.size))
            out.write(ct)
            index++
            pos = 0
        }
    }

    /** Result of [read]: photos were extracted to [photosDir] as `<sha256>.jpg`, each hash verified. */
    data class ReadResult(val contents: BackupContents, val photosDir: File)

    /**
     * Decrypts and unpacks a backup (container version 1 or 2) into [workDir] (cleared first;
     * needs ~2× the file size free). Throws [BackupException], or the stream's / disk's IOException.
     * Whatever goes wrong, nothing decrypted stays in [workDir].
     */
    fun read(input: InputStream, password: CharArray, workDir: File): ReadResult {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC_PREFIX.size + 1)
        try {
            data.readFully(magic)
        } catch (e: EOFException) {
            throw BackupException(BackupError.NOT_A_BACKUP)
        }
        if (!magic.copyOf(MAGIC_PREFIX.size).contentEquals(MAGIC_PREFIX)) {
            throw BackupException(BackupError.NOT_A_BACKUP)
        }
        val container = magic.last()
        if (container > CONTAINER_V2 || container < CONTAINER_V1) throw BackupException(BackupError.NEWER_FORMAT)
        val headerLen = try { data.readInt() } catch (e: EOFException) { throw BackupException(BackupError.CORRUPT) }
        if (headerLen !in 1..MAX_HEADER) throw BackupException(BackupError.CORRUPT)
        val headerBytes = ByteArray(headerLen)
        try { data.readFully(headerBytes) } catch (e: EOFException) { throw BackupException(BackupError.CORRUPT) }
        val header = runCatching { JSONObject(String(headerBytes, Charsets.UTF_8)) }
            .getOrElse { throw BackupException(BackupError.CORRUPT) }
        if (header.optInt("format", 0) > FORMAT) throw BackupException(BackupError.NEWER_FORMAT)
        val prefix = magic + intBytes(headerLen) + headerBytes

        val (key, nonce) = try {
            val salt = Base64.getDecoder().decode(header.getString("salt"))
            val nonce = Base64.getDecoder().decode(header.getString("nonce"))
            require(nonce.size == NONCE_BYTES)
            val iterations = header.getInt("iterations")
            require(iterations in 1..MAX_ITERATIONS)
            deriveKey(password, salt, iterations) to nonce
        } catch (e: Exception) {
            throw BackupException(BackupError.CORRUPT)
        }

        workDir.deleteRecursively()
        workDir.mkdirs()
        var done = false
        try {
            return decryptAndUnpack(data, container, header, key, nonce, prefix, workDir).also { done = true }
        } finally {
            if (!done) workDir.deleteRecursively() // also on a full disk, a lost stream or OutOfMemoryError
        }
    }

    private fun decryptAndUnpack(
        data: DataInputStream,
        container: Byte,
        header: JSONObject,
        key: SecretKeySpec,
        nonce: ByteArray,
        prefix: ByteArray,
        workDir: File,
    ): ReadResult {
        val zipFile = File(workDir, "payload.zip")
        try {
            zipFile.outputStream().use { out ->
                if (container == CONTAINER_V1) {
                    decryptV1(data, out, key, nonce, prefix)
                } else {
                    val chunkSize = header.optInt("chunkSize", 0)
                    if (chunkSize !in 1..MAX_CHUNK) throw BackupException(BackupError.CORRUPT)
                    decryptV2(data, out, key, nonce, sha256(prefix), chunkSize)
                }
            }
        } catch (e: GeneralSecurityException) { // includes AEADBadTagException
            throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
        } catch (e: EOFException) {
            throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
        }

        return try {
            unpack(zipFile, File(workDir, "photos"))
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(BackupError.CORRUPT)
        } finally {
            zipFile.delete()
        }
    }

    /** Version 1: one GCM message. Needs the whole payload in RAM on Android — only small old files exist. */
    private fun decryptV1(data: DataInputStream, out: OutputStream, key: SecretKeySpec, nonce: ByteArray, prefix: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
            updateAAD(prefix)
        }
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = data.read(buf)
            if (n < 0) break
            cipher.update(buf, 0, n)?.let(out::write)
        }
        out.write(cipher.doFinal())
    }

    /** Version 2: chunk by chunk; a missing final chunk or anything after it = damaged file. */
    private fun decryptV2(
        data: DataInputStream,
        out: OutputStream,
        key: SecretKeySpec,
        baseNonce: ByteArray,
        prefixHash: ByteArray,
        chunkSize: Int,
    ) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        var index = 0L
        var finalSeen = false
        while (true) {
            val flag = data.read()
            if (flag < 0) break
            if (finalSeen || flag !in 0..1) throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
            val len = data.readInt()
            if (len !in TAG_BYTES..chunkSize + TAG_BYTES) throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
            val ct = ByteArray(len)
            data.readFully(ct)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, chunkNonce(baseNonce, index)))
            cipher.updateAAD(chunkAad(prefixHash, index, flag.toByte()))
            out.write(cipher.doFinal(ct))
            index++
            if (flag == 1) finalSeen = true
        }
        if (!finalSeen) throw BackupException(BackupError.WRONG_PASSWORD_OR_CORRUPT)
    }

    private fun chunkNonce(base: ByteArray, index: Long): ByteArray {
        val n = base.copyOf()
        for (i in 0 until 8) {
            n[NONCE_BYTES - 1 - i] = (n[NONCE_BYTES - 1 - i].toInt() xor ((index ushr (8 * i)) and 0xFF).toInt()).toByte()
        }
        return n
    }

    private fun chunkAad(prefixHash: ByteArray, index: Long, flag: Byte): ByteArray =
        prefixHash + ByteArray(8) { i -> (index ushr (8 * (7 - i))).toByte() } + flag

    private fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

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
