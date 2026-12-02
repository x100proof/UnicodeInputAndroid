package xyz.usr0.unicodeinput

import org.json.JSONObject

/**
 * The symbol-set catalog (`Sets/catalog.json`, copied from the macOS project).
 *
 * Sets are grouped into classes. The rules, as in the macOS project's ARCHITECTURE.md:
 * 1. At most one set per class is active.
 * 2. Sets in the same class may conflict (only one is ever active).
 * 3. Sets in different classes must never share a command, whichever are chosen.
 */
class Catalog(val classes: List<SymbolClass>) {
    data class SymbolSet(val id: String, val name: String, val file: String)
    data class SymbolClass(val id: String, val name: String, val default: String, val sets: List<SymbolSet>)

    /** A command that the merge skipped because an earlier active set already claimed it. */
    data class Skipped(val command: String, val kept: String, val dropped: String)

    /**
     * The active set of each class, in catalog order. [choices] maps class id to a set
     * id or [NONE]; a missing or unknown id means the class default.
     */
    fun activeSets(choices: Map<String, String> = emptyMap()): List<SymbolSet> =
        classes.mapNotNull { c ->
            val choice = choices[c.id]
            if (choice == NONE) null
            else c.sets.firstOrNull { it.id == choice } ?: c.sets.firstOrNull { it.id == c.default }
        }

    /**
     * Merges the active sets, first claim wins. Anything skipped breaks rule 3, which
     * the tests rule out, so a non-empty list is a bug to report, not a normal case.
     */
    fun table(
        choices: Map<String, String> = emptyMap(),
        load: (SymbolSet) -> Map<String, String>,
    ): Pair<SymbolTable, List<Skipped>> {
        val merged = LinkedHashMap<String, String>()
        val owner = HashMap<String, String>()
        val skipped = mutableListOf<Skipped>()
        for (set in activeSets(choices)) {
            for ((command, symbol) in load(set)) {
                val prior = owner[command]
                if (prior != null) {
                    skipped += Skipped(command, prior, set.id)
                } else {
                    merged[command] = symbol
                    owner[command] = set.id
                }
            }
        }
        return SymbolTable(merged) to skipped
    }

    /** Duplicate ids, a default that isn't one of its class's sets, empty classes, a set called `none`. */
    fun structuralProblems(): List<String> {
        val problems = mutableListOf<String>()
        classes.groupBy { it.id }.filter { it.value.size > 1 }
            .forEach { problems += "duplicate class id '${it.key}'" }
        classes.flatMap { it.sets }.groupBy { it.id }.filter { it.value.size > 1 }
            .forEach { problems += "duplicate set id '${it.key}'" }
        for (c in classes) {
            if (c.sets.isEmpty()) problems += "class '${c.id}' has no sets"
            if (c.sets.none { it.id == c.default }) problems += "class '${c.id}' default '${c.default}' is not one of its sets"
            c.sets.filter { it.id == NONE }.forEach { _ -> problems += "class '${c.id}' has a set named '$NONE'" }
        }
        return problems
    }

    /** Every command shared by sets of two different classes (rule 3), as readable lines. */
    fun crossClassConflicts(load: (SymbolSet) -> Map<String, String>): List<String> {
        val claims = HashMap<String, Pair<String, String>>() // command → (class id, set id)
        val conflicts = mutableListOf<String>()
        for (c in classes) for (set in c.sets) for (command in load(set).keys) {
            val prior = claims[command]
            if (prior == null) claims[command] = c.id to set.id
            else if (prior.first != c.id) conflicts += "\\$command: ${prior.second} (${prior.first}) and ${set.id} (${c.id})"
        }
        return conflicts
    }

    companion object {
        const val NONE = "none"

        fun parse(json: String): Catalog {
            val root = JSONObject(json)
            val classes = root.getJSONArray("classes")
            return Catalog((0 until classes.length()).map { i ->
                val c = classes.getJSONObject(i)
                val sets = c.getJSONArray("sets")
                SymbolClass(
                    id = c.getString("id"),
                    name = c.getString("name"),
                    default = c.getString("default"),
                    sets = (0 until sets.length()).map { j ->
                        val s = sets.getJSONObject(j)
                        SymbolSet(s.getString("id"), s.getString("name"), s.getString("file"))
                    },
                )
            })
        }

        /** A set file: a flat JSON object, `{"command": "symbol"}`. */
        fun parseSet(json: String): Map<String, String> {
            val o = JSONObject(json)
            val out = LinkedHashMap<String, String>()
            for (name in o.keys()) out[name] = o.getString(name)
            return out
        }
    }
}
