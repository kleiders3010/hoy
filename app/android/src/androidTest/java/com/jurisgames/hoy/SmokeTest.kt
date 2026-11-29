package com.jurisgames.hoy

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jurisgames.hoy.ui.today
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Headless emulator smoke test: the whole stack (Kotlin UI → UniFFI → Rust engine). */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun writeAnEntry() {
        val node = (rule.activity.application as TasksApplication).node
        // Journals pile up across test runs: make one with its own name and open it from the engine side.
        val name = "Journal" + System.currentTimeMillis() % 10000
        val list = node.createList(null, name)
        java.io.File(node.dataDir(), "ui-last-list").writeText(list.id)
        rule.activityRule.scenario.recreate()
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("writeToday")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("writeToday").performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("entryText")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("entryText").performTextInput("A phone entry")
        rule.waitUntil(5_000) { node.journalEntries(list.id).map { it.day to it.text } == listOf(today() to "A phone entry") }
        // iroh's DNS resolver and network monitor can reach Android (kt-ffi src/android.rs).
        check(com.jurisgames.hoy.core.androidContextReady()) { "Android context registered" }
    }
}
