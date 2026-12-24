package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A method a widget names in a string (`setInt(id, "setGravity", …)`) is looked up on the home screen's
 * side, and must carry @RemotableViewMethod in that phone's Android: where it doesn't, the whole widget is
 * refused. Neither the compiler, lint nor a test on a new Android tells, so each one is listed here.
 */
class WidgetCallsGuardTest {
    /**
     * The lowest Android that takes each method, read in AOSP's sources for every version since minSdk, on
     * the class of the view it is sent to. "id method" where that class matters, else the method on any view.
     */
    private val since = mapOf(
        "setLayoutDirection" to 24,
        "setBackgroundColor" to 24,
        "setBackgroundResource" to 24,
        "setMaxLines" to 24, // TextView
        "setColorFilter" to 24, // ImageView
        "R.id.countdownBox setGravity" to 24, // LinearLayout
        "setGravity" to 31, // TextView
        // The calls themselves (setColorStateList) are of Android 12.
        "setProgressTintList" to 31,
        "setProgressBackgroundTintList" to 31,
        "setBackgroundTintList" to 31,
    )

    private val call = Regex(
        """\bset(?:Int|IntDimen|Boolean|Byte|Short|Long|Float|FloatDimen|FloatDimenAttr|Double|Char|String|CharSequence|CharSequenceAttr|""" +
            """Uri|Bitmap|Bundle|Intent|Icon|BlendMode|Color|ColorInt|ColorAttr|ColorStateList|ColorStateListAttr)\(\s*([^,"]+?),\s*"(\w+)"""",
    )

    /** The calls in [src] that a phone the app runs on would refuse, or that aren't listed. */
    private fun refused(src: String): List<String> = call.findAll(src).mapNotNull { m ->
        val (view, method) = m.destructured
        val sdk = since["$view $method"] ?: since[method]
        when {
            sdk == null -> "$method on $view: not in the list; find the first Android that takes it"
            sdk > 24 && !guarded(src, m.range.first, sdk) -> "$method on $view: needs SDK_INT >= $sdk round it"
            else -> null
        }
    }.toList()

    /** Whether the call at [at] is inside `if (… SDK_INT >= sdk)`, or after `if (SDK_INT < sdk) return` in its function. */
    private fun guarded(src: String, at: Int, sdk: Int): Boolean {
        val start = Regex("""\n {4}(?:\w+ )*fun """).findAll(src.substring(0, at)).lastOrNull()?.range?.first ?: 0
        // The function up to the call without its finished blocks: a brace still there is one the call is inside.
        val block = Regex("""\{[^{}]*\}""")
        val before = generateSequence(src.substring(start, at)) { it.replace(block, "") }.zipWithNext().first { (a, b) -> a == b }.first
        return Regex("""SDK_INT >= $sdk\)(?:\s*\{|[^\n]*$)|SDK_INT < $sdk\) return""").containsMatchIn(before)
    }

    @Test fun everyMethodNamedToAWidgetIsAllowedOnThePhonesItRunsOn() {
        val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.map { it.name to it.readText() }.toList()
        assertTrue("the calls are no longer found", sources.sumOf { (_, src) -> call.findAll(src).count() } >= 20)
        val bad = sources.flatMap { (name, src) -> refused(src).map { "$name: $it" } }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun aCallOutsideItsCheckIsCaught() {
        fun inFunction(body: String) = refused("object A {\n    fun a() {\n$body\n    }\n}")
        val gravity = "rv.setInt(\n    R.id.next_countdown, \"setGravity\", 1)"
        assertEquals(1, inFunction(gravity).size)
        assertEquals(1, inFunction("if (Build.VERSION.SDK_INT >= 31) {\n    other()\n}\n$gravity").size)
        assertEquals(0, inFunction("if (Build.VERSION.SDK_INT >= 31) {\n    if (x) { other() }\n    $gravity\n}").size)
        assertEquals(0, inFunction("if (Build.VERSION.SDK_INT >= 31) $gravity").size)
        assertEquals(0, inFunction("if (Build.VERSION.SDK_INT < 31) return\n$gravity").size)
        assertEquals(0, inFunction("rv.setInt(R.id.countdownBox, \"setGravity\", 1)").size)
        assertEquals(1, inFunction("rv.setBoolean(R.id.bg, \"setSelected\", true)").size)
    }
}
