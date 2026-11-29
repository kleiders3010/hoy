package com.jurisgames.hoy.desktop

import com.jurisgames.hoy.ui.tr
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.jurisgames.hoy.core.KtNode
import com.jurisgames.hoy.core.NodeOptions
import com.jurisgames.hoy.core.Platform
import com.jurisgames.hoy.ui.HoyApp
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/**
 * Desktop app (Windows, Linux). Data lives in the platform's app-data folder; the identity
 * next to it but outside anything backed up. Paths can be overridden for tests:
 * `-Dkt.home=DIR -Dkt.worker=PATH -Dkt.p2p=false -Dkt.relays=ws://...`.
 * A backup file given as `backup` is restored (first launch, nothing made yet).
 */
fun openNode(backup: ByteArray? = null, password: String? = null): KtNode {
    val base = System.getProperty("kt.home")?.let { File(it) } ?: run {
        val appData = System.getenv("APPDATA") ?: (System.getProperty("user.home") + "/.local/share")
        File(appData, "JurisHoy")
    }
    val identity = File(base, "identity").apply { mkdirs() }
    val data = File(base, "data").apply { mkdirs() }
    val worker = System.getProperty("kt.worker") ?: File(System.getProperty("kt.bin", "."), if (isWindows()) "kt-import-worker.exe" else "kt-import-worker").absolutePath
    val relays = System.getProperty("kt.relays")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
    val p2p = System.getProperty("kt.p2p", "true").toBoolean()
    val bind = System.getProperty("kt.bind", "")
    // Daily sealed backup (the folder choice prompt comes with the polished UI, DESIGN §11).
    val backups = System.getProperty("kt.backups") ?: File(base, "backups").absolutePath
    val name = System.getProperty("kt.deviceName") ?: System.getenv("COMPUTERNAME") ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrDefault("")
    val options = NodeOptions(Platform.DESKTOP, relays, p2p, p2p, bind, name, backups)
    return if (backup == null) KtNode.open(identity.absolutePath, data.absolutePath, worker, options)
    else KtNode.openRestoring(identity.absolutePath, data.absolutePath, worker, options, backup, password)
}

/** Replace a fresh node with one restored from `backup` (falls back to the old one on failure). */
fun restoreNode(old: KtNode, backup: ByteArray, password: String? = null): Result<KtNode> {
    old.stopLive()
    old.close()
    return runCatching { openNode(backup, password) }
}

private fun isWindows() = System.getProperty("os.name").lowercase().contains("win")

/** The tray and window icon: Hoy's sun over the horizon on its indigo disc (drawn, no image files; U-H18). */
private object TrayIcon : Painter() {
    override val intrinsicSize = Size(64f, 64f)
    override fun DrawScope.onDraw() {
        val w = size.width
        drawCircle(Color(0xFF4F5BA6))
        // the sun: a half disc sitting on the horizon
        drawArc(Color(0xFFFFC857), 180f, 180f, true, topLeft = Offset(w * 0.27f, w * 0.30f), size = Size(w * 0.46f, w * 0.46f))
        drawLine(Color.White, Offset(w * 0.18f, w * 0.55f), Offset(w * 0.82f, w * 0.55f), strokeWidth = w * 0.06f)
        drawLine(Color.White, Offset(w * 0.30f, w * 0.68f), Offset(w * 0.70f, w * 0.68f), strokeWidth = w * 0.05f)
    }
}

/**
 * The desktop app lives in the tray (DESIGN §8: it stays connected and starts with the
 * computer). Closing the window keeps it syncing; Quit ends it. Started at login with
 * `--background`, it opens straight into the tray.
 */
/** This build's version code (the update manifest compares against it): the same number as the Android build
 * (app/android/build.gradle.kts versionCode), checked by VersionCodeTest. */
const val VERSION_CODE = 1uL

fun main(args: Array<String>) {
    // Packaged app: the Rust library and the import worker ship in its resources folder.
    System.getProperty("compose.application.resources.dir")?.let { res ->
        if (System.getProperty("jna.library.path") == null) System.setProperty("jna.library.path", res)
        if (System.getProperty("kt.bin") == null) System.setProperty("kt.bin", res)
    }
    val background = Autostart.BACKGROUND_ARG in args
    val first = openNode()
    Autostart.apply(enabled = first.settings().startWithComputer ?: true) // "Start with computer" (on by default)
    first.startLive()
    application {
        var node by remember { mutableStateOf(first) }
        fun restoreInto(bytes: ByteArray, password: String?) {
            // U-H1: a computer already in use keeps its journals and gets the backup's entries added
            if (!node.isPristine()) {
                com.jurisgames.hoy.ui.Notice.text = runCatching { node.mergeBackup(bytes, password, java.time.LocalDate.now().toString()) }
                    .fold({ com.jurisgames.hoy.ui.mergedText(it) }, { com.jurisgames.hoy.ui.restoreError(it, bytes) })
                return
            }
            node = restoreNode(node, bytes, password).getOrElse { e ->
                // U-H12: a failed restore says why, on screen
                com.jurisgames.hoy.ui.Notice.text = com.jurisgames.hoy.ui.restoreError(e, bytes)
                openNode()
            }
            node.startLive()
        }
        var visible by remember { mutableStateOf(!background) }
        val trayState = androidx.compose.ui.window.rememberTrayState()
        // U-H9: Lock Hoy with a passcode; locked at start and after a minute in the tray
        com.jurisgames.hoy.ui.PhoneHooks.passcodeLock = true
        var locked by remember { mutableStateOf(com.jurisgames.hoy.ui.Passcode.isSet(node.dataDir())) }
        var hiddenAt by remember { mutableStateOf(0L) }
        fun show() {
            if (!visible && hiddenAt > 0 && System.currentTimeMillis() - hiddenAt >= 60_000 && com.jurisgames.hoy.ui.Passcode.isSet(node.dataDir())) locked = true
            visible = true
        }
        // U-H9: the first close says where Hoy went and that it starts with the computer (a file marks it said)
        val closedOnce = File(node.dataDir(), "ui-closed-once")
        var update by remember { mutableStateOf<com.jurisgames.hoy.core.UpdateItem?>(null) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val channel = if (System.getProperty("os.name").lowercase().contains("win")) "windows" else "linux"
            update = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { node.checkUpdate(VERSION_CODE, channel) }.getOrNull() }
        }
        // Quitting: gone from view at once; unsent changes and invites go out (10 s at most),
        // then the process ends. Never a full sync round on the UI thread.
        var quitting by remember { mutableStateOf(false) }
        fun quit() {
            if (quitting) return
            quitting = true
            visible = false
            Thread {
                node.stopLive()
                node.flush(10_000uL)
                java.awt.EventQueue.invokeLater { exitApplication() }
            }.start()
        }
        if (!quitting) Tray(
            state = trayState,
            icon = TrayIcon,
            tooltip = "Hoy",
            onAction = { show() },
            menu = {
                Item(tr("Open Hoy"), onClick = { show() })
                Item(tr("Sync now"), onClick = { Thread { node.syncNow() }.start() })
                Separator()
                Item(tr("Quit"), onClick = { quit() })
            },
        )
        // Closing the window: stay in the tray and keep syncing, unless background sync is off.
        Window(onCloseRequest = {
            if (node.settings().syncInBackground) {
                visible = false
                hiddenAt = System.currentTimeMillis()
                if (!closedOnce.exists()) {
                    runCatching { closedOnce.writeText("1") }
                    trayState.sendNotification(androidx.compose.ui.window.Notification("Hoy",
                        tr("Hoy keeps syncing from the tray and starts with the computer. Quit it from the tray icon; change this in Settings."),
                        androidx.compose.ui.window.Notification.Type.Info))
                }
            } else quit()
        }, visible = visible, title = "Hoy", icon = TrayIcon) {
            if (locked) {
                com.jurisgames.hoy.ui.AppTheme(node, 0, null) { androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                    com.jurisgames.hoy.ui.PasscodeScreen(node.dataDir()) { locked = false }
                } }
                return@Window
            }
            val required = remember(node) {
                val channel = if (System.getProperty("os.name").lowercase().contains("win")) "windows" else "linux"
                runCatching { node.requiredUpdate(VERSION_CODE, channel) }.getOrNull()
            }
            HoyApp(node, required = required, decodeImage = Images::decode, onPickImage = { done ->
                val dialog = FileDialog(null as Frame?, tr("Add an image"), FileDialog.LOAD).apply {
                    setFilenameFilter { _, name -> name.lowercase().substringAfterLast('.') in setOf("jpg", "jpeg", "png", "gif", "bmp", "webp") }
                    isVisible = true
                }
                dialog.file?.let { Images.compress(File(dialog.directory, it)) }?.let(done)
            }, update = update, onUpdate = { link ->
                runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(link)) }
            }, onSettings = { Autostart.apply(it.startWithComputer ?: true) }, onShare = { link ->
                // Desktop: onto the clipboard, ready to paste into any chat.
                java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(link), null)
            }, onRestore = {
                val dialog = FileDialog(null as Frame?, tr("Restore from a backup file"), FileDialog.LOAD).apply { isVisible = true }
                val file = dialog.file?.let { File(dialog.directory, it) }
                if (file != null) {
                    val bytes = file.readBytes()
                    // A password-locked backup: the app asks for its password first (audit T11).
                    if (com.jurisgames.hoy.core.backupNeedsPassword(bytes)) com.jurisgames.hoy.ui.PendingRestore.bytes = bytes
                    else restoreInto(bytes, null)
                }
            }, onSaveBackup = {
                // U-S7: every journal in one file, the format Restore reads (locked with the backup password if one is set).
                val dialog = FileDialog(null as Frame?, tr("Save a backup file"), FileDialog.SAVE).apply { file = "Hoy-${java.time.LocalDate.now()}.ktbackup"; isVisible = true }
                // and says how it went (S4-4: a failed save said nothing)
                dialog.file?.let { File(dialog.directory, it) }?.let { f ->
                    val ok = runCatching { node.writeBackup(f.path) }.isSuccess
                    com.jurisgames.hoy.ui.Notice.text = if (ok) tr("Saved “{name}” in {dir}", "name" to f.name, "dir" to (f.parent ?: "")) else tr("Couldn't save the backup")
                }
            }, onRestoreWith = { bytes, pw -> restoreInto(bytes, pw) }, onExport = { name, _, bytes ->
                // Markdown files in a zip, or the one JSON file: where the person picks, and says how it went.
                val dialog = FileDialog(null as Frame?, tr("Export"), FileDialog.SAVE).apply { file = name; isVisible = true }
                dialog.file?.let { File(dialog.directory, it) }?.let { f ->
                    val ok = runCatching { f.writeBytes(bytes) }.isSuccess
                    if (!ok) runCatching { f.delete() }
                    com.jurisgames.hoy.ui.Notice.text = if (ok) tr("Saved “{name}” in {dir}", "name" to f.name, "dir" to (f.parent ?: "")) else tr("Couldn't save the file")
                }
            }, onImport = { done ->
                val dialog = FileDialog(null as Frame?, tr("Import a Hoy JSON file"), FileDialog.LOAD).apply {
                    setFilenameFilter { _, n -> n.lowercase().endsWith(".json") }
                    isVisible = true
                }
                dialog.file?.let { File(dialog.directory, it) }?.let { f ->
                    // a journal export is text; anything past 50 MB isn't one
                    if (f.length() > 50L shl 20) com.jurisgames.hoy.ui.Notice.text = tr("That isn't a Hoy JSON export.")
                    else runCatching { f.readBytes() }.onSuccess(done).onFailure { com.jurisgames.hoy.ui.Notice.text = tr("Couldn't read that file") }
                }
            })
        }
    }
}
