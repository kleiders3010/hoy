package com.jurisgames.hoy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jurisgames.hoy.core.EntryItem
import com.jurisgames.hoy.core.KtNode
import com.jurisgames.hoy.core.ListItem
import com.jurisgames.hoy.core.accentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields

// ---- days ------------------------------------------------------------------------------------

fun today(): String = LocalDate.now().toString()

private fun date(d: String): LocalDate? = runCatching { LocalDate.parse(d) }.getOrNull()

/** "Nov 15" (this year) or "Nov 15, 2025". */
fun shortDate(d: String): String {
    val x = date(d) ?: return d
    val p = if (x.year == LocalDate.now().year) (if (Lang.spanish) "d MMM" else "MMM d") else (if (Lang.spanish) "d MMM yyyy" else "MMM d, yyyy")
    return shortName(DateTimeFormatter.ofPattern(p, Lang.locale).format(x))
}

/** A card's day: "Today", "Yesterday", "Sun Nov 15", "Nov 15, 2025". */
fun dayLabel(d: String): String {
    val x = date(d) ?: return d
    val now = LocalDate.now()
    return when (x) {
        now -> tr("Today")
        now.minusDays(1) -> tr("Yesterday")
        else -> shortName(DateTimeFormatter.ofPattern(if (x.year == now.year) (if (Lang.spanish) "EEE d MMM" else "EEE MMM d") else (if (Lang.spanish) "d MMM yyyy" else "MMM d, yyyy"), Lang.locale).format(x))
    }
}

/** The editor's day: "Sunday, November 29" ("domingo 29 de noviembre"), the year added when it isn't this one. */
fun longDay(d: String): String {
    val x = date(d) ?: return d
    val thisYear = x.year == LocalDate.now().year
    val p = if (Lang.spanish) (if (thisYear) "EEEE d 'de' MMMM" else "EEEE d 'de' MMMM 'de' yyyy") else (if (thisYear) "EEEE, MMMM d" else "EEEE, MMMM d, yyyy")
    return DateTimeFormatter.ofPattern(p, Lang.locale).format(x).replaceFirstChar { it.uppercase(Lang.locale) }
}

/** "November 2026" / "Noviembre de 2026". */
fun monthTitle(ym: YearMonth): String =
    DateTimeFormatter.ofPattern(if (Lang.spanish) "MMMM 'de' yyyy" else "MMMM yyyy", Lang.locale).format(ym).replaceFirstChar { it.uppercase(Lang.locale) }

/** A day is picked on a calendar in the person's own order, never typed; nothing after today. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDateDialog(initial: String, onPicked: (String) -> Unit, onClose: () -> Unit) {
    val start = date(initial) ?: LocalDate.now()
    val utc = java.time.ZoneOffset.UTC
    val ds = rememberDatePickerState(
        initialSelectedDateMillis = start.atStartOfDay().toInstant(utc).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = !java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(utc).toLocalDate().isAfter(LocalDate.now())
            override fun isSelectableYear(year: Int) = year <= LocalDate.now().year
        },
    )
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                ds.selectedDateMillis?.let { onPicked(java.time.Instant.ofEpochMilli(it).atZone(utc).toLocalDate().toString()) }
                onClose()
            }, modifier = Modifier.testTag("datePickOk")) { Text(tr("OK")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } },
    ) { DatePicker(ds, modifier = Modifier.testTag("datePicker")) }
}

// ---- moods -----------------------------------------------------------------------------------

/** Mood 1..5 in words (screen readers and the chips' meaning); 0 = none. */
val MOODS = listOf("Awful", "Bad", "Okay", "Good", "Great")

fun moodWord(m: Long): String = MOODS.getOrNull((m - 1).toInt())?.let(::tr) ?: ""

/** One colour per mood, readable on light and dark (a calendar dot, a face). */
fun moodColor(m: Long): Color = when (m) {
    1L -> Color(0xFFE57373)
    2L -> Color(0xFFFFB74D)
    3L -> Color(0xFFD4C04A)
    4L -> Color(0xFF9CCC65)
    5L -> Color(0xFF43A047)
    else -> Color(0xFF9E9E9E)
}

/** A face drawn for mood 1..5: the mouth goes from a frown to a wide smile (no emoji font needed). */
@Composable
fun MoodFace(m: Long, size: Dp, modifier: Modifier = Modifier, filled: Boolean = true, describe: Boolean = true) {
    val c = moodColor(m)
    val ink = if (filled) Color(0xFF263238) else c
    // inside a control that already says the mood, the face says nothing (it would be read twice)
    Canvas(modifier.size(size).let { if (describe) it.semantics { contentDescription = moodWord(m) } else it }) {
        val w = this.size.width
        val stroke = w * 0.07f
        if (filled) drawCircle(c, radius = w / 2) else drawCircle(c, radius = w / 2 - stroke / 2, style = Stroke(stroke))
        drawCircle(ink, radius = w * 0.06f, center = Offset(w * 0.35f, w * 0.38f))
        drawCircle(ink, radius = w * 0.06f, center = Offset(w * 0.65f, w * 0.38f))
        // the mouth: an arc whose bend follows the mood (3 = a straight line)
        val bend = (m - 3).toFloat() / 2f // -1..1
        val top = w * 0.62f
        if (m == 3L) drawLine(ink, Offset(w * 0.32f, top), Offset(w * 0.68f, top), strokeWidth = stroke)
        else {
            val h = w * 0.22f * kotlin.math.abs(bend)
            val y = if (bend > 0) top - h else top - h * 0.2f
            drawArc(ink, if (bend > 0) 20f else 200f, 140f, false, topLeft = Offset(w * 0.28f, y), size = Size(w * 0.44f, h * 2f + w * 0.02f), style = Stroke(stroke))
        }
    }
}

/** The five faces in a row; tapping the chosen one again clears it. */
@Composable
fun MoodRow(mood: Long, onPick: (Long) -> Unit) {
    // U-H7 (rules 173, 209): each face is a radio button with its word and a selected state; the picked one says that
    // tapping it again clears the mood
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (m in 1L..5L) {
            val on = m == mood
            Box(
                Modifier.size(48.dp).clip48(on)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onPick(if (on) 0L else m) })
                    .semantics(mergeDescendants = true) {
                        contentDescription = moodWord(m)
                        stateDescription = if (on) tr("Picked. Tap again to clear") else tr("Not picked")
                    }
                    .testTag("mood-$m"),
                contentAlignment = Alignment.Center,
            ) { MoodFace(m, if (on) 36.dp else 30.dp, filled = on, describe = false) }
        }
    }
}

@Composable
private fun Modifier.clip48(on: Boolean): Modifier =
    if (on) this.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else this

// ---- words -----------------------------------------------------------------------------------

private fun countLine(n: Int): String = if (n == 1) tr("1 entry this month") else tr("{n} entries this month", "n" to n) // n>=2: 0 shows nothing, 1 is the first form

private fun yearsAgo(n: Int): String = if (n == 1) tr("1 year ago") else tr("{n} years ago", "n" to n) // n>=2: 1 is the first form

/** Lowercase without accents, one character for one (so positions in the text stay the same). */
private fun foldChar(c: Char): Char {
    val l = c.lowercaseChar()
    return when (l) {
        'á', 'à', 'â', 'ä', 'ã', 'å' -> 'a'
        'é', 'è', 'ê', 'ë' -> 'e'
        'í', 'ì', 'î', 'ï' -> 'i'
        'ó', 'ò', 'ô', 'ö', 'õ' -> 'o'
        'ú', 'ù', 'û', 'ü' -> 'u'
        'ñ' -> 'n'
        'ç' -> 'c'
        else -> l
    }
}

/** The words of a search marked in a text. */
fun highlight(text: String, query: String, mark: Color): AnnotatedString {
    val words = query.split(Regex("\\s+")).map { it.trimStart('#') }.filter { it.isNotEmpty() }.map { w -> w.map(::foldChar).joinToString("") }
    val folded = text.map(::foldChar).joinToString("")
    return buildAnnotatedString {
        append(text)
        for (w in words) {
            var at = folded.indexOf(w)
            while (at >= 0) {
                addStyle(SpanStyle(background = mark, fontWeight = FontWeight.SemiBold), at, at + w.length)
                at = folded.indexOf(w, at + w.length)
            }
        }
    }
}

// ---- export / import -------------------------------------------------------------------------

/** Every entry as a Markdown file in one zip ("Hoy <journal>/2026-11-29 Title.md"). */
fun journalZip(node: KtNode, list: ListItem): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val folder = com.jurisgames.hoy.core.exportFileStem("Hoy " + list.name)
    java.util.zip.ZipOutputStream(out).use { z ->
        for (f in node.journalExportMarkdown(list.id)) {
            z.putNextEntry(java.util.zip.ZipEntry("$folder/${f.name}"))
            z.write(f.content.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
    }
    return out.toByteArray()
}

// ---- the journal screen ----------------------------------------------------------------------

private data class Editing(val id: String?, val day: String)

/**
 * A journal: today first (write right away), then the timeline by month; the calendar and search are a tap away
 * in the title bar. [chips] goes under the title bar (phones: the other journals).
 */
@Composable
fun JournalPane(
    env: Env,
    list: ListItem,
    onMenu: (() -> Unit)?,
    listMenu: ListActions,
    snackbar: SnackbarHostState,
    /** Ctrl+N on desktop: write a new entry. */
    keyAdd: androidx.compose.runtime.MutableState<String?>? = null,
    chips: (@Composable () -> Unit)? = null,
) {
    val node = env.node
    val scope = rememberCoroutineScope()
    val look = LocalLook.current
    val accent = argb(accentColor(look.themeId, list.hue, list.vivid, look.dark))
    val day = today()
    val all = remember(node, env.version, list.id) { runCatching { node.journalEntries(list.id) }.getOrDefault(emptyList()) }
    var view by rememberSaveable(list.id) { mutableStateOf("timeline") }
    var editing by remember(list.id) { mutableStateOf<Editing?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var reminders by remember { mutableStateOf(false) }
    var lock by remember { mutableStateOf(false) }
    // keys from the window (U-H22): "new" a new entry, "search" Ctrl+F, "escape" closes the editor or goes back to the timeline
    keyAdd?.value?.let { k -> LaunchedEffect(k) {
        when (k) {
            "search" -> { editing = null; view = "search" }
            "escape" -> if (editing != null) editing = null else view = "timeline"
            else -> editing = Editing(null, today())
        }
        keyAdd.value = null
    } }

    fun undoable(message: String, undo: () -> Unit) {
        snackbar.currentSnackbarData?.dismiss()
        scope.launch {
            if (snackbar.showSnackbar(message, actionLabel = tr("Undo"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                runCatching(undo).onFailure { System.err.println("undo failed: ${it.message}") }
                env.changed()
            }
        }
    }

    editing?.let { ed ->
        EntryEditor(env, list, ed.id, ed.day, accent, onClose = { editing = null }, onDeleted = { id ->
            editing = null
            undoable(tr("Entry deleted")) { node.deleteEntry(list.id, id, true) }
        })
        return
    }
    env.backHandler?.invoke(view != "timeline") { view = "timeline" }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (view != "timeline") IconButton(onClick = { view = "timeline" }, modifier = Modifier.testTag("back")) { Icon(Ic.Back, tr("Back")) }
            else if (onMenu != null) IconButton(onClick = onMenu, modifier = Modifier.testTag("menu")) { Icon(Ic.Menu, tr("Menu")) } else Spacer(Modifier.width(16.dp))
            Text(
                when (view) { "calendar" -> tr("Calendar"); "search" -> tr("Search"); else -> list.name },
                style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("title"),
            )
            if (view != "search") IconButton(onClick = { view = "search" }, modifier = Modifier.testTag("openSearch")) { Icon(Ic.Search, tr("Search")) }
            if (view != "calendar") IconButton(onClick = { view = "calendar" }, modifier = Modifier.testTag("openCalendar")) { Icon(Ic.Event, tr("Calendar")) }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("listMenu")) { Icon(Ic.More, tr("More")) }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    @Composable
                    fun item(label: String, tag: String, act: () -> Unit) {
                        DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; act() }, modifier = Modifier.testTag(tag))
                    }
                    if (PhoneHooks.askNotifications != null) item(tr("Daily reminder"), "menuReminders") { reminders = true }
                    if (PhoneHooks.lockAvailable != null || PhoneHooks.passcodeLock) item(tr("Lock Hoy"), "menuLock") { lock = true }
                    env.onExport?.let { ex ->
                        item(tr("Export as Markdown files (zip)"), "exportMd") {
                            runCatching { ex(com.jurisgames.hoy.core.exportFileStem("Hoy " + list.name + " " + java.time.LocalDate.now()) + ".zip", "application/zip", journalZip(node, list)) }
                        }
                        item(tr("Export as one JSON file"), "exportJson") {
                            runCatching { ex(com.jurisgames.hoy.core.exportFileStem("Hoy " + list.name + " " + java.time.LocalDate.now()) + ".json", "application/json", node.journalExportJson(list.id).toByteArray(Charsets.UTF_8)) }
                        }
                    }
                    env.onImport?.let { im ->
                        item(tr("Import a Hoy JSON file"), "importJson") {
                            im { bytes ->
                                val r = runCatching { node.journalImportJson(list.id, bytes.toString(Charsets.UTF_8), today()) }
                                env.changed()
                                val msg = r.fold({ x ->
                                    when {
                                        x.added == 0u && x.same > 0u -> tr("Nothing new: those entries are already here")
                                        x.added == 1u -> tr("Added 1 entry")
                                        else -> tr("Added {n} entries", "n" to x.added) // n>=2 or 0: 1 is the line above
                                    }
                                }, { e -> userError(e, tr("That isn't a Hoy JSON export.")) })
                                scope.launch { snackbar.showSnackbar(msg) }
                            }
                        }
                    }
                    item(tr("Rename"), "menuRename", listMenu.rename)
                    item(tr("Color and icon"), "styleOpen", listMenu.style)
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(tr("Delete journal"), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Ic.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; listMenu.delete() }, modifier = Modifier.testTag("deleteList"),
                    )
                }
            }
        }
        chips?.let { if (view == "timeline") { Spacer(Modifier.size(4.dp)); it() } }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (view) {
                "calendar" -> CalendarView(env, list, all, accent) { id, d -> editing = Editing(id, d) }
                "search" -> SearchView(env, list, all, accent) { e -> editing = Editing(e.id, e.day) }
                else -> Timeline(env, list, all, day, accent) { id, d -> editing = Editing(id, d) }
            }
        }
        if (view == "timeline") {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Button(onClick = { editing = Editing(null, today()) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("write")) {
                    Icon(Ic.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("New entry"))
                }
            }
        }
    }
    if (reminders) RemindersDialog(env, onClose = { reminders = false })
    if (lock) LockDialog(env, onClose = { lock = false })
}

/** Today (write right away), on this day, then every entry by month, newest first. */
@Composable
private fun Timeline(env: Env, list: ListItem, all: List<EntryItem>, day: String, accent: Color, open: (String?, String) -> Unit) {
    val todays = all.filter { it.day == day }
    val past = all.filter { it.day != day }
    val otd = remember(env.node, env.version, list.id, day) { runCatching { env.node.journalOnThisDay(list.id, day) }.getOrDefault(emptyList()) }
    val ym = day.take(7)
    val monthN = all.count { it.day.startsWith(ym) }
    LazyColumn(Modifier.fillMaxSize().testTag("timeline")) {
        item(key = "today") {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(longDay(day), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp).testTag("todayTitle"))
                if (todays.isEmpty()) {
                    Card(
                        Modifier.fillMaxWidth().heightIn(min = 96.dp).clickable { open(null, day) }.testTag("writeToday"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(tr("How was today?"), style = MaterialTheme.typography.titleMedium, color = accent)
                            Text(tr("Tap to write. It saves as you type."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else for (e in todays) EntryCard(e, accent) { open(e.id, e.day) }
                if (monthN > 0) Text(countLine(monthN), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp).testTag("monthCount"))
            }
        }
        if (all.isNotEmpty()) item(key = "offer") { ReminderOffer(env) }
        if (otd.isNotEmpty()) {
            item(key = "otdHead") { Header(tr("On this day"), "onThisDay") }
            items(otd, key = { "o" + it.entry.id }) { p -> EntryCard(p.entry, accent, label = yearsAgo(p.yearsAgo.toInt())) { open(p.entry.id, p.entry.day) } }
        }
        if (all.isEmpty()) item(key = "empty") {
            Text(
                tr("Your entries show here, newest first. They stay on your own devices: link your phone and computer with Show a link code, in the menu, and each one has the whole journal."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp).testTag("emptyJournal"),
            )
        }
        val byMonth = past.groupBy { it.day.take(7) }
        for ((m, rows) in byMonth) {
            val title = runCatching { monthTitle(YearMonth.parse(m)) }.getOrDefault(m)
            item(key = "m$m") { Header(title, "month-$m") } // U-H16: no bare count that disagrees with "N entries this month"
            items(rows, key = { "e" + it.id }) { e -> EntryCard(e, accent) { open(e.id, e.day) } }
        }
        item { Spacer(Modifier.size(24.dp)) }
    }
}

@Composable
private fun Header(text: String, tag: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).testTag(tag))
}

/** An entry in a list: day (or [label]), mood, title, the first lines, tags. */
@Composable
private fun EntryCard(e: EntryItem, accent: Color, label: String? = null, body: AnnotatedString? = null, onOpen: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable(onClick = onOpen).testTag("entry-" + e.day + "-" + e.title.ifEmpty { e.text.take(12) }),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (e.mood > 0) MoodFace(e.mood, 28.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label?.let { "$it · " + dayLabel(e.day) } ?: dayLabel(e.day), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e.title.isNotBlank()) Text(e.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                else if (e.text.isNotBlank()) Text(e.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                // U-H15: a #tag already in the shown text isn't listed a second time under it
                val shown = (e.title + " " + e.text.lineSequence().take(3).joinToString(" ")).lowercase()
                val extra = e.allTags.filter { t -> !Regex("#" + Regex.escape(t) + "(?![\\p{L}\\p{N}_-])").containsMatchIn(shown) }
                if (extra.isNotEmpty()) Text(extra.joinToString(" ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---- calendar --------------------------------------------------------------------------------

/** What a calendar cell says to a screen reader. */
private fun dayWords(d: LocalDate, n: Int, mood: Long): String {
    val day = shortName(java.time.format.DateTimeFormatter.ofPattern(if (Lang.spanish) "EEEE d 'de' MMMM" else "EEEE, MMMM d", Lang.locale).format(d))
    val what = when {
        n == 0 -> tr("no entry")
        n == 1 -> tr("1 entry")
        else -> tr("{n} entries", "n" to n)
    }
    return if (mood > 0) "$day: ${moodWord(mood)}, $what" else "$day: $what"
}

@Composable
private fun CalendarView(env: Env, list: ListItem, all: List<EntryItem>, accent: Color, open: (String?, String) -> Unit) {
    val now = LocalDate.now()
    var ym by rememberSaveable(list.id) { mutableStateOf(YearMonth.from(now).toString()) }
    var picked by rememberSaveable(list.id) { mutableStateOf(now.toString()) }
    val month = YearMonth.parse(ym)
    val marks = remember(env.node, env.version, list.id, ym) { runCatching { env.node.journalMonth(list.id, ym) }.getOrDefault(emptyList()) }.associateBy { it.day }
    val first = WeekFields.of(if (Lang.spanish) java.util.Locale.forLanguageTag("es-AR") else java.util.Locale.US).firstDayOfWeek
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { ym = month.minusMonths(1).toString() }, modifier = Modifier.testTag("monthBack")) { Icon(Ic.Left, tr("Previous month")) }
            Text(monthTitle(month), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("monthTitle"))
            val canNext = month.isBefore(YearMonth.from(now))
            IconButton(onClick = { if (canNext) ym = month.plusMonths(1).toString() }, enabled = canNext, modifier = Modifier.testTag("monthNext")) { Icon(Ic.Right, tr("Next month")) }
        }
        Row(Modifier.fillMaxWidth()) {
            for (k in 0 until 7) {
                val dow = first.plus(k.toLong())
                Text(shortName(dow.getDisplayName(java.time.format.TextStyle.NARROW, Lang.locale)), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val lead = Math.floorMod(month.atDay(1).dayOfWeek.value - first.value, 7)
        val cells = lead + month.lengthOfMonth()
        for (week in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (k in 0 until 7) {
                    val n = week * 7 + k - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(1.dp), contentAlignment = Alignment.Center) {
                        if (n in 1..month.lengthOfMonth()) {
                            val d = month.atDay(n)
                            val key = d.toString()
                            val mark = marks[key]
                            val future = d.isAfter(now)
                            val sel = key == picked
                            Column(
                                Modifier.fillMaxSize().background(if (sel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(12.dp))
                                    .let { if (d == now) it.border(1.dp, accent, RoundedCornerShape(12.dp)) else it }
                                    .clickable(enabled = !future) { picked = key }
                                    // U-H8: "Monday, November 16: Good, 1 entry", not "16"
                                    .semantics(mergeDescendants = true) { contentDescription = dayWords(d, mark?.count?.toInt() ?: 0, mark?.mood ?: 0L) }
                                    .testTag("day-$key"),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Text("$n", style = MaterialTheme.typography.bodyMedium, color = if (future) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                                // a mood shows as its face (told apart by shape, not colour alone: rule 161); no mood, a dot
                                if (mark != null && mark.mood > 0) MoodFace(mark.mood, 14.dp, Modifier.testTag("dot-$key"), describe = false)
                                else Box(Modifier.size(8.dp).background(if (mark != null) accent else Color.Transparent, CircleShape).testTag(if (mark != null) "dot-$key" else "nodot-$key"))
                            }
                        }
                    }
                }
            }
        }
        val n = all.count { it.day.startsWith(ym) }
        Text(if (n == 0) tr("No entries this month") else if (n == 1) tr("1 entry") else tr("{n} entries", "n" to n), // n>=2: 0 and 1 are the forms before
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp).testTag("calCount"))
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(longDay(picked), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(4.dp).testTag("pickedDay"))
        for (e in all.filter { it.day == picked }) EntryCard(e, accent) { open(e.id, e.day) }
        TextButton(onClick = { open(null, picked) }, modifier = Modifier.heightIn(min = 48.dp).testTag("writeOnDay")) {
            Text(if (picked == today()) tr("Write about today") else tr("Write about this day"))
        }
        Spacer(Modifier.size(24.dp))
    }
}

// ---- search ----------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchView(env: Env, list: ListItem, all: List<EntryItem>, accent: Color, open: (EntryItem) -> Unit) {
    var q by rememberSaveable(list.id) { mutableStateOf("") }
    var tag by rememberSaveable(list.id) { mutableStateOf("") }
    var mood by rememberSaveable(list.id) { mutableStateOf(0L) }
    val tags = remember(env.node, env.version, list.id) { runCatching { env.node.journalTags(list.id) }.getOrDefault(emptyList()) }
    val hits = remember(env.node, env.version, list.id, q, tag, mood) {
        if (q.isBlank() && tag.isEmpty() && mood == 0L) null else runCatching { env.node.journalSearch(list.id, q, tag, mood) }.getOrDefault(emptyList())
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val mark = MaterialTheme.colorScheme.tertiaryContainer
    LazyColumn(Modifier.fillMaxSize().testTag("search")) {
        item(key = "box") {
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text(tr("Words, or #tag")) }, leadingIcon = { Icon(Ic.Search, null) },
                    trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Ic.Close, tr("Clear")) } },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("searchBox"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Mood"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
                    MoodRow(mood) { mood = it }
                }
                if (tags.isNotEmpty() || tag.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // a picked tag that is gone (or past the first 20) keeps its chip, so the filter can be let go
                    if (tag.isNotEmpty() && tags.take(20).none { it.tag == tag }) FilterChip(true, { tag = "" }, label = { Text("#" + tag, maxLines = 1) }, modifier = Modifier.testTag("tag-" + tag))
                    for (t in tags.take(20)) FilterChip(tag == t.tag, { tag = if (tag == t.tag) "" else t.tag }, label = { Text("#" + t.tag + " · " + t.count, maxLines = 1) }, modifier = Modifier.testTag("tag-" + t.tag))
                }
            }
        }
        when {
            hits == null -> item(key = "hint") {
                Text(if (all.isEmpty()) tr("Nothing to search yet.") else tr("Search titles, text and tags. Accents and capitals don't matter."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp).testTag("searchHint"))
            }
            hits.isEmpty() -> item(key = "none") { Text(tr("Nothing found."), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp).testTag("noHits")) }
            else -> {
                item(key = "n") { Header(if (hits.size == 1) tr("1 entry") else tr("{n} entries", "n" to hits.size), "hitCount") } // n>=2: 1 is the first form
                items(hits, key = { "h" + it.entry.id }) { h -> EntryCard(h.entry, accent, body = highlight(h.snippet, q, mark)) { open(h.entry) } }
            }
        }
        item { Spacer(Modifier.size(24.dp)) }
    }
}

// ---- the editor ------------------------------------------------------------------------------

/**
 * Writing an entry: the day (changeable), mood, title, text, tags. Saved as you type (half a second after the last
 * key, and when leaving); an entry left empty isn't kept.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryEditor(env: Env, list: ListItem, startId: String?, startDay: String, accent: Color, onClose: () -> Unit, onDeleted: (String) -> Unit) {
    val node = env.node
    val start = remember(list.id, startId) { startId?.let { runCatching { node.journalEntry(list.id, it) }.getOrNull() } }
    var id by remember { mutableStateOf(start?.id) }
    var day by remember { mutableStateOf(start?.day ?: startDay) }
    var title by remember { mutableStateOf(start?.title ?: "") }
    var text by remember { mutableStateOf(start?.text ?: "") }
    var mood by remember { mutableStateOf(start?.mood ?: 0L) }
    var tags by remember { mutableStateOf(start?.tags ?: emptyList()) }
    var tagIn by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<String?>(null) }
    // U-H20: "Saved" shows for 2 s after a save, then gives its room back to the day
    var savedAt by remember { mutableStateOf(0L) }
    LaunchedEffect(savedAt) { if (savedAt != 0L) { kotlinx.coroutines.delay(2000); if (saved == tr("Saved")) saved = null } }
    var pickDay by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dirty by remember { mutableStateOf(false) }
    val empty = title.isBlank() && text.isBlank() && mood == 0L && tags.isEmpty()

    fun save() {
        if (!dirty) return
        if (id == null && empty) return
        runCatching { node.setEntry(list.id, id, day, today(), title, text, mood, tags) }
            .onSuccess { id = it; dirty = false; saved = tr("Saved"); savedAt = System.nanoTime(); env.changed() }
            .onFailure { saved = userError(it, tr("Couldn't save. Try again.")) }
    }

    fun close() {
        save()
        // an entry emptied out isn't kept (nothing to undo)
        id?.let { if (empty) runCatching { node.deleteEntry(list.id, it, false) }.onSuccess { env.changed() } }
        onClose()
    }
    LaunchedEffect(day, title, text, mood, tags) {
        if (!dirty) return@LaunchedEffect
        delay(500)
        save()
    }
    DisposableEffect(Unit) { onDispose { save() } }
    env.backHandler?.invoke(true) { close() }
    if (pickDay) PickDateDialog(day, onPicked = { day = it; dirty = true }, onClose = { pickDay = false })
    fun addTag() {
        val t = tagIn.trim().trimStart('#').lowercase(Lang.locale)
        if (t.isNotEmpty() && t !in tags) { tags = tags + t; dirty = true }
        tagIn = ""
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (start == null) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().imePadding().testTag("editor")) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::close, modifier = Modifier.testTag("editorDone")) { Icon(Ic.Back, tr("Done")) }
            TextButton(onClick = { pickDay = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("editorDay")) {
                Text(longDay(day), style = MaterialTheme.typography.titleMedium, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Ic.Down, tr("Change the day"), Modifier.size(18.dp))
            }
            saved?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp).testTag("savedState")) }
            if (id != null) Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag("editorMenu")) { Icon(Ic.More, tr("More")) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("Delete entry"), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Ic.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menu = false
                            val x = id ?: return@DropdownMenuItem
                            dirty = false
                            runCatching { node.deleteEntry(list.id, x, false) }.onSuccess { env.changed(); onDeleted(x) }
                        },
                        modifier = Modifier.testTag("entryDelete"),
                    )
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (mood > 0) moodWord(mood) else tr("Mood"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(72.dp).testTag("moodWord"))
                MoodRow(mood) { mood = it; dirty = true }
            }
            OutlinedTextField(title, { title = it; dirty = true }, singleLine = true, placeholder = { Text(tr("Title (optional)")) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("entryTitle"))
            OutlinedTextField(text, { text = it; dirty = true }, minLines = 8,
                placeholder = { Text(if (day == today()) tr("How was today?") else tr("What happened that day?")) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).focusRequester(focus).testTag("entryText"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (t in tags) InputChip(true, { tags = tags - t; dirty = true }, label = { Text("#$t") },
                    trailingIcon = { Icon(Ic.Close, tr("Remove {tag}", "tag" to "#$t"), Modifier.size(16.dp)) }, modifier = Modifier.testTag("chip-$t"))
                // U-H15: the #words in the text are tags too: shown here, removed by editing the text
                val inText = remember(title, text) { Regex("(?<![\\p{L}\\p{N}#&])#([\\p{L}\\p{N}_-]*\\p{L}[\\p{L}\\p{N}_-]*)").findAll(title + " " + text).map { it.groupValues[1].lowercase() }.distinct().filter { it !in tags }.toList() }
                for (t in inText) androidx.compose.material3.AssistChip({}, label = { Text("#$t") }, enabled = false, modifier = Modifier.testTag("textTag-$t"))
            }
            OutlinedTextField(tagIn, { v -> if (v.endsWith(" ") || v.endsWith(",")) { tagIn = v.dropLast(1); addTag() } else tagIn = v }, singleLine = true,
                placeholder = { Text(tr("Add a tag")) },
                supportingText = { Text(tr("Or type #word anywhere in the text.")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { addTag() }),
                modifier = Modifier.fillMaxWidth().testTag("tagInput"))
            Spacer(Modifier.size(24.dp))
        }
    }
}

// ---- the first screen ------------------------------------------------------------------------

/** Nothing here yet: start a journal, or link this device to another of one's own that has it. */
@Composable
fun FirstHome(env: Env, onLinkThis: () -> Unit, onMenu: (() -> Unit)?, open: (ListItem) -> Unit) {
    fun start() {
        val node = env.node
        val l = runCatching { node.createList(null, tr("My journal")) }.getOrNull() ?: return
        runCatching { node.setListStyle(l.id, homeHue(0), 1u, null) }
        open(l)
        env.changed()
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onMenu != null) IconButton(onClick = onMenu, modifier = Modifier.testTag("menu")) { Icon(Ic.Menu, tr("Menu")) } else Spacer(Modifier.width(16.dp))
            Text("Hoy", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("title"))
        }
        Column(Modifier.weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("A private journal on your phone and your computer."), style = MaterialTheme.typography.titleMedium)
            Text(tr("No account and no cloud: your devices sync with each other, encrypted end to end."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = ::start, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("firstStart")) { Text(tr("Start writing")) }
            Spacer(Modifier.weight(1f))
            Text(tr("Already writing in Hoy on another device?"), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
            TextButton(onClick = onLinkThis, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("firstLink")) {
                Text(tr("Enter a link code"))
            }
            // U-H1: a new phone with a backup file starts here, not by writing first
            env.onRestore?.let { r ->
                TextButton(onClick = r, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("firstRestore")) {
                    Text(tr("Restore from a backup file"))
                }
            }
        }
    }
}

/** A new journal's color: green first, then the next of a few distinct hues (changeable in ⋮ › Color). */
fun homeHue(index: Int): Double = listOf(150.0, 210.0, 30.0, 280.0, 340.0)[Math.floorMod(index, 5)]
