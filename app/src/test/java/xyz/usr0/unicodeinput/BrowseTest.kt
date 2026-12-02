package xyz.usr0.unicodeinput

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BrowseTest {
    private val setsDir = File(System.getProperty("sets.dir") ?: "src/main/assets/Sets")
    private val catalog = Catalog.parse(File(setsDir, "catalog.json").readText())
    private fun browse(id: String) = Browse.parse(File(setsDir, "browse/$id.json").readText())

    /** The finder lists exactly the set's commands, each with the symbol it types. */
    @Test fun finderDataMatchesEverySet() {
        for (c in catalog.classes) for (set in c.sets) {
            val table = Catalog.parseSet(File(setsDir, set.file).readText())
            val listed = HashMap<String, String>()
            for (e in browse(set.id).entries) for (cmd in e.commands) listed[cmd] = e.symbol
            assertEquals("${set.id}: commands", table.keys, listed.keys)
            for ((cmd, sym) in table) assertEquals("${set.id}: \\$cmd", sym, listed[cmd])
        }
    }

    @Test fun everySymbolOnceAndCommandsShortestFirst() {
        for (c in catalog.classes) for (set in c.sets) {
            val entries = browse(set.id).entries
            assertEquals(set.id, entries.size, entries.map { it.symbol }.toSet().size)
            for (e in entries) assertTrue(e.symbol, e.commands.zipWithNext().all { (a, b) -> a.length <= b.length })
        }
    }

    // --- Search -----------------------------------------------------------------------

    private val lean = browse("lean4").entries
    private val emoji = browse("gemoji").entries
    private fun top(q: String, entries: List<SymbolEntry> = lean, leader: Leader = Leader.BACKSLASH) =
        SymbolSearch.search(entries, q, leader).first().symbol

    @Test fun exactCommandFirst() {
        assertEquals("→", top("to"))
        assertEquals("ℕ", top("N"))
        assertEquals("∀", top("all"))
    }

    @Test fun startKeyInFrontIsIgnored() {
        assertEquals("→", top("\\to"))
        assertEquals("→", top(",,to", leader = Leader.COMMAS))
        assertEquals("→", top(";to", leader = Leader.SEMICOLON))
    }

    @Test fun bySymbolAndByName() {
        assertEquals("ℕ", top("ℕ"))
        assertTrue(SymbolSearch.search(lean, "integral").any { it.symbol == "∫" })
        assertTrue(SymbolSearch.search(lean, "for all").any { it.symbol == "∀" })
        assertEquals("😄", top("smile", emoji))
    }

    @Test fun emptyQueryKeepsEverythingInOrder() = assertEquals(lean, SymbolSearch.search(lean, "  "))

    @Test fun nonsenseFindsNothing() = assertEquals(0, SymbolSearch.search(lean, "qqqzzz").size)
}
