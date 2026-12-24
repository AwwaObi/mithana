package com.adhan.widget

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** «على الساعة فقط» silences the phone only for a watch that is there now and can alert. */
@RunWith(RobolectricTestRunner::class)
class WearLinkTest {
    private val ctx: Context = org.robolectric.RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        ctx.getSharedPreferences("wear", Context.MODE_PRIVATE).edit().clear().putInt("mode", WearLink.MODE_WATCH).commit()
    }

    private fun connected(vararg nodes: String) {
        WearLink.savePaired(ctx, nodes.toSet())
        WearLink.saveReachable(ctx, nodes.toSet())
    }

    @Test fun aReadyWatchSilencesThePhone() {
        connected("a")
        assertFalse(WearLink.phoneSilent(ctx))  // it hasn't said it can alert
        WearLink.saveReady(ctx, "a", ready = true, asks = true)
        assertTrue(WearLink.phoneSilent(ctx))
        WearLink.setMode(ctx, WearLink.MODE_BOTH)
        assertFalse(WearLink.phoneSilent(ctx))
    }

    @Test fun whatAnOldWatchSaidDoesNotCountForTheNewOne() {
        connected("old")
        WearLink.saveReady(ctx, "old", ready = true, asks = true)
        connected("new")
        assertFalse(WearLink.watchReady(ctx))
        assertFalse(WearLink.phoneSilent(ctx))
        WearLink.saveReady(ctx, "new", ready = true, asks = true)
        assertTrue(WearLink.phoneSilent(ctx))
    }

    @Test fun mithanaRemovedOrItsPermissionTakenBringsThePhoneBack() {
        connected("a")
        WearLink.saveReady(ctx, "a", ready = true, asks = true)
        WearLink.saveReady(ctx, "a", ready = false, asks = true)
        assertFalse(WearLink.phoneSilent(ctx))
        WearLink.saveReady(ctx, "a", ready = true, asks = true)
        assertTrue(WearLink.savePaired(ctx, emptySet()))
        assertFalse(WearLink.watchAlerts(ctx))
        assertFalse(WearLink.phoneSilent(ctx))
    }

    @Test fun remindersStayOnThePhoneOnlyForAWatchThatGivesThem() {
        connected("a")
        WearLink.setMode(ctx, WearLink.MODE_BOTH)
        WearLink.saveReady(ctx, "a", ready = true, asks = true)  // an older watch app: only the adhan
        assertTrue(WearLink.watchAlerts(ctx))
        assertFalse(WearLink.watchExtras(ctx))
        WearLink.saveReady(ctx, "a", ready = true, asks = true, extras = true)
        assertTrue(WearLink.watchExtras(ctx))
        WearLink.setMode(ctx, WearLink.MODE_PHONE)
        assertFalse(WearLink.watchExtras(ctx))
        WearLink.setMode(ctx, WearLink.MODE_BOTH)
        WearLink.saveReady(ctx, "a", ready = false, asks = true, extras = true)
        assertFalse(WearLink.watchExtras(ctx))
    }

    @Test fun outOfRangeThePhoneSounds() {
        connected("a")
        WearLink.saveReady(ctx, "a", ready = true, asks = true)
        WearLink.saveReachable(ctx, emptySet())
        assertTrue(WearLink.hasWatch(ctx))
        assertFalse(WearLink.phoneSilent(ctx))
    }
}
