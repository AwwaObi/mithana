package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a design gives up at a small size, so that what stays can be read. */
class WidgetFitTest {
    @Test fun theSealShowsADhikrOnlyWhereItsTimesLeaveRoom() {
        val row = WidgetRenderer.Kind.ROW
        assertEquals(0, WidgetRenderer.dhikrHeight(WidgetStyle.LAYOUT_M_SEAL, row, 340, 140))
        assertTrue(WidgetRenderer.dhikrHeight(WidgetStyle.LAYOUT_M_SEAL, row, 340, 230) > 0)
        assertEquals(WidgetRenderer.dhikrHeight(row, 340, 140), WidgetRenderer.dhikrHeight(WidgetStyle.LAYOUT_M_BOARD, row, 340, 140))
    }
}
