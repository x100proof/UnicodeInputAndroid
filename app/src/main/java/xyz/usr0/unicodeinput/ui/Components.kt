package xyz.usr0.unicodeinput.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.usr0.unicodeinput.Leader
import xyz.usr0.unicodeinput.ShizukuState

/** What the screens show that changes outside them: the service, updates, the activity log. */
data class MainState(
    val serviceOn: Boolean = false,
    val commandCount: Int = 0,
    val activity: List<String> = emptyList(),
    val updatesEnabled: Boolean = false,
    val shizuku: ShizukuState = ShizukuState.NOT_RUNNING,
    val updateStatus: String = "",
    val version: String = "",
)

class MainActions(
    val openAccessibility: () -> Unit,
    val openAppInfo: () -> Unit,
    val openUrl: (String) -> Unit,
    val checkForUpdates: () -> Unit,
    val allowShizuku: () -> Unit,
)

/** The search field's accessibility label; the service leaves this field alone. */
const val SEARCH_FIELD_LABEL = "Search symbols"

const val SOURCE_URL = "https://github.com/x100proof/UnicodeInputAndroid"

/** The ∀ app badge. */
@Composable
fun AppBadge(size: Dp, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(MaterialTheme.colorScheme.primary),
    ) {
        Text(
            "∀",
            fontSize = (size.value * 0.52f).sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** A titled group of settings rows on one card, like Android's own Settings. */
@Composable
fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp, top = 8.dp),
        )
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) { Column(Modifier.fillMaxWidth()) { content() } }
    }
}

/** A single-choice row of segments. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Segments(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (String) -> Unit = { Text(it) },
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, name) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
            ) { label(name) }
        }
    }
}

/** One line on what each start key is like to type. */
fun leaderHelp(leader: Leader): String = when (leader) {
    Leader.BACKSLASH -> "As on the Mac. On Gboard it's on the second symbols page."
    Leader.COMMAS -> "Right on the letter keys: ,,to then a space gives →."
    Leader.SEMICOLON -> "On the first symbols page: ;to then a space gives →."
}

fun leaderTitle(leader: Leader): String = when (leader) {
    Leader.BACKSLASH -> "Backslash"
    Leader.COMMAS -> "Two commas"
    Leader.SEMICOLON -> "Semicolon"
}

/** The start key as shown on a button: the normal font, since monospace spreads ,, apart. */
@Composable
fun LeaderGlyph(leader: Leader, fontSize: Int = 20) {
    Text(leader.chars, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
}
