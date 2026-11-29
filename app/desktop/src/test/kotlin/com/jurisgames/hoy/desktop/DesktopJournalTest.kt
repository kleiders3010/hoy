package com.jurisgames.hoy.desktop

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.jurisgames.hoy.core.KtNode
import com.jurisgames.hoy.core.NodeOptions
import com.jurisgames.hoy.core.Platform
import com.jurisgames.hoy.ui.HoyApp
import com.jurisgames.hoy.ui.today
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

/**
 * The journal driven like a person would: first launch starts "My journal", writing saves as you type (title, text,
 * #tags, mood), the timeline, calendar and search show it, a deleted entry comes back with Undo, an entry emptied out
 * isn't kept, a year-old entry shows under "On this day", export and import round-trip. What the screen shows is
 * checked against the engine. No network.
 */
class DesktopJournalTest {
    @get:Rule
    val rule = createComposeRule()

    private val nodes = mutableListOf<KtNode>()

    @After
    fun close() {
        com.jurisgames.hoy.ui.Lang.spanish = false
        nodes.forEach { runCatching { it.close() } }
    }

    private fun node(): KtNode {
        val home = Files.createTempDirectory("kt-hoy").toFile()
        val options = NodeOptions(Platform.DESKTOP, listOf("ws://127.0.0.1:9"), false, false, "127.0.0.1:0", "", "")
        return KtNode.open(File(home, "identity").path, File(home, "data").path, System.getProperty("kt.worker"), options).also { nodes += it }
    }

    private fun shown(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = rule.waitUntil(5_000) { shown(tag) }
    private fun text(t: String) = rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private val out = System.getProperty("kt.shots")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
    private fun shot(name: String) {
        val o = out ?: return
        rule.waitForIdle()
        val roots = rule.onAllNodes(androidx.compose.ui.test.isRoot())
        val count = roots.fetchSemanticsNodes().size
        val base = roots[0].captureToImage().toAwtImage()
        val img = java.awt.image.BufferedImage(base.getWidth(null), base.getHeight(null), java.awt.image.BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.drawImage(base, 0, 0, null)
        for (i in 1 until count) {
            val top = roots[i].captureToImage().toAwtImage()
            g.color = java.awt.Color(0, 0, 0, 90)
            g.fillRect(0, 0, img.width, img.height)
            g.drawImage(top, (img.width - top.getWidth(null)) / 2, (img.height - top.getHeight(null)) / 2, null)
        }
        g.dispose()
        javax.imageio.ImageIO.write(img, "png", File(o, "hoy-$name.png"))
    }

    @Test
    fun firstLaunchWriteFindDeleteUndo() {
        val n = node()
        rule.setContent { HoyApp(n) }
        waitFor("firstStart")
        shot("0-first")
        rule.onNodeWithTag("firstStart").performClick()
        waitFor("emptyJournal")
        val l = n.lists().single()
        check(l.name == "My journal") { l.name } // pinned: the first journal's name

        // write today's entry: it saves by itself, half a second after the last key
        rule.onNodeWithTag("writeToday").performClick()
        waitFor("editor")
        rule.onNodeWithTag("mood-4").performClick()
        rule.onNodeWithTag("entryTitle").performTextInput("Café with Ana")
        rule.onNodeWithTag("entryText").performTextInput("Long talk about the trip. #friends")
        rule.onNodeWithTag("tagInput").performTextInput("weekend ")
        rule.waitUntil(5_000) { n.journalEntries(l.id).singleOrNull()?.text?.contains("#friends") == true && n.journalEntries(l.id).single().tags.isNotEmpty() }
        rule.waitUntil(5_000) { text("Saved") }
        val e = n.journalEntries(l.id).single()
        check(e.day == today() && e.title == "Café with Ana" && e.mood == 4L) { e.toString() } // pinned: what was typed is what is kept
        check(e.tags == listOf("weekend") && e.allTags.toSet() == setOf("weekend", "friends")) { "typed and #word tags: $e" }
        shot("1-editor")
        rule.onNodeWithTag("editorDone").performClick()
        waitFor("timeline")
        waitFor("entry-${e.day}-Café with Ana")
        check(text("1 entry this month")) { "pinned: the month's count, one-form" }
        shot("2-timeline")

        // search folds accents and capitals; a tag chip finds by tag
        rule.onNodeWithTag("openSearch").performClick()
        waitFor("searchBox")
        rule.onNodeWithTag("searchBox").performTextInput("CAFE")
        rule.waitUntil(5_000) { shown("entry-${e.day}-Café with Ana") }
        rule.onNodeWithTag("searchBox").performTextReplacement("nothing like this")
        waitFor("noHits")
        rule.onNodeWithTag("searchBox").performTextReplacement("")
        rule.onNodeWithTag("tag-friends").performClick()
        rule.waitUntil(5_000) { shown("entry-${e.day}-Café with Ana") }
        shot("3-search")
        rule.onNodeWithTag("back").performClick()

        // the calendar marks the day
        rule.onNodeWithTag("openCalendar").performClick()
        waitFor("dot-${today()}")
        check(text("1 entry")) { "the month's count under the calendar" }
        shot("4-calendar")
        rule.onNodeWithTag("back").performClick()
        waitFor("timeline")

        // delete, then Undo brings it back whole
        rule.onNodeWithTag("entry-${e.day}-Café with Ana").performClick()
        waitFor("editorMenu")
        rule.onNodeWithTag("editorMenu").performClick()
        rule.onNodeWithTag("entryDelete").performClick()
        rule.waitUntil(5_000) { n.journalEntries(l.id).isEmpty() }
        rule.waitUntil(5_000) { text("Entry deleted") }
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil(5_000) { n.journalEntries(l.id).singleOrNull()?.title == "Café with Ana" }
        check(n.journalEntries(l.id).single().text == e.text)

        // an entry emptied out isn't kept
        rule.onNodeWithTag("write").performClick()
        waitFor("editor")
        rule.onNodeWithTag("entryText").performTextInput("x")
        rule.waitUntil(5_000) { n.journalEntries(l.id).size == 2 }
        rule.onNodeWithTag("entryText").performTextReplacement("")
        rule.onNodeWithTag("editorDone").performClick()
        rule.waitUntil(5_000) { n.journalEntries(l.id).size == 1 }
    }

    @Test
    fun onThisDayAndPastMonths() {
        val n = node()
        val l = n.createList(null, "My journal")
        val now = LocalDate.now()
        val yearAgo = now.minusYears(1).toString()
        n.setEntry(l.id, null, yearAgo, today(), "Moving day", "Boxes everywhere.", 2, emptyList())
        n.setEntry(l.id, null, now.minusYears(2).toString(), today(), "", "Two years back.", 0, emptyList())
        rule.setContent { HoyApp(n) }
        waitFor("onThisDay")
        check(text("1 year ago") && text("2 years ago")) { "pinned: years-ago labels, one-form for 1" }
        waitFor("month-${yearAgo.take(7)}")
        shot("5-on-this-day")
    }

    @Test
    fun exportImportRoundTrip() {
        val n = node()
        val a = n.createList(null, "My journal")
        n.setEntry(a.id, null, LocalDate.now().minusDays(3).toString(), today(), "Rain", "Stayed in. #home", 3, emptyList())
        n.setEntry(a.id, null, today(), today(), "", "A good walk.", 5, listOf("walk"))
        val json = n.journalExportJson(a.id)
        check(json.contains("\"app\":\"hoy\"") || json.contains("\"app\": \"hoy\"")) { "pinned: the export says it's Hoy's" }
        val md = n.journalExportMarkdown(a.id)
        check(md.size == 2 && md.all { it.name.endsWith(".md") && it.content.contains("date: ") }) { md.toString() }
        val b = n.createList(null, "Copy")
        val r = n.journalImportJson(b.id, json, today())
        check(r.added == 2u) { r.toString() }
        check(n.journalEntries(b.id).map { it.text }.toSet() == n.journalEntries(a.id).map { it.text }.toSet())
        // the same file twice adds nothing
        val again = n.journalImportJson(b.id, json, today())
        check(again.added == 0u && again.same == 2u) { again.toString() }
        val bad = runCatching { n.journalImportJson(b.id, "{\"app\":\"other\"}", today()) }
        check(bad.isFailure) { "a file that isn't Hoy's is refused" }
    }

    @Test
    fun spanishFirstScreen() {
        com.jurisgames.hoy.ui.Lang.spanish = true
        val n = node()
        rule.setContent { HoyApp(n) }
        waitFor("firstStart")
        check(text("Empezar a escribir")) { "pinned: the first button in Spanish" }
        rule.onNodeWithTag("firstStart").performClick()
        rule.waitUntil(5_000) { n.lists().singleOrNull()?.name == "Mi diario" }
        waitFor("writeToday")
        check(text("¿Cómo estuvo hoy?"))
        shot("6-es")
    }
}
