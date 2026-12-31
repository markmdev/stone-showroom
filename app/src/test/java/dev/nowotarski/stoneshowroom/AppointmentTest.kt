package dev.nowotarski.stoneshowroom

import dev.nowotarski.stoneshowroom.layout.*
import dev.nowotarski.stoneshowroom.layout.MeasureUnit.INCH
import dev.nowotarski.stoneshowroom.layout.MeasureUnit.MM
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID

class AppointmentTest {
    private val source = Source(UUID.randomUUID().toString(), "slab.png")
    private val sizes = Sizes(Mm("3200"), Mm("1590"), Mm("2600"), Mm("650"), Mm("900"), Mm("10"))
    private val first = Draft(source, 1280, 636).edit("Counter A", Measurements.from(sizes, MM))
    private val moved = first.place(first.positions.copy(ex = MM.read("62.785")!!, ey = MM.read("915.5")!!))
    private val saved = Choice(moved.job!!, ZonedDateTime.parse("2026-09-10T12:30:45+02:00[Europe/Madrid]"))
    private val reopened = Draft(source, 1280, 636, saved)

    @Test fun comparisonOnlySubstitutesTheVisibleLayout() {
        val trial = reopened.reset()
        assertTrue(reopened.unchanged)
        assertFalse(trial.unchanged)
        assertEquals(moved.job, trial.view(true))
        assertEquals(first.layout, trial.view(false)!!.layout)
        assertEquals(moved.job, trial.discard(reopened).job)
        assertEquals(moved.job, trial.saved!!.job)
        assertNull(first.view(true))
        assertEquals(first.job, moved.discard(first).job)
    }

    @Test fun discardTargetsTheLatestSaveEvenAfterMoreEdits() {
        val savedAgain = saved.copy(job = reopened.reset().job!!, date = saved.date.plusMinutes(5))
        val current = reopened.restore(savedAgain).place(moved.positions)
        assertEquals(savedAgain.job, current.discard(reopened).job)
        assertEquals(savedAgain.job, current.view(true))
        assertEquals(moved.job, current.view(false))
    }

    @Test fun revisedMeasurementsKeepTheirOwnIdAndRevertingRestoresTheSavedCuts() {
        val revision = reopened.edit(values = reopened.fields.copy(length = MM.read("2550")!!))
        assertNull(revision.saved)
        assertNotEquals(saved.job.id, revision.job!!.id)
        assertEquals(revision.job!!.id, revision.place(moved.positions).job!!.id)
        assertEquals(saved.job, revision.edit(values = reopened.fields).job)
        assertNotEquals(saved.job.id, reopened.edit(name = "Counter B").job!!.id)
        val same = reopened.edit(values = reopened.fields.copy(depth = MM.read("650,000")!!))
        assertTrue(same.unchanged)
    }

    @Test fun invalidStockAndOrientationsStayEditable() {
        val impossible = reopened.edit(values = reopened.fields.copy(depth = MM.read("900")!!))
        assertNull(impossible.job)
        assertFalse(impossible.canPlace)
        assertEquals(saved.job, impossible.edit(values = reopened.fields).job)
        val rotated = Draft(source, 636, 1280).edit("Portrait", first.fields)
        assertNull(rotated.job)
        assertNull(Draft(source, 1280, 637).edit("Mismatch", first.fields).job)
        assertNotNull(Draft(source, 1281, 636).edit("Rounded", first.fields).job)
    }

    @Test fun anyLegalAbsolutePositionCanBeTypedIncludingAcrossAnInvalidIntermediateState() {
        val overlapping = first.place(first.positions.copy(ey = MM.read("0")!!))
        assertNull(overlapping.job)
        val swap = overlapping.place(overlapping.positions.copy(ty = MM.read("660")!!))
        assertEquals("0, 660", swap.job!!.layout.topAt.label())
        assertEquals("0, 0", swap.job!!.layout.endAt.label())
        assertNull(swap.place(swap.positions.copy(ex = MM.read("2300.01")!!)).job)
        assertEquals(first.job, overlapping.reset().job)
    }

    @Test fun switchingUnitsNeverParsesTheRoundedDisplayBackIntoAnOriginOrSize() {
        val original = reopened.job!!
        var draft = reopened
        repeat(30) { draft = draft.convert(INCH).convert(MM) }
        assertEquals(original, draft.job)
        val inches = draft.convert(INCH)
        assertFalse(inches.unchanged)
        assertEquals(original.id, inches.job!!.id)
        val changed = inches.place(inches.positions.copy(ex = INCH.read("3,03125", Locale.FRANCE)!!))
        assertEquals("76.99375", changed.layout!!.end.left.label())
        assertEquals(original.layout.sizes, changed.layout!!.sizes)
        assertEquals(original.layout.end.front, changed.layout!!.end.front)
        val frozen = Choice(changed.job!!, saved.date)
        assertEquals(frozen, Choice.decode(frozen.encode()))
    }

    @Test fun localeSeparatorsAndExactInchDimensions() {
        assertEquals("25.4", INCH.read("1")!!.mm!!.label())
        assertEquals("1,125", INCH.format(Mm("28.575"), Locale.FRANCE))
        assertEquals("28.575", INCH.read("1,125", Locale.FRANCE)!!.mm!!.label())
        assertEquals("28.575", INCH.read("1.125", Locale.FRANCE)!!.mm!!.label())
        assertEquals("28.575", INCH.read("١٫١٢٥", Locale.forLanguageTag("ar-EG"))!!.mm!!.label())
        val arabic = Locale.forLanguageTag("ar-EG")
        assertEquals("304.8", INCH.read("٠١٢", arabic)!!.mm!!.label())
        assertNull(INCH.read("١٫١,٢٥", arabic))
        assertEquals("28.575", INCH.read("१.१२५", Locale.US)!!.mm!!.label())
        val us = listOf("132", "66", "99", "25.5", "36", ".25").map { INCH.read(it)!! }
        val fields = Measurements(us[0], us[1], us[2], us[3], us[4], us[5])
        val job = Draft(source, 2048, 1024, unit = INCH).edit("Kitchen", fields).job!!
        assertEquals("2514.6", job.layout.top.width.label())
        assertEquals("914.4", job.layout.end.width.label())
        assertEquals("0, 654.05", job.layout.endAt.label())
    }

    @Test fun malformedOrPartialMeasurementsCannotOpenAStage() {
        listOf("-1", "3,2.1", "1e9", "NaN", "Infinity").forEach { assertNull(MM.read(it)) }
        listOf("", ".", "0").forEach {
            assertNull(first.edit(values = first.fields.copy(drop = MM.read(it)!!)).job)
        }
        assertNull(first.edit(name = " ").job)
        assertNotNull(first.edit(values = first.fields.copy(gap = MM.read("0")!!)).job)
    }
}
