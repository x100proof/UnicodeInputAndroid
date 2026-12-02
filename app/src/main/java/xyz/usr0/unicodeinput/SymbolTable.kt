package xyz.usr0.unicodeinput

/** A command and the text it inserts, e.g. `to` → `→`. */
data class Candidate(val command: String, val symbol: String)

/**
 * The merged commands of the active sets, with exact lookup and prefix search.
 * Port of the macOS project's `SymbolTable.swift`.
 */
class SymbolTable(private val entries: Map<String, String>) {
    /** All candidates in suggestion order: shorter commands first, then alphabetical. */
    private val ordered: List<Candidate> = entries
        .map { Candidate(it.key, it.value) }
        .sortedWith(compareBy({ it.command.length }, { it.command }))

    val size: Int get() = entries.size

    fun symbol(command: String): String? = entries[command]

    /**
     * Commands starting with [prefix], the exact match (if any) first, then shorter
     * before longer. Case-sensitive, as in Lean and Agda (`\N` and `\n` differ).
     * An empty prefix matches nothing.
     */
    fun candidates(prefix: String): List<Candidate> =
        if (prefix.isEmpty()) emptyList() else ordered.filter { it.command.startsWith(prefix) }
}
