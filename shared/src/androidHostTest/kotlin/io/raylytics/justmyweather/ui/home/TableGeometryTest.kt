package io.raylytics.justmyweather.ui.home

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Where the cells of a table tile go. The tile this exists for: Vs.
 * yesterday on a Pixel 9, where "↓22°" sat three pixels under the "45°"
 * beside it, because the arrow's fallback font made that cell's line taller.
 */
class TableGeometryTest {
    // High | 45° | ↓22°
    // Low  | 28° | ↓24°
    private val widths = listOf(60, 40, 58, 52, 38, 60)

    // A plain cell's baseline is 30 px down; the arrow cells' is 33.
    private val baselines = listOf(30, 30, 33, 30, 30, 33)

    private fun geometry(startAligned: Set<Int> = setOf(0)) =
        TableGeometry.of(
            columns = 3,
            widths = widths,
            baselines = baselines,
            baseline = 30,
            rowPitch = 37,
            gap = 12,
            startAligned = startAligned,
        )

    @Test
    fun `every cell of a row sits on one baseline, whatever its own line measures`() {
        val g = geometry()
        val drawn = g.y.indices.map { g.y[it] + baselines[it] }
        assertEquals(listOf(30, 30, 30), drawn.take(3), "the first row's baselines")
        assertEquals(listOf(67, 67, 67), drawn.drop(3), "the second row's, one pitch down")
        assertEquals(-3, g.y[2], "the taller cell is raised, not the row lowered")
    }

    @Test
    fun `rows are one pitch apart and the tile is as tall as its rows`() {
        val g = geometry()
        assertEquals(74, g.height)
        assertEquals(37, g.y[3] - g.y[0])
        assertEquals(37, g.y[5] - g.y[2], "the change column's rows are no further apart than the rest")
    }

    @Test
    fun `names align to the start, values to the end, each column as wide as its widest cell`() {
        val g = geometry()
        // Columns: 60, 40 and 60 wide, 12 apart.
        assertEquals(60 + 12 + 40 + 12 + 60, g.width)
        assertEquals(listOf(0, 0), listOf(g.x[0], g.x[3]), "names start together")
        assertEquals(listOf(72, 74), listOf(g.x[1], g.x[4]), "values end together at 112")
        assertEquals(listOf(126, 124), listOf(g.x[2], g.x[5]), "changes end together at 184")
    }

    @Test
    fun `with no names every column aligns to the end, and a cell with no baseline sits at the top of its row`() {
        val g =
            TableGeometry.of(
                columns = 2,
                widths = listOf(40, 58, 38, 60),
                baselines = listOf(30, 33, null, 33),
                baseline = 30,
                rowPitch = 37,
                gap = 12,
            )
        assertEquals(listOf(0, 54, 2, 52), g.x)
        assertEquals(37, g.y[2])
        assertEquals(40 + 12 + 60, g.width)
    }

    @Test
    fun `an empty table takes no room`() {
        val g = TableGeometry.of(0, emptyList(), emptyList(), baseline = 30, rowPitch = 37, gap = 12)
        assertEquals(0, g.width)
        assertEquals(0, g.height)
    }
}
