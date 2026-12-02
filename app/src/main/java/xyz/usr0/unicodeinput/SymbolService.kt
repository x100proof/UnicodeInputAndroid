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
                    if (node != null && node.isEditable && !isOwnSearchField(node)) suggest(node)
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
        if (event.addedCount > 0) expand(event, node)
        if (node.isEditable) suggest(node, fallbackCursor = event.fromIndex + event.addedCount)
    }

    // --- Replacing a finished command --------------------------------------------

    private fun expand(event: AccessibilityEvent, node: AccessibilityNodeInfo) {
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
        val before = event.beforeText
        if (before != null && text.length - before.length > 1) return skipped(event, node, "multi_char")

        // Some apps send the change before moving the cursor past the new character, so
        // the node's cursor can be one behind. The event says where the typing ended too.
        val nodeCursor = cursor(node)
        val eventCursor = event.fromIndex + event.addedCount
        for (cursor in listOfNotNull(nodeCursor, eventCursor).distinct()) {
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

    /** [fallbackCursor]: where a text change ended, for apps that don't report a cursor. */
    private fun suggest(node: AccessibilityNodeInfo, fallbackCursor: Int? = null) {
        // Another editable view that doesn't have focus (a hidden search box, say) says
        // nothing about the field the list is showing for.
        val current = field
        if (current != null && node != current && !node.isFocused) return
        if (!SymbolStore.suggestions(this) || !usable(node)) return hidePanel()
        // Missing text or cursor isn't evidence the command is over (some apps leave them
        // out of cursor events): keep whatever is showing.
        val text = node.text?.toString() ?: return
        val cursor = cursor(node) ?: fallbackCursor ?: return
        val leader = SymbolStore.leader(this)
        val pending = Expander.pending(text, cursor, leader)
        if (pending == null || pending.typed.isEmpty()) return hidePanel()

        val candidates = SymbolStore.table.candidates(pending.typed)
        fieldPackage = node.packageName
        field = node
        val leaderAt = cursor - pending.typed.length - leader.chars.length
        panel.show(leader.chars, pending.typed, candidates, anchor(node, leaderAt)) { picked ->
            pick(node, picked)
        }
    }

    /** A row was tapped: replace the command being typed with its symbol. */
    private fun pick(node: AccessibilityNodeInfo, picked: Candidate) {
        hidePanel()
        node.refresh()
        val text = node.text?.toString() ?: return
        val cursor = cursor(node) ?: return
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
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText("Unicode Input", expansion.replacement)
        if (Build.VERSION.SDK_INT >= 33) {
            // Keeps the symbol out of the system's clipboard preview.
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        if (!select(node, expansion.start, expansion.end)) return false
        if (!node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return false
        select(node, cursor, cursor)
        return true
    }

    private fun select(node: AccessibilityNodeInfo, start: Int, end: Int): Boolean {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }
}
