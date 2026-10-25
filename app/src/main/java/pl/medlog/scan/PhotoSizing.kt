package pl.medlog.scan

import kotlin.math.roundToInt

/**
 * Evidence photos are kept at most [MAX_EDGE] px on the long edge: enough to read a LOT on a
 * box label, a few hundred kB instead of several MB (matters for the backup file and the PDF).
 */
object PhotoSizing {
    const val MAX_EDGE = 2000

    /** Largest power-of-two decode sample that still leaves the long edge >= [maxEdge]. */
    fun sampleSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxEdge) sample *= 2
        return sample
    }

    /** Final size keeping the aspect ratio; unchanged when already small enough. */
    fun target(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Pair<Int, Int> {
        val long = maxOf(width, height)
        if (long <= maxEdge) return width to height
        val scale = maxEdge.toDouble() / long
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }
}
