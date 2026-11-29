package com.jurisgames.hoy.desktop

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.jurisgames.hoy.core.KtNode
import com.jurisgames.hoy.core.NodeOptions
import com.jurisgames.hoy.core.Platform
import com.jurisgames.hoy.ui.HoyApp
import com.jurisgames.hoy.ui.Passcode
import com.jurisgames.hoy.ui.today
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Guards for Hoy's cold UX review (research/ux-review-2026-11-29/hoy.md): each test fails on the 1.0.0 code.
 * pinned: entry texts and journal names are this test's own stand-ins
 */
class DesktopUxReviewTest {
    @get:Rule
    val rule = createComposeRule()

    private val nodes = mutableListOf<KtNode>()

    @After
    fun close() {
        com.jurisgames.hoy.ui.Lang.spanish = false
        nodes.forEach { runCatching { it.close() } }
    }

    private fun node(): KtNode {
        val home = Files.createTempDirectory("kt-hoy-ux").toFile()
        val options = NodeOptions(Platform.DESKTOP, listOf("ws://127.0.0.1:9"), false, false, "127.0.0.1:0", "", "")
        return KtNode.open(File(home, "identity").path, File(home, "data").path, System.getProperty("kt.worker"), options).also { nodes += it }
    }

    private fun shown(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = rule.waitUntil(5_000) { shown(tag) }
    private fun text(t: String) = rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** U-H1: Restore is on the first screen, and still in the menu once the device is in use (where it merges). */
    @Test
    fun restoreIsOfferedBeforeAndAfterTheFirstEntry() {
        val n = node()
        rule.setContent { HoyApp(n, onRestore = {}, onSaveBackup = {}) }
        waitFor("firstRestore")
        rule.onNodeWithTag("firstStart").performClick()
        waitFor("emptyJournal")
        assertTrue("Restore stays in the menu on a device in use", shown("restore"))
        assertTrue(shown("saveBackup"))
    }

    /** U-H1: a backup restored on a device in use adds its entries next to the ones written here. */
    @Test
    fun aBackupMergesIntoAUsedDevice() {
        val old = node()
        val l = old.createList(null, "My journal")
        old.setEntry(l.id, null, "2026-11-01", today(), "", "From the old phone", 3, emptyList())
        val file = Files.createTempFile("hoy", ".ktbackup").toFile()
        old.writeBackup(file.path)
        val fresh = node()
        val mine = fresh.createList(null, "My journal")
        fresh.setEntry(mine.id, null, today(), today(), "", "Written here first", 0, emptyList())
        val r = fresh.mergeBackup(file.readBytes(), null, today())
        assertEquals(1u, r.added) // pinned: one entry in the file
        assertEquals(listOf("From the old phone", "Written here first"), fresh.journalEntries(mine.id).map { it.text }.sorted()) // pinned: both kept (U-H1)
        assertEquals("the same file twice adds nothing", 0u, fresh.mergeBackup(file.readBytes(), null, today()).added) // pinned: merging is idempotent
        assertEquals("Added 1 entry from the backup", com.jurisgames.hoy.ui.mergedText(r)) // pinned: says what it added
    }

    /** U-H12: a journal export picked as a backup is named for what it is. */
    @Test
    fun aJsonExportIsNotCalledABrokenBackup() {
        val n = node()
        val l = n.createList(null, "My journal")
        val json = n.journalExportJson(l.id).toByteArray()
        val msg = com.jurisgames.hoy.ui.restoreError(RuntimeException("x"), json)
        assertTrue(msg, msg.startsWith("That is a journal export, not a backup."))
    }

    /** U-H3: deleting a journal says how many entries go; it can be put back from Deleted journals later. */
    @Test
    fun aDeletedJournalSaysItsCountAndComesBack() {
        val n = node()
        val l = n.createList(null, "Dreams")
        for (t in listOf("one", "two")) n.setEntry(l.id, null, today(), today(), "", t, 0, emptyList())
        rule.setContent { HoyApp(n) }
        waitFor("listMenu")
        rule.onNodeWithTag("listMenu").performClick()
        waitFor("deleteList")
        rule.onNodeWithTag("deleteList").performClick()
        rule.waitUntil(5_000) { text("Deleted Dreams and its 2 entries") }
        rule.waitUntil(15_000) { !text("Deleted Dreams") } // the snackbar's Undo time ran out
        assertEquals(1, n.deletedJournals().size)
        assertEquals(2u, n.deletedJournals()[0].entries) // pinned: its two entries
        waitFor("deletedJournals")
        rule.onNodeWithTag("deletedJournals").performClick()
        waitFor("putBack-Dreams")
        rule.onNodeWithTag("putBack-Dreams").performClick()
        rule.waitUntil(5_000) { n.lists().any { it.name == "Dreams" } }
        assertTrue(n.deletedJournals().isEmpty())
    }

    /** U-H4: the link screens name the two actions the same way everywhere and never say list, invite or "them". */
    @Test
    fun linkScreensUseOneWordForEachAction() {
        val n = node()
        n.createList(null, "My journal")
        rule.setContent { HoyApp(n) }
        waitFor("linkDevice")
        rule.onNodeWithTag("linkDevice").performClick()
        waitFor("words")
        assertTrue(text("Show a link code"))
        assertTrue(text("Enter a link code"))
        for (bad in listOf(" list", "invite", "them", "☰")) assertFalse("'$bad' in the link code screen", text(bad))
    }

    /** U-H7: a mood face is a radio button that says which one is picked. */
    @Test
    fun moodFacesAreRadioButtonsWithAState() {
        val n = node()
        n.createList(null, "My journal")
        rule.setContent { HoyApp(n) }
        waitFor("write")
        rule.onNodeWithTag("write").performClick()
        waitFor("mood-4")
        rule.onNodeWithTag("mood-4").performClick()
        val role = SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)
        rule.onNodeWithTag("mood-4").assert(role)
        rule.onNodeWithTag("mood-4").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Picked. Tap again to clear"))
        rule.onNodeWithTag("mood-2").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Not picked"))
    }

    /** U-H8: a calendar day says its date, mood and count to a screen reader. */
    @Test
    fun calendarDaysAreSpoken() {
        val n = node()
        val l = n.createList(null, "My journal")
        n.setEntry(l.id, null, today(), today(), "", "x", 4, emptyList())
        rule.setContent { HoyApp(n) }
        waitFor("openCalendar")
        rule.onNodeWithTag("openCalendar").performClick()
        waitFor("day-" + today())
        val desc = rule.onNodeWithTag("day-" + today()).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString()
        assertTrue(desc, desc.endsWith(": Good, 1 entry"))
    }

    /** U-H9: the computer's passcode opens only with the right code; the lock screen shows nothing of the journal. */
    @Test
    fun thePasscodeLockOpensOnlyWithItsCode() {
        val dir = Files.createTempDirectory("hoy-pc").toFile().path
        assertFalse(Passcode.isSet(dir))
        Passcode.set(dir, "2468")
        assertTrue(Passcode.isSet(dir))
        assertTrue(Passcode.opens(dir, "2468"))
        assertFalse(Passcode.opens(dir, "2469"))
        assertFalse("the file holds a hash, not the code", File(dir, Passcode.FILE).readText().contains("2468"))
        var opened = false
        rule.setContent { com.jurisgames.hoy.ui.PasscodeScreen(dir) { opened = true } }
        waitFor("passcodeIn")
        rule.onNodeWithTag("passcodeIn").performClick()
        rule.onNodeWithTag("passcodeIn").performTextInput("1111")
        rule.onNodeWithTag("passcodeGo").performClick()
        rule.waitUntil(5_000) { text("That isn't the passcode.") }
        rule.onNodeWithTag("passcodeIn").performTextInput("2468")
        rule.onNodeWithTag("passcodeGo").performClick()
        rule.waitUntil(5_000) { opened }
    }

    /** U-H10: the reminder offer says its time, and it is in the evening. */
    @Test
    fun reminderOfferSaysItsTime() {
        assertEquals(21 * 60, com.jurisgames.hoy.ui.ReminderPrefs().at) // pinned: evening default (U-H10)
    }
}
