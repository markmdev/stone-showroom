package dev.nowotarski.stoneshowroom.layout

import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Locale

enum class MeasureUnit(val symbol: String, private val factor: Mm) {
    MM("mm", Mm.ONE), INCH("in", Mm("25.4"));

    fun format(mm: Mm, locale: Locale = Locale.getDefault()): String {
        val number = if (this == MM) mm else mm.divide(factor, 3, RoundingMode.HALF_UP)
        return number.label().replace('.', DecimalFormatSymbols.getInstance(locale).decimalSeparator)
    }

    fun read(text: String, locale: Locale = Locale.getDefault()): Reading? {
        val symbols = DecimalFormatSymbols.getInstance(locale)
        if (symbols.groupingSeparator in text) return null
        val number = buildString {
            for (ch in text.trim()) {
                when (ch) {
                    '.', ',', symbols.decimalSeparator -> if ('.' in this) return null else append('.')
                    else -> append(ch.digitToIntOrNull() ?: return null)
                }
            }
        }
        return Reading(text, number.toBigDecimalOrNull()?.multiply(factor)?.stripTrailingZeros())
    }

    fun caption(point: Origin): String {
        fun short(value: Mm) = format(value.setScale(3, RoundingMode.HALF_UP))
        return "${short(point.x)}  /  ${short(point.y)} $symbol"
    }
}

data class Reading(val text: String = "", val mm: Mm? = null) {
    fun inUnit(unit: MeasureUnit) = mm?.let { Reading(unit.format(it), it) } ?: Reading()
}

data class Measurements(
    val width: Reading = Reading(), val height: Reading = Reading(),
    val length: Reading = Reading(), val depth: Reading = Reading(),
    val drop: Reading = Reading(), val gap: Reading = Reading()
) {
    fun inUnit(unit: MeasureUnit) = Measurements(
        width.inUnit(unit), height.inUnit(unit), length.inUnit(unit), depth.inUnit(unit),
        drop.inUnit(unit), gap.inUnit(unit)
    )

    fun parse(): Sizes? {
        return try {
            Sizes(
                width.mm ?: return null, height.mm ?: return null, length.mm ?: return null,
                depth.mm ?: return null, drop.mm ?: return null, gap.mm ?: return null
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        fun from(sizes: Sizes, unit: MeasureUnit): Measurements {
            fun field(value: Mm) = Reading(unit.format(value), value.stripTrailingZeros())
            return Measurements(
                field(sizes.width), field(sizes.height), field(sizes.length), field(sizes.depth),
                field(sizes.drop), field(sizes.gap)
            )
        }
    }
}

data class Positions(
    val tx: Reading = Reading(), val ty: Reading = Reading(),
    val ex: Reading = Reading(), val ey: Reading = Reading()
) {
    fun inUnit(unit: MeasureUnit) =
        Positions(tx.inUnit(unit), ty.inUnit(unit), ex.inUnit(unit), ey.inUnit(unit))

    fun resolve(sizes: Sizes): Layout? {
        val top = Origin(tx.mm ?: return null, ty.mm ?: return null)
        val end = Origin(ex.mm ?: return null, ey.mm ?: return null)
        return try {
            Layout(sizes, top, end)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        fun from(layout: Layout, unit: MeasureUnit): Positions {
            fun field(value: Mm) = Reading(unit.format(value), value)
            return Positions(field(layout.top.left), field(layout.top.front), field(layout.end.left), field(layout.end.front))
        }
    }
}
