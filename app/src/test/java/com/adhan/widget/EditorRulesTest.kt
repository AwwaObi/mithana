package com.adhan.widget

import com.adhan.widget.EditorRules.NONE
import com.adhan.widget.EditorRules.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The widget editor's choices never undo each other or stay without effect. */
class EditorRulesTest {
    @Test fun oneSourceOfColoursAtATime() {
        assertEquals(Source.DAY, EditorRules.source(WidgetStyle(showTimeColors = true, followSystem = true)))
        assertEquals(Source.PHONE, EditorRules.source(WidgetStyle(followSystem = true)))
        assertEquals(Source.OWN, EditorRules.source(WidgetStyle()))
    }

    @Test fun aChosenBackgroundAlwaysShows() {
        for (ornament in -1..2) for (opacity in listOf(0, 40, 100)) for (kind in 0..2) {
            val s = WidgetStyle(ornament = ornament, opacity = opacity)
            EditorRules.setBackground(s, kind)
            assertEquals("$ornament $opacity", kind, EditorRules.background(s))
            assertTrue(s.opacity > 0)
        }
    }

    @Test fun noBackgroundKeepsTheOrnamentAndComesBackWithIt() {
        val s = WidgetStyle(ornament = WidgetStyle.ORNAMENT_WITH_BG, opacity = 90)
        EditorRules.setBackground(s, NONE)
        assertEquals(NONE, EditorRules.background(s))
        assertTrue(EditorRules.hasOrnament(s))
        EditorRules.setBackground(s, WidgetStyle.BG_SOLID)
        assertEquals(WidgetStyle.ORNAMENT_WITH_BG, s.ornament)
        assertEquals(WidgetStyle.BG_SOLID, EditorRules.background(s))
    }

    @Test fun theOrnamentsSwitchNeverChangesTheBackground() {
        for (opacity in listOf(0, 90)) {
            val s = WidgetStyle(opacity = opacity, ornament = WidgetStyle.ORNAMENT_NONE)
            val before = EditorRules.background(s)
            EditorRules.setOrnament(s, true)
            assertTrue(EditorRules.hasOrnament(s))
            assertEquals(before, EditorRules.background(s))
            EditorRules.setOrnament(s, false)
            assertFalse(EditorRules.hasOrnament(s))
            assertEquals(before, EditorRules.background(s))
        }
        // The ornament alone, saved by the older editor with its background's opacity kept.
        val old = WidgetStyle(opacity = 90, ornament = WidgetStyle.ORNAMENT_ONLY)
        EditorRules.setOrnament(old, false)
        assertEquals(NONE, EditorRules.background(old))
    }

    @Test fun aPhotoHasNoOrnamentUnlessAskedFor() {
        val s = WidgetStyle(opacity = 90)
        EditorRules.setBackground(s, WidgetStyle.BG_IMAGE)
        assertFalse(EditorRules.hasOrnament(s))
        EditorRules.setOrnament(s, true)
        assertTrue(EditorRules.hasOrnament(s))
        assertEquals(WidgetStyle.BG_IMAGE, EditorRules.background(s))
    }

    @Test fun aReadyLookShowsAsItIs() {
        for ((_, look) in Presets.all) {
            val s = WidgetStyle(showTimeColors = true, followSystem = true, opacity = 0, ornament = WidgetStyle.ORNAMENT_ONLY)
            EditorRules.applyLook(s, look)
            assertEquals(Source.OWN, EditorRules.source(s))
            assertEquals(if (look.opacity == 0) NONE else look.bgType, EditorRules.background(s))
            assertEquals(look.textColor, s.textColor)
        }
    }

    @Test fun cornersOnlyWhereThereIsAnEdge() {
        assertFalse(EditorRules.hasEdge(WidgetStyle(opacity = 0, ornament = WidgetStyle.ORNAMENT_NONE)))
        assertTrue(EditorRules.hasEdge(WidgetStyle(opacity = 0, ornament = WidgetStyle.ORNAMENT_NONE, borderDp = 1)))
        assertTrue(EditorRules.hasEdge(WidgetStyle(opacity = 0, ornament = WidgetStyle.ORNAMENT_ONLY)))
        assertTrue(EditorRules.hasEdge(WidgetStyle(opacity = 50)))
    }

    @Test fun wordsStayReadableWhenTheBackgroundChanges() {
        val dark = 0xFF101018.toInt()
        val s = Presets.MITHANA_LIGHT.copy()
        EditorRules.setBackground(s, EditorRules.NONE)
        EditorRules.keepReadable(s, dark)
        assertEquals(Presets.MITHANA_DARK.textColor, s.textColor)
        assertTrue(EditorRules.contrast(s.accentColor, dark) >= 1.8)
        // Back on the light card, light words would vanish.
        EditorRules.setBackground(s, WidgetStyle.BG_SOLID)
        EditorRules.keepReadable(s, dark)
        assertEquals(Presets.MITHANA_LIGHT.textColor, s.textColor)
        // A colour of the user's that reads is theirs.
        s.textColor = 0xFF8B0000.toInt()
        EditorRules.keepReadable(s, dark)
        assertEquals(0xFF8B0000.toInt(), s.textColor)
    }

    @Test fun wordsStayReadableOnAPhoto() {
        val s = Presets.MITHANA_LIGHT.copy(bgType = WidgetStyle.BG_IMAGE, dim = 30)
        val as0 = s.copy()
        EditorRules.keepReadable(s, 0xFF101018.toInt(), null)
        assertEquals(as0, s)
        EditorRules.keepReadable(s, 0xFF101018.toInt(), 0xFF404040.toInt())
        assertEquals(Presets.MITHANA_DARK.textColor, s.textColor)
        s.dim = 0
        EditorRules.keepReadable(s, 0xFF101018.toInt(), 0xFFF0F0F0.toInt())
        assertEquals(Presets.MITHANA_LIGHT.textColor, s.textColor)
    }
}
