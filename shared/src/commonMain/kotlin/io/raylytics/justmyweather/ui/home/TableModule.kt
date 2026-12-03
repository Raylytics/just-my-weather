package io.raylytics.justmyweather.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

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
 * so digits stack under digits. Each column is as wide as its widest cell,
 * and every cell shares one style, so the rows line up across columns too.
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
        Row(
            modifier = Modifier.clearAndSetSemantics { contentDescription = text },
            horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (column in 0 until columns) {
                val name = showNames && column == 0
                Column(horizontalAlignment = if (name) Alignment.Start else Alignment.End) {
                    cells.forEach { row ->
                        val cell = row.getOrElse(column) { "" }
                        Text(
                            text = cell,
                            style = style,
                            maxLines = 1,
                            // A rounding overflow trims a pixel at the edge
                            // rather than wrapping off the last glyph.
                            softWrap = false,
                            textAlign = if (name) TextAlign.Start else TextAlign.End,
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
            }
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
