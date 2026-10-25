package pl.medlog.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.data.model.EventType
import pl.medlog.data.model.PhotoKind
import pl.medlog.report.ReportFixtures.entry

class PdfLayoutTest {

    /** Monospace-ish fake: every char is half the font size wide. */
    private val measurer = TextMeasurer { s, style -> s.length * style.size * 0.5f }
    private val w = 595f
    private val h = 842f
    private val margin = 42f

    private fun layout(content: ReportContent) = PdfLayout(w, h, measurer).layout(content)

    private fun content(photos: Int = 0, notes: Int = 0, longNote: String? = null): ReportContent {
        val timeline = ReportFixtures.failureTimeline + (1..notes).map {
            entry("n$it", ReportFixtures.applied.plusSeconds(it * 60L), EventType.PLACEMENT_NOTE, note = "Notatka numer $it")
        } + listOfNotNull(longNote?.let { entry("long", ReportFixtures.applied, EventType.PLACEMENT_NOTE, note = it) })
        val ph = (1..photos).map { ReportPhoto("h$it", PhotoKind.ERROR_SCREEN, ReportFixtures.failedAt) }
        return ReportContent.from(
            WarrantyClaim.build(ReportFixtures.sensor(), timeline, ReportFixtures.settings, ph, ReportFixtures.now),
            ReportFixtures.zone,
        )
    }

    private fun List<List<DrawOp>>.texts() = flatten().filterIsInstance<DrawOp.Text>()

    private fun assertEverythingInsidePage(pages: List<List<DrawOp>>) {
        for (op in pages.flatten()) when (op) {
            is DrawOp.Text -> {
                assertTrue("left: $op", op.x >= margin - 0.01f)
                assertTrue("too wide: $op", op.x + measurer.width(op.text, op.style) <= w - margin + 0.01f)
                assertTrue("below page: $op", op.baseline <= h - margin / 2 + 0.01f)
            }
            is DrawOp.Photo -> {
                assertTrue("photo right: $op", op.left + op.width <= w - margin + 0.01f)
                assertTrue("photo bottom: $op", op.top + op.height <= h - margin + 0.01f)
            }
            is DrawOp.Rule -> Unit
        }
    }

    @Test
    fun shortClaimWithoutPhotos_fitsOnePage() {
        val pages = layout(content())
        assertEquals(1, pages.size)
        val texts = pages.texts().map { it.text }
        assertTrue(texts.contains("ZGŁOSZENIE REKLAMACYJNE"))
        assertTrue(texts.contains("Strona 1 z 1"))
        assertTrue(pages.flatten().none { it is DrawOp.Photo })
        assertEverythingInsidePage(pages)
    }

    @Test
    fun photosGoToAttachmentPages_twoPerRow_withCaptions() {
        val pages = layout(content(photos = 7))
        val photos = pages.flatten().filterIsInstance<DrawOp.Photo>()
        assertEquals(7, photos.size)
        assertTrue("first page has no photos", pages.first().none { it is DrawOp.Photo })
        assertEquals(2, photos.map { it.left }.distinct().size)
        // 7 photos at 2 per row and ~3 rows per page need two attachment pages.
        assertEquals(3, pages.size)
        assertTrue(pages[2].filterIsInstance<DrawOp.Text>().any { it.text.endsWith("(cd.)") })
        assertTrue(pages.texts().any { it.text.startsWith("Zdjęcie 7: Ekran błędu") })
        pages.forEachIndexed { i, ops ->
            assertTrue(ops.filterIsInstance<DrawOp.Text>().any { it.text == "Strona ${i + 1} z 3" })
        }
        assertEverythingInsidePage(pages)
    }

    @Test
    fun longTimeline_breaksPagesBetweenLines() {
        val pages = layout(content(notes = 120))
        assertTrue(pages.size >= 3)
        val notes = pages.texts().filter { it.text.contains("Notatka numer") }
        assertEquals(120, notes.size)
        assertEverythingInsidePage(pages)
    }

    @Test
    fun longValue_wrapsAndSplitsOverlongWords() {
        val note = "słowo ".repeat(200) + "x".repeat(300) + "\nostatnia linia"
        val pages = layout(content(longNote = note))
        val all = pages.texts().joinToString(" ") { it.text }
        assertTrue(all.contains("ostatnia linia"))
        assertEquals(300, pages.texts().sumOf { t -> t.text.count { it == 'x' } })
        assertEverythingInsidePage(pages)
    }

    @Test
    fun wrap_maxLinesEndsWithEllipsis() {
        val lines = PdfLayout(w, h, measurer).wrap("a ".repeat(500), 100f, TextStyle.CAPTION, maxLines = 3)
        assertEquals(3, lines.size)
        assertTrue(lines.last().endsWith("…"))
        lines.forEach { assertTrue(measurer.width(it, TextStyle.CAPTION) <= 100f) }
    }
}
