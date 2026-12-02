package xyz.usr0.unicodeinput.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.usr0.unicodeinput.Catalog
import xyz.usr0.unicodeinput.Leader
import xyz.usr0.unicodeinput.ReplaceMethod
import xyz.usr0.unicodeinput.ShizukuState
import xyz.usr0.unicodeinput.SymbolStore
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: MainState, actions: MainActions, onBack: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    var leader by remember { mutableStateOf(SymbolStore.leader(context)) }
    var suggestions by remember { mutableStateOf(SymbolStore.suggestions(context)) }
    var method by remember { mutableStateOf(SymbolStore.method(context)) }
    var choices by remember { mutableStateOf(SymbolStore.choices(context)) }
    val catalog = remember { SymbolStore.catalog(context) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
        },
    ) { insets ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = insets.calculateTopPadding(),
                bottom = insets.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsGroup("Status") {
                    NavRow(
                        title = if (state.serviceOn) "Unicode Input is on" else "Unicode Input is off",
                        summary = if (state.serviceOn) {
                            "${NumberFormat.getIntegerInstance().format(state.commandCount)} commands ready. " +
                                "Change in Accessibility settings."
                        } else "Turn on Unicode Input in Accessibility settings",
                        onClick = actions.openAccessibility,
                    )
                    Divider()
                    NavRow("Set up again", "Walk through turning it on and choosing a start key", onSetup)
                }
            }

            item {
                SettingsGroup("Typing") {
                    Column(Modifier.padding(20.dp)) {
                        Text("Start key", style = MaterialTheme.typography.bodyLarge)
                        Text(leaderHelp(leader), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Segments(
                            options = Leader.entries.map { it to it.chars },
                            selected = leader,
                            onSelect = { leader = it; SymbolStore.setLeader(context, it) },
                            label = { LeaderGlyph(Leader.entries.first { l -> l.chars == it }) },
                        )
                    }
                    Divider()
                    SwitchRow("Suggestions", "Show matching commands while you type a command", suggestions) {
                        suggestions = it; SymbolStore.setSuggestions(context, it)
                    }
                }
            }

            item {
                SettingsGroup("Symbol sets") {
                    catalog.classes.forEachIndexed { i, c ->
                        if (i > 0) Divider()
                        val chosen = choices[c.id].takeIf { id -> id == Catalog.NONE || c.sets.any { it.id == id } } ?: c.default
                        Column(Modifier.padding(20.dp)) {
                            Text(classTitle(c), style = MaterialTheme.typography.bodyLarge)
                            Text(classHelp(c, leader.chars), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            Segments(
                                options = c.sets.map { it.id to it.name } + (Catalog.NONE to "Off"),
                                selected = chosen,
                                onSelect = { SymbolStore.setChoice(context, c.id, it); choices = SymbolStore.choices(context) },
                            )
                        }
                    }
                }
            }

            item {
                SettingsGroup("Replacing a command") {
                    MethodRow(ReplaceMethod.SET_TEXT, "Rewrite the field", "Works in most apps, and leaves the clipboard alone", method) {
                        method = it; SymbolStore.setMethod(context, it)
                    }
                    MethodRow(ReplaceMethod.PASTE, "Paste over the command", "For apps that resist rewriting. Leaves the symbol on the clipboard", method) {
                        method = it; SymbolStore.setMethod(context, it)
                    }
                }
            }

            if (state.updatesEnabled) item {
                SettingsGroup("Updates") {
                    NavRow(
                        "Check for updates",
                        state.updateStatus.ifEmpty { shizukuText(state.shizuku) },
                        actions.checkForUpdates,
                    )
                    if (state.shizuku == ShizukuState.NO_PERMISSION) {
                        Divider()
                        NavRow("Allow updates in Shizuku", "So updates install without asking", actions.allowShizuku)
                    }
                }
            }

            item {
                SettingsGroup("About") {
                    NavRow("Source code", SOURCE_URL.removePrefix("https://"), { actions.openUrl(SOURCE_URL) })
                    Divider()
                    NavRow(
                        "Symbol data",
                        "Lean 4 abbreviations (Apache 2.0), Agda's input method and GitHub's gemoji (MIT)",
                        { actions.openUrl("https://github.com/x100proof/UnicodeSymbolsInput") },
                    )
                    Divider()
                    ActivityRow(state.activity)
                    Divider()
                    Text(
                        state.version,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            }
        }
    }
}

// --- Rows -------------------------------------------------------------------------------

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun NavRow(title: String, summary: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun MethodRow(value: ReplaceMethod, title: String, summary: String, selected: ReplaceMethod, onSelect: (ReplaceMethod) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = value == selected, role = Role.RadioButton) { onSelect(value) }
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        RadioButton(selected = value == selected, onClick = null)
    }
}

@Composable
private fun ActivityRow(activity: List<String>) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Recent activity", style = MaterialTheme.typography.bodyLarge)
                Text("What the service did, for troubleshooting", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = if (open) "Hide" else "Show",
                modifier = Modifier.rotate(if (open) 180f else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(open) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            ) {
                Text(
                    activity.take(20).joinToString("\n").ifEmpty { "Nothing yet." },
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

private fun classTitle(c: Catalog.SymbolClass) = when (c.id) {
    "prover" -> "Maths and logic"
    "emoji" -> "Emoji"
    else -> c.name
}

private fun classHelp(c: Catalog.SymbolClass, k: String) = when (c.id) {
    "prover" -> "Command names from a proof assistant: ${k}to →, ${k}all ∀, ${k}N ℕ"
    "emoji" -> "GitHub's shortcodes: ${k}:smile: 😄, ${k}:+1: 👍"
    else -> ""
}

private fun shizukuText(s: ShizukuState) = when (s) {
    ShizukuState.READY -> "Updates install through Shizuku, without asking"
    ShizukuState.NO_PERMISSION -> "Shizuku is running but hasn't allowed Unicode Input yet"
    ShizukuState.NOT_RUNNING -> "Start Shizuku to install updates without asking"
}
