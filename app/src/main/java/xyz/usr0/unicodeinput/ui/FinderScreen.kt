package xyz.usr0.unicodeinput.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import xyz.usr0.unicodeinput.Browse
import xyz.usr0.unicodeinput.SymbolEntry
import xyz.usr0.unicodeinput.SymbolSearch
import xyz.usr0.unicodeinput.SymbolStore

/** A row of the symbol grid: a full-width heading, or one symbol. */
private sealed interface Cell {
    data class Heading(val text: String, val major: Boolean) : Cell
    data class Symbol(val entry: SymbolEntry) : Cell
}

/**
 * The main page: find a symbol and its command. Search by command, symbol or name, or
 * browse the categories of the active sets. Tap copies the symbol; holding shows every
 * command that types it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinderScreen(state: MainState, onSettings: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val leader = remember { SymbolStore.leader(context) }
    val sets = remember { SymbolStore.activeBrowse(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    var heading by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<SymbolEntry?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()

    val current: Browse? = sets.getOrNull(tab.coerceIn(0, (sets.size - 1).coerceAtLeast(0)))
    val cells = remember(query, tab, heading, sets) { cellsFor(sets, current, query, heading, leader) }
    LaunchedEffect(query, tab, heading) { grid.scrollToItem(0) }

    fun copy(e: SymbolEntry) {
        clipboard.setText(AnnotatedString(e.symbol))
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar("Copied ${e.symbol}   ·   type ${leader.chars}${e.commands.first()}")
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
    ) { _ ->
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            TopBar(state.serviceOn, onSettings, onSetup)
            SearchField(query, { query = it }, leader.chars)
            if (!state.serviceOn) OffBanner(onSetup)

            if (query.isBlank()) {
                if (sets.size > 1) {
                    Segments(
                        options = sets.indices.map { it to tabName(sets[it]) },
                        selected = tab,
                        onSelect = { tab = it; heading = null },
                        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp),
                    )
                }
                if (current != null) HeadingChips(current, heading) { heading = it }
            }

            if (sets.isEmpty()) {
                Empty("No symbol sets are on.", "Turn one on in Settings.")
            } else if (cells.isEmpty()) {
                Empty("Nothing matches “${query.trim()}”", "Try a command (to), a name (arrow) or the symbol (→).")
            } else {
                SymbolGrid(cells, grid, leader.chars, onTap = ::copy, onHold = { detail = it })
            }
        }
    }

    detail?.let { e ->
        ModalBottomSheet(onDismissRequest = { detail = null }, sheetState = rememberModalBottomSheetState(true)) {
            SymbolDetail(e, leader.chars) { copy(e); detail = null }
        }
    }
}

private fun tabName(b: Browse) = when (b.classId) {
    "prover" -> "Maths and logic"
    "emoji" -> "Emoji"
    else -> b.setId
}

private fun cellsFor(sets: List<Browse>, current: Browse?, query: String, heading: String?, leader: xyz.usr0.unicodeinput.Leader): List<Cell> {
    if (query.isNotBlank()) {
        // Results per set, so a query like "arrow" doesn't bury the maths arrows under emoji.
        val out = mutableListOf<Cell>()
        for (set in sets) {
            val found = SymbolSearch.search(set.entries, query, leader)
            if (found.isEmpty()) continue
            out += Cell.Heading("${tabName(set)} · ${found.size}", major = true)
            found.mapTo(out) { Cell.Symbol(it) }
        }
        return out
    }
    current ?: return emptyList()
    val out = mutableListOf<Cell>()
    for (h in current.headings) {
        if (heading != null && h.name != heading) continue
        if (heading == null) out += Cell.Heading(h.name, major = true)
        for (g in h.groups) {
            // Emoji groups are their headings; only show a sub-heading when it says more.
            if (g.name != h.name) out += Cell.Heading(g.name, major = false)
            g.entries.mapTo(out) { Cell.Symbol(it) }
        }
    }
    return out
}

// --- Parts ------------------------------------------------------------------------------

@Composable
private fun TopBar(serviceOn: Boolean, onSettings: () -> Unit, onSetup: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
    ) {
        AppBadge(36.dp)
        Spacer(Modifier.width(12.dp))
        Text("Unicode Input", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        StatusPill(serviceOn, onSetup)
        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
    }
}

@Composable
private fun StatusPill(on: Boolean, onSetup: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (on) colors.secondaryContainer else colors.errorContainer,
        onClick = { if (!on) onSetup() },
        enabled = !on,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) colors.primary else colors.error))
            Spacer(Modifier.width(6.dp))
            Text(
                if (on) "On" else "Off",
                style = MaterialTheme.typography.labelLarge,
                color = if (on) colors.onSecondaryContainer else colors.onErrorContainer,
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, k: String) {
    TextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text("Search: arrow, forall, ℕ, ${k}to") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                Icon(Icons.Filled.Clear, contentDescription = "Clear search")
            }
        },
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .semantics { contentDescription = SEARCH_FIELD_LABEL },
    )
}

@Composable
private fun OffBanner(onSetup: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Typing commands is off. You can still copy symbols from here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSetup) { Text("Turn on") }
        }
    }
}

@Composable
private fun HeadingChips(browse: Browse, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        item { FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") }) }
        items(browse.headings, key = { it.name }) { h ->
            FilterChip(selected = selected == h.name, onClick = { onSelect(h.name) }, label = { Text(h.name) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SymbolGrid(
    cells: List<Cell>,
    state: androidx.compose.foundation.lazy.grid.LazyGridState,
    k: String,
    onTap: (SymbolEntry) -> Unit,
    onHold: (SymbolEntry) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(76.dp),
        state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(cells, span = { if (it is Cell.Heading) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { cell ->
            when (cell) {
                is Cell.Heading -> Text(
                    cell.text,
                    style = if (cell.major) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    color = if (cell.major) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = if (cell.major) 16.dp else 8.dp, bottom = 2.dp),
                )
                is Cell.Symbol -> SymbolCell(cell.entry, k, onTap, onHold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SymbolCell(e: SymbolEntry, k: String, onTap: (SymbolEntry) -> Unit, onHold: (SymbolEntry) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .height(84.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = { onTap(e) }, onLongClick = { onHold(e) }, onLongClickLabel = "Details"),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(4.dp)) {
            Text(e.symbol, fontSize = 26.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(
                k + e.commands.first(),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolDetail(e: SymbolEntry, k: String, onCopy: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(88.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(e.symbol, fontSize = 44.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column {
                Text(e.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
                Text(
                    e.symbol.codePoints().toArray().joinToString(" ") { "U+%04X".format(it) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("${e.heading} · ${e.group}".removeSuffix(" · ${e.heading}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(if (e.commands.size == 1) "Type" else "Type any of", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in e.commands) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        k + c,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onCopy, modifier = Modifier.fillMaxWidth()) { Text("Copy ${e.symbol}") }
    }
}

@Composable
private fun Empty(title: String, hint: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
