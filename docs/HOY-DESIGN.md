# Hoy: design (2026-11-29)

Queue item N5 (SelfSustainment research/journal-2026-11-29.md): a private journal on every device you own.
The gap: Day One free = one device (sync = $49.99/yr); Journey free = no sync; FOSS journals sync only through a
cloud-drive account or a server you host. Hoy syncs your own phone and PC directly (E2E), no account.

Base: a clean copy of Cada 42e5651 (Rust kt-engine with Loro sync, E2E pairing by link/QR, mailbox relay, backups,
feedback, reminders, Compose Multiplatform Android + Windows, en/es), renamed by
SelfSustainment/tools/session-scripts/hoy_rename.py. Cada's things/log domain is replaced by entries.

## What it does
- **Today** (home): a box to write today's entry right away ("How was today?"), below it the timeline of past entries
  (newest first, grouped by month), each a card with the date, mood face, first lines and tags.
- **An entry**: day (yyyy-mm-dd, can be changed to write about a past day), optional title, text (plain text with
  line breaks), optional mood 1-5 (faces), tags (#words typed in the text are picked up, plus a tag row). Several
  entries a day are allowed; "Write" on a day that has one opens it, "New entry" adds another.
- Saved as you type (no Save button); Undo of a delete in the snackbar.
- **Calendar**: a month grid with a dot on each day that has an entry (colour = mood); tap a day = its entries.
- **Search**: words in title/text/tags, with the hits highlighted; filter by tag and mood.
- **On this day**: on the Today screen, entries from the same day in past years/months ("1 year ago").
- **Reminder**: a daily notification at a chosen time ("Write today's entry"), off until asked (Cada's Reminders).
- **Lock**: optional "Lock Hoy" with the phone's own screen lock (fingerprint/face/PIN via BiometricPrompt with device
  credential) when it is opened or comes back after 1 minute. The notification and the task switcher show no text.
  Windows: no lock in 1.0 (said in Settings).
- **Your devices**: "Add a device" (Cada's link/QR pairing); every device has the whole journal, offline first.
  Not a shared journal with other people in 1.0 (the engine could; the screens say "your devices").
- **Export / import**: one Markdown file per entry in a zip, or one JSON file; import of Hoy JSON. Backups as Cada.
- Streak / count line: "12 entries this month" (no streak pressure).
- Feedback, dark mode, English + Spanish, Windows app. No account, no ads.

## Not in 1.0
Photos and audio (sync size), templates and prompts beyond the daily question, shared journals, rich text.

## Data (Loro document = one journal)
- `meta`: `v`.
- `entry` map: id -> {day, title, text (LoroText, so edits on two devices merge), mood 0-5 (0 = none), tags
  (list), created, edited, gone}. Soft delete (Undo + backups).
Pure functions in Rust (crates/kt-tasks/src/entries.rs) with tests: tags from text, search (case/accent-insensitive),
on-this-day, month counts, calendar dots, Markdown/JSON export + import round-trip, sort.

## Checks before release
Rust unit tests (failing first), desktop UI tests (Smoke, UX guards, PhoneFit 360 dp, plural_check,
app_rules_check, unused strings), android_launch_test on the release APK, store pictures fit-checked, cold UX review.
