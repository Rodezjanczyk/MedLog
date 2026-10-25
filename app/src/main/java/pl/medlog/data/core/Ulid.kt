package pl.medlog.data.core

import java.security.SecureRandom

/**
 * ULID: 48-bit millisecond timestamp + 80 bits of randomness, Crockford base32, 26 chars.
 * Lexicographically sortable by time. Monotonic within a process for equal timestamps,
 * so it is a safe tiebreak when folding the event log.
 */
object Ulid {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private val random = SecureRandom()
    private val lock = Any()

    private var lastTime = 0L
    private val lastRand = ByteArray(10)

    fun next(now: Long = System.currentTimeMillis()): String = synchronized(lock) {
        if (now > lastTime) {
            lastTime = now
            random.nextBytes(lastRand)
        } else {
            // same or backwards clock: bump the 80-bit random value by one
            var i = lastRand.size - 1
            while (i >= 0) {
                val v = (lastRand[i].toInt() and 0xFF) + 1
                lastRand[i] = v.toByte()
                if (v <= 0xFF) break
                i--
            }
        }
        encode(lastTime, lastRand)
    }

    private fun encode(time: Long, rand: ByteArray): String {
        val chars = CharArray(26)
        var t = time
        for (i in 9 downTo 0) {
            chars[i] = ALPHABET[(t and 0x1F).toInt()]
            t = t shr 5
        }
        // 80 random bits -> 16 base32 chars
        var buffer = 0L
        var bits = 0
        var idx = 10
        for (b in rand) {
            buffer = (buffer shl 8) or (b.toLong() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                chars[idx++] = ALPHABET[((buffer shr bits) and 0x1F).toInt()]
            }
        }
        return String(chars)
    }
}
