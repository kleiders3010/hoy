//! "Undo a device's changes" in a journal (from Cada/Sobres S4-1: undo_by walked only the task tree). A journal keeps
//! its entries ("entry") and its name ("meta") in maps: what the lost device added since is removed, what it deleted
//! comes back, what it changed goes back, and what the other device did meanwhile stays.
//! pinned: texts, days and ids are this test's own stand-ins; peers 1 (phone) and 2 (old laptop)

use std::collections::HashSet;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use kt_tasks::entries;
use kt_tasks::history::undo_by;
use loro::LoroDoc;

const TODAY: &str = "2026-11-29";

fn texts(doc: &LoroDoc) -> Vec<(String, String)> {
    let mut v: Vec<(String, String)> = entries::entries(doc).into_iter().map(|e| (e.day, e.text)).collect();
    v.sort();
    v
}

#[test]
fn undo_a_devices_journal_changes() {
    let doc = LoroDoc::new();
    doc.set_peer_id(1).unwrap();
    doc.set_record_timestamp(true);
    let a = entries::set_entry(&doc, None, "2026-11-01", TODAY, "Trip", "Train north", 4, &[], 1).unwrap();
    let b = entries::set_entry(&doc, None, "2026-11-02", TODAY, "", "Back home", 3, &[], 2).unwrap();
    kt_tasks::rename_list(&doc, "Diario").unwrap();
    doc.commit();

    std::thread::sleep(Duration::from_millis(1100));
    let since = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_millis() as u64;
    std::thread::sleep(Duration::from_millis(1100));

    let lap = doc.fork();
    lap.set_peer_id(2).unwrap();
    lap.set_record_timestamp(true);
    entries::set_entry(&lap, Some(&a), "2026-11-01", TODAY, "Trip", "gone", 1, &[], 5).unwrap();
    entries::delete_entry(&lap, &b, 6, false).unwrap();
    entries::set_entry(&lap, None, "2026-11-20", TODAY, "", "not mine", 0, &[], 7).unwrap();
    kt_tasks::rename_list(&lap, "x").unwrap();
    lap.commit();
    doc.import(&lap.export(loro::ExportMode::all_updates()).unwrap()).unwrap();
    entries::set_entry(&doc, None, "2026-11-15", TODAY, "", "Phone, later", 0, &[], 8).unwrap();
    doc.commit();

    let n = undo_by(&doc, &doc.fork(), &HashSet::from([2]), since).unwrap();
    assert!(n >= 4, "edit, deletion, addition, name undone (got {n})");
    assert_eq!(
        texts(&doc),
        [("2026-11-01".into(), "Train north".into()), ("2026-11-02".into(), "Back home".into()), ("2026-11-15".into(), "Phone, later".into())]
    );
    assert_eq!(entries::entry(&doc, &a).unwrap().mood, 4);
}

#[test]
fn nothing_of_theirs_nothing_undone() {
    let doc = LoroDoc::new();
    doc.set_peer_id(1).unwrap();
    doc.set_record_timestamp(true);
    std::thread::sleep(Duration::from_millis(1100));
    let since = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_millis() as u64;
    std::thread::sleep(Duration::from_millis(1100));
    entries::set_entry(&doc, None, "2026-11-20", TODAY, "", "x", 0, &[], 1).unwrap();
    doc.commit();
    assert_eq!(undo_by(&doc, &doc.fork(), &HashSet::from([2]), since).unwrap(), 0);
    assert_eq!(texts(&doc).len(), 1);
}
