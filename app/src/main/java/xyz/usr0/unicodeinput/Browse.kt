package xyz.usr0.unicodeinput

import org.json.JSONObject

/**
 * One symbol in the finder: every command that types it (shortest first), and what it
 * is called. [name] is what search matches (Unicode name, or emoji description and tags);
 * [label] is what is shown.
 */
data class SymbolEntry(
    val symbol: String,
    val commands: List<String>,
    val name: String,
    val label: String,
    val heading: String,
    val group: String,
    val setId: String,
)

/** A set's symbols in the categories of the macOS cheat sheets (scripts/export-browse.py). */
data class Browse(val setId: String, val classId: String, val headings: List<Heading>) {
    data class Heading(val name: String, val groups: List<Group>)
    data class Group(val name: String, val entries: List<SymbolEntry>)

    val entries: List<SymbolEntry> by lazy { headings.flatMap { h -> h.groups.flatMap { it.entries } } }

    companion object {
        fun parse(json: String): Browse {
            val root = JSONObject(json)
            val setId = root.getString("set")
            val headings = root.getJSONArray("headings")
            return Browse(setId, root.getString("class"), (0 until headings.length()).map { i ->
                val h = headings.getJSONObject(i)
                val heading = h.getString("name")
                val groups = h.getJSONArray("groups")
                Heading(heading, (0 until groups.length()).map { j ->
                    val g = groups.getJSONObject(j)
                    val group = g.getString("name")
                    val entries = g.getJSONArray("entries")
                    Group(group, (0 until entries.length()).map { k ->
                        val e = entries.getJSONObject(k)
                        val commands = e.getJSONArray("c")
                        SymbolEntry(
                            symbol = e.getString("s"),
                            commands = (0 until commands.length()).map { commands.getString(it) },
                            name = e.getString("n"),
                            label = e.getString("l"),
                            heading = heading,
                            group = group,
                            setId = setId,
                        )
                    })
                })
            })
        }
    }
}

/**
 * Finder search: by command (`to`, or `\to` with any start key), by the symbol itself
 * (`ℕ`), or by name (`integral`, `smile`). Results are ranked: an exact command first,
 * then commands starting with the query, then the symbol, then names containing every
 * word of the query, then commands merely containing it. Pure, for tests.
 */
object SymbolSearch {
    fun search(entries: List<SymbolEntry>, query: String, leader: Leader = Leader.BACKSLASH): List<SymbolEntry> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        // Typing the start key (or a backslash) in front of a command is natural; drop it.
        val command = q.removePrefix(leader.chars).removePrefix("\\")
        val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

        // Emoji commands are `:name:`; "smile" should find `:smile:` as a command too.
        val bare = command.trim(':')
        val ranked = entries.mapNotNull { e ->
            val rank = when {
                command.isNotEmpty() && e.commands.any { it == command || (bare.isNotEmpty() && it.trim(':') == bare) } -> 0
                command.isNotEmpty() && e.commands.any { it.startsWith(command) || (bare.isNotEmpty() && it.trim(':').startsWith(bare)) } -> 1
                e.symbol == q -> 2
                q.length <= 2 && e.symbol.contains(q) -> 3
                words.all { w -> e.name.contains(w) || e.label.lowercase().contains(w) } -> 4
                command.length >= 2 && e.commands.any { it.contains(command, ignoreCase = true) } -> 5
                else -> return@mapNotNull null
            }
            rank to e
        }
        // Stable: within a rank, keep the cheat-sheet order.
        return ranked.sortedBy { it.first }.map { it.second }
    }
}
