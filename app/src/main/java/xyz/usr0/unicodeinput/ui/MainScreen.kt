package xyz.usr0.unicodeinput.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.usr0.unicodeinput.Catalog
import xyz.usr0.unicodeinput.Leader
import xyz.usr0.unicodeinput.ReplaceMethod
import xyz.usr0.unicodeinput.ShizukuState
import xyz.usr0.unicodeinput.SymbolStore
import java.text.NumberFormat

/** What the screen shows that changes outside it: the service, updates, the activity log. */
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
    val checkForUpdates: () -> Unit,
    val allowShizuku: () -> Unit,
)

@Composable
fun MainScreen(state: MainState, actions: MainActions) {
    val context = LocalContext.current
    var leader by remember { mutableStateOf(SymbolStore.leader(context)) }
    var activeSets by remember { mutableStateOf(activeSetNames(context)) }

    Scaffold(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) { insets ->
        // Content scrolls under nothing: it stops at the status bar instead of sliding behind it.
        LazyColumn(
            modifier = Modifier.padding(top = insets.calculateTopPadding()).imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = 24.dp,
                bottom = insets.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header() }
            item { StatusCard(state, activeSets, actions) }
            item { TryItCard(leader) }
            item { SectionLabel("Typing") }
            item { TypingCard(leader) { leader = it } }
            item { SectionLabel("Symbol sets") }
            item { SetsCard(leader) { activeSets = activeSetNames(context) } }
            item { MoreCard(state, actions) }
            item {
                Text(
                    state.version,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

// --- Header and status --------------------------------------------------------------

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primary),
        ) {
            Text("∀", fontSize = 30.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Unicode Input", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Type symbols by name, in any app",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusCard(state: MainState, activeSets: String, actions: MainActions) {
    if (state.serviceOn) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("On", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        "${NumberFormat.getIntegerInstance().format(state.commandCount)} commands · $activeSets",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    } else {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Text("Turn on Unicode Input", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Android needs you to switch it on in Accessibility settings. It reads the " +
                        "field you're typing in only to find commands, and keeps nothing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = actions.openAccessibility, modifier = Modifier.fillMaxWidth()) {
                    Text("Open accessibility settings")
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Switch greyed out? Open App info, tap ⋮ and choose Allow restricted settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                TextButton(onClick = actions.openAppInfo, contentPadding = PaddingValues(0.dp)) {
                    Text("Open App info")
                }
            }
        }
    }
}

// --- Try it ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TryItCard(leader: Leader) {
    val k = leader.chars
    var text by rememberSaveable { mutableStateOf("") }
    SectionCard {
        Text("Try it", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("Type ${k}to then a space") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((command, symbol) in listOf("to" to "→", "all" to "∀", "N" to "ℕ", "lam" to "λ", ":tada:" to "🎉")) {
                Example(k + command, symbol)
            }
        }
    }
}

@Composable
private fun Example(command: String, symbol: String) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(command, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text("  $symbol", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

// --- Typing -----------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypingCard(leader: Leader, onLeader: (Leader) -> Unit) {
    val context = LocalContext.current
    var suggestions by remember { mutableStateOf(SymbolStore.suggestions(context)) }
    SectionCard {
        Text("Start key", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(leaderHelp(leader), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Leader.entries.forEachIndexed { i, l ->
                SegmentedButton(
                    selected = l == leader,
                    onClick = { SymbolStore.setLeader(context, l); onLeader(l) },
                    shape = SegmentedButtonDefaults.itemShape(i, Leader.entries.size),
                    icon = {},
                ) {
                    // The normal font: monospace spreads ,, apart.
                    Text(l.chars, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable {
                suggestions = !suggestions
                SymbolStore.setSuggestions(context, suggestions)
            },
        ) {
            Column(Modifier.weight(1f)) {
                Text("Suggestions", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Show matching commands while you type",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = suggestions, onCheckedChange = {
                suggestions = it
                SymbolStore.setSuggestions(context, it)
            })
        }
    }
}

private fun leaderHelp(leader: Leader): String = when (leader) {
    Leader.BACKSLASH -> "Backslash, as on the Mac. On Gboard it's on the second symbols page."
    Leader.COMMAS -> "Two commas, right on the letter keys: ,,to then a space gives →."
    Leader.SEMICOLON -> "Semicolon, on the first symbols page: ;to then a space gives →."
}

// --- Symbol sets -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetsCard(leader: Leader, onChange: () -> Unit) {
    val context = LocalContext.current
    val catalog = remember { SymbolStore.catalog(context) }
    var choices by remember { mutableStateOf(SymbolStore.choices(context)) }
    SectionCard {
        catalog.classes.forEachIndexed { index, c ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            val chosen = choices[c.id].takeIf { id -> id == Catalog.NONE || c.sets.any { it.id == id } } ?: c.default
            val options = c.sets.map { it.id to it.name } + (Catalog.NONE to "Off")
            Text(classTitle(c), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(classHelp(c, leader.chars), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, (id, name) ->
                    SegmentedButton(
                        selected = id == chosen,
                        onClick = {
                            SymbolStore.setChoice(context, c.id, id)
                            choices = SymbolStore.choices(context)
                            onChange()
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        icon = {},
                    ) { Text(name) }
                }
            }
        }
    }
}

private fun classTitle(c: Catalog.SymbolClass) = when (c.id) {
    "prover" -> "Maths and logic"
    "emoji" -> "Emoji"
    else -> c.name
}

private fun classHelp(c: Catalog.SymbolClass, k: String) = when (c.id) {
    "prover" -> "Command names from a proof assistant: ${k}to →, ${k}all ∀, ${k}N ℕ."
    "emoji" -> "GitHub's shortcodes: ${k}:smile: 😄, ${k}:+1: 👍."
    else -> ""
}

private fun activeSetNames(context: android.content.Context): String {
    val names = SymbolStore.catalog(context).activeSets(SymbolStore.choices(context)).map { it.name }
    return if (names.isEmpty()) "no symbol sets" else names.joinToString(" and ")
}

// --- More settings ---------------------------------------------------------------------

@Composable
private fun MoreCard(state: MainState, actions: MainActions) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    var method by remember { mutableStateOf(SymbolStore.method(context)) }
    val arrow by animateFloatAsState(if (open) 180f else 0f, label = "arrow")

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(20.dp),
        ) {
            Text("More settings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = if (open) "Hide" else "Show", modifier = Modifier.rotate(arrow))
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                Text("Replacing a command", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                MethodOption(ReplaceMethod.SET_TEXT, "Rewrite the field", "Works in most apps, and leaves the clipboard alone.", method) {
                    method = it; SymbolStore.setMethod(context, it)
                }
                MethodOption(ReplaceMethod.PASTE, "Paste over the command", "For apps that resist rewriting. Leaves the symbol on the clipboard.", method) {
                    method = it; SymbolStore.setMethod(context, it)
                }

                if (state.updatesEnabled) {
                    HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Updates", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(shizukuText(state.shizuku), style = MaterialTheme.typography.bodyMedium)
                    if (state.updateStatus.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(state.updateStatus, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = actions.checkForUpdates) { Text("Check for updates") }
                        if (state.shizuku == ShizukuState.NO_PERMISSION) {
                            Button(onClick = actions.allowShizuku) { Text("Allow in Shizuku") }
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text("Recent activity", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        state.activity.take(15).joinToString("\n").ifEmpty { "Nothing yet." },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MethodOption(value: ReplaceMethod, title: String, help: String, selected: ReplaceMethod, onSelect: (ReplaceMethod) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = value == selected, role = Role.RadioButton) { onSelect(value) }
            .padding(vertical = 6.dp),
    ) {
        RadioButton(selected = value == selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun shizukuText(s: ShizukuState) = when (s) {
    ShizukuState.READY -> "Updates install through Shizuku, without asking."
    ShizukuState.NO_PERMISSION -> "Shizuku is running, but Unicode Input isn't allowed to use it yet."
    ShizukuState.NOT_RUNNING -> "Start Shizuku to install updates without asking. Otherwise they open in the browser."
}

// --- Building blocks -------------------------------------------------------------------

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 12.dp),
    )
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) { content() }
    }
}
