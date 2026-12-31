package dev.nowotarski.stoneshowroom

import dev.nowotarski.stoneshowroom.layout.*
import java.util.UUID

class Draft(
    val source: Source, val width: Int, val height: Int,
    private val original: Choice? = null,
    private val newId: String = UUID.randomUUID().toString().replace("-", "").take(12).uppercase(),
    val slab: String = original?.job?.slab.orEmpty(),
    val unit: MeasureUnit = original?.job?.unit ?: MeasureUnit.MM,
    val fields: Measurements = original?.job?.let { Measurements.from(it.layout.sizes, unit) } ?: Measurements(),
    positions: Positions? = null
) {
    private val sizes = fields.parse()
    private val start = sizes?.takeIf { it.matches(width, height) }?.start()
    val saved = original?.takeIf { sizes != null && it.job.matches(source, slab, sizes) }
    val positions = positions ?: (saved?.job?.layout ?: start)?.let { Positions.from(it, unit) } ?: Positions()
    val canPlace get() = start != null
    val layout = start?.let { this.positions.resolve(it.sizes) }
    val job = layout?.takeIf { slab.isNotBlank() }?.let {
        Job(saved?.job?.id ?: newId, slab.trim(), source, it, unit)
    }
    val unchanged get() = saved != null && job == saved.job

    fun view(comparing: Boolean): Job? = if (comparing) saved?.job else job
    fun discard(entry: Draft) = saved?.let { restore(it) } ?: entry

    val issue = when {
        slab.isBlank() -> "Enter a slab ID."
        sizes == null -> "Enter the slab and face sizes and a gap of zero or more."
        !sizes.matches(width, height) -> "Check the slab dimensions or use a rectified photo."
        start == null -> "These pieces won’t fit this slab at this orientation and gap."
        layout == null -> "Keep both cuts on the slab and leave the required gap."
        else -> ""
    }

    fun edit(name: String = slab, values: Measurements = fields): Draft {
        val unchanged = values.parse() == sizes && name.trim() == slab.trim()
        return Draft(source, width, height, original, newId, name, unit, values, if (unchanged) positions else null)
    }

    fun convert(to: MeasureUnit) =
        Draft(source, width, height, original, newId, slab, to, fields.inUnit(to), positions.inUnit(to))

    fun place(at: Positions) = Draft(source, width, height, original, newId, slab, unit, fields, at)

    fun place(value: Layout) = place(Positions.from(value, unit))

    fun reset() = place(checkNotNull(start))

    fun restore(choice: Choice) = Draft(source, width, height, choice)
}
