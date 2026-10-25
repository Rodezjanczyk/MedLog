package pl.medlog.report

/** Text styles of the claim PDF; sizes in PostScript points. */
enum class TextStyle(val size: Float, val bold: Boolean) {
    TITLE(17f, true),
    SUBTITLE(9f, false),
    HEADING(11.5f, true),
    LABEL(9.5f, true),
    BODY(9.5f, false),
    CAPTION(8f, false),
    FOOTER(7.5f, false);

    val lineHeight: Float get() = size * 1.4f
}

/** Measures rendered text width; on Android backed by `Paint.measureText`, in tests by a fake. */
fun interface TextMeasurer {
    fun width(text: String, style: TextStyle): Float
}

/** What the renderer has to draw. Coordinates in points, origin top-left (like `Canvas`). */
sealed interface DrawOp {
    data class Text(val text: String, val x: Float, val baseline: Float, val style: TextStyle) : DrawOp
    data class Rule(val x1: Float, val x2: Float, val y: Float) : DrawOp
    /** The renderer fits the photo inside this box, keeping its aspect ratio. */
    data class Photo(val hash: String, val left: Float, val top: Float, val width: Float, val height: Float) : DrawOp
}

/**
 * Lays [ReportContent] out on fixed-size pages: label/value rows with word wrapping,
 * page breaks between lines, and a two-column photo grid on separate pages.
 * Pure so the page breaking can be unit-tested; the Android side only draws [DrawOp]s.
 */
class PdfLayout(
    private val pageWidth: Float,
    private val pageHeight: Float,
    private val measurer: TextMeasurer,
    private val margin: Float = 42f,
) {
    private val contentWidth = pageWidth - 2 * margin
    private val bottom = pageHeight - margin - FOOTER_RESERVE
    private val labelWidth = 150f

    private val pages = mutableListOf<MutableList<DrawOp>>()
    private var y = 0f

    fun layout(content: ReportContent): List<List<DrawOp>> {
        pages.clear()
        newPage()

        text(content.title, margin, TextStyle.TITLE)
        text(content.subtitle, margin, TextStyle.SUBTITLE)
        y += 4f
        page() += DrawOp.Rule(margin, pageWidth - margin, y)
        y += 10f

        for (section in content.sections) {
            // Keep a heading together with at least the first line under it.
            if (y + TextStyle.HEADING.lineHeight + TextStyle.BODY.lineHeight > bottom) newPage()
            text(section.heading, margin, TextStyle.HEADING)
            y += 2f
            section.rows.forEach(::row)
            y += 8f
        }

        if (content.attachments.isNotEmpty()) photoGrid(content.attachments)

        addFooters(content.footer)
        return pages.map { it.toList() }
    }

    private fun row(r: ReportContent.Row) {
        val valueX = if (r.label != null) margin + labelWidth else margin
        val labelLines = r.label?.let { wrap("$it:", labelWidth - 8f, TextStyle.LABEL) }.orEmpty()
        val valueLines = wrap(r.value, pageWidth - margin - valueX, TextStyle.BODY)
        val lh = TextStyle.BODY.lineHeight
        for (i in 0 until maxOf(labelLines.size, valueLines.size)) {
            if (y + lh > bottom) newPage()
            val baseline = y + TextStyle.BODY.size
            labelLines.getOrNull(i)?.let { page() += DrawOp.Text(it, margin, baseline, TextStyle.LABEL) }
            valueLines.getOrNull(i)?.let { page() += DrawOp.Text(it, valueX, baseline, TextStyle.BODY) }
            y += lh
        }
    }

    private fun photoGrid(attachments: List<ReportContent.Attachment>) {
        val gap = 16f
        val cellWidth = (contentWidth - gap) / 2
        val imageHeight = cellWidth * 0.75f
        val captionLh = TextStyle.CAPTION.lineHeight

        fun heading(continued: Boolean) {
            text(ReportContent.ATTACHMENTS_HEADING + if (continued) " (cd.)" else "", margin, TextStyle.HEADING)
            y += 6f
        }

        newPage()
        heading(continued = false)
        for (pair in attachments.chunked(2)) {
            val captions = pair.map { wrap(it.caption, cellWidth, TextStyle.CAPTION, maxLines = MAX_CAPTION_LINES) }
            val rowHeight = imageHeight + 4f + captions.maxOf { it.size } * captionLh + 14f
            if (y + rowHeight > bottom) {
                newPage()
                heading(continued = true)
            }
            pair.forEachIndexed { col, a ->
                val left = margin + col * (cellWidth + gap)
                page() += DrawOp.Photo(a.photo.hash, left, y, cellWidth, imageHeight)
                var baseline = y + imageHeight + 4f + TextStyle.CAPTION.size
                for (line in captions[col]) {
                    page() += DrawOp.Text(line, left, baseline, TextStyle.CAPTION)
                    baseline += captionLh
                }
            }
            y += rowHeight
        }
    }

    private fun addFooters(footer: String) {
        val baseline = pageHeight - margin / 2
        pages.forEachIndexed { i, ops ->
            val pageLabel = "Strona ${i + 1} z ${pages.size}"
            val right = pageWidth - margin - measurer.width(pageLabel, TextStyle.FOOTER)
            ops += DrawOp.Rule(margin, pageWidth - margin, baseline - TextStyle.FOOTER.size - 3f)
            wrap(footer, right - margin - 12f, TextStyle.FOOTER, maxLines = 1).firstOrNull()?.let {
                ops += DrawOp.Text(it, margin, baseline, TextStyle.FOOTER)
            }
            ops += DrawOp.Text(pageLabel, right, baseline, TextStyle.FOOTER)
        }
    }

    private fun text(s: String, x: Float, style: TextStyle) {
        for (line in wrap(s, pageWidth - margin - x, style)) {
            if (y + style.lineHeight > bottom) newPage()
            page() += DrawOp.Text(line, x, y + style.size, style)
            y += style.lineHeight
        }
    }

    private fun newPage() {
        pages.add(mutableListOf())
        y = margin
    }

    private fun page() = pages.last()

    /**
     * Greedy word wrap. Keeps explicit line breaks, splits words wider than the line,
     * and with [maxLines] cuts the rest off with an ellipsis.
     */
    internal fun wrap(text: String, width: Float, style: TextStyle, maxLines: Int = Int.MAX_VALUE): List<String> {
        fun fits(s: String) = measurer.width(s, style) <= width
        val lines = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            var current = ""
            for (word in paragraph.split(' ').filter { it.isNotEmpty() }) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (fits(candidate)) {
                    current = candidate
                    continue
                }
                if (current.isNotEmpty()) lines += current
                current = word
                while (!fits(current) && current.length > 1) {
                    var cut = current.length - 1
                    while (cut > 1 && !fits(current.substring(0, cut))) cut--
                    lines += current.substring(0, cut)
                    current = current.substring(cut)
                }
            }
            lines += current
        }
        if (lines.size <= maxLines) return lines
        val kept = lines.take(maxLines).toMutableList()
        var last = kept.last()
        while (last.isNotEmpty() && !fits("$last…")) last = last.dropLast(1)
        kept[kept.lastIndex] = "${last.trimEnd()}…"
        return kept
    }

    private companion object {
        const val FOOTER_RESERVE = 18f
        const val MAX_CAPTION_LINES = 3
    }
}
