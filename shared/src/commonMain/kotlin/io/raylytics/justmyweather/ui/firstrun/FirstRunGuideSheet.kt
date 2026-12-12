package io.raylytics.justmyweather.ui.firstrun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.raylytics.justmyweather.resources.Res
import io.raylytics.justmyweather.resources.first_run_body
import io.raylytics.justmyweather.resources.first_run_customize
import io.raylytics.justmyweather.resources.first_run_dismiss
import io.raylytics.justmyweather.resources.first_run_title
import org.jetbrains.compose.resources.stringResource

/**
 * The once-only guide a brand-new user sees over the glance: what the glance
 * is, and that Customize lets them build their own. One button opens
 * Customize, the other dismisses; any way out of it — either button, a swipe
 * down or back — counts as seen ([onDismiss]).
 *
 * Evergreen by rule (just-my-weather-n61, bd memory first-run-guide): text
 * and Material components only, no images, and the copy names nothing tied to
 * today's layout — no module names, counts or button positions — so it never
 * goes stale when the glance or Customize is redesigned. Short enough to read
 * in one glance and to fit one screen without scrolling.
 *
 * Built like [io.raylytics.justmyweather.ui.whatsnew.WhatsNewSheet]: fully
 * open, sized to its content, clear of the navigation bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirstRunGuideSheet(
    show: Boolean,
    onCustomize: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!show) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("firstRunGuideSheet"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                    .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.first_run_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(Res.string.first_run_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("firstRunGuideDismiss")) {
                    Text(stringResource(Res.string.first_run_dismiss))
                }
                Button(
                    onClick = {
                        onCustomize()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("firstRunGuideCustomize"),
                ) {
                    Text(stringResource(Res.string.first_run_customize))
                }
            }
        }
    }
}
