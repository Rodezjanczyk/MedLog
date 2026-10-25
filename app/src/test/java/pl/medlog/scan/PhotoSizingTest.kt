package pl.medlog.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoSizingTest {

    @Test
    fun smallPhotosStayAsIs() {
        assertEquals(1, PhotoSizing.sampleSize(1600, 1200))
        assertEquals(1600 to 1200, PhotoSizing.target(1600, 1200))
        assertEquals(2000 to 1500, PhotoSizing.target(2000, 1500))
    }

    @Test
    fun s23Main_200MP_isSampledThenScaled() {
        // 16320 x 12240 (200 MP): sample 8 → 2040 x 1530 (still >= 2000), then scale to 2000 x 1500.
        assertEquals(8, PhotoSizing.sampleSize(16320, 12240))
        assertEquals(2000 to 1500, PhotoSizing.target(16320 / 8, 12240 / 8))
    }

    @Test
    fun portraitKeepsAspect() {
        assertEquals(2, PhotoSizing.sampleSize(3000, 4000))
        assertEquals(1500 to 2000, PhotoSizing.target(3000, 4000))
    }
}
