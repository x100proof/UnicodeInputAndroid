package xyz.usr0.unicodeinput

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpanderTest {
    private val table = SymbolTable(mapOf("to" to "→", "all" to "∀", "N" to "ℕ", "omega" to "ω", ":tada:" to "🎉"))

    /**
     * Types [keys] one character at a time at the end of the field, applying each
     * expansion as the service would, and returns the field's text.
     */
    private fun type(keys: String, start: String = "", leader: Leader = Leader.BACKSLASH): String {
        var text = start
        for (c in keys) {
            text += c
            val e = Expander.find(text, text.length, table, leader) ?: continue
            text = text.replaceRange(e.start, e.end, e.replacement)
        }
        return text
    }

    @Test fun spaceInsertsSymbolAndKeepsSpace() = assertEquals("→ ", type("\\to "))
    @Test fun newlineTriggersToo() = assertEquals("∀\n", type("\\all\n"))
    @Test fun midSentence() = assertEquals("x → y", type("x \\to y"))
    @Test fun afterAWordWithoutSpace() = assertEquals("f→ ", type("f\\to "))
    @Test fun caseSensitive() = assertEquals("ℕ \\n ", type("\\N \\n "))
    @Test fun emojiShortcode() = assertEquals("🎉 ", type("\\:tada: "))

    @Test fun backslashChainsCommands() = assertEquals("→→ ", type("\\to\\to "))
    @Test fun unknownThenBackslashStaysTyped() = assertEquals("\\nope→ ", type("\\nope\\to "))

    @Test fun unknownCommandIsLeftAsTyped() = assertEquals("\\ome ", type("\\ome "))
    @Test fun bareBackslashThenSpace() = assertEquals("\\ ", type("\\ "))
    @Test fun noBackslashNoChange() = assertEquals("to ", type("to "))

    @Test fun doubledBackslashIsLiteral() = assertEquals("\\to ", type("\\\\to "))
    @Test fun doubledBackslashAlone() = assertEquals("\\ ", type("\\\\ "))
    @Test fun literalThenCommand() = assertEquals("\\→ ", type("\\\\\\to "))
    @Test fun literalBackslashThenCommandAfter() = assertEquals("\\to→ ", type("\\\\to\\to "))

    @Test fun cursorInTheMiddle() {
        val text = "a \\to b"
        // The user moved the cursor back and typed the space after "\to".
        val e = Expander.find(text, 6, table)!!
        assertEquals(Expansion(2, 5, "→"), e)
        assertEquals(4, e.cursorAfter(6))
    }

    @Test fun surrogatePairsInEarlierText() = assertEquals("🎉 → ", type("\\:tada: \\to "))

    @Test fun pendingWhileTyping() {
        assertEquals(Pending(2, "om", ""), Expander.pending("x \\om", 5))
        assertEquals(Pending(0, "", ""), Expander.pending("\\", 1))
        assertEquals(Pending(1, ":ta", ""), Expander.pending("→\\:ta", 5))
    }

    @Test fun pendingChainedAfterSymbol() = assertEquals(Pending(1, "t", ""), Expander.pending("→\\t", 3))

    @Test fun noPendingAfterSpaceOrWithoutBackslash() {
        assertEquals(null, Expander.pending("\\to ", 4))
        assertEquals(null, Expander.pending("\\to x", 5))
        assertEquals(null, Expander.pending("to", 2))
    }

    @Test fun literalBackslashIsNotPending() {
        assertEquals(null, Expander.pending("\\\\to", 4))
        assertEquals(Pending(0, "to", "\\"), Expander.pending("\\\\\\to", 5))
    }

    @Test fun pendingCursorInTheMiddle() = assertEquals(Pending(2, "t", ""), Expander.pending("a \\to b", 4))

    @Test fun acceptReplacesCommandAndKeepsLiterals() {
        val text = "x \\\\\\al"
        val p = Expander.pending(text, text.length)!!
        val e = p.accept(text.length, "∀")
        assertEquals("x \\∀", text.replaceRange(e.start, e.end, e.replacement))
        assertEquals(4, e.cursorAfter(text.length))
    }

    // --- Other leaders -----------------------------------------------------------

    @Test fun commasLeader() {
        assertEquals("→ ", type(",,to ", leader = Leader.COMMAS))
        assertEquals("x → y", type("x ,,to y", leader = Leader.COMMAS))
        assertEquals("🎉 ", type(",,:tada: ", leader = Leader.COMMAS))
    }

    @Test fun commasChainAndPunctuate() {
        assertEquals("→→ ", type(",,to,,to ", leader = Leader.COMMAS))
        // A single comma after a command ends it and stays, like ordinary punctuation.
        assertEquals("∀, x", type(",,all, x", leader = Leader.COMMAS))
    }

    @Test fun commasLeaveOrdinaryTextAlone() {
        assertEquals("a, b,c to ,,ome ", type("a, b,c to ,,ome ", leader = Leader.COMMAS))
        // A backslash is ordinary text with another leader.
        assertEquals("\\to ", type("\\to ", leader = Leader.COMMAS))
    }

    @Test fun commasPending() {
        assertEquals(Pending(2, "al", ""), Expander.pending("x ,,al", 6, Leader.COMMAS))
        assertEquals(Pending(0, "", ""), Expander.pending(",,", 2, Leader.COMMAS))
        assertEquals(null, Expander.pending("a,b", 3, Leader.COMMAS))
        assertEquals(null, Expander.pending(",,to x", 6, Leader.COMMAS))
        assertEquals(Pending(1, "t", ""), Expander.pending("→,,t", 4, Leader.COMMAS))
    }

    @Test fun semicolonLeader() {
        assertEquals("→ ", type(";to ", leader = Leader.SEMICOLON))
        assertEquals("→→ ", type(";to;to ", leader = Leader.SEMICOLON))
        assertEquals("a; b ", type("a; b ", leader = Leader.SEMICOLON))
        assertEquals(Pending(0, "al", ""), Expander.pending(";al", 3, Leader.SEMICOLON))
    }

    @Test fun backslashIsNotATriggerForOtherLeaders() {
        assertEquals(false, Expander.isTrigger('\\', Leader.COMMAS))
        assertEquals(true, Expander.isTrigger(',', Leader.COMMAS))
        assertEquals(true, Expander.isTrigger(' ', Leader.SEMICOLON))
    }

    @Test fun badCursorIsIgnored() {
        assertEquals(null, Expander.find("\\to ", 0, table))
        assertEquals(null, Expander.find("\\to ", 9, table))
    }

    @Test fun changeEndAtTheEnd() = assertEquals(4, Expander.changeEnd(",,U", ",,U "))
    @Test fun changeEndInTheMiddle() = assertEquals(7, Expander.changeEnd("ab ,,U cd", "ab ,,Ux cd"))
    @Test fun changeEndAfterRepeatedChar() = assertEquals(3, Expander.changeEnd("a,b", "a,,b"))
    @Test fun changeEndAfterDelete() = assertEquals(2, Expander.changeEnd("abcd", "abd"))
    @Test fun changeEndOfReplacedWord() = assertEquals(5, Expander.changeEnd("x tha y", "x the y"))
}
