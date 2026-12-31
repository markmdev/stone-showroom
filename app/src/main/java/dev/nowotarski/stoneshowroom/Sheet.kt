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
import dev.nowotarski.stoneshowroom.layout.Face
import dev.nowotarski.stoneshowroom.layout.MeasureUnit
import dev.nowotarski.stoneshowroom.layout.Mm
import java.io.OutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

private val ink = Color.rgb(27, 44, 44)
private val topColor = Color.rgb(19, 62, 115)
private val endColor = Color.rgb(168, 60, 16)
private val picture = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

data class SheetFonts(val regular: Typeface, val strong: Typeface)

private fun Canvas.caption(
    fonts: SheetFonts?,
    text: String, x: Float, y: Float, size: Float, color: Int = ink, bold: Boolean = false, max: Float = width.toFloat()
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = if (bold) fonts?.strong ?: Typeface.DEFAULT_BOLD else fonts?.regular ?: Typeface.DEFAULT
        fontFeatureSettings = "'liga' 0, 'clig' 0"
        isSubpixelText = true
    }
    val measured = paint.measureText(text)
    if (measured > max) paint.textScaleX = max / measured
    drawText(text, x, y, paint)
}

private fun Canvas.arrow(x: Float, y: Float, size: Float, degrees: Float, color: Int = ink) {
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = size * .14f
        style = Paint.Style.STROKE
    }
    save()
    translate(x, y)
    rotate(degrees)
    drawLine(0f, size/2, 0f, -size/2, pen)
    drawPath(Path().apply {
        moveTo(-size*.37f, -size*.10f)
        lineTo(0f, -size*.50f)
        lineTo(size*.37f, -size*.10f)
    }, pen)
    restore()
}

class PlanFrame(area: RectF, w: Float, h: Float) {
    val scale = min(area.width() / w, area.height() / h)
    private val x = area.centerX() - w * scale / 2
    private val y = area.centerY() - h * scale / 2
    val stock = RectF(x, y, x + w * scale, y + h * scale)
    fun box(cut: Cut) = RectF(
        x + cut.left.toFloat() * scale, y + cut.front.toFloat() * scale,
        x + cut.right.toFloat() * scale, y + cut.back.toFloat() * scale
    )
}

fun Canvas.drawPlan(
    photo: Photo, layout: Layout?, area: RectF, detail: Float, active: Face? = null,
    fonts: SheetFonts? = null
): PlanFrame {
    val frame = PlanFrame(
        area, layout?.sizes?.width?.toFloat() ?: photo.width.toFloat(),
        layout?.sizes?.height?.toFloat() ?: photo.height.toFloat()
    )
    drawBitmap(photo.bitmap, null, frame.stock, picture)
    if (layout == null) return frame
    if (fonts == null) {
        save()
        clipRect(frame.stock)
        clipOutRect(frame.box(layout.top))
        clipOutRect(frame.box(layout.end))
        drawColor(0x44344641)
        restore()
        drawRect(frame.stock, Paint().apply {
            style = Paint.Style.STROKE
            color = ink
            strokeWidth = detail * .07f
        })
    }

    fun mark(face: Face) {
        val top = face == Face.TOP
        val box = frame.box(layout.cut(face))
        val color = if (top) topColor else endColor
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = Color.WHITE
            strokeWidth = detail * if (face == active) .55f else .31f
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
        caption(fonts, face.name, tagX + .42f*d, tagY - .36f*d, d, Color.WHITE, true)
        arrow(tagX + 3.75f*d, tagY - .75f*d, .86f*d, 0f, Color.WHITE)
    }
    mark(Face.TOP)
    mark(Face.END)
    return frame
}

private fun Canvas.fold(job: Job, photo: Photo, area: RectF) {
    val (top, end) = job.layout.let { it.top to it.end }
    val sizes = job.layout.sizes
    val bitmap = photo.bitmap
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

fun writeSheet(choice: Choice, photo: Photo, fonts: SheetFonts, output: OutputStream) {
    val (job, date) = choice
    val sizes = job.layout.sizes
    val inches = job.unit == MeasureUnit.INCH
    val format = DateTimeFormatter.ofPattern("dd MMM yyyy  HH:mm:ss z", Locale.ENGLISH)
    val document = PdfDocument()
    try {
        val page = document.startPage(PdfDocument.PageInfo.Builder(842, 595, 1).create())
        try {
            with(page.canvas) {
                fun text(
                    line: String, x: Int, y: Int, size: Float, bold: Boolean = false,
                    max: Int = 808 - x, color: Int = ink
                ) = caption(fonts, line, x.toFloat(), y.toFloat(), size, color, bold, max.toFloat())

                fun MeasureUnit.pair(a: Mm, b: Mm, separator: String) =
                    "${format(a)}$separator${format(b)} $symbol"

                val rule = Paint().apply { color = Color.rgb(182, 191, 186); strokeWidth = .7f }
                text("STONE SHOWROOM     /     CUSTOMER LAYOUT", 34, 30, 10f, true)
                text("Slab ${job.slab}", 34, 62, 24f, true, 490)
                text("Job ${job.id}", 552, 30, 12f, true)
                text("Selected   ${date.format(format)}", 552, 48, 10f)
                text("Exported   ${ZonedDateTime.now().format(format)}", 552, 63, 10f)
                drawLine(34f, 74f, 808f, 74f, rule)
                val metric = MeasureUnit.MM.pair(sizes.width, sizes.height, " × ")
                val field = if (inches) "${job.unit.pair(sizes.width, sizes.height, " × ")}    /    $metric" else metric
                text("Face up     $field", 34, 93, 12f, true, 488)
                text("${job.source.name}    ${photo.width} × ${photo.height} px", 34, 108, 9.5f, max = 488)
                text("Waterfall corner", 552, 93, 13f, true)
                val frame = drawPlan(photo, job.layout, RectF(40f, 128f, 522f, 368f), 9.5f, fonts = fonts)
                val ox = frame.stock.left
                val oy = frame.stock.top
                val origin = Paint().apply { color = ink; strokeWidth = 1.1f }
                drawLine(ox - 6, oy, ox + 6, oy, origin)
                drawLine(ox, oy - 6, ox, oy + 6, origin)
                caption(fonts, "0,0     X", ox + 4, oy - 7, 9f, ink, true)
                arrow(ox + 44, oy - 10, 9f, 90f)
                caption(fonts, "Y", ox - 15, oy + 15, 8f, ink, true)
                arrow(ox - 12, oy + 24, 8f, 180f)
                fold(job, photo, RectF(552f, 119f, 808f, 366f))
                arrow(38f, 386f, 9f, 0f)
                text("Front edges", 47, 390, 10f)
                arrow(118f, 386f, 9f, 180f)
                text("Back edges      Triangles mark the mating edges", 127, 390, 10f)
                text("End runs from the joint", 552, 390, 10f)
                arrow(677f, 386f, 10f, 90f)
                text("floor", 690, 390, 10f)
                drawLine(34f, 402f, 808f, 402f, rule)
                text("CUT", 34, 421, 10f, true)
                text("UPPER LEFT   X / Y", 108, 421, 10f, true)
                text("WIDTH × DEPTH", 302, 421, 10f, true)
                text("MITER", 493, 421, 10f, true)
                text("CLEARANCE", 581, 421, 10f, true)
                fun line(y: Int, cut: Cut, label: String, color: Int, edge: String, gap: String, value: Mm) {
                    text(label, 34, y, 13f, true, color = color)
                    text(edge, 493, y, 12f)
                    fun measures(unit: MeasureUnit, row: Int, size: Float) {
                        text(unit.pair(cut.left, cut.front, " / "), 108, row, size, max = 182)
                        text(unit.pair(cut.width, cut.height, " × "), 302, row, size, max = 180)
                        text("$gap   ${unit.format(value)} ${unit.symbol}", 581, row, size)
                    }
                    measures(job.unit, y, 12f)
                    if (inches) measures(MeasureUnit.MM, y + 14, 10f)
                }
                line(443, job.layout.top, "TOP", topColor, "Right", "Required", sizes.gap)
                line(480, job.layout.end, "END", endColor, "Left", "Actual", job.layout.clearance)
                drawLine(34f, 505f, 808f, 505f, rule)
                text("For fabricator review", 34, 529, 13f, true)
                if (inches) text("Inches rounded for display. Exact cut dimensions in mm.", 315, 529, 10f)
                text("Use written measurements from the upper-left origin. Check the physical template, stock and machining allowances before cutting.", 34, 551, 10.5f)
            }
        } finally {
            document.finishPage(page)
        }
        document.writeTo(output)
    } finally {
        document.close()
    }
}
