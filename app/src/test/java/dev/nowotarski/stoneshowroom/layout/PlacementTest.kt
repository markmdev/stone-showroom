package dev.nowotarski.stoneshowroom.layout

import org.junit.Assert.*
import org.junit.Test

class PlacementTest {
    private fun point(x: Int, y: Int) = Origin(x.toBigDecimal(), y.toBigDecimal())

    @Test fun fitAgreesWithEveryPairOfOriginsOnSmallStock() {
        fun brute(w: Int, h: Int, l: Int, d: Int, f: Int, g: Int): Boolean {
            for (tx in 0..w-l) for (ty in 0..h-d) for (ex in 0..w-f) for (ey in 0..h-d) {
                val horizontal = maxOf(tx, ex) - minOf(tx+l, ex+f)
                val vertical = maxOf(ty, ey) - minOf(ty+d, ey+d)
                if (horizontal < 0 && vertical < 0) continue
                val dx = horizontal.coerceAtLeast(0)
                val dy = vertical.coerceAtLeast(0)
                if (dx*dx + dy*dy >= g*g) return true
            }
            return false
        }
        for (w in 1..7) for (h in 1..7) for (l in 1..7) for (d in 1..5) for (f in 1..5) for (g in 0..3) {
            val stock = Sizes(w.toBigDecimal(), h.toBigDecimal(), l.toBigDecimal(),
                d.toBigDecimal(), f.toBigDecimal(), g.toBigDecimal())
            assertEquals(stock.toString(), brute(w,h,l,d,f,g), stock.start() != null)
        }
    }

    @Test fun eitherCutCanReachEveryStockEdgeWithoutCrossingTheOtherCut() {
        val stock = Sizes(Mm("100"), Mm("100"), Mm("30"), Mm("20"), Mm("25"), Mm("5"))
        val start = Layout(stock, point(10, 10), point(45, 50))
        val left = start.move(Face.TOP, point(-100, 1000))
        assertEquals(point(0, 80), left.topAt)
        assertEquals(start.end, left.end)
        val blocked = left.move(Face.TOP, point(800, -60))
        assertEquals(point(70, 75), blocked.topAt)
        assertEquals(stock.gap, blocked.clearance)
        assertEquals(start.end, blocked.end)
        val above = blocked.move(Face.TOP, point(-100, -60))
        assertEquals(point(0, 0), above.topAt)
        assertEquals(point(70, 0), above.move(Face.TOP, point(800, -60)).topAt)
        assertEquals(point(75, 80), start.move(Face.END, point(500, 300)).endAt)
        assertEquals(point(0, 35), start.move(Face.END, point(-1, -999)).endAt)
        val reversed = Layout(stock, point(45, 50), point(10, 10))
        assertEquals(point(0, 35), reversed.move(Face.TOP, point(-1, -999)).topAt)
    }

    @Test fun diagonalGapRoundsOutwardAndRemainsLegalAfterRepeatedReversal() {
        val stock = Sizes(Mm("70"), Mm("70"), Mm("30"), Mm("20"), Mm("25"), Mm("10"))
        val base = Layout(stock, point(0, 0), point(40, 23))
        val corner = base.move(Face.END, point(0, 23))
        assertTrue(corner.clearance >= stock.gap)
        assertEquals("39.54, 23", corner.endAt.label())
        assertThrows(IllegalArgumentException::class.java) {
            corner.copy(endAt = Origin(Mm("39.539"), Mm("23")))
        }
        var current = corner
        repeat(100) {
            current = current.move(Face.END, point(0, 0))
            assertTrue(current.clearance >= stock.gap)
            assertEquals("39.54, 22.999", current.endAt.label())
            assertEquals(base, current.move(Face.END, base.endAt))
        }
    }

    @Test fun roundedCornerLimitsStayOutsideTheGapOnBothSides() {
        val stock = Sizes(Mm("4000"), Mm("1590"), Mm("2600"), Mm("650"), Mm("900"), Mm("10"))
        val right = Layout(stock, point(0, 0), point(2700, 653)).move(Face.END, point(0, 653))
        assertEquals("2609.54, 653", right.endAt.label())
        assertEquals("10", right.clearance.label())
        val left = Layout(stock, point(1200, 0), point(0, 653)).move(Face.END, point(1200, 653))
        assertEquals("290.46, 653", left.endAt.label())
        assertThrows(IllegalArgumentException::class.java) {
            left.copy(endAt = Origin(Mm("290.461"), Mm("653")))
        }
        val exact = stock.copy(gap = Mm("10.00025")).start()!!
        assertEquals("2610.00025, 0", exact.endAt.label())
        assertEquals("10.00025", exact.clearance.label())
    }

    @Test fun zeroGapPermitsSlidingAlongEdgesWithoutPenetration() {
        val stock = Sizes(Mm("70"), Mm("70"), Mm("30"), Mm("20"), Mm("25"), Mm.ZERO)
        val start = stock.start()!!
        assertEquals(point(30, 0), start.move(Face.END, point(1, 0)).endAt)
        val below = start.move(Face.END, point(30, 20))
        assertEquals(point(0, 20), below.move(Face.END, point(0, 0)).endAt)
    }
}
