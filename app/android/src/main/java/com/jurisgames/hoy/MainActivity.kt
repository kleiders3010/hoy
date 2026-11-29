package com.jurisgames.hoy

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.pointerInput
import com.jurisgames.hoy.ui.tr
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import com.jurisgames.hoy.ui.HoyApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val app get() = application as TasksApplication

    // APP-RULES 216: the activity keeps running through rotation and dark mode (configChanges in the manifest), so the
    // bars' colours are set again here instead of by a fresh start
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // the app draws behind the status and navigation bars and pads itself
        super.onCreate(savedInstanceState)
        // An export shared by an older build sat here in clear text: never left in the cache (round 5, S9).
        if (savedInstanceState == null) java.io.File(cacheDir, "exports").deleteRecursively()
        opened.value = ourLink(intent)
        QrScanner.prepare(this) // play: fetch Google's scanner module before anyone taps Scan
        com.jurisgames.hoy.ui.PhoneHooks.onRemindersChanged = { Reminders.schedule(this) }
        com.jurisgames.hoy.ui.PhoneHooks.notificationsEnabled = { getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled() }
        com.jurisgames.hoy.ui.PhoneHooks.askNotifications = { done -> askForNotifications(done) }
        com.jurisgames.hoy.ui.PhoneHooks.lockAvailable = { getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure }
        com.jurisgames.hoy.ui.PhoneHooks.onLockChanged = { lockOn = lockWanted(); secureWindow() }
        lockOn = lockWanted()
        locked.value = lockOn
        askOnResume = lockOn
        secureWindow()
        Reminders.schedule(this)
        setContent {
            var node by remember { mutableStateOf(app.node) }
            val scope = rememberCoroutineScope()
            // Images on tasks: the system photo picker (no storage permission), shrunk first.
            var onPicked by remember { mutableStateOf<((ByteArray) -> Unit)?>(null) }
            val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                val done = onPicked
                onPicked = null
                if (uri != null && done != null) scope.launch {
                    val bytes = withContext(Dispatchers.IO) { Images.compress(this@MainActivity, uri) }
                    if (bytes != null) done(bytes) else Toast.makeText(this@MainActivity, tr("Couldn't read that image"), Toast.LENGTH_LONG).show()
                }
            }
            // Export: the person picks where the file goes (Downloads, Drive); one launcher per file type.
            var exporting by remember { mutableStateOf<ByteArray?>(null) }
            fun exportTo(uri: android.net.Uri?) {
                val bytes = exporting
                exporting = null
                if (uri == null || bytes == null) return
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }.isSuccess }
                    if (!ok) runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) } // never a half file (APP-RULE 226)
                    Toast.makeText(this@MainActivity, if (ok) savedAs(uri) else tr("Couldn't save the file"), Toast.LENGTH_LONG).show()
                }
            }
            val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { exportTo(it) }
            val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { exportTo(it) }
            var importing by remember { mutableStateOf<((ByteArray) -> Unit)?>(null) }
            val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                val done = importing
                importing = null
                if (uri != null && done != null) scope.launch {
                    // a journal export is text; anything past 50 MB isn't one (and would not fit in memory on a small phone)
                    val bytes = withContext(Dispatchers.IO) {
                        runCatching { contentResolver.openInputStream(uri)!!.use { inp -> inp.readNBytesCompat(50 shl 20) } }.getOrNull()
                    }
                    if (bytes != null) done(bytes) else Toast.makeText(this@MainActivity, tr("Couldn't read that file"), Toast.LENGTH_LONG).show()
                }
            }
            fun restore(read: () -> ByteArray, password: String?) = scope.launch {
                var picked: ByteArray? = null
                try {
                    val restored = withContext(Dispatchers.IO) {
                        val bytes = read()
                        picked = bytes
                        // A password-locked backup: the app asks for its password first (audit T11).
                        if (password == null && com.jurisgames.hoy.core.backupNeedsPassword(bytes)) {
                            com.jurisgames.hoy.ui.PendingRestore.bytes = bytes
                            null
                        } else if (!node.isPristine()) {
                            // U-H1: this phone is already in use: the backup's entries are added to its journals
                            val r = node.mergeBackup(bytes, password, java.time.LocalDate.now().toString())
                            com.jurisgames.hoy.ui.Notice.text = com.jurisgames.hoy.ui.mergedText(r)
                            null
                        } else app.restoreFrom(bytes, password)
                    }
                    if (restored != null) {
                        node = restored
                        node.startLive()
                    }
                } catch (e: Exception) {
                    node = app.node
                    // U-H12: a picked journal export is told apart from a broken backup
                    Toast.makeText(this@MainActivity, com.jurisgames.hoy.ui.restoreError(e, picked), Toast.LENGTH_LONG).show()
                }
            }
            // U-S7: every journal in one file the person keeps (Drive, Downloads), the format Restore reads.
            val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
                if (uri != null) scope.launch {
                    var touched = false
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            val tmp = java.io.File(cacheDir, "backup-out.ktbackup")
                            try {
                                node.writeBackup(tmp.path)
                                touched = true
                                contentResolver.openOutputStream(uri)!!.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                            } finally { tmp.delete() }
                        }.isSuccess
                    }
                    // never an empty file (APP-RULE 226), but a file picked to be replaced is someone's older backup: it
                    // goes only if we began writing over it, or it is empty (safety audit 2026-11-24 S4-3)
                    val empty = { runCatching { contentResolver.openAssetFileDescriptor(uri, "r")!!.use { it.length == 0L } }.getOrDefault(false) }
                    if (!ok && (touched || withContext(Dispatchers.IO) { empty() })) runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) }
                    Toast.makeText(this@MainActivity, if (ok) savedAs(uri) else tr("Couldn't save the backup"), Toast.LENGTH_LONG).show()
                }
            }
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) restore({ contentResolver.openInputStream(uri)!!.use { it.readBytes() } }, null)
            }
            // U-H14: the journal stays composed under the lock (an entry being written is still open after unlocking);
            // while locked it says nothing to a screen reader and the lock screen covers it
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().then(if (locked.value) androidx.compose.ui.Modifier.clearAndSetSemantics {} else androidx.compose.ui.Modifier)) {
            HoyApp(node, onPickImage = { done ->
                onPicked = done
                pickImage.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, decodeImage = Images::decode, dynamicScheme = if (Build.VERSION.SDK_INT >= 31) { dark -> if (dark) androidx.compose.material3.dynamicDarkColorScheme(this@MainActivity) else androidx.compose.material3.dynamicLightColorScheme(this@MainActivity) } else null, onShare = { link ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), tr("Share link")))
            }, update = update.value, required = required.value, onUpdate = { link ->
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)))
            }, onScan = { QrScanner.scan(this@MainActivity, it) }, openedCode = opened.value, onSettings = { s ->
                app.applyBackgroundSync(s.syncInBackground)
                if (s.notifyChanges && !notifyChangesWas) askForNotificationsWhenShared(force = true)
                notifyChangesWas = s.notifyChanges
            }, onShared = { askForNotificationsWhenShared() }, backHandler = { enabled, back -> androidx.activity.compose.BackHandler(enabled, back) }, onRestore = { pick.launch(arrayOf("*/*")) }, onSaveBackup = { saveBackup.launch("Hoy-${java.time.LocalDate.now()}.ktbackup") }, onRestoreWith = { bytes, pw -> restore({ bytes }, pw) }, onExport = { name, mime, bytes ->
                // straight to a file the person picks: a journal is never left in a cache or handed to a share sheet
                exporting = bytes
                if (mime == "application/zip") exportZip.launch(name) else exportJson.launch(name)
            }, onImport = { done ->
                importing = done
                importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            })
            // U-H11: told once this phone is linked to another device (Hoy has no shared lists; U-T5 asked only those)
            var blocked by remember { mutableStateOf(app.node.devices().size > 1 && BackgroundCheck.shouldExplain(this@MainActivity)) }
            if (blocked) androidx.compose.material3.AlertDialog(
                onDismissRequest = { blocked = false },
                title = { androidx.compose.material3.Text(tr("Updates only while the app is open")) },
                text = { androidx.compose.material3.Text(tr("This phone is stopping Hoy from syncing in the background, so your other devices only get new entries while the app is open. To fix it, allow background activity for Hoy in its battery settings.")) },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { blocked = false; BackgroundCheck.openSettings(this@MainActivity) }, modifier = androidx.compose.ui.Modifier.testTag("bgSettings")) {
                        androidx.compose.material3.Text(tr("Battery settings"))
                    }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { blocked = false }) { androidx.compose.material3.Text(tr("Not now")) } },
            )
            }
            if (locked.value) LockScreen(node) { unlock() }
        }
        // U-H22: no splash hold: the journal is on this phone already, and the timeline redraws when a sync lands
    }

    /** U-H13 (rule 206): a saved file is announced by the name the person will look for ("Saved “Hoy My journal.zip”"). */
    private fun savedAs(uri: android.net.Uri): String {
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        return if (name.isNullOrBlank()) tr("Saved") else tr("Saved “{name}” where you picked", "name" to name)
    }

    /** A newer version, if the daily check found one. */
    private val update = mutableStateOf<com.jurisgames.hoy.core.UpdateItem?>(null)

    /** At most once a day, off the main thread. */
    private fun checkForUpdate() {
        val prefs = getSharedPreferences("update", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked", 0) < 24 * 3600_000L) return
        val current = packageManager.getPackageInfo(packageName, 0).longVersionCode.toULong()
        lifecycleScope.launch(Dispatchers.IO) {
            // A failed check is just "nothing found this time": tried again next launch.
            val found = runCatching { app.node.checkUpdate(current, Store.UPDATE_CHANNEL) }.getOrElse { return@launch }
            prefs.edit().putLong("checked", now).apply()
            update.value = found
        }
    }

    /** The invite or device link that opened the app, if any. */
    private val opened = mutableStateOf<String?>(null)

    /** Why this build must update (from the signed operator manifest), if it must. */
    private val required = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened.value = ourLink(intent)
    }

    /** Only a VIEW of one of our own join / link pages is taken from an intent (any app can send one). */
    private fun ourLink(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val text = intent.dataString?.trim() ?: return null
        return text.takeIf { INVITE_LINK.matches(it) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The clipboard is readable only with window focus (Android 10+).
        if (hasFocus) checkClipboardOnce()
    }

    /**
     * Install from an invite (DESIGN §7): the join page copies the link before sending
     * people to the store, so the first launch of this install looks for it. The clip's
     * description is checked first, which shows no "pasted" notice; the text is read only if
     * it may be a link, and taken only if it is one of ours. Otherwise, tapping the link
     * again opens the app with it.
     */
    private fun checkClipboardOnce() {
        val marker = java.io.File(noBackupFilesDir, "clipboard_checked")
        if (marker.exists()) return
        marker.writeText("")
        if (opened.value != null) return
        val cm = getSystemService(android.content.ClipboardManager::class.java) ?: return
        val d = cm.primaryClipDescription ?: return
        if (!d.hasMimeType("text/*")) return
        if (Build.VERSION.SDK_INT >= 31 && d.classificationStatus == android.content.ClipDescription.CLASSIFICATION_COMPLETE &&
            d.getConfidenceScore(android.view.textclassifier.TextClassifier.TYPE_URL) < 0.5f
        ) return
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: return
        if (INVITE_LINK.matches(text)) {
            opened.value = text
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() // the code is a secret; don't leave it around
        }
    }

    private companion object {
        val INVITE_LINK = Regex("https://apps\\.jurisgames\\.com/hoy/link/?#[^\\s]+")
    }

    // ---- Lock Hoy: the phone's own screen lock when Hoy opens, and again after a minute away ----------------------

    private var lockOn = false
    private val locked = mutableStateOf(false)
    private var stoppedAt = 0L
    private var asking = false

    private fun lockWanted() = com.jurisgames.hoy.ui.LockPrefs.on(app.node.dataDir()) &&
        getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure

    /** With the lock on, the recent-apps picture and screenshots show nothing of the journal. */
    private fun secureWindow() {
        if (lockOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    private val confirmCredential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        asking = false
        if (r.resultCode == RESULT_OK) locked.value = false
    }

    private fun unlock() {
        if (asking || !locked.value) return
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (!km.isDeviceSecure) { locked.value = false; return } // the screen lock was removed: nothing to ask with
        asking = true
        if (Build.VERSION.SDK_INT >= 30) {
            val prompt = android.hardware.biometrics.BiometricPrompt.Builder(this)
                .setTitle(tr("Unlock Hoy"))
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
            prompt.authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) { asking = false; locked.value = false }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { asking = false }
            })
        } else {
            @Suppress("DEPRECATION")
            val i = km.createConfirmDeviceCredentialIntent(tr("Unlock Hoy"), null)
            if (i == null) { asking = false; locked.value = false } else confirmCredential.launch(i)
        }
    }

    /** Asked by itself once each time Hoy locks; a cancelled prompt leaves the Unlock button, never a loop. */
    private var askOnResume = false

    override fun onResume() {
        super.onResume()
        if (askOnResume && locked.value) { askOnResume = false; unlock() }
    }

    override fun onStart() {
        super.onStart()
        lockOn = lockWanted()
        secureWindow()
        if (lockOn && stoppedAt > 0 && android.os.SystemClock.elapsedRealtime() - stoppedAt > 60_000L) { locked.value = true; askOnResume = true }
        if (!lockOn) locked.value = false
        app.node.markSeen() // what's on screen needs no notification
        app.reportDeviceState()
        multicast.acquire() // Android drops multicast (LAN beacons) without it
        app.node.startLive() // app open: live on every layer
        checkForUpdate()
        val current = packageManager.getPackageInfo(packageName, 0).longVersionCode.toULong()
        required.value = runCatching { app.node.requiredUpdate(current, Store.UPDATE_CHANNEL) }.getOrNull()
    }

    private var notifyChangesWas = true

    /** Asked the first time it's relevant: once this device is in a shared group (§12). */
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { notifyDone?.invoke(); notifyDone = null }

    /** The reminder asks (from Ciclo): the phone's own dialog the first time; once refused, the app's notification
     *  settings. [done] runs when back. */
    private var notifyDone: (() -> Unit)? = null
    private val notifySettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { notifyDone?.invoke(); notifyDone = null }

    private fun askForNotifications(done: () -> Unit) {
        if (getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) { done(); return }
        notifyDone = done
        val prefs = getSharedPreferences("notify", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("askedNotify", false)) {
            prefs.edit().putBoolean("askedNotify", true).apply()
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            notifySettings.launch(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    /**
     * U-S2: asked when it matters (a home was just shared or joined, or "Tell me when someone adds an entry" was turned
     * on: [force]), never at app start. Once for the automatic case (cold UX review U-T5).
     */
    private fun askForNotificationsWhenShared(force: Boolean = false) {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        if (force) { notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS); return }
        val prefs = getSharedPreferences("notify", MODE_PRIVATE)
        if (prefs.getBoolean("askedNotifyShared", false)) return
        if (!app.node.settings().notifyChanges) return
        if (app.node.groups().any { !it.personal }) run { prefs.edit().putBoolean("askedNotifyShared", true).apply(); notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    /** Held while the app is open, for the same-Wi-Fi beacons (§6). */
    private val multicast by lazy {
        getSystemService(android.net.wifi.WifiManager::class.java).createMulticastLock("hoy-lan").apply { setReferenceCounted(false) }
    }

    override fun onStop() {
        if (!asking) stoppedAt = android.os.SystemClock.elapsedRealtime()
        if (multicast.isHeld) multicast.release()
        app.node.stopLive()
        SyncWorker.flushNow(this) // everything is saved; send it without waiting (§8)
        super.onStop()
    }
}

/** Up to [max] bytes; null past that (an import is never read whole when it can't be one). */
private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > max) return null
        out.write(buf, 0, n)
    }
}

/** What shows while Hoy is locked: nothing of the journal, one button that asks for the screen lock again. */
@androidx.compose.runtime.Composable
private fun LockScreen(node: com.jurisgames.hoy.core.KtNode, onUnlock: () -> Unit) {
    // U-H14: in the app's own theme (dark stays dark); opaque and taking every touch, over the journal
    com.jurisgames.hoy.ui.AppTheme(node, 0, null) {
        androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.fillMaxSize(),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            ) {
                androidx.compose.material3.Text(tr("Hoy is locked"), style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(16.dp))
                androidx.compose.material3.Button(onClick = onUnlock, modifier = androidx.compose.ui.Modifier.testTag("unlock")) { androidx.compose.material3.Text(tr("Unlock")) }
            }
        }
    }
}
