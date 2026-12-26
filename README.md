# Happen

A private calorie and nutrition diary for Android, in English, German and Romanian. Built with Kotlin, Jetpack Compose and Room. "Happen" is German for a bite.

- **Works offline:** 7,140 generic foods with 138 nutrients from the German food table BLS 4.0.
- **Branded products and barcodes** from Open Food Facts, only when asked for.
- **AI estimates** from a photo or text, and supplement labels, with your own Claude, OpenAI or Gemini key. You review them before they are saved.
- **Supplements** count towards the nutrients.
- **Weight goals** can have a date. Suggestions only apply when accepted.

## Goals and non-goals

**Goals:** fast logging, honest nutrient totals, a diary that stays on the phone.

**Not planned:** accounts, cloud sync, reminders, streaks, exercise calories, tracking of medicines.

An unknown nutrient amount is shown as unknown, never as zero. Happen is not a medical device.

## How it fits together

```mermaid
flowchart TD
  UI["ui: screens and view model"] --> DATA["data: Room, settings, backup, web"]
  DATA --> DOMAIN["domain: calculations"]
  UI --> DOMAIN
  DATA --> BLS[("bundled BLS table")]
  DATA -. "only on request" .-> WEB["Open Food Facts, AI provider"]
```

`domain` imports nothing from Android and is covered by plain unit tests. Terms used in the code and the app are defined in [GLOSSARY.md](GLOSSARY.md).

| Decision | Why |
|---|---|
| [Unknown is not zero](docs/adr/0001-unknown-is-not-zero.md) | Missing data must not look like a deficiency |
| [Entries are copies](docs/adr/0002-entries-are-copies.md) | Editing a food never changes the past |
| [Linear weight model](docs/adr/0003-linear-weight-model.md) | The 7,700 kcal rule promises too much |
| [Romanian names](docs/adr/0004-romanian-food-names.md) | Confirmed names instead of machine translation |

## Build and test

```sh
# the one to use: app/build/outputs/apk/release/
./gradlew assembleRelease

# calculations, parsing, contrast of every accent
./gradlew testDebugUnitTest lintDebug

# database, backup, screens: emulator only
./gradlew connectedDebugAndroidTest
```

> [!WARNING]
> `connectedDebugAndroidTest` runs on every connected device and uninstalls Happen there, diary included. Disconnect your phone first.

<details>
<summary>Release build, signing and updates</summary>

The release build is shrunk and much faster. It is signed with this computer's debug key (`~/.android/debug.keystore`), so it can be installed over a debug build and keeps the diary. Without that key, updates need an uninstall, which deletes the diary. Play Store publishing needs its own key.

After updating a library, try the barcode scanner in the release build, because shrinking can break it.

The database has version 2. Every new version needs a migration, which `MigrationTest` checks with a filled version 1 diary.

</details>

<details>
<summary>Error log</summary>

Errors are kept in a small log on the phone that is only shared from Settings. It must never contain keys, food names, weights or replies; see `data/ErrorLog.kt`.

Its line numbers only make sense with the `mapping.txt` of the same build. Keep that file for every version you install, as `mappings/<version>.zip`, and decode a log with `retrace` from the Android command-line tools.

</details>

<details>
<summary>Rebuilding the bundled data</summary>

- `tools/build_bls.py` rebuilds `bls.db` from the official BLS workbooks.
- `tools/build_names_ro.py` rebuilds the Romanian food names from `tools/names_ro_source.txt` and keeps only names that Wikidata confirms. 1,310 foods have one.
- The default AI models are in `data/AiModels.kt`. Settings can check each provider for new ones.

</details>

## Data sources

- Max Rubner-Institut (2025): Bundeslebensmittelschlüssel (BLS), Version 4.0. DOI 10.25826/Data20251217-134202-0, CC BY 4.0
- Open Food Facts, ODbL
- EFSA, Dietary Reference Values for nutrients, summary report (2017)
- EFSA, Overview on Tolerable Upper Intake Levels, version 11 (2025)
- Wikidata, CC0 (Romanian food names)
- Hall et al., The Lancet 2011;378:826–837 (weight model)
