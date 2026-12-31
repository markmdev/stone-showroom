package dev.nowotarski.stoneshowroom.layout

import java.math.BigDecimal
import java.math.BigDecimal.ZERO
import java.math.MathContext
import java.math.RoundingMode

typealias Mm = BigDecimal

fun Mm.label(): String = stripTrailingZeros().toPlainString()

private fun Mm.square() = this * this

data class Origin(val x: Mm = ZERO, val y: Mm = ZERO) {
    override fun equals(other: Any?) =
        other is Origin && x.compareTo(other.x) == 0 && y.compareTo(other.y) == 0

    override fun hashCode() = 31 * x.stripTrailingZeros().hashCode() + y.stripTrailingZeros().hashCode()

    fun label() = "${x.label()}, ${y.label()}"
}

enum class Face { TOP, END }

data class Cut(val origin: Origin, val width: Mm, val height: Mm) {
    val left = origin.x
    val front = origin.y
    val right = left + width
    val back = front + height
}

data class Sizes(val width: Mm, val height: Mm, val length: Mm, val depth: Mm, val drop: Mm, val gap: Mm) {
    init {
        require(listOf(width, height, length, depth, drop).all { it.toFloat() > 0 && it.toFloat().isFinite() })
        require(gap >= ZERO && gap.toFloat().isFinite())
    }

    fun matches(pixelsWide: Int, pixelsHigh: Int): Boolean {
        val w = pixelsWide.toBigDecimal()
        val h = pixelsHigh.toBigDecimal()
        return (w * height - h * width).abs() * 2.toBigDecimal() <= maxOf(width, height)
    }

    fun start(): Layout? {
        if (width < maxOf(length, drop) || height < depth) return null
        val roomX = width - length - drop
        val roomY = height - depth - depth
        val end = when {
            roomX >= gap -> Origin(x = length + gap)
            roomY >= gap -> Origin(y = depth + gap)
            fits(roomX, roomY) -> Origin(width - drop, height - depth)
            else -> return null
        }
        return Layout(this, Origin(), end)
    }

    internal fun fits(dx: Mm, dy: Mm) = (dx >= ZERO || dy >= ZERO) &&
        maxOf(dx, ZERO).square() + maxOf(dy, ZERO).square() >= gap.square()
}

private fun separation(a0: Mm, a1: Mm, b0: Mm, b1: Mm) = maxOf(a0 - b1, b0 - a1)

data class Layout(val sizes: Sizes, val topAt: Origin, val endAt: Origin) {
    val top = Cut(topAt, sizes.length, sizes.depth)
    val end = Cut(endAt, sizes.drop, sizes.depth)
    private val dx = separation(top.left, top.right, end.left, end.right)
    private val dy = separation(top.front, top.back, end.front, end.back)
    val clearance: Mm
        get() {
            if (dx <= ZERO || dy <= ZERO) return maxOf(dx, dy)
            val precision = maxOf(3, sizes.gap.stripTrailingZeros().scale())
            return root(dx.square() + dy.square()).setScale(precision, RoundingMode.DOWN).stripTrailingZeros()
        }

    init {
        require(listOf(top, end).all {
            it.left >= ZERO && it.front >= ZERO && it.right <= sizes.width && it.back <= sizes.height
        })
        require(sizes.fits(dx, dy))
    }

    fun cut(face: Face) = if (face == Face.TOP) top else end

    fun pull(from: Origin, right: Mm, up: Mm): Layout =
        move(Face.END, Origin(from.x + up, from.y + right))

    fun move(face: Face, target: Origin): Layout {
        val fixed = if (face == Face.TOP) end else top
        val moving = cut(face)
        val x = limit(target.x, moving.left, sizes.width, moving.width, fixed.left, fixed.right, dy)
        val newDx = separation(fixed.left, fixed.right, x, x + moving.width)
        val y = limit(target.y, moving.front, sizes.height, moving.height, fixed.front, fixed.back, newDx)
        val at = Origin(x, y)
        return if (face == Face.TOP) copy(topAt = at) else copy(endAt = at)
    }

    private fun limit(wanted: Mm, current: Mm, stock: Mm, span: Mm, low: Mm, high: Mm, across: Mm): Mm {
        val inside = wanted.coerceIn(ZERO, stock - span)
        if (across >= sizes.gap) return inside
        val need = if (across <= ZERO) sizes.gap
        else root(sizes.gap.square() - across.square()).setScale(3, RoundingMode.CEILING)
        return if (current >= high) minOf(current, high + need).max(inside)
        else maxOf(current, low - span - need).min(inside)
    }

    private fun root(value: Mm) = value.sqrt(MathContext(18, RoundingMode.CEILING))

    fun picoUv(): FloatArray {
        fun u(x: Mm) = (x.toDouble() / sizes.width.toDouble()).toFloat()
        // WHY: PICO bitmap textures start at the bottom. Shop measurements start at the top.
        fun v(y: Mm) = ((sizes.height - y).toDouble() / sizes.height.toDouble()).toFloat()
        fun Cut.corners() = floatArrayOf(
            u(left), v(front), u(right), v(front), u(right), v(back), u(left), v(back)
        )
        return top.corners() + end.corners()
    }

    fun vertices(): FloatArray {
        val half = sizes.depth.toFloat() / 2000f
        val h = sizes.drop.toFloat() / 1000f
        val far = -sizes.length.toFloat() / 1000f
        return floatArrayOf(
            half, h, far, 0f, 1f, 0f,
            half, h, 0f, 0f, 1f, 0f,
            -half, h, 0f, 0f, 1f, 0f,
            -half, h, far, 0f, 1f, 0f,
            half, h, 0f, 0f, 0f, 1f,
            half, 0f, 0f, 0f, 0f, 1f,
            -half, 0f, 0f, 0f, 0f, 1f,
            -half, h, 0f, 0f, 0f, 1f
        )
    }

    fun indices() = shortArrayOf(0, 3, 2, 0, 2, 1, 4, 7, 6, 4, 6, 5)
}
