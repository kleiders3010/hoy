package com.jurisgames.hoy.desktop

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.jurisgames.hoy.core.KtNode
import com.jurisgames.hoy.core.NodeOptions
import com.jurisgames.hoy.core.Platform
import com.jurisgames.hoy.ui.HoyApp
import com.jurisgames.hoy.ui.homeHue
import com.jurisgames.hoy.ui.today
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

/**
 * Phone-sized pictures of a lived-in journal for a review or the store (-Pshots=<folder>); skipped otherwise.
 * Also checks the phone layout keeps the "New entry" bar on screen.
 */
@OptIn(ExperimentalTestApi::class)
class PhoneShotsTest {
    // -Pstore: Google Play size (1080x1920 at a phone's 2.625 density) instead of the 412x860 review size
    private val store = System.getProperty("kt.shots.store") == "true"
    // sample names in the language the shots are taken in (-Plang=es for the Spanish store listing)
    private val es = System.getProperty("kt.lang") == "es"
    private fun t(en: String, sp: String) = if (es) sp else en
    private val out = System.getProperty("kt.shots")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }

    @Test
    fun phone() = flow(if (store) 1080 else 412, if (store) 1920 else 860, fit = false)

    /** APP-RULES 196: the same screens on a small phone (360 dp), every fixed button wholly on screen (PhoneFit.kt). */
    @Test
    fun everyButtonFitsASmallPhone() { if (!store) flow(360, 760, fit = true) }

    private fun day(back: Long) = LocalDate.now().minusDays(back).toString()

    private fun flow(w: Int, h: Int, fit: Boolean) = runDesktopComposeUiTest(width = w, height = h) {
        val problems = mutableListOf<String>()
        val home = Files.createTempDirectory("kt-phone").toFile()
        val n = KtNode.open(File(home, "identity").path, File(home, "data").path, System.getProperty("kt.worker"),
            NodeOptions(Platform.DESKTOP, listOf("ws://127.0.0.1:9"), false, false, "127.0.0.1:0", "", ""))
        val l = n.createList(null, t("My journal", "Mi diario"))
        n.setListStyle(l.id, homeHue(0), 1u, null)
        val now = LocalDate.now()
        fun put(back: Long, title: String, text: String, mood: Long) = n.setEntry(l.id, null, day(back), today(), title, text, mood, emptyList())
        put(0, t("A slow Sunday", "Un domingo tranquilo"), t("Coffee on the balcony, then a long walk by the river with Ana. We talked about the trip in March. #friends #walk",
            "Café en el balcón y después una caminata larga por el río con Ana. Hablamos del viaje de marzo. #amigos #caminata"), 5)
        put(1, t("Back at work", "De vuelta al trabajo"), t("The new project finally started. Busy but good. #work", "Por fin arrancó el proyecto nuevo. Mucho trabajo pero bien. #trabajo"), 4)
        put(2, "", t("Rain all day. Read half of the book Sam lent me.", "Llovió todo el día. Leí la mitad del libro que me prestó Sam."), 3)
        put(4, t("Dentist", "Dentista"), t("Nothing serious. Treated myself to ice cream after.", "Nada grave. Después me di el gusto de un helado."), 3)
        put(6, t("A long day", "Un día largo"), t("Slept badly. Early night tonight.", "Dormí mal. Hoy me acuesto temprano."), 2)
        put(9, t("Mum's birthday", "Cumple de mamá"), t("Dinner at her place, the whole family. #family", "Cena en su casa, toda la familia. #familia"), 5)
        put(13, t("First swim of the year", "Primera pileta del año"), t("Cold water, great mood. #sport", "Agua fría, muy buen ánimo. #deporte"), 4)
        n.setEntry(l.id, null, now.minusYears(1).toString(), today(), t("Moving day", "Día de mudanza"), t("Boxes everywhere. The new place already feels like home.", "Cajas por todos lados. La casa nueva ya se siente propia."), 4, emptyList())
        File(n.dataDir(), "ui-last-list").writeText(l.id)
        setContent {
            if (store) androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(2.625f)) { HoyApp(n) }
            else HoyApp(n)
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("timeline"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        check(onAllNodes(hasTestTag("write")).fetchSemanticsNodes().isNotEmpty()) { "the New entry bar is there on a phone" }
        fun shot(name: String) {
            // APP-RULE 225: a store picture is fit-checked too, so a broken label never goes public
            if (fit || store) problems += buttonsFit(w, name, OPEN_LISTS[name] ?: 0)
            if (fit) return
            val o = out ?: return
            waitForIdle()
            val roots = onAllNodes(isRoot())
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
            javax.imageio.ImageIO.write(img, "png", File(o, (if (store) "store-" else "phone-") + "$name.png"))
        }
        shot("1-timeline")
        onAllNodes(hasTestTag("entry-" + day(0) + "-" + t("A slow Sunday", "Un domingo tranquilo")))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("editor"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("2-entry")
        onAllNodes(hasTestTag("editorDone"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("openCalendar"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("openCalendar"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("calCount"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("3-calendar")
        onAllNodes(hasTestTag("openSearch"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("searchBox"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("searchBox"))[0].performTextInput(t("walk", "caminata"))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("hitCount"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("4-search")
        n.close()
        check(problems.isEmpty()) { problems.joinToString("\n") }
    }

    // sideways-scrolling rows each screen may have (open-ended lists only, APP-RULES 196)
    private val OPEN_LISTS = mapOf<String, Int>()
}
