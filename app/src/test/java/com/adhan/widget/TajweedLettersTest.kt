package com.adhan.widget

import org.junit.Assert.assertArrayEquals
import org.junit.Test

/** Tajweed colours never split a letter from its marks. */
class TajweedLettersTest {
    @Test fun aColouredMarkColoursItsLetter() {
        // «مَٰ»: only the small alif is coloured in the data.
        val text = "مَٰن"
        val colour = intArrayOf(0, 0, 7, 0)
        Tajweed.wholeLetters(text, 0, colour)
        assertArrayEquals(intArrayOf(7, 7, 7, 0), colour)
    }

    @Test fun theLettersOwnColourWins() {
        val text = "نّ ب"
        val colour = intArrayOf(5, 9, 0, 0)
        Tajweed.wholeLetters(text, 0, colour)
        assertArrayEquals(intArrayOf(5, 5, 0, 0), colour)
    }
}
