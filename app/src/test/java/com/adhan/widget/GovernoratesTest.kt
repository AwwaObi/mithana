package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GovernoratesTest {
    @Test fun namesAreCleanAndUnique() {
        val names = Cities.list.map { it.name }
        assertEquals(names.toSet().size, names.size)
        assertTrue(names.none { it.contains('.') || it != it.trim() })
    }

    @Test fun alQuraIsInAlBaha() {
        val q = Governorates.all.single { it.name == "القرى" }
        assertTrue("${q.lat},${q.lng}", q.lat in 19.5..20.8 && q.lng in 41.0..41.8)
    }

    @Test fun ranyahIsEastOfTurabah() {
        val r = Governorates.all.single { it.name == "رنية" }
        assertTrue("${r.lat},${r.lng}", r.lat in 21.1..21.4 && r.lng in 42.7..43.0)
    }

    @Test fun khubashIsTheTown() {
        val k = Governorates.all.single { it.name == "خباش" }
        assertTrue("${k.lat},${k.lng}", k.lng in 44.6..44.9)
    }

    @Test fun everyPlaceIsInSaudiArabia() {
        for (c in Cities.list) assertTrue("${c.name} ${c.lat},${c.lng}", c.lat in 16.0..32.5 && c.lng in 34.0..56.0)
    }
}
