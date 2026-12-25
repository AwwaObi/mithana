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
        assertEquals(WidgetStyle.ORNAMENT_WITH_BG, s.ornamentMode())
        assertEquals(WidgetStyle.BG_SOLID, EditorRules.background(s))
    }

    /** Whatever was tried before, an ornament never turned on or off is over a colour and not over a photo. */
    @Test fun tryingBackgroundsNeitherLosesNorForcesTheOrnament() {
        val tries = listOf<(WidgetStyle) -> Unit>(
            { EditorRules.setBackground(it, WidgetStyle.BG_IMAGE) },
            { EditorRules.setBackground(it, WidgetStyle.BG_GRADIENT) },
            { EditorRules.setBackground(it, NONE) },
            { it.bgType = WidgetStyle.BG_IMAGE; EditorRules.setBackground(it, NONE) },
            { s -> Presets.all.forEach { EditorRules.applyLook(s, it.second) } },
            { EditorRules.follow(it, Source.PHONE) },
            { EditorRules.follow(it, Source.DAY) },
        )
        for ((i, first) in tries.withIndex()) for ((j, second) in tries.withIndex()) {
            val s = WidgetStyle(opacity = 90)
            first(s)
            second(s)
            EditorRules.setBackground(s, WidgetStyle.BG_IMAGE)
            assertFalse("$i $j", EditorRules.hasOrnament(s))
            EditorRules.setBackground(s, WidgetStyle.BG_SOLID)
            assertTrue("$i $j", EditorRules.hasOrnament(s))
        }
        val off = WidgetStyle(opacity = 90, ornament = WidgetStyle.ORNAMENT_NONE)
        tries.forEach { it(off) }
        EditorRules.setBackground(off, WidgetStyle.BG_SOLID)
        assertFalse(EditorRules.hasOrnament(off))
    }

    @Test fun followingThePhoneOrTheDayBringsABackground() {
        for (source in listOf(Source.PHONE, Source.DAY)) {
            val s = WidgetStyle(opacity = 90)
            EditorRules.setBackground(s, NONE)
            EditorRules.follow(s, source)
            assertEquals(source, EditorRules.source(s))
            assertEquals(WidgetStyle.ORNAMENT_WITH_BG, s.ornamentMode())
        }
    }

    @Test fun theUsersOwnColoursComeBack() {
        val photo = WidgetStyle(bgType = WidgetStyle.BG_IMAGE, textColor = 7, accentColor = 8, opacity = 60)
        val gradient = WidgetStyle(bgType = WidgetStyle.BG_GRADIENT, color1 = 1, color2 = 2, borderDp = 3)
        val clear = WidgetStyle(opacity = 90, textColor = 9).also { EditorRules.setBackground(it, NONE) }
        for (own in listOf(photo, gradient, clear)) {
            val s = own.copy()
            EditorRules.follow(s, Source.PHONE)
            s.applyVisual(Presets.MITHANA_DARK)
            s.radiusDp = 21
            EditorRules.follow(s, Source.DAY)
            EditorRules.giveBack(s, own)
            assertEquals(Source.OWN, EditorRules.source(s))
            assertEquals(own.copy(radiusDp = 21), s)
        }
    }

    @Test fun restoringKeepsTheDesignAndWhatItShows() {
        val s = WidgetStyle(
            layout = WidgetStyle.LAYOUT_WORLD, showCity = false, showFast = false, footer = WidgetStyle.FOOTER_HIJRI, worldCity1 = "x",
            widgetId = 4, dhikrCount = 12, textColor = 7, sizeDhikr = 60, fontKey = "amiri", showTimeColors = true,
        )
        val fresh = Presets.MITHANA_LIGHT.copy(followSystem = true)
        val back = EditorRules.restored(s, fresh)
        assertEquals(
            fresh.copy(layout = WidgetStyle.LAYOUT_WORLD, showCity = false, showFast = false, footer = WidgetStyle.FOOTER_HIJRI, worldCity1 = "x", widgetId = 4, dhikrCount = 12),
            back,
        )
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

    @Test fun theCornerShapeIsOfferedWhereTilesStandWithNoBackground() {
        val box = listOf(WidgetStyle.HIGHLIGHT_BOX, WidgetStyle.HIGHLIGHT_COLOR, WidgetStyle.HIGHLIGHT_NONE)
        val s = WidgetStyle(highlight = WidgetStyle.HIGHLIGHT_BOX)
        val plain = WidgetStyle(highlight = WidgetStyle.HIGHLIGHT_NONE)
        fun tiles(of: WidgetStyle, drawn: Int, highlights: List<Int> = box, dhikr: Boolean = false, sdk: Int = 35) =
            EditorRules.hasTiles(of, drawn, highlights, dhikr, sdk)
        assertTrue(tiles(s, WidgetStyle.LAYOUT_ROW))
        assertFalse(tiles(plain, WidgetStyle.LAYOUT_ROW))
        assertFalse("nothing is boxed here", tiles(s, WidgetStyle.LAYOUT_HORIZONTAL, listOf(WidgetStyle.HIGHLIGHT_COLOR)))
        assertTrue(tiles(plain, WidgetStyle.LAYOUT_ROW, dhikr = true))
        assertFalse(tiles(plain, WidgetStyle.LAYOUT_M_DHIKR, dhikr = true))
        assertTrue(tiles(plain, WidgetStyle.LAYOUT_M_BOARD))
        assertTrue(tiles(plain, WidgetStyle.LAYOUT_SUNNAH, emptyList()))
        assertFalse(tiles(plain, WidgetStyle.LAYOUT_DAILY_SUNNAH, emptyList()))
        assertTrue(tiles(plain, WidgetStyle.LAYOUT_DHIKR_COUNTER, emptyList()))
        assertFalse(tiles(plain, WidgetStyle.LAYOUT_DHIKR_COUNTER, emptyList(), sdk = 30))
    }

    @Test fun naqshsBottomLineCountsOnlyWithSomethingInIt() {
        val empty = WidgetStyle(showNaqshDetails = true, showNaqshWeather = false, showNaqshDate = false, showNaqshHijri = false, showNaqshCity = false)
        assertFalse(EditorRules.naqshBottom(empty))
        assertTrue(EditorRules.naqshBottom(empty.copy(showNaqshCity = true)))
        assertFalse(EditorRules.naqshBottom(empty.copy(showNaqshCity = true, showNaqshDetails = false)))
    }

    /** 8 to 30 sp in steps of 1, as Android turns them into dp at the usual and at larger system text sizes. */
    @Test fun theLargestLettersAreKnownAtEverySystemTextSize() {
        for ((min, max, step) in listOf(Triple(8f, 30f, 1f), Triple(9.2f, 30f, 1.15f), Triple(10.4f, 30f, 1.3f), Triple(14.4f, 34.8f, 1.8f), Triple(16f, 38f, 2f))) {
            val sizes = generateSequence(min) { it + step }.takeWhile { it <= max + 0.01f }.toList()
            assertTrue("$step", EditorRules.atLargest(sizes.last(), min, max, step))
            assertFalse("$step", EditorRules.atLargest(sizes[sizes.size - 2], min, max, step))
        }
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

    @Test fun naqshLeavesAWallpaperColourThatWouldVanish() {
        val navy = 0xFF1B2233.toInt()
        val s = Presets.MITHANA_DARK.copy()
        assertTrue(EditorRules.vanishes(s, navy))
        EditorRules.setBackground(s, WidgetStyle.BG_GRADIENT)
        assertTrue("on the gradient's dark end", EditorRules.vanishes(s, navy))
        assertTrue("on its other end", EditorRules.vanishes(s.copy(color2 = 0xFF3E7FD0.toInt()), 0xFF4A98FF.toInt()))
        assertFalse(EditorRules.vanishes(s, 0xFFFFF3D0.toInt()))
        assertFalse("the text colour is no better", EditorRules.vanishes(s.copy(textColor = s.color1), navy))
        assertFalse("nearly clear", EditorRules.vanishes(s.copy(opacity = 30), navy))
        assertFalse(EditorRules.vanishes(s.copy(bgType = WidgetStyle.BG_IMAGE), navy))
    }

    @Test fun anArrangementWithNoRoomIsTheAutomaticOne() {
        assertEquals(WidgetStyle.LAYOUT_AUTO, EditorRules.drawn(WidgetStyle.LAYOUT_LARGE, 330, 150))
        assertEquals(WidgetStyle.LAYOUT_LARGE, EditorRules.drawn(WidgetStyle.LAYOUT_LARGE, 330, 330))
        assertEquals(WidgetStyle.LAYOUT_AYAH, EditorRules.drawn(WidgetStyle.LAYOUT_AYAH, 330, 150))
    }

    @Test fun lightAndCondensedAreThePhonesFontOnly() {
        for (weight in 0..3) assertEquals(weight, EditorRules.weight(WidgetStyle(fontStyle = weight), phoneFont = true))
        assertEquals(listOf(0, 1, 0, 0), (0..3).map { EditorRules.weight(WidgetStyle(fontStyle = it), phoneFont = false) })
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

    /** Following the phone, a saved widget takes the phone's background again each time it is loaded. */
    @Test fun anOrnamentAloneTurnedOffLeavesNoBackgroundToComeBack() {
        val s = WidgetStyle(opacity = 97, ornament = WidgetStyle.ORNAMENT_ONLY, followSystem = true)
        EditorRules.setOrnament(s, false)
        assertEquals(NONE, EditorRules.background(s))
        assertEquals(Source.OWN, EditorRules.source(s))
        // Over a background nothing else changes.
        val solid = WidgetStyle(opacity = 97, followSystem = true)
        EditorRules.setOrnament(solid, false)
        assertEquals(Source.PHONE, EditorRules.source(solid))
    }

    @Test fun aClearLookKeepsTheOrnament() {
        for ((name, look) in Presets.all) for (on in listOf(true, false)) {
            val s = WidgetStyle(opacity = 90, ornament = if (on) WidgetStyle.ORNAMENT_AUTO else WidgetStyle.ORNAMENT_NONE)
            EditorRules.applyLook(s, look)
            assertEquals(name, on, EditorRules.hasOrnament(s))
            // Picked again it changes nothing: that is how the chosen look is marked.
            val again = s.copy().also { EditorRules.applyLook(it, look) }
            assertEquals(name, s, again)
        }
    }

    @Test fun theAccentIsOfferedOnlyWhereSomethingTakesIt() {
        val s = WidgetStyle(showAmPm = true, showIqamaBar = false)
        fun caps(of: WidgetStyle, w: Int, h: Int) = WidgetRenderer.editorCaps(of, w, h)
        assertFalse("a strip with no room for the countdown", caps(s, 130, 60).accent)
        assertTrue(caps(s, 300, 60).accent)
        assertFalse(caps(s.copy(showCountdown = false), 300, 60).accent)
        assertTrue(caps(s, 150, 150).accent)
        assertFalse(caps(s.copy(showCountdown = false), 150, 150).accent)
        val plain = s.copy(highlight = WidgetStyle.HIGHLIGHT_NONE)
        assertTrue(caps(s, 330, 90).accent)
        assertFalse("times alone, none marked", caps(plain, 330, 90).accent)
        assertTrue("the countdown's line", caps(plain, 330, 150).accent)
        assertFalse(caps(plain.copy(layout = WidgetStyle.LAYOUT_M_FRIEZE), 300, 60).accent)
        assertTrue(caps(plain.copy(layout = WidgetStyle.LAYOUT_M_BOARD), 300, 160).accent)
        assertTrue(caps(plain.copy(layout = WidgetStyle.LAYOUT_AYAH), 300, 160).accent)
        val bar = caps(s.copy(showCountdown = false, showIqamaBar = true), 150, 150)
        assertTrue(bar.accent && bar.accentOnBar)
        assertFalse(caps(s.copy(showIqamaBar = true), 150, 150).accentOnBar)
    }
}
