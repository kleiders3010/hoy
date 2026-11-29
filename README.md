# Hoy: a private journal on your own devices

A free, open-source journal for Android and Windows. Write a few lines a day, pick how the day went, add a #tag, and
that's it: it saves as you type. Link your phone and your computer once and both have the whole journal, synced
directly between them and end-to-end encrypted. No account, no cloud, no subscription, no ads. Our small mailbox server
only ever holds encrypted copies (for 14 days), and the app works without it.

- **Today first:** the app opens on today, ready to write ("How was today?"), with the timeline of past days below,
  newest first, grouped by month.
- **An entry:** an optional title, the text, a mood (five faces) and tags: type #word anywhere in the text or add
  them below. Write about any past day too.
- **Calendar:** the month at a glance, a dot (in the mood's color) on each day you wrote.
- **Search:** titles, text and tags; accents and capitals don't matter; filter by mood or tag.
- **On this day:** what you wrote one, two or more years ago on today's date.
- **Daily reminder:** one note a day at the time you choose, never on days you already wrote, and never showing what
  you wrote (off until you turn it on).
- **Lock Hoy (Android):** your phone's own screen lock (fingerprint, face or PIN) when Hoy opens; the recent-apps
  picture shows nothing.
- **Your words are yours:** export everything as Markdown files (one per entry, with the date, mood and tags at the
  top) in a zip, or as one JSON file that Hoy imports back.
- **No servers you depend on:** devices reach each other directly ([iroh](https://iroh.computer)), over the same
  Wi-Fi, through public Nostr relays, the Mainline DHT, other users' apps that help carry changes, and a small
  mailbox. Every layer only ever sees encrypted data (CRDTs, [Loro](https://loro.dev)): two devices editing the same
  entry while offline keep both changes.
- Backups (optionally with a password), dark mode, English and Spanish.

A journal is never shared with other people: it travels only between the devices you link yourself.

## Download
- Android: [Google Play](https://play.google.com/store/apps/details?id=com.jurisgames.hoy) or the APK on the
  [releases page](https://github.com/kleiders3010/jurisgames/releases)
- Windows: installer on the [releases page](https://github.com/kleiders3010/jurisgames/releases)

## Build
- Rust core (`crates/`): `cargo test --workspace` (the journal is `crates/kt-tasks/src/entries.rs`)
- Android: `scripts/build-android-libs.sh`, then `cd app && ./gradlew :android:assemblePlayRelease`
- Desktop: `scripts/package-desktop.sh`
- Design: [docs/HOY-DESIGN.md](docs/HOY-DESIGN.md) · sync design: [docs/DESIGN.md](docs/DESIGN.md)

Hoy shares its sync engine with [Tasks](https://github.com/kleiders3010/kleiders-tasks), Sobres and Cada.

## Problems or ideas

In the app: Send feedback. If the app doesn't open at all, open an issue at https://github.com/kleiders3010/hoy/issues or email hello@jurisgames.com.

## Privacy
[apps.jurisgames.com/privacy](https://apps.jurisgames.com/privacy/#hoy)

## License
Apache-2.0. Icons from Google's Material Icons (Apache-2.0).
