//! Hoy: the journal calls (kt_tasks::entries over a list document). Days are "YYYY-MM-DD" in the person's own
//! calendar (the app passes `today`).

use std::time::{SystemTime, UNIX_EPOCH};

use kt_tasks::entries as e;

use crate::{fail, KtError, KtNode};

#[derive(Clone, Debug, uniffi::Record)]
pub struct EntryItem {
    pub id: String,
    pub day: String,
    pub title: String,
    pub text: String,
    /// 0 = none, 1..=5.
    pub mood: i64,
    /// The tag row's tags (lowercase, no '#').
    pub tags: Vec<String>,
    /// Those plus every #word in the title and text.
    pub all_tags: Vec<String>,
    pub created_ms: u64,
    pub edited_ms: u64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct HitItem {
    pub entry: EntryItem,
    /// A line of text around the first word found.
    pub snippet: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct DayMarkItem {
    pub day: String,
    pub count: u32,
    /// The newest entry's mood that day (0 = none).
    pub mood: i64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct TagItem {
    pub tag: String,
    pub count: u32,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct PastEntryItem {
    pub years_ago: u32,
    pub entry: EntryItem,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ImportedItem {
    pub added: u32,
    pub same: u32,
    pub skipped: u32,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct DeletedJournalItem {
    pub list: crate::ListItem,
    pub entries: u32,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MdFile {
    pub name: String,
    pub content: String,
}

fn item(x: e::Entry) -> EntryItem {
    EntryItem { id: x.id, day: x.day, title: x.title, text: x.text, mood: x.mood, tags: x.tags, all_tags: x.all_tags, created_ms: x.created, edited_ms: x.edited }
}

fn now_ms() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0)
}

impl KtNode {
    fn all_entries(&self, list_id: &str) -> Result<Vec<e::Entry>, KtError> {
        let l = self.list(list_id)?;
        self.app.read(&l, e::entries).map_err(fail)
    }
}

#[uniffi::export]
impl KtNode {
    /// Every entry, newest first.
    pub fn journal_entries(&self, list_id: String) -> Result<Vec<EntryItem>, KtError> {
        Ok(self.all_entries(&list_id)?.into_iter().map(item).collect())
    }

    pub fn journal_entry(&self, list_id: String, entry_id: String) -> Result<Option<EntryItem>, KtError> {
        let l = self.list(&list_id)?;
        Ok(self.app.read(&l, |d| e::entry(d, &entry_id)).map_err(fail)?.map(item))
    }

    /// Write a new entry (`entry_id` None) or change one; only what changed is written. Returns its id.
    #[allow(clippy::too_many_arguments)]
    pub fn set_entry(&self, list_id: String, entry_id: Option<String>, day: String, today: String, title: String, text: String, mood: i64, tags: Vec<String>) -> Result<String, KtError> {
        let l = self.list(&list_id)?;
        let id = self.app.edit(&l, |d| e::set_entry(d, entry_id.as_deref(), &day, &today, &title, &text, mood, &tags, now_ms())).map_err(fail)?;
        self.notify();
        Ok(id)
    }

    /// Delete an entry; `undo` = true brings it back.
    pub fn delete_entry(&self, list_id: String, entry_id: String, undo: bool) -> Result<(), KtError> {
        let l = self.list(&list_id)?;
        self.app.edit(&l, |d| e::delete_entry(d, &entry_id, now_ms(), undo)).map_err(fail)?;
        self.notify();
        Ok(())
    }

    /// Entries with every word of `query` (case and accents ignored), the tag `tag` ("" = any), the mood `mood`
    /// (0 = any). Newest first.
    pub fn journal_search(&self, list_id: String, query: String, tag: String, mood: i64) -> Result<Vec<HitItem>, KtError> {
        let v = self.all_entries(&list_id)?;
        Ok(e::search(&v, &query, &tag, mood).into_iter().map(|h| HitItem { snippet: h.snippet, entry: item(h.entry) }).collect())
    }

    /// The days of month `ym` ("YYYY-MM") that have entries.
    pub fn journal_month(&self, list_id: String, ym: String) -> Result<Vec<DayMarkItem>, KtError> {
        let v = self.all_entries(&list_id)?;
        Ok(e::month(&v, &ym).into_iter().map(|m| DayMarkItem { day: m.day, count: m.count as u32, mood: m.mood }).collect())
    }

    pub fn journal_month_count(&self, list_id: String, ym: String) -> Result<u32, KtError> {
        Ok(e::month_count(&self.all_entries(&list_id)?, &ym) as u32)
    }

    /// Entries from this day in earlier years.
    pub fn journal_on_this_day(&self, list_id: String, today: String) -> Result<Vec<PastEntryItem>, KtError> {
        let v = self.all_entries(&list_id)?;
        Ok(e::on_this_day(&v, &today).into_iter().map(|(y, x)| PastEntryItem { years_ago: y as u32, entry: item(x) }).collect())
    }

    /// Every tag with how many entries have it, most used first.
    pub fn journal_tags(&self, list_id: String) -> Result<Vec<TagItem>, KtError> {
        Ok(e::tag_counts(&self.all_entries(&list_id)?).into_iter().map(|(tag, n)| TagItem { tag, count: n as u32 }).collect())
    }

    /// The journal as one JSON file (Hoy's own format; import takes it back).
    pub fn journal_export_json(&self, list_id: String) -> Result<String, KtError> {
        Ok(e::export_json(&self.all_entries(&list_id)?))
    }

    /// One Markdown file per entry (the app zips them).
    pub fn journal_export_markdown(&self, list_id: String) -> Result<Vec<MdFile>, KtError> {
        Ok(e::export_markdown(&self.all_entries(&list_id)?).into_iter().map(|(name, content)| MdFile { name, content }).collect())
    }

    /// Deleted journals (cold UX review U-H3: "Recently deleted"), each with how many entries it has; put one back
    /// with `restore_list`.
    pub fn deleted_journals(&self) -> Vec<DeletedJournalItem> {
        self.app
            .deleted_lists()
            .into_iter()
            .map(|l| {
                let n = self.app.read(&l, |d| e::entries(d).len()).unwrap_or(0) as u32;
                DeletedJournalItem { list: self.list_item(l), entries: n }
            })
            .collect()
    }

    /// Restore a backup file on a device already in use (cold UX review U-H1): its journals' entries are added to
    /// the journals here with the same names (new journals for the others). `skipped` = journals added.
    pub fn merge_backup(&self, backup: Vec<u8>, password: Option<String>, today: String) -> Result<ImportedItem, KtError> {
        let b = match kt_engine::replica::backup::open_with(&backup, password.as_deref()) {
            Ok(b) => b,
            Err(_) if kt_engine::replica::backup::needs_password(&backup) => return Err(fail(kt_engine::replica::backup::WRONG_PASSWORD)),
            Err(_) => return Err(fail("This isn't a Hoy backup file.")),
        };
        let (journals, added, same) = self.app.merge_backup(&b, &today, now_ms()).map_err(fail)?;
        self.notify();
        Ok(ImportedItem { added: added as u32, same: same as u32, skipped: journals as u32 })
    }

    /// Add the entries of a Hoy JSON file (entries already here are left alone).
    pub fn journal_import_json(&self, list_id: String, json: String, today: String) -> Result<ImportedItem, KtError> {
        let l = self.list(&list_id)?;
        let r = self.app.edit(&l, |d| e::import_json(d, &json, &today, now_ms())).map_err(fail)?;
        self.notify();
        Ok(ImportedItem { added: r.added as u32, same: r.same as u32, skipped: r.skipped as u32 })
    }
}
