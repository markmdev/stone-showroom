package dev.nowotarski.stoneshowroom.layout

import org.junit.Assert.*
import org.junit.Test

class LayoutTest {
    private val stock = sizes(3200, 1590, 2600, 650, 900, 10)
    private val start = stock.start()!!

    private fun sizes(w: Int, h: Int, l: Int, d: Int, f: Int, g: Int) =
        Sizes(w.toBigDecimal(), h.toBigDecimal(), l.toBigDecimal(), d.toBigDecimal(), f.toBigDecimal(), g.toBigDecimal())

    private fun point(x: Int, y: Int) = Origin(x.toBigDecimal(), y.toBigDecimal())

    @Test fun startsLevelWhenPossibleThenTriesTwoRowsAndOppositeCorners() {
        assertEquals(point(0, 660), start.endAt)
        assertEquals(point(2010, 0), sizes(3200, 1590, 2000, 900, 900, 10).start()!!.endAt)
        assertNull(stock.copy(depth = Mm("900")).start())
        val diagonal = stock.copy(width = Mm("3506"), height = Mm("1308")).start()!!
        assertEquals(point(2606, 658), diagonal.endAt)
        assertEquals("10", diagonal.clearance.label())
        assertNull(diagonal.sizes.copy(width = Mm("3505.999")).start())
    }

    @Test fun matchesUniformPhotoScaleWithinHalfAPixel() {
        assertTrue(stock.matches(1280, 636))
        assertTrue(stock.matches(1281, 636))
        assertFalse(stock.matches(1280, 637))
        assertFalse(stock.matches(636, 1280))
    }

    @Test fun validatesBothFootprintsAtEveryOrigin() {
        assertThrows(IllegalArgumentException::class.java) { stock.copy(gap = Mm("-1")) }
        assertThrows(IllegalArgumentException::class.java) { stock.copy(drop = Mm.ZERO) }
        assertThrows(IllegalArgumentException::class.java) { start.copy(topAt = point(-1, 0)) }
        assertThrows(IllegalArgumentException::class.java) { start.copy(topAt = point(601, 0)) }
        assertThrows(IllegalArgumentException::class.java) { start.copy(endAt = point(2301, 660)) }
        assertThrows(IllegalArgumentException::class.java) { start.copy(endAt = point(0, 941)) }
        assertThrows(IllegalArgumentException::class.java) { start.copy(topAt = point(0, 1)) }
        val touch = Layout(stock.copy(gap = Mm.ZERO), point(0, 0), point(0, 650))
        assertThrows(IllegalArgumentException::class.java) { touch.copy(endAt = point(0, 649)) }
        assertEquals(touch, touch.pull(touch.endAt, Mm("-1"), Mm.ZERO))
    }

    @Test fun decimalScaleDoesNotTurnTheSavedPositionIntoAnEdit() {
        val same = start.pull(start.endAt, Mm("0.000"), Mm("0.000"))
        assertEquals(start, same)
        assertEquals(start.hashCode(), same.hashCode())
        assertNotEquals(start, start.pull(start.endAt, Mm("0.001"), Mm.ZERO))
    }

    @Test fun followsBothAxesFromOriginalGrabAndDoesNotRebaseAtTheLimit() {
        val moved = start.pull(start.endAt, Mm("255"), Mm("212.5"))
        assertEquals("212.5, 915", moved.endAt.label())
        assertEquals(start.top, moved.top)
        val over = moved.pull(moved.endAt, Mm("85"), Mm("4000"))
        assertEquals(point(2300, 940), over.endAt)
        assertEquals("212.5, 940", over.pull(moved.endAt, Mm("25"), Mm.ZERO).endAt.label())
        assertEquals("212.5, 930", over.pull(moved.endAt, Mm("15"), Mm.ZERO).endAt.label())
        assertEquals(start, over.pull(moved.endAt, Mm("-999"), Mm("-999")))
    }

    @Test fun clampsAtTheNearestEdgeEvenWhenAnotherRegionIsLegal() {
        val job = Layout(sizes(50, 30, 10, 10, 8, 5), point(15, 5), point(30, 5))
        assertEquals(job, job.pull(job.endAt, Mm.ZERO, Mm("-40")))
        val left = job.copy(endAt = point(0, 5))
        assertEquals(point(2, 5), left.pull(left.endAt, Mm.ZERO, Mm("40")).endAt)
        val corner = job.copy(endAt = point(30, 19))
        assertEquals(point(28, 19), corner.pull(corner.endAt, Mm("-5"), Mm("-40")).endAt)
    }

    @Test fun foldFacesOutwardWithSharedMiterAndDistinctUnreflectedUVs() {
        val v = start.vertices()
        fun xyz(i: Int) = v.sliceArray(i * 6 until i * 6 + 3)
        assertArrayEquals(xyz(1), xyz(4), 0f)
        assertArrayEquals(xyz(2), xyz(7), 0f)
        assertArrayEquals(floatArrayOf(.325f, .9f, -2.6f), xyz(0), 0f)
        assertArrayEquals(floatArrayOf(-.325f, 0f, 0f), xyz(6), 0f)
        for ((i, j, k) in start.indices().map { it.toInt() }.chunked(3)) {
            fun side(vertex: Int) = FloatArray(3) { xyz(vertex)[it] - xyz(i)[it] }
            val a = side(j)
            val b = side(k)
            val normal = floatArrayOf(a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])
            assertTrue(normal[if (i < 4) 1 else 2] > 0)
        }
        val uv = start.pull(start.endAt, Mm("190"), Mm.ZERO).picoUv()
        assertArrayEquals(floatArrayOf(
            0f, 1f, 2600f/3200, 1f, 2600f/3200, 940f/1590, 0f, 940f/1590
        ), uv.copyOf(8), 0f)
        assertArrayEquals(start.picoUv().copyOf(8), uv.copyOf(8), 0f)
        assertArrayEquals(floatArrayOf(
            0f, 740f/1590, 900f/3200, 740f/1590, 900f/3200, 90f/1590, 0f, 90f/1590
        ), uv.copyOfRange(8, 16), 0f)
    }
}
