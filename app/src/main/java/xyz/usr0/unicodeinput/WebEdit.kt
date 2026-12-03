package xyz.usr0.unicodeinput

/**
 * How to replace a command in a web editor through accessibility actions.
 *
 * Chrome's engine (the browser, and every app built on Android's WebView) describes an
 * editor made of one block per line, as CodeMirror and most rich editors are, in two
 * ways that don't agree:
 *
 * - The node's text puts one line break between lines and leaves blank lines out.
 * - Positions for the cursor and for selecting count each blank line as one character
 *   and the break after any other line as none, so the end of a line is the same
 *   number as the start of the next. Selecting there always lands on the next line.
 *
 * So positions are worked out back from the node's own cursor, within the command's
 * line, never from the text. The end of a line can't be selected: a command finishing
 * there gets a space typed after it first, which stays at the end of the line. And the
 * editor applies each action a moment later, so the steps are run with pauses.
 */
object WebEdit {
    /** Pause before the first step and between steps. */
    const val STEP_MS = 120L

    sealed interface Step {
        /** Paste [text] over the selection, or at the cursor. */
        data class Paste(val text: String) : Step
        data class Select(val start: Int, val end: Int) : Step
    }

    /**
     * The steps that replace [expansion] in [text], where the cursor is at [cursor] in the
     * text and at [caret] in the node's own positions. Null when it can't be done.
     */
    fun plan(text: String, cursor: Int, expansion: Expansion, caret: Int): List<Step>? {
        val (start, end, replacement) = expansion
        if (start < 0 || end < start || cursor < end || cursor > text.length) return null
        if ('\n' in text.substring(start, end)) return null
        val trigger = text.substring(end, cursor)

        // Enter: the cursor is on a following line. The command's end has the number of
        // the next line's start, and each blank line in between counts one. Selecting up
        // to the cursor takes the new line breaks too, so they're pasted back.
        if (trigger.isNotEmpty() && trigger.all { it == '\n' }) {
            val s = caret - (trigger.length - 1) - (end - start)
            if (s < 0) return null
            return listOf(Step.Select(s, caret), Step.Paste(replacement + trigger))
        }
        if ('\n' in trigger) return null

        val s = caret - (cursor - start)
        val e = caret - (cursor - end)
        if (s < 0) return null
        val after = s + replacement.length + trigger.length
        // The end of the text counts too: the text can leave out an empty last line.
        val atLineEnd = cursor == text.length || text[cursor] == '\n'
        return buildList {
            if (atLineEnd) add(Step.Paste(" "))
            add(Step.Select(s, e))
            add(Step.Paste(replacement))
            if (trigger.isNotEmpty()) add(Step.Select(after, after))
        }
    }
}
