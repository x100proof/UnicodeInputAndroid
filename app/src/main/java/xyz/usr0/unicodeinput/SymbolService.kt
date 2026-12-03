package xyz.usr0.unicodeinput

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager

/**
 * Watches text fields in every app. While a backslash command is being typed it shows the
 * suggestion list ([SuggestionPanel]); when the command is followed by a trigger (Space,
 * newline or `\`, see [Expander]) it replaces the command with its symbol.
 *
 * This takes the place of the macOS input method: Android runs one keyboard at a time,
 * and no app can sit on top of it, so the service works on the text after the keyboard
 * has typed it.
 */
class SymbolService : AccessibilityService() {
    /** The text this service last wrote, so the change event it causes is ignored. */
    private var lastWritten: String? = null
    private lateinit var panel: SuggestionPanel
    /** Packages of the installed keyboards: their windows changing doesn't mean the user left the field. */
    private var keyboards: Set<String> = emptySet()
    /** The package of the field the suggestions belong to. */
    private var fieldPackage: CharSequence? = null
    /** The field the suggestions belong to, while they're showing. */
    private var field: AccessibilityNodeInfo? = null
    /** The last field whose text changed, and its text then: what a change is measured against. */
    private var seenNode: AccessibilityNodeInfo? = null
    private var seenText: String? = null
    /** Where the last change ended, by comparing texts, and when: see [suggest]. */
    private var seenEnd: Int? = null
    private var seenAt = 0L
    /** Until when a replacement in a web editor is still running: its own changes are ignored. */
    private var webBusyUntil = 0L
    private val handler by lazy { android.os.Handler(mainLooper) }

    override fun onServiceConnected() {
        Diag.init(this)
        SymbolStore.reload(this)
        panel = SuggestionPanel(this)
        keyboards = runCatching {
            getSystemService(InputMethodManager::class.java).inputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        Diag.log("service_connected", "method" to SymbolStore.method(this).name, "suggestions" to SymbolStore.suggestions(this))
    }

    override fun onInterrupt() = hidePanel()

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hidePanel()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        runCatching {
            when (event.eventType) {
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                    val node = event.source
                    if (node != null) textChanged(event, node) else skipped(event, null, "no_source")
                }
                // Only editable fields count. Other views in the app (a chat's reply area,
                // a list taking focus) send these too and must not hide the list.
                AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED,
                AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                    val node = event.source
                    if (node != null && node.isEditable && !isOwnSearchField(node)) {
                        if (!webBusy() && !staleSelection(node)) suggest(node)
                    }
                    else if (node != null && panel.isShowing && !fieldStillFocused()) hidePanel("field_unfocused", event)
                }
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    // Another app or screen came up. Not this service's own list window, and
                    // not the keyboard switching layers.
                    val pkg = event.packageName?.toString()
                    if (pkg != null && pkg != fieldPackage && pkg != packageName && pkg !in keyboards) {
                        hidePanel("window", event)
                    }
                }
            }
        }.onFailure { Diag.log("error", "pkg" to event.packageName, "what" to it.toString()) }
    }

    private fun textChanged(event: AccessibilityEvent, node: AccessibilityNodeInfo) {
        if (isOwnSearchField(node)) return hidePanel()
        val previous = if (node == seenNode) seenText else null
        val text = node.text?.toString()
        if (webBusy()) {
            seenNode = node
            seenText = text
            seenEnd = null
            return
        }
        // Where the change ended, from the texts themselves; apps' own reports of the
        // cursor and of the change's position can't all be trusted (web views).
        val diffEnd = if (previous != null && text != null) Expander.changeEnd(previous, text) else null
        seenNode = node
        seenText = text
        seenEnd = diffEnd
        seenAt = android.os.SystemClock.uptimeMillis()
        if (event.addedCount > 0) expand(event, node, previous, diffEnd)
        if (node.isEditable) suggest(node, diffEnd ?: (event.fromIndex + event.addedCount), event)
    }

    /**
     * Web views send a selection event just after a text change, still with the cursor
     * from before the key. That would hide the list the change just showed, so a cursor
     * behind the change, right after it, in the unchanged field, is ignored.
     */
    private fun staleSelection(node: AccessibilityNodeInfo): Boolean {
        val end = seenEnd ?: return false
        if (node != seenNode || android.os.SystemClock.uptimeMillis() - seenAt > 500) return false
        if (node.text?.toString() != seenText) return false
        val c = cursor(node) ?: return false
        return c < end
    }

    // --- Replacing a finished command --------------------------------------------

    /** [previous]: this field's text at its last change, if this service saw it. */
    private fun expand(event: AccessibilityEvent, node: AccessibilityNodeInfo, previous: String?, diffEnd: Int?) {
        when {
            !node.isEditable -> return skipped(event, node, "not_editable")
            node.isPassword -> return
            node.isShowingHintText -> return skipped(event, node, "hint")
        }
        // Some apps don't put the text on the node; the event carries it too.
        val text = node.text?.toString() ?: event.text.joinToString("").ifEmpty { null }
            ?: return skipped(event, node, "no_text")
        if (text == lastWritten) {
            lastWritten = null
            return
        }
        // Several characters at once is a paste, dictation or a suggestion being
        // accepted: leave it alone, as the macOS version only reacts to typed keys.
        // The text seen at the last change comes first: web views (Chrome) report a
        // beforeText that doesn't match, which made every key look like a paste.
        val before = previous ?: event.beforeText
        val grown = if (before != null) text.length - before.length else 0
        if (grown >= 1) {
            webEnter(node, text, grown, diffEnd)?.let { (at, cursor) ->
                val expansion = Expander.find(text, at, SymbolStore.table, SymbolStore.leader(this))
                if (expansion != null) return apply(node, text, cursor, expansion, "expand").let {}
            }
        }
        if (grown > 1) return skipped(event, node, "multi_char")

        // Some apps send the change before moving the cursor past the new character, so
        // the node's cursor can be one behind. The event says where the typing ended too.
        val nodeCursor = cursor(node)
        val eventCursor = event.fromIndex + event.addedCount
        for (cursor in listOfNotNull(diffEnd, nodeCursor, eventCursor).distinct()) {
            val expansion = Expander.find(text, cursor, SymbolStore.table, SymbolStore.leader(this)) ?: continue
            apply(node, text, cursor, expansion, "expand")
            return
        }
        skipped(event, node, "no_command", text, nodeCursor ?: eventCursor)
    }

    /**
     * Logs why a typed trigger after a backslash didn't lead to a replacement, so failures
     * in other apps can be diagnosed from the device log. Only lengths and positions are
     * logged, never the text. Quiet unless the event's text has a backslash and the
     * character just typed is a trigger, so ordinary typing logs nothing.
     */
    private fun skipped(
        event: AccessibilityEvent,
        node: AccessibilityNodeInfo?,
        reason: String,
        nodeText: String? = null,
        cursor: Int? = null,
    ) {
        val eventText = event.text.joinToString("")
        val typedAt = event.fromIndex + event.addedCount - 1
        val typed = eventText.getOrNull(typedAt)
        val leader = SymbolStore.leader(this)
        if (leader.chars !in eventText || typed == null || !Expander.isTrigger(typed, leader)) return
        if (reason == "no_command" && nodeText != null && cursor != null) {
            // An unknown command is normal. Only log when the node disagrees with the event,
            // which points at a stale node text or a wrong cursor.
            if (nodeText == eventText && cursor == typedAt + 1) return
        }
        Diag.log(
            "skip",
            "reason" to reason,
            "pkg" to event.packageName,
            "cls" to (node?.className ?: event.className),
            "sel" to node?.let { "${it.textSelectionStart}..${it.textSelectionEnd}" },
            "from" to event.fromIndex,
            "added" to event.addedCount,
            "removed" to event.removedCount,
            "eventLen" to eventText.length,
            "nodeLen" to (nodeText?.length ?: node?.text?.length),
            "sameText" to (nodeText?.let { it == eventText }),
            "cursor" to cursor,
        )
    }

    /** Replaces `text[expansion]`, logs it, and returns whether it worked. */
    private fun apply(node: AccessibilityNodeInfo, text: String, cursor: Int, expansion: Expansion, event: String): Boolean {
        val newText = StringBuilder(text)
            .replace(expansion.start, expansion.end, expansion.replacement).toString()
        val newCursor = expansion.cursorAfter(cursor)
        // Web editors (CodeMirror and the like) keep their own copy of the text and put it
        // back after SET_TEXT, though the action reports success. See [WebEdit].
        if (isWebView(node)) {
            lastWritten = null
            webReplace(node, text, cursor, expansion, event)
            return true
        }
        val method = SymbolStore.method(this)

        lastWritten = newText
        var used = method.name
        var ok = when (method) {
            ReplaceMethod.SET_TEXT -> setText(node, newText, newCursor)
            ReplaceMethod.PASTE -> paste(node, expansion, newCursor)
        }
        if (!ok && method == ReplaceMethod.SET_TEXT) {
            // The app refused to have its text set (some web and custom editors): paste.
            ok = paste(node, expansion, newCursor)
            used = "SET_TEXT>PASTE"
        }
        if (!ok) lastWritten = null
        Diag.log(
            event,
            "pkg" to node.packageName,
            "cls" to node.className,
            "cmd" to text.substring(expansion.start, expansion.end),
            "method" to used,
            "ok" to ok,
            "actions" to if (ok) null else node.actionList.joinToString(",") { it.id.toString() },
        )
        return ok
    }

    // --- Suggestions while typing -------------------------------------------------

    /**
     * [typedEnd]: where a text change ended. After typing that's where the cursor is, and
     * it's used before the node's cursor: web views report the cursor from before the
     * key, so the list was always a key behind (hidden after `,,U`, shown after the space).
     */
    private fun suggest(node: AccessibilityNodeInfo, typedEnd: Int? = null, event: AccessibilityEvent? = null) {
        // Another editable view that doesn't have focus (a hidden search box, say) says
        // nothing about the field the list is showing for.
        val current = field
        if (current != null && node != current && !node.isFocused) return
        if (!SymbolStore.suggestions(this) || !usable(node)) return hidePanel()
        // Missing text or cursor isn't evidence the command is over (some apps leave them
        // out of cursor events): keep whatever is showing.
        val text = node.text?.toString() ?: return
        val leader = SymbolStore.leader(this)
        val end = typedEnd?.takeIf { it in 0..text.length }
        val nodeCursor = cursor(node)
        // The node's cursor only counts when it isn't behind the change (a stale cursor
        // is); web views sometimes report a change that ends short of the cursor.
        val tries = listOfNotNull(end, nodeCursor?.takeIf { end == null || it >= end }).distinct()
        if (tries.isEmpty()) return
        val (cursor, pending) = tries.firstNotNullOfOrNull { c ->
            Expander.pending(text, c, leader)?.takeIf { it.typed.isNotEmpty() }?.let { c to it }
        } ?: return run {
            if (event != null) missed(event, text, leader, end, nodeCursor)
            hidePanel()
        }

        val candidates = SymbolStore.table.candidates(pending.typed)
        fieldPackage = node.packageName
        field = node
        val leaderAt = cursor - pending.typed.length - leader.chars.length
        panel.show(leader.chars, pending.typed, candidates, anchor(node, leaderAt), keyboardTop()) { picked ->
            pick(node, picked, text, cursor)
        }
    }

    /**
     * Logs a text change that showed no list although the leader is just before one of the
     * cursors, which points at wrong positions from the app. Positions only, no text.
     */
    private fun missed(event: AccessibilityEvent, text: String, leader: Leader, end: Int?, nodeCursor: Int?) {
        val near = listOfNotNull(end, nodeCursor).any { c ->
            val from = maxOf(0, c - 12)
            text.substring(from, minOf(c, text.length)).contains(leader.chars) &&
                text.getOrNull(c - 1)?.isWhitespace() == false
        }
        if (!near) return
        Diag.log(
            "no_list",
            "pkg" to event.packageName,
            "end" to end,
            "sel" to nodeCursor,
            "from" to event.fromIndex,
            "added" to event.addedCount,
            "removed" to event.removedCount,
            "len" to text.length,
        )
    }

    /**
     * A row was tapped: replace the command being typed with its symbol. [shownText] and
     * [shownCursor]: the field when the list was shown.
     */
    private fun pick(node: AccessibilityNodeInfo, picked: Candidate, shownText: String, shownCursor: Int) {
        hidePanel()
        node.refresh()
        val text = node.text?.toString() ?: return
        // While the text is unchanged, the cursor the list was worked out from stands:
        // web views can report a stale one here, which replaced `,,` instead of `,,U`.
        val cursor = if (text == shownText) shownCursor else cursor(node) ?: return
        val pending = Expander.pending(text, cursor, SymbolStore.leader(this)) ?: return
        apply(node, text, cursor, pending.accept(cursor, picked.symbol), "pick")
    }

    /**
     * Hides the list. A [reason] marks a hide that isn't the command ending in the field
     * itself; while the list is up, those are logged, to find apps that hide it wrongly.
     */
    private fun hidePanel(reason: String? = null, event: AccessibilityEvent? = null) {
        if (!::panel.isInitialized) return
        if (reason != null && panel.isShowing) {
            Diag.log(
                "panel_hidden",
                "reason" to reason,
                "field" to fieldPackage,
                "pkg" to event?.packageName,
                "cls" to event?.className,
            )
        }
        panel.hide()
        field = null
    }

    /** This app's symbol search: commands typed there are search terms, not to be replaced. */
    private fun isOwnSearchField(node: AccessibilityNodeInfo): Boolean =
        node.packageName == packageName &&
            node.contentDescription?.toString() == xyz.usr0.unicodeinput.ui.SEARCH_FIELD_LABEL

    /** Whether the field the list belongs to still has input focus. */
    private fun fieldStillFocused(): Boolean {
        val f = field ?: return false
        return runCatching { f.refresh() && f.isFocused }.getOrDefault(false)
    }

    /**
     * Where to put the list: the screen rectangle of the command's backslash at [index],
     * if the app reports character positions, else the field's own bounds.
     */
    /** The top of the keyboard on screen, if one is showing. */
    private fun keyboardTop(): Int? = runCatching {
        windows.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?.let { Rect().also(it::getBoundsInScreen).top }
    }.getOrNull()

    private fun anchor(node: AccessibilityNodeInfo, index: Int): Rect {
        val key = AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        if (index >= 0 && key in node.availableExtraData) {
            val args = Bundle().apply {
                putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, index)
                putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 1)
            }
            if (node.refreshWithExtraData(key, args)) {
                @Suppress("DEPRECATION")
                val rect = node.extras.getParcelableArray(key)?.firstOrNull() as? RectF
                if (rect != null && !rect.isEmpty) {
                    return Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
                }
            }
        }
        return Rect().also { node.getBoundsInScreen(it) }
    }

    // --- Field access ----------------------------------------------------------------

    private fun usable(node: AccessibilityNodeInfo) =
        node.isEditable && !node.isPassword && !node.isShowingHintText

    /** The cursor, or null if the app doesn't report one or a range is selected. */
    private fun cursor(node: AccessibilityNodeInfo): Int? {
        val start = node.textSelectionStart
        val end = node.textSelectionEnd
        return if (end >= 0 && start == end) end else null
    }

    private fun setText(node: AccessibilityNodeInfo, text: String, cursor: Int): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        select(node, cursor, cursor)
        return true
    }

    /** Select the command, paste the replacement over it, then put the cursor after it. */
    private fun paste(node: AccessibilityNodeInfo, expansion: Expansion, cursor: Int): Boolean {
        if (!setClip(expansion.replacement)) return false
        if (!select(node, expansion.start, expansion.end)) return false
        if (!node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return false
        select(node, cursor, cursor)
        return true
    }

    private fun setClip(text: String): Boolean {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText("Unicode Input", text)
        if (Build.VERSION.SDK_INT >= 33) {
            // Keeps the symbol out of the system's clipboard preview.
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        return true
    }

    /**
     * Enter at the end of a line in a web editor: Chrome's text gains one or more line
     * breaks (blank lines it otherwise leaves out can show up), next to the ones there.
     * Returns where to look for a command (just after the first new line break) and where
     * the cursor is, or null if the change isn't only line breaks.
     */
    private fun webEnter(node: AccessibilityNodeInfo, text: String, added: Int, changeEnd: Int?): Pair<Int, Int>? {
        val end = changeEnd ?: return null
        if (end > text.length) return null
        // The new breaks can't be told apart from the ones already there, so the command
        // is before the whole run, and the new breaks come straight after it.
        var run = end
        while (run > 0 && text[run - 1] == '\n') run--
        if (end - run < added || !isWebView(node)) return null
        return Pair(run + 1, run + added)
    }

    private fun webBusy() = android.os.SystemClock.uptimeMillis() < webBusyUntil

    /**
     * Replaces a command in a web editor (Chrome's engine: browsers, WebView apps such as
     * Capacitor ones), one step at a time with pauses, as the editor applies each action
     * a moment later. See [WebEdit] for why it works this way.
     */
    private fun webReplace(node: AccessibilityNodeInfo, text: String, cursor: Int, expansion: Expansion, event: String) {
        webBusyUntil = android.os.SystemClock.uptimeMillis() + 3000
        val cmd = text.substring(expansion.start, expansion.end)
        fun finish(result: String) {
            webBusyUntil = android.os.SystemClock.uptimeMillis() + WebEdit.STEP_MS * 3
            Diag.log(event, "pkg" to node.packageName, "cls" to node.className, "cmd" to cmd,
                "method" to "WEB", "ok" to (result == "ok"), "result" to result)
        }
        handler.postDelayed({
            node.refresh()
            val caret = node.textSelectionEnd
            if (node.text?.toString() != text) return@postDelayed finish("text_changed")
            if (caret < 0 || node.textSelectionStart != caret) return@postDelayed finish("no_caret")
            val plan = WebEdit.plan(text, cursor, expansion, caret)
                ?: return@postDelayed finish("no_plan")
            // A paste reads the clipboard a moment after it's set, so setting it is a step too.
            val steps = plan.flatMap { step ->
                when (step) {
                    is WebEdit.Step.Paste -> listOf(
                        { setClip(step.text) },
                        { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) },
                    )
                    is WebEdit.Step.Select -> listOf({ select(node, step.start, step.end) })
                }
            }
            fun run(i: Int) {
                if (i == steps.size) return finish("ok")
                if (!steps[i]()) return finish("step_${i}_failed")
                handler.postDelayed({ run(i + 1) }, WebEdit.STEP_MS)
            }
            run(0)
        }, WebEdit.STEP_MS)
    }

    /** Whether [node] is web content: Chrome marks its nodes, else look for a WebView above. */
    private fun isWebView(node: AccessibilityNodeInfo): Boolean {
        if (node.extras?.containsKey("AccessibilityNodeInfo.chromeRole") == true) return true
        var p = node.parent
        var depth = 0
        while (p != null && depth++ < 40) {
            if (p.className?.toString() == "android.webkit.WebView") return true
            p = p.parent
        }
        return false
    }

    private fun select(node: AccessibilityNodeInfo, start: Int, end: Int): Boolean {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }
}
