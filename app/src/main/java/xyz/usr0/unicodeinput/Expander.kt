package xyz.usr0.unicodeinput

/** Replace `text[start, end)` with [replacement]. */
data class Expansion(val start: Int, val end: Int, val replacement: String) {
    /** Where the cursor goes once the replacement is made, given where it was. */
    fun cursorAfter(cursor: Int): Int = cursor - (end - start) + replacement.length
}

/**
 * A command being typed: `\typed` ends at the cursor. [start] is where it begins in the
 * field, including any literal `\\` pairs just before it, which [literals] keeps.
 */
data class Pending(val start: Int, val typed: String, val literals: String) {
    /** Replace the command, ending at [cursor], with [symbol]. */
    fun accept(cursor: Int, symbol: String) = Expansion(start, cursor, literals + symbol)
}

/**
 * What starts a command. `\` as on macOS (the default); the others are easier to reach on
 * a phone keyboard. A command that contains its leader can't be typed with that leader.
 */
enum class Leader(val chars: String, val label: String) {
    BACKSLASH("\\", "\\  backslash, as on macOS"),
    COMMAS(",,", ",,  two commas: on the letter keys"),
    SEMICOLON(";", ";  semicolon"),
}

/**
 * Decides what to replace after the user types a character. Pure, so it can be tested
 * on the JVM. This is the Android stand-in for the macOS project's `Composer`: an
 * accessibility service only sees text *after* the app has taken it, so instead of
 * intercepting keys it looks at what has just been typed.
 *
 * A command is the leader (`\` by default) and a name, immediately before a *trigger*,
 * the character just typed:
 *
 * | Trigger                 | Effect                                                         |
 * |-------------------------|----------------------------------------------------------------|
 * | Space, newline          | `\to␣` → `→␣`; the trigger stays                               |
 * | the leader's first char | `\to\` → `→\`, so the next command can follow (`\to\to␣` → `→→␣`); with `,,`, `,,to,` → `→,` |
 *
 * Unknown commands are left as typed. With the backslash leader a doubled backslash is a
 * literal one, as on macOS: `\\to␣` → `\to␣`, which is then left alone. The other leaders
 * have no escape: they are rare enough in ordinary text not to need one.
 */
object Expander {
    private const val BACKSLASH = '\\'

    fun isTrigger(c: Char, leader: Leader = Leader.BACKSLASH): Boolean =
        c == ' ' || c == '\n' || c == leader.chars[0]

    /**
     * The command being typed at [cursor], for the suggestion list: the text since the
     * last leader, if it has no whitespace. `\\` (a literal backslash) is not a command,
     * so it returns null; a bare leader returns an empty [Pending.typed].
     */
    fun pending(text: CharSequence, cursor: Int, leader: Leader = Leader.BACKSLASH): Pending? {
        if (cursor < 1 || cursor > text.length) return null
        if (leader != Leader.BACKSLASH) {
            val start = commandStart(text, cursor, leader.chars) ?: return null
            return Pending(start, text.substring(start + leader.chars.length, cursor), "")
        }
        var slash = cursor - 1
        while (slash >= 0 && text[slash] != BACKSLASH) {
            if (text[slash].isWhitespace()) return null
            slash--
        }
        if (slash < 0) return null
        var runStart = slash
        while (runStart > 0 && text[runStart - 1] == BACKSLASH) runStart--
        val run = slash - runStart + 1
        if (run % 2 == 0) return null
        return Pending(runStart, text.substring(slash + 1, cursor), BACKSLASH.toString().repeat(run / 2))
    }

    /** What to replace, given the field's [text] and the [cursor] just after the typed character. */
    fun find(text: CharSequence, cursor: Int, table: SymbolTable, leader: Leader = Leader.BACKSLASH): Expansion? {
        if (cursor < 1 || cursor > text.length) return null
        val trigger = cursor - 1
        if (!isTrigger(text[trigger], leader)) return null

        if (leader != Leader.BACKSLASH) {
            val start = commandStart(text, trigger, leader.chars) ?: return null
            val command = text.substring(start + leader.chars.length, trigger)
            if (command.isEmpty()) return null
            val symbol = table.symbol(command) ?: return null
            return Expansion(start, trigger, symbol)
        }

        // Walk back to the backslash that starts the command. Commands never contain
        // whitespace or a backslash (the macOS project's update-sets.py drops those).
        var slash = trigger - 1
        while (slash >= 0 && text[slash] != BACKSLASH) {
            if (text[slash].isWhitespace()) return null
            slash--
        }
        if (slash < 0) return null
        val command = text.substring(slash + 1, trigger)

        var runStart = slash
        while (runStart > 0 && text[runStart - 1] == BACKSLASH) runStart--
        val run = slash - runStart + 1
        val literals = BACKSLASH.toString().repeat(run / 2)

        if (run % 2 == 0) {
            // Every backslash is paired, so they're literal: `\\` types `\`. Wait for a
            // space or a letter, so typing `\\` then another `\` isn't rewritten mid-way.
            if (command.isEmpty() && text[trigger] == BACKSLASH) return null
            return Expansion(runStart, slash + 1, literals)
        }
        if (command.isEmpty()) return null
        val symbol = table.symbol(command) ?: return null
        return Expansion(runStart, trigger, literals + symbol)
    }

    /**
     * Where the last [leader] before [end] starts, if no whitespace follows it before [end].
     * The last one, so commands can be chained (`,,to,,to`).
     */
    private fun commandStart(text: CharSequence, end: Int, leader: String): Int? {
        val from = end - leader.length
        if (from < 0) return null
        val start = text.lastIndexOf(leader, from)
        if (start < 0) return null
        for (i in start + leader.length until end) if (text[i].isWhitespace()) return null
        return start
    }

    /**
     * Where the new text ends in [after], found by comparing it with [before]: after a
     * key is typed, that's the cursor. Used because some apps (web views) report a stale
     * cursor or wrong change positions. The prefix is matched first, so a key typed next
     * to the same character (`,` after `,`) counts as the later one, where the cursor is.
     */
    fun changeEnd(before: CharSequence, after: CharSequence): Int {
        var prefix = 0
        val max = minOf(before.length, after.length)
        while (prefix < max && before[prefix] == after[prefix]) prefix++
        var suffix = 0
        while (suffix < max - prefix &&
            before[before.length - 1 - suffix] == after[after.length - 1 - suffix]
        ) suffix++
        return after.length - suffix
    }
}
