package xyz.usr0.unicodeinput.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.usr0.unicodeinput.Leader
import xyz.usr0.unicodeinput.SymbolStore

/**
 * First-run setup, and where "Turn on" leads later: turn the service on, pick a start
 * key, try it. Each step can be left with Skip; the app works as a symbol finder anyway.
 */
@Composable
fun SetupScreen(state: MainState, actions: MainActions, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val steps = 3

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 16.dp),
        ) {
            StepDots(step, steps, Modifier.weight(1f))
            TextButton(onClick = onDone) { Text(if (step == steps - 1) "Close" else "Skip") }
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            when (step) {
                0 -> TurnOnStep(state, actions)
                1 -> StartKeyStep()
                else -> TryStep()
            }
        }

        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f)) { Text("Back") }
            Button(
                onClick = { if (step < steps - 1) step++ else onDone() },
                modifier = Modifier.weight(1f),
            ) { Text(if (step < steps - 1) "Next" else "Done") }
        }
    }
}

@Composable
private fun StepDots(step: Int, count: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            Box(
                Modifier
                    .height(6.dp)
                    .width(if (i == step) 28.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

@Composable
private fun StepTitle(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(12.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(28.dp))
}

@Composable
private fun TurnOnStep(state: MainState, actions: MainActions) {
    AppBadge(72.dp)
    Spacer(Modifier.height(28.dp))
    StepTitle(
        "Type symbols by name",
        "Type \\to then a space in any app, and it becomes →. Your keyboard stays the same: " +
            "Unicode Input works on the text it types.",
    )
    if (state.serviceOn) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("It's on. Next, choose how commands start.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    } else {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp)) {
                Text("Turn it on in Accessibility", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Android asks before any app can read what you type. Unicode Input reads only " +
                        "the field you're typing in, to spot commands, and keeps nothing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = actions.openAccessibility, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Accessibility settings")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Is the switch greyed out? Android 13 and later restrict apps installed outside " +
                "the Play Store: open App info, tap ⋮ and choose Allow restricted settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = actions.openAppInfo, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("Open App info")
        }
    }
}

@Composable
private fun StartKeyStep() {
    val context = LocalContext.current
    var leader by remember { mutableStateOf(SymbolStore.leader(context)) }
    StepTitle("Choose a start key", "A command is this key followed by a name. You can change it later in Settings.")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (l in Leader.entries) {
            val selected = l == leader
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                onClick = { leader = l; SymbolStore.setLeader(context, l) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.size(52.dp)) {
                        Box(contentAlignment = Alignment.Center) { LeaderGlyph(l, 24) }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(leaderTitle(l), style = MaterialTheme.typography.titleMedium)
                        Text(leaderHelp(l), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TryStep() {
    val context = LocalContext.current
    val k = remember { SymbolStore.leader(context).chars }
    var text by rememberSaveable { mutableStateOf("") }
    StepTitle(
        "Try it",
        "Type ${k}to then a space. While you type, a list shows every command that matches; tap one to use it.",
    )
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = { Text("${k}all x, ${k}ex y, x ${k}to y") },
        minLines = 3,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(20.dp))
    Text(
        "To find any symbol's command later, search for it on the main page.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "${k}to →   ${k}all ∀   ${k}N ℕ   ${k}lam λ   ${k}:tada: 🎉",
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.primary,
    )
}
