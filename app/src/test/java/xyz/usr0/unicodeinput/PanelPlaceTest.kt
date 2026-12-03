package xyz.usr0.unicodeinput

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelPlaceTest {
    // Screen area from 100 (status bar) to 1500 (keyboard top); gap 10.
    private fun place(aTop: Int, aBottom: Int, h: Int) = SuggestionPanel.place(aTop, aBottom, h, 100, 1500, 10, minRoom = 88)

    @Test fun aboveTheLineWhenItFits() = assertEquals(Pair(390, 400), place(800, 850, 400))

    @Test fun belowTheLineNearTheTop() = assertEquals(Pair(210, 400), place(150, 200, 400))

    @Test fun neverOverTheKeyboard() {
        // A line near the top with little room either side: the roomier side, shortened.
        val (y, room) = place(500, 550, 1200)
        assertEquals(Pair(560, 940), Pair(y, room))
    }

    @Test fun anchorUnderTheKeyboardCountsAsItsEdge() {
        // The whole field as the anchor, reaching under the keyboard: above its top.
        assertEquals(Pair(1090, 400), place(1600, 2300, 400))
    }

    @Test fun tallFieldAnchorGoesAboveTheKeyboard() {
        // A field from the top of the screen to under the keyboard: just above the keyboard.
        assertEquals(Pair(1100, 400), place(100, 2300, 400))
    }
}
