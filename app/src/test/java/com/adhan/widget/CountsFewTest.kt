package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class CountsFewTest {
    @Test fun threeToTenTakeThePluralAndSoDoTheirHundreds() {
        assertEquals((3..10) + (103..105), ((0..100) + (102..105)).filter(::countsFew))
    }
}
