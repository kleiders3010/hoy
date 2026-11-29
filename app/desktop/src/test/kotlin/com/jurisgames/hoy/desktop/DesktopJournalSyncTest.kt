package com.jurisgames.hoy.desktop

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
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
 * One person's journal on a phone and a computer: the computer is linked with the phone's code; both write while
 * apart and change the same entry (the title on one, the mood on the other); after they sync both have every entry
 * once and the edited entry carries both changes. Two nodes and a local loopback relay; nothing leaves this machine.
 */
class DesktopJournalSyncTest {
    @get:Rule
    val rule = createComposeRule()

    private val port = 18800 + (ProcessHandle.current().pid() % 300).toInt()
    private val relay: Process = ProcessBuilder(System.getProperty("kt.cli"), "relay", "--port", port.toString()).redirectErrorStream(true).start().also {
        it.inputStream.bufferedReader().readLine()
    }
    private val nodes = mutableListOf<KtNode>()

    @After
    fun stop() {
        nodes.forEach { runCatching { it.close() } }
        relay.destroyForcibly()
    }

    private fun node(tag: String): KtNode {
        val home = Files.createTempDirectory("kt-$tag").toFile()
        val options = NodeOptions(Platform.DESKTOP, listOf("ws://127.0.0.1:$port"), false, false, "127.0.0.1:0", tag, "")
        return KtNode.open(File(home, "identity").path, File(home, "data").path, System.getProperty("kt.worker"), options).also { nodes += it }
    }

    private fun until(what: String, seconds: Int = 180, ok: () -> Boolean) {
        val deadline = System.currentTimeMillis() + seconds * 1000L
        while (!ok()) {
            check(System.currentTimeMillis() < deadline) { what }
            nodes.forEach { it.syncNow() }
        }
    }

    @Test
    fun phoneAndComputerWriteAtOnce() {
        val phone = node("phone")
        val desk = node("desk")
        val j = phone.createList(null, "My journal")
        val first = phone.setEntry(j.id, null, LocalDate.now().minusDays(1).toString(), today(), "Yesterday", "Started a journal.", 3, emptyList())
        val words = phone.linkCode().link
        phone.syncNow()
        desk.linkPreview(words)
        desk.linkConfirm(words)
        fun dj() = desk.lists().find { it.name == "My journal" }
        until("the computer never got the journal") { dj()?.let { l -> runCatching { desk.journalEntries(l.id).size == 1 }.getOrDefault(false) } == true }
        val dl = dj()!!

        // both write while apart, and change the same entry in different ways
        phone.setEntry(j.id, null, today(), today(), "", "Written on the phone.", 4, emptyList())
        desk.setEntry(dl.id, null, today(), today(), "At the desk", "Written on the computer. #work", 0, emptyList())
        phone.setEntry(j.id, first, LocalDate.now().minusDays(1).toString(), today(), "Day one", "Started a journal.", 3, emptyList())
        desk.setEntry(dl.id, first, LocalDate.now().minusDays(1).toString(), today(), "Yesterday", "Started a journal.", 5, emptyList())
        until("the entries never met") { phone.journalEntries(j.id).size == 3 && desk.journalEntries(dl.id).size == 3 }
        until("the edits never met") {
            val p = phone.journalEntry(j.id, first)
            val d = desk.journalEntry(dl.id, first)
            p == d && p?.title == "Day one" && p.mood == 5L
        }
        check(phone.journalEntries(j.id) == desk.journalEntries(dl.id)) { "both devices show the same journal" }
        check(desk.journalSearch(dl.id, "", "work", 0).size == 1)

        rule.setContent { HoyApp(desk) }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("entry-${today()}-At the desk"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
