//! Hoy: a journal's entries (the journal domain on top of a list document; Cada's things/log had the same place).
//!
//! Schema (root maps of the document, carried through epochs and rebases like any root map):
//! - `meta`: `name` (the journal)
//! - `entry`: entry id -> map { `day` ("YYYY-MM-DD", the day it is about), `title`, `text` (plain text with line
//!   breaks), `mood` (0 = none, 1..=5), `tags` (space-separated, lowercase, without '#'), `created` and `edited` (ms),
//!   `gone` (ms when deleted; 0 = here) }.
//!
//! **Why `text` is a plain string, not a LoroText**: the engine's rebuild and rebase copy root maps as values, so a
//! text container would come back as a string after the first rebuild anyway. One person's devices rarely edit the
//! same entry at the same moment; the last edit wins for that one field, and each field is only written when it
//! changed, so a title edited on the phone and the text on the PC both stay.
//!
//! Tags are the ones set in the tag row plus every `#word` in the title and text (read, never stored twice).

use std::collections::{BTreeMap, BTreeSet};

use loro::{LoroDoc, LoroMap, LoroValue, ValueOrContainer};
use rand::RngCore;

use crate::{loro, Error, Result};
pub use kt_engine::replica::Authors;

/// Longest title kept (characters).
pub const MAX_TITLE: usize = 200;
/// Longest text kept (characters): about 40 pages.
pub const MAX_TEXT: usize = 100_000;
/// Longest tag (characters) and most tags on one entry.
pub const MAX_TAG: usize = 40;
pub const MAX_TAGS: usize = 30;
/// Most entries read from one journal (another device may have written any number).
pub const MAX_ENTRIES: usize = 100_000;
pub const MAX_MOOD: i64 = 5;
/// How long the search snippet is around the first hit (characters).
pub const SNIPPET: usize = 160;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Entry {
    pub id: String,
    pub day: String,
    pub title: String,
    pub text: String,
    /// 0 = none.
    pub mood: i64,
    /// Set in the tag row (lowercase, no '#').
    pub tags: Vec<String>,
    /// [`Entry::tags`] plus the #words in the title and text, sorted, no repeats.
    pub all_tags: Vec<String>,
    pub created: u64,
    pub edited: u64,
}

fn new_id() -> String {
    let mut b = [0u8; 8];
    rand::thread_rng().fill_bytes(&mut b);
    hex::encode(b)
}

/// An id this app makes: 16 hex characters.
pub fn our_id(id: &str) -> bool {
    id.len() == 16 && id.bytes().all(|b| b.is_ascii_hexdigit())
}

fn s(m: &LoroMap, k: &str) -> String {
    match m.get(k) {
        Some(ValueOrContainer::Value(LoroValue::String(v))) => v.to_string(),
        _ => String::new(),
    }
}

fn i(m: &LoroMap, k: &str) -> i64 {
    match m.get(k) {
        Some(ValueOrContainer::Value(LoroValue::I64(v))) => v,
        Some(ValueOrContainer::Value(LoroValue::Double(v))) if v.is_finite() && v.abs() < 9e18 => v as i64,
        _ => 0,
    }
}

fn child(doc: &LoroDoc, id: &str) -> Option<LoroMap> {
    match doc.get_map("entry").get(id) {
        Some(ValueOrContainer::Container(loro::Container::Map(m))) => Some(m),
        _ => None,
    }
}

/// Text as kept: line breaks stay (CR LF and CR become LF, at most two empty lines in a row), tabs become spaces,
/// other control and invisible characters go, the end is trimmed, at most `max` characters.
pub fn clean_text(s: &str, max: usize) -> String {
    let s = s.replace("\r\n", "\n").replace('\r', "\n");
    let mut out = String::new();
    let mut breaks = 0;
    for c in s.chars() {
        let c = if c == '\t' { ' ' } else { c };
        if c == '\n' {
            breaks += 1;
            if breaks > 3 {
                continue;
            }
        } else if c.is_control() || crate::is_invisible(c) {
            continue;
        } else {
            breaks = 0;
        }
        out.push(c);
    }
    out.trim_end().chars().take(max).collect()
}

fn clean_tag(t: &str) -> String {
    let t = t.trim().trim_start_matches('#');
    t.chars().filter(|c| c.is_alphanumeric() || *c == '_' || *c == '-').flat_map(char::to_lowercase).take(MAX_TAG).collect()
}

/// Tags from words: '#' optional, lowercase, no repeats, at most [`MAX_TAGS`], in the order given.
pub fn clean_tags<S: AsRef<str>>(v: &[S]) -> Vec<String> {
    let mut seen = BTreeSet::new();
    v.iter().map(|t| clean_tag(t.as_ref())).filter(|t| !t.is_empty() && seen.insert(t.clone())).take(MAX_TAGS).collect()
}

/// The `#words` in a text: a '#' at the start or after a space/punctuation, then letters, digits, '_' or '-'
/// (a word that is only digits, "#1", is not a tag).
pub fn tags_in(text: &str) -> Vec<String> {
    let cs: Vec<char> = text.chars().collect();
    let mut out = Vec::new();
    let mut k = 0;
    while k < cs.len() {
        if cs[k] == '#' && (k == 0 || !(cs[k - 1].is_alphanumeric() || cs[k - 1] == '#' || cs[k - 1] == '&')) {
            let mut j = k + 1;
            while j < cs.len() && (cs[j].is_alphanumeric() || cs[j] == '_' || cs[j] == '-') {
                j += 1;
            }
            let w: String = cs[k + 1..j].iter().collect();
            let w = w.trim_end_matches(['-', '_']);
            if w.chars().any(|c| c.is_alphabetic()) {
                out.push(w.to_string());
            }
            k = j;
        } else {
            k += 1;
        }
    }
    clean_tags(&out)
}

// ---------- days ----------

/// Days since 0000-03-01 of a real calendar day "YYYY-MM-DD" in the years a journal can mean (1900-2199).
pub fn day_number(d: &str) -> Option<i64> {
    if !crate::valid_day(d) {
        return None;
    }
    let y: i64 = d[0..4].parse().ok()?;
    let m: i64 = d[5..7].parse().ok()?;
    let day: i64 = d[8..10].parse().ok()?;
    if !(1900..=2199).contains(&y) || !(1..=12).contains(&m) || day < 1 || day > days_in_month(y, m) {
        return None;
    }
    let y = if m <= 2 { y - 1 } else { y };
    let era = y.div_euclid(400);
    let yoe = y - era * 400;
    let mp = (m + 9) % 12;
    let doy = (153 * mp + 2) / 5 + day - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    Some(era * 146_097 + doe)
}

/// The day [`day_number`] gives `z` for.
pub fn day_of(z: i64) -> String {
    let era = z.div_euclid(146_097);
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = yoe + era * 400 + if m <= 2 { 1 } else { 0 };
    format!("{y:04}-{m:02}-{d:02}")
}

pub fn days_in_month(y: i64, m: i64) -> i64 {
    match m {
        2 if (y % 4 == 0 && y % 100 != 0) || y % 400 == 0 => 29,
        2 => 28,
        4 | 6 | 9 | 11 => 30,
        _ => 31,
    }
}

pub fn valid_date(d: &str) -> bool {
    day_number(d).is_some()
}

// ---------- reading ----------

fn read_entry(id: String, m: &LoroMap) -> Option<Entry> {
    if !our_id(&id) || i(m, "gone") != 0 {
        return None;
    }
    let day = s(m, "day");
    if !valid_date(&day) {
        return None;
    }
    let title = crate::clean_to(&s(m, "title"), MAX_TITLE);
    let text = clean_text(&s(m, "text"), MAX_TEXT);
    let tags = clean_tags(&s(m, "tags").split(' ').collect::<Vec<_>>());
    let mut all: BTreeSet<String> = tags.iter().cloned().collect();
    all.extend(tags_in(&title));
    all.extend(tags_in(&text));
    Some(Entry {
        id,
        day,
        title,
        text,
        mood: i(m, "mood").clamp(0, MAX_MOOD),
        tags,
        all_tags: all.into_iter().collect(),
        created: i(m, "created").max(0) as u64,
        edited: i(m, "edited").max(0) as u64,
    })
}

/// Newest first: by day, then by when it was written.
fn sort_entries(v: &mut [Entry]) {
    v.sort_by(|a, b| (&b.day, b.created, &b.id).cmp(&(&a.day, a.created, &a.id)));
}

/// Every entry that is here (not deleted), newest first.
pub fn entries(doc: &LoroDoc) -> Vec<Entry> {
    let mut v = Vec::new();
    doc.get_map("entry").for_each(|k, x| {
        if let ValueOrContainer::Container(loro::Container::Map(m)) = x {
            if let Some(e) = read_entry(k.to_string(), &m) {
                v.push(e);
            }
        }
    });
    sort_entries(&mut v);
    v.truncate(MAX_ENTRIES);
    v
}

pub fn entry(doc: &LoroDoc, id: &str) -> Option<Entry> {
    child(doc, id).and_then(|m| read_entry(id.to_string(), &m))
}

/// The entries of one day, newest first.
pub fn on_day(v: &[Entry], day: &str) -> Vec<Entry> {
    v.iter().filter(|e| e.day == day).cloned().collect()
}

/// Lowercase without accents ("Café" and "cafe" are the same word in search).
pub fn fold(s: &str) -> String {
    s.chars()
        .flat_map(char::to_lowercase)
        .map(|c| match c {
            'á' | 'à' | 'â' | 'ä' | 'ã' | 'å' => 'a',
            'é' | 'è' | 'ê' | 'ë' => 'e',
            'í' | 'ì' | 'î' | 'ï' => 'i',
            'ó' | 'ò' | 'ô' | 'ö' | 'õ' => 'o',
            'ú' | 'ù' | 'û' | 'ü' => 'u',
            'ñ' => 'n',
            'ç' => 'c',
            other => other,
        })
        .collect()
}

/// A search hit: the entry and a short piece of text around the first word found (whole text when it's short).
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Hit {
    pub entry: Entry,
    pub snippet: String,
}

/// Entries with every word of `query` in the title, text or tags (any order, case and accents ignored), with the
/// tag `tag` ("" = any) and the mood `mood` (0 = any). Newest first.
pub fn search(v: &[Entry], query: &str, tag: &str, mood: i64) -> Vec<Hit> {
    let words: Vec<String> = fold(query).split_whitespace().map(|w| w.trim_start_matches('#').to_string()).filter(|w| !w.is_empty()).collect();
    let tag = clean_tag(tag);
    v.iter()
        .filter(|e| tag.is_empty() || e.all_tags.contains(&tag))
        .filter(|e| mood == 0 || e.mood == mood)
        .filter_map(|e| {
            let hay = fold(&format!("{}\n{}\n{}", e.title, e.text, e.all_tags.join(" ")));
            if !words.iter().all(|w| hay.contains(w.as_str())) {
                return None;
            }
            Some(Hit { snippet: snippet(&e.text, words.first().map(String::as_str).unwrap_or("")), entry: e.clone() })
        })
        .collect()
}

/// About [`SNIPPET`] characters of `text` on one line, around the first place `word` (folded) is found.
pub fn snippet(text: &str, word: &str) -> String {
    let flat: Vec<char> = text.split_whitespace().collect::<Vec<_>>().join(" ").chars().collect();
    if flat.len() <= SNIPPET {
        return flat.into_iter().collect();
    }
    let folded: Vec<char> = flat.iter().map(|c| fold(&c.to_string()).chars().next().unwrap_or(*c)).collect();
    let w: Vec<char> = word.chars().collect();
    let at = if w.is_empty() { 0 } else { folded.windows(w.len()).position(|x| x == w.as_slice()).unwrap_or(0) };
    let from = at.saturating_sub(SNIPPET / 3).min(flat.len() - SNIPPET);
    let mut out: String = flat[from..from + SNIPPET].iter().collect();
    if from > 0 {
        out = format!("\u{2026}{}", out.trim_start());
    }
    if from + SNIPPET < flat.len() {
        out = format!("{}\u{2026}", out.trim_end());
    }
    out
}

/// Every tag in the journal with how many entries have it, most used first (then by name).
pub fn tag_counts(v: &[Entry]) -> Vec<(String, usize)> {
    let mut m: BTreeMap<&str, usize> = BTreeMap::new();
    for e in v {
        for t in &e.all_tags {
            *m.entry(t.as_str()).or_default() += 1;
        }
    }
    let mut out: Vec<(String, usize)> = m.into_iter().map(|(t, n)| (t.to_string(), n)).collect();
    out.sort_by(|a, b| b.1.cmp(&a.1).then(a.0.cmp(&b.0)));
    out
}

/// "On this day": entries from the same month and day in earlier years, with how many years ago (newest first).
/// On 28 February of a year that has no 29th, entries from a 29 February show too.
pub fn on_this_day(v: &[Entry], today: &str) -> Vec<(i64, Entry)> {
    if !valid_date(today) {
        return Vec::new();
    }
    let (y, md) = (today[0..4].parse::<i64>().unwrap_or(0), &today[5..]);
    let leap = days_in_month(y, 2) == 29;
    v.iter()
        .filter_map(|e| {
            let (ey, emd) = (e.day[0..4].parse::<i64>().ok()?, &e.day[5..]);
            let same = emd == md || (!leap && md == "02-28" && emd == "02-29");
            (same && ey < y).then(|| (y - ey, e.clone()))
        })
        .collect()
}

/// One calendar day that has entries: how many, and the mood shown as its dot (the newest entry's that has one).
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DayMark {
    pub day: String,
    pub count: usize,
    pub mood: i64,
}

/// The days of month `ym` ("YYYY-MM") that have entries, in order.
pub fn month(v: &[Entry], ym: &str) -> Vec<DayMark> {
    let mut m: BTreeMap<String, DayMark> = BTreeMap::new();
    // v is newest first, so the first mood seen for a day is the newest entry's
    for e in v.iter().filter(|e| e.day.starts_with(ym) && ym.len() == 7) {
        let d = m.entry(e.day.clone()).or_insert(DayMark { day: e.day.clone(), count: 0, mood: 0 });
        d.count += 1;
        if d.mood == 0 {
            d.mood = e.mood;
        }
    }
    m.into_values().collect()
}

/// How many entries are about a day in month `ym` ("YYYY-MM").
pub fn month_count(v: &[Entry], ym: &str) -> usize {
    v.iter().filter(|e| ym.len() == 7 && e.day.starts_with(ym)).count()
}

// ---------- writing ----------

/// A day an entry may be about: a real day, not after `today` (+1: the other device may be a timezone ahead).
fn check_day(day: &str, today: &str) -> Result<()> {
    match (day_number(day), day_number(today)) {
        (Some(d), Some(t)) if d <= t + 1 => Ok(()),
        _ => Err(Error::Invalid("date".into())),
    }
}

/// Create (id None) or change an entry. Only fields that changed are written. Returns its id.
#[allow(clippy::too_many_arguments)]
pub fn set_entry(doc: &LoroDoc, id: Option<&str>, day: &str, today: &str, title: &str, text: &str, mood: i64, tags: &[String], now_ms: u64) -> Result<String> {
    check_day(day, today)?;
    if !(0..=MAX_MOOD).contains(&mood) {
        return Err(Error::Invalid("mood".into()));
    }
    let (id, m) = match id {
        Some(id) => (id.to_string(), child(doc, id).filter(|m| i(m, "gone") == 0).ok_or(Error::NotFound)?),
        None => {
            let id = new_id();
            let m = doc.get_map("entry").insert_container(&id, LoroMap::new()).map_err(loro)?;
            m.insert("created", now_ms as i64).map_err(loro)?;
            (id, m)
        }
    };
    let mut changed = false;
    let tags = clean_tags(tags).join(" ");
    for (k, v) in [("day", day.to_string()), ("title", crate::clean_to(title, MAX_TITLE)), ("text", clean_text(text, MAX_TEXT)), ("tags", tags)] {
        if s(&m, k) != v || m.get(k).is_none() {
            m.insert(k, v.as_str()).map_err(loro)?;
            changed = true;
        }
    }
    if i(&m, "mood") != mood || m.get("mood").is_none() {
        m.insert("mood", mood).map_err(loro)?;
        changed = true;
    }
    if changed {
        m.insert("edited", now_ms as i64).map_err(loro)?;
    }
    doc.commit();
    Ok(id)
}

/// Delete an entry (it stays in the document marked gone, for Undo and backups); `undo` brings it back.
pub fn delete_entry(doc: &LoroDoc, id: &str, now_ms: u64, undo: bool) -> Result<()> {
    let m = child(doc, id).ok_or(Error::NotFound)?;
    m.insert("gone", if undo { 0 } else { now_ms.max(1) as i64 }).map_err(loro)?;
    doc.commit();
    Ok(())
}

/// The journal names who wrote what only to the person's own devices: nothing to keep across a rebuild.
pub fn kept_authors(_before: &LoroDoc, _prior: &Authors) -> Vec<u8> {
    Vec::new()
}

// ---------- export / import ----------

/// The whole journal as JSON: `{"app":"hoy","v":1,"entries":[...]}` (oldest first, so a diff of two exports reads
/// like a diary).
pub fn export_json(v: &[Entry]) -> String {
    let list: Vec<serde_json::Value> = v
        .iter()
        .rev()
        .map(|e| serde_json::json!({"id": e.id, "day": e.day, "title": e.title, "text": e.text, "mood": e.mood, "tags": e.tags, "created": e.created, "edited": e.edited}))
        .collect();
    serde_json::to_string_pretty(&serde_json::json!({"app": "hoy", "v": 1, "entries": list})).unwrap_or_default()
}

/// What an import did.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Imported {
    pub added: usize,
    /// Already in this journal (same id): left as they are.
    pub same: usize,
    /// Not readable (no valid day, ...).
    pub skipped: usize,
}

/// Add the entries of a Hoy JSON export. An entry whose id is already here is left alone (importing the same file
/// twice adds nothing); one whose id isn't ours gets a new id.
pub fn import_json(doc: &LoroDoc, json: &str, today: &str, now_ms: u64) -> Result<Imported> {
    let v: serde_json::Value = serde_json::from_str(json).map_err(|_| Error::Invalid("not a Hoy file".into()))?;
    if v.get("app").and_then(|a| a.as_str()) != Some("hoy") {
        return Err(Error::Invalid("not a Hoy file".into()));
    }
    let list = v.get("entries").and_then(|e| e.as_array()).ok_or_else(|| Error::Invalid("not a Hoy file".into()))?;
    let mut r = Imported::default();
    let here: BTreeSet<String> = {
        let mut s = BTreeSet::new();
        doc.get_map("entry").for_each(|k, _| {
            s.insert(k.to_string());
        });
        s
    };
    for x in list.iter().take(MAX_ENTRIES) {
        let st = |k: &str| x.get(k).and_then(|y| y.as_str()).unwrap_or("").to_string();
        let n = |k: &str| x.get(k).and_then(|y| y.as_i64()).unwrap_or(0);
        let (id, day) = (st("id"), st("day"));
        if our_id(&id) && here.contains(&id) {
            r.same += 1;
            continue;
        }
        if check_day(&day, today).is_err() {
            r.skipped += 1;
            continue;
        }
        let tags: Vec<String> = x.get("tags").and_then(|t| t.as_array()).map(|a| a.iter().filter_map(|t| t.as_str().map(str::to_string)).collect()).unwrap_or_default();
        let id = if our_id(&id) { id.to_ascii_lowercase() } else { new_id() };
        let m = doc.get_map("entry").insert_container(&id, LoroMap::new()).map_err(loro)?;
        let created = n("created").max(0);
        m.insert("created", if created > 0 { created } else { now_ms as i64 }).map_err(loro)?;
        m.insert("edited", n("edited").max(created)).map_err(loro)?;
        m.insert("day", day.as_str()).map_err(loro)?;
        m.insert("title", crate::clean_to(&st("title"), MAX_TITLE).as_str()).map_err(loro)?;
        m.insert("text", clean_text(&st("text"), MAX_TEXT).as_str()).map_err(loro)?;
        m.insert("mood", n("mood").clamp(0, MAX_MOOD)).map_err(loro)?;
        m.insert("tags", clean_tags(&tags).join(" ").as_str()).map_err(loro)?;
        r.added += 1;
    }
    doc.commit();
    Ok(r)
}

/// A file name from an entry: "2026-11-29 Title.md" (characters no file system takes go; no title = the day only).
fn md_name(e: &Entry) -> String {
    let t: String = e.title.chars().filter(|c| !"<>:\"/\\|?*".contains(*c) && !c.is_control()).collect();
    let t = t.trim().trim_end_matches('.').chars().take(60).collect::<String>();
    if t.is_empty() { e.day.clone() } else { format!("{} {}", e.day, t.trim_end()) }
}

/// One Markdown file per entry (name, content), oldest first; names repeat with " 2", " 3".
/// Content: a small front matter (date, mood, tags), the title as a heading, then the text.
pub fn export_markdown(v: &[Entry]) -> Vec<(String, String)> {
    let mut used: BTreeMap<String, usize> = BTreeMap::new();
    v.iter()
        .rev()
        .map(|e| {
            let base = md_name(e);
            let k = used.entry(base.to_lowercase()).or_default();
            *k += 1;
            let name = if *k == 1 { format!("{base}.md") } else { format!("{base} {k}.md") };
            let mut out = format!("---\ndate: {}\n", e.day);
            if e.mood > 0 {
                out.push_str(&format!("mood: {}\n", e.mood));
            }
            if !e.tags.is_empty() {
                out.push_str(&format!("tags: [{}]\n", e.tags.join(", ")));
            }
            out.push_str("---\n\n");
            if !e.title.is_empty() {
                out.push_str(&format!("# {}\n\n", e.title));
            }
            out.push_str(&e.text);
            out.push('\n');
            (name, out)
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    const TODAY: &str = "2026-11-29"; // pinned: the day these tests were written

    fn doc() -> LoroDoc {
        let d = LoroDoc::new();
        d.set_peer_id(1).unwrap();
        d
    }

    fn add(d: &LoroDoc, day: &str, title: &str, text: &str, mood: i64, at: u64) -> String {
        set_entry(d, None, day, TODAY, title, text, mood, &[], at).unwrap()
    }

    #[test]
    fn write_read_change_delete_undo() {
        let d = doc();
        let a = add(&d, "2026-11-28", "Rain", "Stayed in.\n\nRead all day.", 3, 10);
        let b = add(&d, TODAY, "", "Walk #park", 5, 20);
        let v = entries(&d);
        assert_eq!(v.iter().map(|e| e.id.clone()).collect::<Vec<_>>(), vec![b.clone(), a.clone()], "newest day first");
        assert_eq!(v[1].text, "Stayed in.\n\nRead all day.", "pinned: line breaks are kept");
        assert_eq!(v[0].all_tags, vec!["park"]);
        // only what changed is written: edited moves, created doesn't
        set_entry(&d, Some(&a), "2026-11-28", TODAY, "Rain", "Stayed in.", 3, &["home".into()], 30).unwrap();
        let e = entry(&d, &a).unwrap();
        assert_eq!((e.created, e.edited, e.tags.clone()), (10, 30, vec!["home".to_string()]));
        set_entry(&d, Some(&a), "2026-11-28", TODAY, "Rain", "Stayed in.", 3, &["home".into()], 40).unwrap();
        assert_eq!(entry(&d, &a).unwrap().edited, 30, "no change = no new edit time");
        delete_entry(&d, &a, 50, false).unwrap();
        assert_eq!(entries(&d).len(), 1);
        assert!(set_entry(&d, Some(&a), TODAY, TODAY, "x", "", 0, &[], 60).is_err(), "a deleted entry can't be edited");
        delete_entry(&d, &a, 50, true).unwrap();
        assert_eq!(entries(&d).len(), 2, "Undo brings it back");
    }

    #[test]
    fn days_and_moods_are_checked() {
        let d = doc();
        assert!(set_entry(&d, None, "2026-11-31", TODAY, "", "x", 0, &[], 1).is_err());
        assert!(set_entry(&d, None, "2026-12-01", TODAY, "", "x", 0, &[], 1).is_err(), "two days ahead");
        assert!(set_entry(&d, None, "2026-11-30", TODAY, "", "x", 0, &[], 1).is_ok(), "one day ahead: another timezone");
        assert!(set_entry(&d, None, TODAY, TODAY, "", "x", 6, &[], 1).is_err());
        assert!(set_entry(&d, None, TODAY, TODAY, "", "x", -1, &[], 1).is_err());
    }

    #[test]
    fn text_is_cleaned_but_keeps_lines() {
        assert_eq!(clean_text("a\r\nb\rc\td", 100), "a\nb\nc d");
        assert_eq!(clean_text("a\n\n\n\n\n\nb", 100), "a\n\n\nb", "at most two empty lines");
        assert_eq!(clean_text("x\u{202E}y\u{0007}z  \n\n", 100), "xyz");
        assert_eq!(clean_text("abcdef", 3), "abc");
    }

    #[test]
    fn tags_from_text() {
        assert_eq!(tags_in("#Work then #família, #work again"), vec!["work", "família"]);
        assert_eq!(tags_in("issue #1 and a#b and &#39; and ##x"), Vec::<String>::new(), "pinned: numbers, mid-word, entities");
        assert_eq!(tags_in("(#trip) #a-b- end"), vec!["trip", "a-b"]);
        assert_eq!(clean_tags(&["#One", "one", " two ", "", "t h"]), vec!["one", "two", "th"]);
    }

    #[test]
    fn search_ignores_case_and_accents() {
        let d = doc();
        add(&d, "2026-11-01", "Café", "Met Ana at the café.", 4, 1);
        add(&d, "2026-11-02", "", "Long run #sport", 2, 2);
        add(&d, "2026-11-03", "Run", "Sore legs", 2, 3);
        let v = entries(&d);
        let days = |h: Vec<Hit>| h.into_iter().map(|h| h.entry.day).collect::<Vec<_>>();
        assert_eq!(days(search(&v, "cafe ANA", "", 0)), vec!["2026-11-01"]);
        assert_eq!(days(search(&v, "run", "", 0)), vec!["2026-11-03", "2026-11-02"]);
        assert_eq!(days(search(&v, "", "sport", 0)), vec!["2026-11-02"]);
        assert_eq!(days(search(&v, "#sport", "", 0)), vec!["2026-11-02"], "a typed # finds the tag");
        assert_eq!(days(search(&v, "", "", 4)), vec!["2026-11-01"]);
        assert!(search(&v, "café nobody", "", 0).is_empty(), "every word must be there");
    }

    #[test]
    fn snippet_is_around_the_hit() {
        let long = format!("{} needle {}", "a ".repeat(200), "b ".repeat(200));
        let s = snippet(&long, "needle");
        assert!(s.contains("needle") && s.starts_with('\u{2026}') && s.ends_with('\u{2026}'), "{s}");
        assert_eq!(snippet("short\ntext", "x"), "short text");
    }

    #[test]
    fn on_this_day_and_month() {
        let d = doc();
        add(&d, "2025-11-29", "", "last year", 2, 1);
        add(&d, "2023-11-29", "", "three years", 0, 2);
        add(&d, "2026-11-28", "", "yesterday", 1, 3);
        add(&d, "2026-11-28", "", "yesterday again", 5, 4);
        add(&d, "2024-02-29", "", "leap", 0, 5);
        let v = entries(&d);
        let otd: Vec<i64> = on_this_day(&v, TODAY).into_iter().map(|(y, _)| y).collect();
        assert_eq!(otd, vec![1, 3]);
        assert_eq!(on_this_day(&v, "2025-02-28").len(), 1, "29 Feb shows on 28 Feb of a short year");
        assert_eq!(on_this_day(&v, "2028-02-28").len(), 0, "not in a leap year");
        let m = month(&v, "2026-11");
        assert_eq!(m, vec![DayMark { day: "2026-11-28".into(), count: 2, mood: 5 }], "the newest entry's mood");
        assert_eq!(month_count(&v, "2026-11"), 2);
        assert_eq!(month_count(&v, "2026"), 0, "a month is YYYY-MM");
    }

    #[test]
    fn tag_counts_most_used_first() {
        let d = doc();
        set_entry(&d, None, TODAY, TODAY, "", "#b", 0, &["a".into()], 1).unwrap();
        set_entry(&d, None, TODAY, TODAY, "", "#b #a", 0, &[], 2).unwrap();
        set_entry(&d, None, TODAY, TODAY, "", "#b", 0, &[], 3).unwrap();
        assert_eq!(tag_counts(&entries(&d)), vec![("b".to_string(), 3), ("a".to_string(), 2)]);
    }

    #[test]
    fn json_round_trip_and_twice_adds_nothing() {
        let d = doc();
        add(&d, "2026-11-01", "One", "Line 1\nLine 2", 3, 100);
        set_entry(&d, None, "2026-11-02", TODAY, "Two", "x", 0, &["t".into()], 200).unwrap();
        let json = export_json(&entries(&d));
        let e = doc();
        let r = import_json(&e, &json, TODAY, 999).unwrap();
        assert_eq!(r, Imported { added: 2, same: 0, skipped: 0 });
        let strip = |v: Vec<Entry>| v.into_iter().map(|x| (x.id, x.day, x.title, x.text, x.mood, x.tags, x.created)).collect::<Vec<_>>();
        assert_eq!(strip(entries(&e)), strip(entries(&d)));
        assert_eq!(import_json(&e, &json, TODAY, 999).unwrap(), Imported { added: 0, same: 2, skipped: 0 });
        assert!(import_json(&e, "{\"app\":\"other\",\"entries\":[]}", TODAY, 1).is_err());
        assert!(import_json(&e, "not json", TODAY, 1).is_err());
        let odd = r#"{"app":"hoy","v":1,"entries":[{"id":"x","day":"2026-10-10","text":"a","mood":9},{"day":"bad"}]}"#;
        assert_eq!(import_json(&e, odd, TODAY, 5).unwrap(), Imported { added: 1, same: 0, skipped: 1 });
        assert!(entries(&e).iter().any(|x| x.day == "2026-10-10" && x.mood == 5 && our_id(&x.id)), "mood clamped, new id");
    }

    #[test]
    fn markdown_files() {
        let d = doc();
        set_entry(&d, None, "2026-11-01", TODAY, "A/B: test?", "Hello", 4, &["x".into(), "y".into()], 1).unwrap();
        add(&d, "2026-11-01", "a/b: TEST", "again", 0, 2);
        add(&d, "2026-11-02", "", "no title", 0, 3);
        let f = export_markdown(&entries(&d));
        let names: Vec<&str> = f.iter().map(|(n, _)| n.as_str()).collect();
        assert_eq!(names, vec!["2026-11-01 AB test.md", "2026-11-01 ab TEST 2.md", "2026-11-02.md"]);
        assert_eq!(f[0].1, "---\ndate: 2026-11-01\nmood: 4\ntags: [x, y]\n---\n\n# A/B: test?\n\nHello\n");
        assert_eq!(f[2].1, "---\ndate: 2026-11-02\n---\n\nno title\n");
    }

    #[test]
    fn foreign_values_are_not_shown() {
        let d = doc();
        let m = d.get_map("entry").insert_container("not-our-id", LoroMap::new()).unwrap();
        m.insert("day", TODAY).unwrap();
        let m = d.get_map("entry").insert_container("00000000000000aa", LoroMap::new()).unwrap();
        m.insert("day", "someday").unwrap();
        let m = d.get_map("entry").insert_container("00000000000000ab", LoroMap::new()).unwrap();
        m.insert("day", TODAY).unwrap();
        m.insert("mood", 99i64).unwrap();
        m.insert("text", "x\u{202E}y").unwrap();
        let v = entries(&d);
        assert_eq!(v.len(), 1);
        assert_eq!((v[0].mood, v[0].text.as_str()), (5, "xy"));
    }
}
