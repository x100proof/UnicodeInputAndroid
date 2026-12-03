package xyz.usr0.unicodeinput

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.usr0.unicodeinput.WebEdit.Step.Paste
import xyz.usr0.unicodeinput.WebEdit.Step.Select

class WebEditTest {
    // Text as Chrome reports it: "a ,,U b" on one line, then a line "c".
    @Test fun spaceInTheMiddleOfALine() {
        val text = "a ,,U  b\nc"
        // Cursor after the typed space (6); the node puts it at 10, further down the note.
        assertEquals(
            listOf(Select(6, 9), Paste("⋃"), Select(8, 8)),
            WebEdit.plan(text, 6, Expansion(2, 5, "⋃"), caret = 10),
        )
    }

    @Test fun pickInTheMiddleOfALine() {
        assertEquals(
            listOf(Select(2, 5), Paste("⋃")),
            WebEdit.plan("a ,,U b", 5, Expansion(2, 5, "⋃"), caret = 5),
        )
    }

    @Test fun pickAtTheEndOfALineTypesASpaceFirst() {
        assertEquals(
            listOf(Paste(" "), Select(4, 7), Paste("⋃")),
            WebEdit.plan("x\na ,,U\nc", 7, Expansion(4, 7, "⋃"), caret = 7),
        )
    }

    @Test fun spaceAtTheEndOfALine() {
        assertEquals(
            listOf(Paste(" "), Select(2, 5), Paste("⋃"), Select(4, 4)),
            WebEdit.plan("a ,,U \nc", 6, Expansion(2, 5, "⋃"), caret = 6),
        )
    }

    @Test fun spaceAtTheEndOfTheText() {
        // Treated as a line end: an empty last line can be missing from the text.
        assertEquals(
            listOf(Paste(" "), Select(2, 5), Paste("⋃"), Select(4, 4)),
            WebEdit.plan("a ,,U ", 6, Expansion(2, 5, "⋃"), caret = 6),
        )
    }

    @Test fun enterPastesTheLineBreakBack() {
        // The cursor at the start of the new line has the number of the command's end.
        assertEquals(
            listOf(Select(2, 5), Paste("⋃\n")),
            WebEdit.plan("a ,,U\nc", 6, Expansion(2, 5, "⋃"), caret = 5),
        )
    }

    @Test fun enterAtALineEndThatAddsABlankLine() {
        // Two breaks: one blank line, then the cursor's line; the blank line counts one.
        assertEquals(
            listOf(Select(2, 6), Paste("⋃\n\n")),
            WebEdit.plan("a ,,U\n\n\nc", 7, Expansion(2, 5, "⋃"), caret = 6),
        )
    }

    @Test fun commandOverALineBreakIsRefused() {
        assertNull(WebEdit.plan("a ,,\nU ", 7, Expansion(2, 6, "⋃"), caret = 7))
    }
}
