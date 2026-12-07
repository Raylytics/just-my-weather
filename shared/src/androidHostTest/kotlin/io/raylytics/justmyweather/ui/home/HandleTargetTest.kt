package io.raylytics.justmyweather.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * What counts as a press on a tile's resize handle. The handle once took 40
 * dp of the corner, most of a small tile's height, so presses meant to move
 * a tile resized it. It is now a square around the dot.
 */
class HandleTargetTest {
    // A small tile, 170 by 64, with its dot 3 inside the bottom-right corner
    // and a reach of 20: the numbers of a Conditions tile in dp.
    private val tile = Rect(left = 100f, top = 200f, right = 270f, bottom = 264f)

    private fun onHandle(x: Float, y: Float) = pressIsOnHandle(Offset(x, y), tile, inset = 3f, reach = 20f)

    @Test
    fun `a press on the dot takes the handle`() {
        assertTrue(onHandle(267f, 261f))
    }

    @Test
    fun `a press a thumb's margin from the dot still takes it, inside the tile or just past its corner`() {
        assertTrue(onHandle(250f, 245f), "up and left of the dot")
        assertTrue(onHandle(285f, 279f), "past the corner, in the gap")
    }

    @Test
    fun `the rest of the tile is the tile's, to move`() {
        assertFalse(onHandle(240f, 261f), "30 in from the corner along the bottom edge")
        assertFalse(onHandle(267f, 232f), "the right edge, mid-height")
        assertFalse(onHandle(185f, 232f), "the middle")
        assertFalse(onHandle(100f, 264f), "the bottom-left corner")
    }

    @Test
    fun `the handle reaches less far into a neighbour than its own tile`() {
        // 17 past the corner along each axis, against 23 inside it.
        assertTrue(onHandle(287f, 261f))
        assertFalse(onHandle(288f, 261f))
        assertTrue(onHandle(247f, 261f))
        assertFalse(onHandle(246f, 261f))
    }
}
