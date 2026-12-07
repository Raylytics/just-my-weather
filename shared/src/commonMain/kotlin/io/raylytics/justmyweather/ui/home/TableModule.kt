package io.raylytics.justmyweather.ui.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlin.math.roundToInt

/**
 * A table module's rows, in columns.
 *
 * [showNames] false drops the first column (the names), for a one-cell tile
 * where the rows' order says which is which. Cells in [changeColumn] that
 * start with an arrow are drawn in the rise colour (the accent) or the fall
 * colour (the scheme's tertiary, see ui/theme fallColor).
 *
 * With names: the first column (the names) aligned
 * to the start in the quieter colour, every other column aligned to the end
 * so digits stack under digits. Each column is as wide as its widest cell.
 *
 * The cells are placed by row, on one baseline per row and one pitch between
 * rows ([TableGeometry]), not stacked column by column. One style is not
 * enough to line the rows up: the arrows of the change column come from a
 * fallback font with taller lines, and stacked as its own column that one
 * sat lower than the temperatures beside it, with its rows further apart
 * (seen on a Pixel 9, 2026-12-07).
 *
 * The text is sized to fit the tile both ways, up to the theme's title size:
 * by height, so a one-cell-tall tile fits its rows smaller; and by width, so
 * a wide value ("−12°", "↓10°") shrinks the table rather than being cut off.
 *
 * Screen readers get [text], the rows in reading order, rather than the
 * cells, which a Row of Columns would hand them column by column.
 */
@Composable
internal fun TableModuleContent(
    rows: List<List<String>>,
    text: String,
    changeColumn: Int? = null,
    showNames: Boolean = true,
) {
    if (rows.isEmpty()) return
    val first = if (showNames) 0 else 1
    val cells = rows.map { it.drop(first) }
    val columns = cells.maxOfOrNull { it.size } ?: return
    if (columns == 0) return
    val change = changeColumn?.minus(first)
    val nameColor = MaterialTheme.colorScheme.onSurfaceVariant
    val valueColor = MaterialTheme.colorScheme.onBackground
    // The accents are fill colours; as small text on a light surface some
    // are too pale to read (Amber on near-white is about 1.8:1). On a light
    // surface they are pulled toward the text colour: Amber to 4.5:1, the rest higher;
    // on a dark one the raw accent already reads.
    val lightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f

    fun asText(accent: Color) = if (lightSurface) lerp(accent, valueColor, TEXT_ACCENT_BLEND) else accent
    val riseColor = asText(MaterialTheme.colorScheme.primary)
    val fallColor = asText(MaterialTheme.colorScheme.tertiary)
    val ceiling = MaterialTheme.typography.titleLarge.copy(lineHeight = LINE_HEIGHT.em)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        // What the table measures at the ceiling size: each column as wide as
        // its widest cell, plus the gaps. Text width scales with font size,
        // so one measurement says how far to shrink.
        // Gaps as the Row will place them (each rounded to whole px).
        val gaps = with(density) { COLUMN_GAP.roundToPx() * (columns - 1).toFloat() }
        val naturalWidth =
            (0 until columns).sumOf { column ->
                cells.maxOf { row -> measurer.measure(row.getOrElse(column) { "" }, ceiling).size.width }.toDouble()
            }.toFloat() + gaps
        var scale = 1f
        if (constraints.hasBoundedWidth && naturalWidth > constraints.maxWidth - WIDTH_SLACK_PX) {
            // A little slack: each cell rounds its width up again at the
            // smaller size, and the last column gets only what is left.
            scale = (constraints.maxWidth - gaps - WIDTH_SLACK_PX) / (naturalWidth - gaps)
        }
        if (constraints.hasBoundedHeight) {
            // A row is one line at LINE_HEIGHT of the font size.
            val rowHeight = with(density) { ceiling.fontSize.toPx() } * LINE_HEIGHT
            scale = minOf(scale, constraints.maxHeight / (cells.size * rowHeight))
        }
        val fontSize = ceiling.fontSize * minOf(1f, scale)
        val style = TextStyle(fontSize = fontSize, lineHeight = LINE_HEIGHT.em, fontFamily = ceiling.fontFamily)
        // Where a plain cell's baseline falls in its line: the line every
        // row is set on, whatever a fallback glyph does to one cell's own.
        val baseline = measurer.measure("0", style).firstBaseline.roundToInt()
        val rowPitch = with(density) { (fontSize.toPx() * LINE_HEIGHT).roundToInt() }
        val gap = with(density) { COLUMN_GAP.roundToPx() }
        Layout(
            modifier = Modifier.clearAndSetSemantics { contentDescription = text },
            content = {
                // Row by row, so the measurables arrive in reading order.
                cells.forEach { row ->
                    for (column in 0 until columns) {
                        val cell = row.getOrElse(column) { "" }
                        val name = showNames && column == 0
                        Text(
                            text = cell,
                            style = style,
                            maxLines = 1,
                            // A rounding overflow trims a pixel at the edge
                            // rather than wrapping off the last glyph.
                            softWrap = false,
                            color =
                                when {
                                    name -> nameColor
                                    column == change && cell.startsWith("↑") -> riseColor
                                    column == change && cell.startsWith("↓") -> fallColor
                                    else -> valueColor
                                },
                        )
                    }
                }
            },
        ) { measurables, _ ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val geometry =
                TableGeometry.of(
                    columns = columns,
                    widths = placeables.map { it.width },
                    baselines = placeables.map {
                        it[FirstBaseline].takeIf { line ->
                            line != AlignmentLine.Unspecified
                        }
                    },
                    baseline = baseline,
                    rowPitch = rowPitch,
                    gap = gap,
                    startAligned = if (showNames) setOf(0) else emptySet(),
                )
            layout(geometry.width, geometry.height) {
                placeables.forEachIndexed { index, placeable ->
                    placeable.placeRelative(geometry.x[index], geometry.y[index])
                }
            }
        }
    }
}

/**
 * Where each cell of a table goes. Pure, so the alignment is settled on the
 * JVM: every cell of a row on the same baseline, the rows one pitch apart,
 * each column as wide as its widest cell.
 */
internal class TableGeometry(
    val width: Int,
    val height: Int,
    /** Each cell's top-left corner, in the order the cells were given. */
    val x: List<Int>,
    val y: List<Int>,
) {
    companion object {
        /**
         * [widths] and [baselines] are per cell, row by row, [columns] to a
         * row; a baseline is the distance from the cell's top to its first
         * line's baseline, null when the cell has none. [baseline] is that
         * distance for a plain cell, and where every row's baseline is put
         * within its [rowPitch]: a cell whose own is deeper (a taller
         * fallback glyph) is raised by the difference, so its text still
         * sits on the row's line. Columns in [startAligned] align to the
         * start, the rest to the end.
         */
        fun of(
            columns: Int,
            widths: List<Int>,
            baselines: List<Int?>,
            baseline: Int,
            rowPitch: Int,
            gap: Int,
            startAligned: Set<Int> = emptySet(),
        ): TableGeometry {
            val rows = if (columns == 0) 0 else widths.size / columns
            val columnWidths = (0 until columns).map { c ->
                (0 until rows).maxOfOrNull { r -> widths[r * columns + c] }
                    ?: 0
            }
            val columnStarts = columnWidths.runningFold(0) { x, w -> x + w + gap }
            val x =
                widths.indices.map { i ->
                    val column = i % columns
                    val slack = if (column in startAligned) 0 else columnWidths[column] - widths[i]
                    columnStarts[column] + slack
                }
            val y = widths.indices.map { i -> (i / columns) * rowPitch + baseline - (baselines[i] ?: baseline) }
            return TableGeometry(
                width = columnWidths.sum() + gap * (columns - 1).coerceAtLeast(0),
                height = rows * rowPitch,
                x = x,
                y = y,
            )
        }
    }
}

/** Line height as a multiple of the font size: tight, since a row is one
 * short line and the tile is small. */
private const val LINE_HEIGHT = 1.2f

/** How far a change colour moves toward the text colour on a light surface. */
private const val TEXT_ACCENT_BLEND = 0.45f

private val COLUMN_GAP = 12.dp

/** Pixels kept free when the width sets the size, for per-cell rounding. */
private const val WIDTH_SLACK_PX = 3f
