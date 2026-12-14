package com.adhan.widget

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What androidx.fragment's lint check guarded (it is off in lint.xml: exponential on
 * QuranFragment): a fragment ties back-press callbacks, LiveData observers and menu providers
 * to its view's lifecycle (viewLifecycleOwner), never to itself, which outlives its view.
 */
class FragmentLifecycleGuardTest {
    private val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()

    private fun offending(pattern: Regex) = sources.flatMap { f ->
        f.readLines().mapIndexedNotNull { i, line -> if (pattern.containsMatchIn(line)) "${f.name}:${i + 1}: ${line.trim()}" else null }
    }

    @Test fun sourcesAreFound() {
        assertTrue("no sources under ${File("src/main/java").absolutePath}", sources.any { it.name == "QuranFragment.kt" })
    }

    @Test fun fragmentBackCallbacksUseTheViewLifecycle() {
        // In a fragment the dispatcher is the activity's: its owner must be the fragment's view.
        val bad = offending(Regex("""requireActivity\(\)\.onBackPressedDispatcher\.addCallback\((?!\s*viewLifecycleOwner)"""))
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun noObserverOrMenuProviderTiedToTheFragmentItself() {
        val bad = offending(Regex("""\.observe\(\s*this\b|addMenuProvider\([^)]*,\s*this\b"""))
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
