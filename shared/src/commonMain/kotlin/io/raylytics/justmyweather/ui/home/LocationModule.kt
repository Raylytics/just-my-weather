package io.raylytics.justmyweather.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.toUpperCase
import androidx.compose.ui.unit.dp

/**
 * The location module: the place's name and a chooser caret. Tapping the
 * thing you want to change beats another button in the action bar, and it
 * puts the control where someone looks when they notice the wrong city.
 *
 * Quieter than a reading on purpose. Every reading may grow to the hero's
 * size, and a city that did would shout over the temperature it is there to
 * caption. One row draws it at the label size it has always had; each row
 * the user adds lets it grow by that much again.
 */
@Composable
internal fun LocationModuleContent(name: String, rows: Int) {
    val style = MaterialTheme.typography.labelLarge
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FittedText(
            text = name.toUpperCase(Locale.current),
            style = style,
            ceiling = style.fontSize * rows,
            floor = LABEL_FLOOR,
            color = color,
            maxLines = 2 * rows,
            // The caret keeps its room when a long name has to give way.
            modifier = Modifier.weight(1f, fill = false),
        )
        // Its own Text, so the name stays exactly the name for tests and for
        // TalkBack (the tile's click label already says what a tap does).
        Text(text = "▾", style = style, color = color, modifier = Modifier.clearAndSetSemantics {})
    }
}
