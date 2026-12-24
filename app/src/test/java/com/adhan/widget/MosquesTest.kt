package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MosquesTest {
    private val answer = """
        {"elements":[
          {"type":"way","id":2,"center":{"lat":24.72,"lon":46.68},"tags":{"name":"جامع البعيد","name:en":"Far Mosque"}},
          {"type":"node","id":1,"lat":24.7101,"lon":46.6701,"tags":{"name":"مسجد القريب","name:en":"Near Mosque"}},
          {"type":"node","id":3,"lat":24.7101,"lon":46.6701,"tags":{"name":"مسجد القريب"}},
          {"type":"node","id":4,"lat":24.7050,"lon":46.6650}
        ]}
    """.trimIndent()

    @Test fun nearestFirstWithoutDuplicates() {
        val list = Mosques.parse(answer, 24.71, 46.67, "ar")
        assertEquals(3, list.size)
        assertEquals("مسجد القريب", list[0].name)
        assertTrue(list.zipWithNext().all { (a, b) -> a.km <= b.km })
        assertEquals("", list.first { it.name.isEmpty() }.name)
    }

    @Test fun namesFollowTheAppLanguage() {
        assertEquals("Near Mosque", Mosques.parse(answer, 24.71, 46.67, "en")[0].name)
    }

    @Test fun onlyARoundedPositionIsSent() {
        val q = Mosques.query(24.713456, 46.675432)
        assertTrue(q.contains("24.71,46.68"))
        assertTrue(!q.contains("24.7134"))
    }

    /** A limit there cuts by map id, before the nearest are known. */
    @Test fun everyMosqueAroundIsAskedFor() = assertTrue(Mosques.query(24.71, 46.68).endsWith("out center;"))
}
