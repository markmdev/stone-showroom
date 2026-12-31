package dev.nowotarski.stoneshowroom

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import dev.nowotarski.stoneshowroom.layout.Cut
import dev.nowotarski.stoneshowroom.layout.Layout
import dev.nowotarski.stoneshowroom.layout.label
import java.io.OutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

private val ink = Color.rgb(27, 44, 44)
private val topColor = Color.rgb(19, 62, 115)
private val endColor = Color.rgb(168, 60, 16)
private val picture = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

private fun Canvas.caption(
    text: String, x: Float, y: Float, size: Float, color: Int = ink, bold: Boolean = false, max: Float = width.toFloat()
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    val count = paint.breakText(text, true, max, null)
    val line = if (count < text.length) text.take((count - 2).coerceAtLeast(0)) + "…" else text
    drawText(line, x, y, paint)
}

fun Canvas.drawPlan(photo: Photo, layout: Layout?, area: RectF, detail: Float, active: Boolean = false) {
    val w = layout?.sizes?.width?.toFloat() ?: photo.width.toFloat()
    val h = layout?.sizes?.height?.toFloat() ?: photo.height.toFloat()
    val scale = min(area.width() / w, area.height() / h)
    val x = area.centerX() - w * scale / 2
    val y = area.centerY() - h * scale / 2
    drawBitmap(photo.bitmap, null, RectF(x, y, x + w * scale, y + h * scale), picture)
    if (layout == null) return

    fun mark(cut: Cut, top: Boolean) {
        val box = RectF(
            x + cut.left.toFloat() * scale, y + cut.front.toFloat() * scale,
            x + cut.right.toFloat() * scale, y + cut.back.toFloat() * scale
        )
        val color = if (top) topColor else endColor
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = Color.WHITE
            strokeWidth = detail * if (!top && active) .55f else .31f
        }
        drawRect(box, stroke)
        stroke.color = color
        stroke.strokeWidth *= .61f
        if (!top) stroke.pathEffect = DashPathEffect(floatArrayOf(detail, detail * .48f), 0f)
        drawRect(box, stroke)
        val d = minOf(detail, box.width() / 5.8f, box.height() / 3)
        val miter = if (top) box.right else box.left
        val side = if (top) -1 else 1
        stroke.apply {
            style = Paint.Style.FILL
            pathEffect = null
        }
        drawPath(Path().apply {
            moveTo(miter, box.centerY())
            lineTo(miter + side * d * 1.15f, box.centerY() - .68f * d)
            lineTo(miter + side * d * 1.15f, box.centerY() + .68f * d)
            close()
        }, stroke)
        val tagX = box.left + .44f * d
        val tagY = box.bottom - .4f * d
        drawRoundRect(tagX, tagY - 1.45f*d, tagX + 4.65f*d, tagY, .27f*d, .27f*d, stroke)
        caption(if (top) "TOP ↑" else "END ↑", tagX + .42f*d, tagY - .36f*d, d, Color.WHITE, true)
    }
    mark(layout.top, true)
    mark(layout.end, false)
}

private fun Canvas.fold(job: Job, area: RectF) {
    val (top, end) = job.layout.let { it.top to it.end }
    val sizes = job.layout.sizes
    val bitmap = job.photo.bitmap
    val run = top.width.toFloat() * .56f
    val rise = top.width.toFloat() * .22f
    val across = top.height.toFloat() * .89f
    val back = top.height.toFloat() * .37f
    val down = end.width.toFloat() * .85f
    val scale = min(area.width() / (run + across), area.height() / (rise + back + down))
    val seamX = area.centerX() + (run + across) * scale / 2
    val seamY = area.centerY() + (rise - back - down) * scale / 2
    fun project(cut: Cut, x: Float, y: Float, dx: Float, dy: Float) {
        val sx = bitmap.width / sizes.width.toFloat()
        val sy = bitmap.height / sizes.height.toFloat()
        val rect = RectF(cut.left.toFloat()*sx, cut.front.toFloat()*sy, cut.right.toFloat()*sx, cut.back.toFloat()*sy)
        val transform = Matrix()
        check(transform.setPolyToPoly(
            floatArrayOf(rect.left, rect.top, rect.right, rect.top, rect.left, rect.bottom), 0,
            floatArrayOf(x, y, x + dx, y + dy, x - across * scale, y + back * scale), 0, 3
        ))
        save()
        concat(transform)
        clipRect(rect)
        drawBitmap(bitmap, null, RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()), picture)
        if (cut === end) drawRect(rect, Paint().apply { color = 0x21000000 })
        restore()
    }
    project(top, seamX - run * scale, seamY - rise * scale, run * scale, rise * scale)
    project(end, seamX, seamY, 0f, down * scale)
}

fun writeSheet(choice: Choice, output: OutputStream) {
    val (job, date) = choice
    val (id, slab, photo, layout) = job
    val sizes = layout.sizes
    val format = DateTimeFormatter.ofPattern("dd MMM yyyy  HH:mm:ss z", Locale.ENGLISH)
    val document = PdfDocument()
    try {
        val page = document.startPage(PdfDocument.PageInfo.Builder(842, 595, 1).create())
        try {
            with(page.canvas) {
                val rule = Paint().apply { color = Color.rgb(182, 191, 186); strokeWidth = .7f }
                caption("STONE SHOWROOM     /     CUSTOMER LAYOUT", 34f, 32f, 10f, ink, true)
                caption("Slab $slab", 34f, 66f, 25f, ink, true, 490f)
                caption("Job $id", 552f, 32f, 12f, ink, true)
                caption("Selected   ${date.format(format)}", 552f, 51f, 10f)
                caption("Exported   ${ZonedDateTime.now().format(format)}", 552f, 67f, 10f)
                drawLine(34f, 81f, 808f, 81f, rule)
                caption("Face up     ${sizes.width.label()} × ${sizes.height.label()} mm", 34f, 105f, 13f, ink, true)
                caption("${photo.name}    ${photo.width} × ${photo.height} px", 254f, 105f, 10f, max = 270f)
                caption("Waterfall corner", 552f, 105f, 13f, ink, true)
                val frame = RectF(40f, 128f, 522f, 368f)
                drawPlan(photo, layout, frame, 9.5f)
                val scale = min(frame.width()/sizes.width.toFloat(), frame.height()/sizes.height.toFloat())
                val ox = frame.centerX() - sizes.width.toFloat()*scale/2
                val oy = frame.centerY() - sizes.height.toFloat()*scale/2
                val origin = Paint().apply { color = ink; strokeWidth = 1.1f }
                drawLine(ox - 6, oy, ox + 6, oy, origin)
                drawLine(ox, oy - 6, ox, oy + 6, origin)
                caption("0,0     X →", ox - 6, oy - 7, 9f, ink, true)
                caption("Y ↓", ox - 14, oy + 17, 8f, ink, true)
                fold(job, RectF(552f, 127f, 808f, 366f))
                caption("↑ Front edges     ↓ Back edges     Triangles mark the mating edges", 34f, 390f, 10f)
                caption("End runs from the joint → floor", 552f, 390f, 10f)
                drawLine(34f, 403f, 808f, 403f, rule)
                caption("CUT", 34f, 426f, 10f, ink, true)
                caption("UPPER LEFT  X, Y  (mm)", 125f, 426f, 10f, ink, true)
                caption("WIDTH × DEPTH  (mm)", 326f, 426f, 10f, ink, true)
                caption("MITER", 490f, 426f, 10f, ink, true)
                caption("CLEARANCE", 625f, 426f, 10f, ink, true)
                fun line(y: Float, cut: Cut, label: String, color: Int, edge: String, gap: String) {
                    caption(label, 34f, y, 14f, color, true)
                    caption(cut.origin.label(), 125f, y, 13f, max = 195f)
                    caption("${cut.width.label()} × ${cut.height.label()}", 326f, y, 13f, max = 156f)
                    caption(edge, 490f, y, 13f)
                    caption(gap, 625f, y, 12f, max = 180f)
                }
                line(454f, layout.top, "TOP", topColor, "Right", "Required   ${sizes.gap.label()} mm")
                line(481f, layout.end, "END", endColor, "Left", "Actual   ${layout.clearance.label()} mm")
                drawLine(34f, 501f, 808f, 501f, rule)
                caption("For fabricator review", 34f, 530f, 13f, ink, true)
                caption("Use written measurements from the upper-left origin. Check the physical template, stock and machining allowances before cutting.", 34f, 551f, 10.5f)
            }
        } finally {
            document.finishPage(page)
        }
        document.writeTo(output)
    } finally {
        document.close()
    }
}
