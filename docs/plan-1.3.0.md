# Plan for Happen 1.3.0

Agreed in the interview on 2026-12-26. Terms follow `GLOSSARY.md`; sources are in `docs/research/`.
Status: confirmed and built on 2026-12-26.

## 1. Data first

- Database version 2: the first migration on a diary that is in use. Tested with a filled version 1 database: every Entry, Food, Saved Meal and weight must survive.
- New tables for Supplements and Supplement Entries. New fields for Search Names, Romanian names and Incomplete Days.
- Backups contain the new data. Backups from 1.0 to 1.2 can still be restored. The CSV export lists Supplement Entries separately.
- Past Entries and Supplement Entries never change when a Food or Supplement is edited.

## 2. Romanian

- Romanian as a third app language: buttons, messages, nutrient names, dates and numbers.
- Reviewed Wikidata labels (CC0) as Romanian food names, found in every app language. No machine-translated food names. Foods without one keep their German and English names.
- Search Names: add your own to any Food.
- Search with or without diacritics. Romanian names match on word starts, not inside words, so "ou" does not find everything containing "ou".

## 3. Supplements

- Supplement: name, unit, usual Dose, amounts per Dose, schedule (every day, certain days, when needed).
- Label typed in, or read by AI from a photo and checked before saving. No barcode scanning.
- Conversions for IU, folic acid and similar label units. The form asks how many units the stated amounts are for.
- Substances without a BLS Nutrient (selenium, creatine, caffeine ...) are named amounts, shown as "from supplements only".
- The Day screen lists what is due. One tap marks it as taken, another undoes it, also on past Days. No notifications.
- Nutrients shows one total with the part from Supplements below it.
- Upper Limits from EFSA: a calm note when the 7-day average is above the limit. Limits for added forms count only Supplements. No dosing advice.

## 4. Goal Weight and Goal Date

- Choose a pace, as today, or a Goal Weight with a Goal Date.
- Hall's linear model replaces the 7700 kcal rule for every Goal, including the observed maintenance.
- Unrealistic date: say so and offer the earliest realistic one. The limits of 0.75 % a week and 1200/1500 kcal stay.
- Behind plan: show both "eat less, keep the date" and "same calories, later date". Nothing changes until accepted. No date corrections in the last 28 days.
- Goal reached, judged by the Weight Trend: suggest maintaining.
- Refuse a Goal Weight under BMI 18.5. Gain at most 0.5 % a week. One question on pregnancy, breastfeeding and eating disorders; yes switches coaching off, the diary keeps working.
- More weigh-ins are needed before the app trusts its own measurement of maintenance.

## 5. Smart features, all on the phone

1. Incomplete Days: ask "Was this everything?" the next time the app is opened. Never fill gaps.
2. Expected date as a range; hidden when the range is too wide to be useful.
3. Higher protein Target while losing weight. An own Target always wins.
4. Usual Foods first, by Meal Slot.
5. Plateau or water: only speaks when the data is clear.
6. Nutrient gaps after at least 14 complete Days, with the person's own Foods that contain the Nutrient. "Logged intake is low", never "deficient".

## 6. Correction

- Fluoride target for men: 3,300 µg instead of 3,400 µg.

## Left out on purpose

Machine-translated food names, supplement barcodes, medicines, notifications, "what still fits today", planned pauses, any use of the AI key for smart features.

## Checks

- All existing tests stay and pass; new tests for the migration, old backups, the model against the worked example, unit conversions, Upper Limits and Romanian search.
- Device tests only on the emulator. The phone is never connected while they run.
- Screens checked in three languages, light and dark, and at 200 % text size.
