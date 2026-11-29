package com.jurisgames.hoy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Reminders, per device (a plain file next to the app's data; the phone's alarm reads it): one nudge a day to write, at a
 * time of the person's choosing, skipped on a day that already has an entry. Off until asked: the offer shows once the
 * first entry is written, and only a yes asks the phone for notifications (Ciclo UX review U-C9).
 */
data class ReminderPrefs(
    val daily: Boolean = false,
    /** Minutes after midnight, device time. */
    // U-H10: evening, when there is a day to write about (a 9:00 "How was today?" came before the day)
    val at: Int = 21 * 60,
    /** The offer was answered (Turn on or No thanks): it isn't shown again. */
    val offered: Boolean = false,
) {
    fun write(dir: String) = runCatching { File(dir, FILE).writeText("daily=$daily\nat=$at\noffered=$offered") }

    companion object {
        const val FILE = "ui-reminders"
        fun read(dir: String): ReminderPrefs {
            val m = runCatching { File(dir, FILE).readLines() }.getOrDefault(emptyList()).mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            val d = ReminderPrefs()
            return ReminderPrefs(m["daily"]?.toBooleanStrictOrNull() ?: d.daily, m["at"]?.toIntOrNull()?.takeIf { it in 0..1439 } ?: d.at, m["offered"]?.toBooleanStrictOrNull() ?: d.offered)
        }
    }
}

/** What only a phone can do: alarms. Null on the desktop. */
object PhoneHooks {
    @Volatile var onRemindersChanged: (() -> Unit)? = null
    /** Whether the phone lets Hoy post notifications (null on the desktop). */
    @Volatile var notificationsEnabled: (() -> Boolean)? = null
    /** Ask the phone for notifications (its own dialog, or its settings once refused); [onDone] when back. */
    @Volatile var askNotifications: ((onDone: () -> Unit) -> Unit)? = null
    /** Whether this device can lock Hoy behind its own screen lock (fingerprint, face, PIN): null on the desktop. */
    @Volatile var lockAvailable: (() -> Boolean)? = null
    /** The lock was turned on or off. */
    @Volatile var onLockChanged: (() -> Unit)? = null
    /** U-H9: a computer locks Hoy with a passcode of its own (it has no screen lock Hoy can ask for). */
    @Volatile var passcodeLock: Boolean = false
}

/**
 * U-H9: the computer's passcode (a salted PBKDF2 hash in a file next to the app's data). It keeps other people at this
 * computer out of Hoy's window; it doesn't encrypt Hoy's files (said where it is turned on).
 */
object Passcode {
    const val FILE = "ui-lock-passcode"
    const val MIN = 4
    private const val ROUNDS = 120_000
    private fun hash(code: String, salt: ByteArray): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(code.toCharArray(), salt, ROUNDS, 256)
        return javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun isSet(dir: String): Boolean = File(dir, FILE).isFile
    fun set(dir: String, code: String) {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        File(dir, FILE).writeText(hex(salt) + ":" + hex(hash(code, salt)))
    }
    fun clear(dir: String) { File(dir, FILE).delete() }
    fun opens(dir: String, code: String): Boolean = runCatching {
        val (salt, want) = File(dir, FILE).readText().trim().split(':', limit = 2)
        val sb = salt.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        java.security.MessageDigest.isEqual(hash(code, sb), want.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    }.getOrDefault(false)
}

/** U-H9: what the computer shows while Hoy is locked: the passcode, nothing of the journal. */
@Composable
fun PasscodeScreen(dir: String, onOpen: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    fun go() { if (Passcode.opens(dir, code)) onOpen() else { wrong = true; code = "" } }
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().padding(top = 96.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 360.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr("Hoy is locked"), style = MaterialTheme.typography.headlineSmall)
            androidx.compose.material3.OutlinedTextField(code, { code = it; wrong = false }, singleLine = true, label = { Text(tr("Passcode")) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { go() }),
                isError = wrong, supportingText = { if (wrong) Text(tr("That isn't the passcode.")) },
                modifier = Modifier.fillMaxWidth().testTag("passcodeIn"))
            androidx.compose.material3.Button(onClick = ::go, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("passcodeGo")) { Text(tr("Open")) }
            TextButton(onClick = { forgot = !forgot }, modifier = Modifier.testTag("passcodeForgot")) { Text(tr("Forgot it?")) }
            if (forgot) Text(tr("Quit Hoy from its tray icon, delete the file {file} in {dir}, and open Hoy again. Your journals stay.", "file" to Passcode.FILE, "dir" to dir),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Hoy asks for the device's screen lock when it opens (per device; a plain file the phone's activity reads). */
object LockPrefs {
    const val FILE = "ui-lock"
    fun on(dir: String): Boolean = runCatching { File(dir, FILE).readText().trim() == "on" }.getOrDefault(false)
    fun set(dir: String, on: Boolean) { runCatching { if (on) File(dir, FILE).writeText("on") else File(dir, FILE).delete() } }
}

/** The day's reminder: nothing on a day that already has an entry (the text never shows what was written). */
fun dailyText(wroteToday: Boolean): String? = if (wroteToday) null else tr("A minute for today? Write a few lines in Hoy.")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(min: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val st = androidx.compose.material3.rememberTimePickerState(min / 60, min % 60, is24Hour = Lang.spanish || java.util.Locale.getDefault().country != "US")
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = { onPick(st.hour * 60 + st.minute); onClose() }, modifier = Modifier.testTag("timeOk")) { Text(tr("OK")) } },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } },
        text = { androidx.compose.material3.TimePicker(st) },
    )
}

fun timeText(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

/** Once something was logged, the home list offers the daily reminder in one line; only a yes asks the phone. */
@Composable
fun ReminderOffer(env: Env) {
    val ask = PhoneHooks.askNotifications ?: return
    val dir = env.node.dataDir()
    var p by remember(env.version) { mutableStateOf(ReminderPrefs.read(dir)) }
    if (p.offered) return
    fun put(n: ReminderPrefs) { p = n; n.write(dir); PhoneHooks.onRemindersChanged?.invoke() }
    androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("reminderOffer")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Hoy can remind you each day at {time} to write a few lines.", "time" to timeText(p.at)), modifier = Modifier.testTag("offerText"))
            var pick by remember { mutableStateOf(false) }
            if (pick) TimeDialog(p.at, onPick = { put(p.copy(at = it)) }, onClose = { pick = false })
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(onClick = { put(p.copy(daily = true, offered = true)); ask { env.changed() } }, modifier = Modifier.testTag("offerOn")) { Text(tr("Turn on")) }
                TextButton(onClick = { pick = true }, modifier = Modifier.testTag("offerTime")) { Text(tr("Change time")) }
                TextButton(onClick = { put(p.copy(offered = true)) }, modifier = Modifier.testTag("offerNo")) { Text(tr("No thanks")) }
            }
        }
    }
}

@Composable
fun RemindersDialog(env: Env, onClose: () -> Unit) {
    val dir = env.node.dataDir()
    var p by remember { mutableStateOf(ReminderPrefs.read(dir)) }
    var notifyOn by remember { mutableStateOf(PhoneHooks.notificationsEnabled?.invoke() ?: true) }
    var pickTime by remember { mutableStateOf(false) }
    fun put(n: ReminderPrefs) {
        val more = n.daily && !p.daily // a reminder turned on is where the phone is asked, never at start (U-C9)
        p = n.copy(offered = true)
        p.write(dir)
        PhoneHooks.onRemindersChanged?.invoke()
        if (more && !notifyOn) PhoneHooks.askNotifications?.invoke { notifyOn = PhoneHooks.notificationsEnabled?.invoke() ?: true }
    }
    if (pickTime) TimeDialog(p.at, onPick = { put(p.copy(at = it)) }, onClose = { pickTime = false })
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("remindersDone")) { Text(tr("Done")) } },
        title = { Text(tr("Daily reminder")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!notifyOn) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("notifyOff")) {
                    Text(tr("Notifications are off for Hoy, so this won't ring."), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { PhoneHooks.askNotifications?.invoke { notifyOn = PhoneHooks.notificationsEnabled?.invoke() ?: true } }) { Text(tr("Turn on")) }
                }
                // U-C14: the whole row, words included, is the switch (48 dp), read as one by a screen reader
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(p.daily, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = { put(p.copy(daily = it)) }).testTag("remDaily"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("A daily reminder to write"), Modifier.weight(1f))
                    Switch(p.daily, null)
                }
                if (p.daily) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("At"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { pickTime = true }, modifier = Modifier.widthIn(min = 72.dp).heightIn(min = 48.dp).testTag("remAt-value")) { Text(timeText(p.at)) }
                }
                Text(tr("Skipped on days you already wrote. It never shows what you wrote."), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}

/** Lock Hoy: the device's own screen lock (fingerprint, face or PIN) each time Hoy opens. */
@Composable
fun LockDialog(env: Env, onClose: () -> Unit) {
    val dir = env.node.dataDir()
    var on by remember { mutableStateOf(LockPrefs.on(dir)) }
    if (PhoneHooks.passcodeLock) return PasscodeDialog(dir, onClose)
    val can = remember { PhoneHooks.lockAvailable?.invoke() ?: false }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("lockDone")) { Text(tr("Done")) } },
        title = { Text(tr("Lock Hoy")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!can) Text(tr("Set a screen lock on this phone first (a PIN, pattern, fingerprint or face), then come back here."), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("lockNone"))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, enabled = can || on, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = {
                        on = it; LockPrefs.set(dir, it); PhoneHooks.onLockChanged?.invoke()
                    }).testTag("lockSwitch"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("Ask for my screen lock when Hoy opens"), Modifier.weight(1f))
                    Switch(on, null, enabled = can || on)
                }
                Text(tr("Hoy asks again after it has been in the background for a minute. Without your screen lock, Hoy shows nothing."), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}

/** U-H9: Lock Hoy on a computer: set a passcode (twice), or turn the lock off. */
@Composable
private fun PasscodeDialog(dir: String, onClose: () -> Unit) {
    var on by remember { mutableStateOf(Passcode.isSet(dir)) }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var said by remember { mutableStateOf("") }
    val pw = androidx.compose.ui.text.input.PasswordVisualTransformation()
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            if (on) TextButton(onClick = { Passcode.clear(dir); on = false; said = tr("Lock is off") ; PhoneHooks.onLockChanged?.invoke() }, modifier = Modifier.testTag("passcodeOff")) { Text(tr("Turn the lock off")) }
            else TextButton(onClick = {
                said = when {
                    a.length < Passcode.MIN -> tr("Use at least {n} characters.", "n" to Passcode.MIN)
                    a != b -> tr("The two don't match.")
                    else -> { Passcode.set(dir, a); on = true; PhoneHooks.onLockChanged?.invoke(); tr("Lock is on") }
                }
            }, modifier = Modifier.testTag("passcodeSet")) { Text(tr("Set passcode")) }
        },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("lockDone")) { Text(tr("Done")) } },
        title = { Text(tr("Lock Hoy")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (on) tr("Hoy asks for your passcode when it opens and after it has been in the tray for a minute.")
                    else tr("Hoy will ask for this passcode when it opens and after it has been in the tray for a minute."))
                if (!on) {
                    androidx.compose.material3.OutlinedTextField(a, { a = it; said = "" }, singleLine = true, label = { Text(tr("Passcode")) }, visualTransformation = pw, modifier = Modifier.fillMaxWidth().testTag("passcodeA"))
                    androidx.compose.material3.OutlinedTextField(b, { b = it; said = "" }, singleLine = true, label = { Text(tr("Passcode again")) }, visualTransformation = pw, modifier = Modifier.fillMaxWidth().testTag("passcodeB"))
                }
                Text(tr("It keeps other people at this computer out of Hoy. It doesn't encrypt Hoy's files."), style = MaterialTheme.typography.bodySmall)
                if (said.isNotEmpty()) Text(said, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("passcodeSaid"))
            }
        },
    )
}
