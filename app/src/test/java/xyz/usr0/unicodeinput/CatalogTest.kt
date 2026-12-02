package xyz.usr0.unicodeinput

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The catalog rules, checked against the real bundled data (as the macOS tests do). */
class CatalogTest {
    private val setsDir = File(System.getProperty("sets.dir") ?: "src/main/assets/Sets")
    private val catalog = Catalog.parse(File(setsDir, "catalog.json").readText())
    private val load: (Catalog.SymbolSet) -> Map<String, String> =
        { Catalog.parseSet(File(setsDir, it.file).readText()) }

    @Test fun structureIsValid() = assertEquals(emptyList<String>(), catalog.structuralProblems())

    @Test fun noCommandIsSharedAcrossClasses() =
        assertEquals(emptyList<String>(), catalog.crossClassConflicts(load))

    /** Every combination of one set per class (or none) merges without a skipped command. */
    @Test fun everyCombinationMergesCleanly() {
        var combos = listOf(emptyMap<String, String>())
        for (c in catalog.classes) {
            combos = combos.flatMap { m -> (c.sets.map { it.id } + Catalog.NONE).map { m + (c.id to it) } }
        }
        for (choices in combos) {
            val (_, skipped) = catalog.table(choices, load)
            assertEquals("choices $choices", emptyList<Catalog.Skipped>(), skipped)
        }
    }

    @Test fun defaultsAreLeanAndGemoji() {
        val (table, _) = catalog.table(emptyMap(), load)
        assertEquals("→", table.symbol("to"))
        assertEquals("ℕ", table.symbol("N"))
        assertEquals("😄", table.symbol(":smile:"))
    }

    @Test fun choicesSwitchSetsAndNone() {
        val (agda, _) = catalog.table(mapOf("prover" to "agda", "emoji" to Catalog.NONE), load)
        assertEquals("ℕ", agda.symbol("bN"))
        assertEquals(null, agda.symbol(":smile:"))
        val (fallback, _) = catalog.table(mapOf("prover" to "no-such-set"), load)
        assertNotNull(fallback.symbol("to"))
    }

    @Test fun noCommandContainsWhitespaceOrBackslash() {
        for (c in catalog.classes) for (set in c.sets) for (command in load(set).keys) {
            assertTrue("${set.id}: '$command'", command.none { it.isWhitespace() || it == '\\' })
        }
    }

    @Test fun candidatesShortestFirstWithExactMatchFirst() {
        val (table, _) = catalog.table(emptyMap(), load)
        val c = table.candidates("to")
        assertEquals("to", c.first().command)
        assertTrue(c.zipWithNext().all { (a, b) -> a.command.length <= b.command.length })
    }
}
