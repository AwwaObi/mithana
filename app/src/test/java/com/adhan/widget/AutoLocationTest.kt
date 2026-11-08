package com.adhan.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLocationTest {
    private val hour = 3_600_000L

    @Test fun looksAgainEveryThreeHours() {
        assertTrue(AutoLocation.due(0, 3 * hour))
        assertFalse(AutoLocation.due(10 * hour, 12 * hour))
        // A clock set back counts as due rather than never.
        assertTrue(AutoLocation.due(10 * hour, 5 * hour))
    }
}
