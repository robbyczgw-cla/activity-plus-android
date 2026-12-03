package xyz.activityplus.android.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import xyz.activityplus.android.core.AppReport.Grade

/**
 * The app report card as an image, in the look of the shared report (ShareActions): dark card, brand
 * rule, then a big overall mark and one row per category with its mark and its line. Lines wrap, so a long
 * reason or a long German word is never cut off.
 */
object ReportCardImage {
    data class Line(val grade: Grade?, val name: String, val detail: String)

    data class Content(
        val title: String,
        val subtitle: String,
        val overall: Grade?,
        val overallLabel: String,
        val overallDetail: String,
        val lines: List<Line>,
        val footer: String,
    )

    private const val WIDTH = 1080
    private const val MARGIN = 40f
    private const val PAD = 48f
    private const val PILL = 84f
    private const val BIG = 150f
    private const val GAP = 28f

    /** The same colours as the card on screen: green for the good marks, warm for the poor ones. */
    fun color(grade: Grade?): Int = when (grade) {
        Grade.A -> 0xFF26A862.toInt()
        Grade.B -> 0xFF10A7AD.toInt()
        Grade.C -> 0xFF3E8BFF.toInt()
        Grade.D -> 0xFFF2A33A.toInt()
        Grade.F -> 0xFFE5484D.toInt()
        null -> ShareActions.MUTED
    }

    fun render(content: Content): Bitmap {
        val left = MARGIN + PAD
        val right = WIDTH - MARGIN - PAD
        val width = right - left
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val bold = Typeface.create("sans-serif-medium", Typeface.BOLD)
        val textWidth = (width - PILL - 28f).toInt()

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = 36f; color = ShareActions.TEXT }
        val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 32f; color = ShareActions.MUTED }
        fun wrap(text: String, paint: TextPaint, w: Int) =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, w).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build()

        val overallW = (width - BIG - 36f).toInt()
        val overallLabel = wrap(content.overallLabel, TextPaint(namePaint).apply { textSize = 48f }, overallW)
        val overallDetail = wrap(content.overallDetail, detailPaint, overallW)
        val rows = content.lines.map { Triple(it, wrap(it.name, namePaint, textWidth), wrap(it.detail, detailPaint, textWidth)) }
        val rowHeights = rows.map { (_, n, d) -> maxOf(PILL, (n.height + 6 + d.height).toFloat()) }
        val overallH = maxOf(BIG, (overallLabel.height + 8 + overallDetail.height).toFloat())
        val headH = 52f + 52f + 24f + 8f
        val height = (2 * MARGIN + 2 * PAD + headH + GAP + overallH + rowHeights.sumOf { it + GAP.toDouble() }.toFloat() + 70f).toInt()

        val bmp = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(ShareActions.BACKGROUND)
        c.drawRoundRect(RectF(MARGIN, MARGIN, WIDTH - MARGIN, height - MARGIN), 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ShareActions.CARD })

        val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
        var y = MARGIN + PAD + 52f
        text.typeface = bold; text.textSize = 56f; text.color = ShareActions.TEXT
        c.drawText(TextUtils.ellipsize(content.title, text, width, TextUtils.TruncateAt.END).toString(), left, y, text)
        y += 52f
        text.typeface = medium; text.textSize = 34f; text.color = ShareActions.MUTED
        c.drawText(TextUtils.ellipsize(content.subtitle, text, width, TextUtils.TruncateAt.END).toString(), left, y, text)
        y += 24f
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(left, 0f, right, 0f, ShareActions.BRAND_START, ShareActions.BRAND_END, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(left, y, right, y + 8f), 4f, 4f, rule)
        y += 8f + GAP

        mark(c, content.overall, left, y, BIG, bold)
        c.save(); c.translate(left + BIG + 36f, y + (overallH - overallLabel.height - 8 - overallDetail.height) / 2)
        overallLabel.draw(c)
        c.translate(0f, overallLabel.height + 8f)
        overallDetail.draw(c)
        c.restore()
        y += overallH + GAP

        rows.forEachIndexed { i, (line, name, detail) ->
            val h = rowHeights[i]
            mark(c, line.grade, left, y + (h - PILL) / 2, PILL, bold)
            c.save(); c.translate(left + PILL + 28f, y + (h - name.height - 6 - detail.height) / 2)
            name.draw(c)
            c.translate(0f, name.height + 6f)
            detail.draw(c)
            c.restore()
            y += h + GAP
        }

        text.typeface = medium; text.textSize = 28f; text.color = ShareActions.MUTED
        c.drawText(content.footer, left, y + 20f, text)
        return bmp
    }

    /** A rounded square in the mark's colour with the letter on it; a dash without a mark. */
    private fun mark(c: Canvas, grade: Grade?, x: Float, y: Float, size: Float, typeface: Typeface) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(grade); alpha = if (grade == null) 70 else 255 }
        c.drawRoundRect(RectF(x, y, x + size, y + size), size / 4, size / 4, fill)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface; textSize = size * 0.58f; textAlign = Paint.Align.CENTER
            // Dark letters on the light amber and teal, white on the rest: 3:1 or more, the bar for letters this large.
            color = if (grade == Grade.B || grade == Grade.D) ShareActions.BACKGROUND else 0xFFFFFFFF.toInt()
        }
        val letter = grade?.name ?: "–"
        c.drawText(letter, x + size / 2, y + size / 2 - (p.descent() + p.ascent()) / 2, p)
    }
}
