# Romanian input and supplements

Research for Happen, checked on 2026-12-26. "Measured" means I counted it in `bls.db` or in a downloaded file. "Inference" marks my own judgement. Terms follow `GLOSSARY.md`.

## Recommendations

**Romanian**

1. Translate the BLS names once at build time and bundle the result. No open source covers them: the best combination of Romanian vocabularies I tested reached at most 18 % of the Foods. BLS is CC BY 4.0, which allows this, also in a published app.
2. Give each Food one Romanian display name plus hidden search words (singular, plural, with article). Translated names alone would not find "mere" or "mărul".
3. Use the new official BLS to FoodEx2 mapping as context for the translation, and Wikidata's Romanian labels (CC0) as a check.
4. Do not bundle AGROVOC's Romanian labels (rights unclear) or Open Food Facts names (share-alike) without a deliberate licence decision.
5. Offer sarmale, ciorbă and other missing dishes as Saved Meals or Open Food Facts products. Do not invent nutrient values.
6. The diacritics code is already correct. The ranking of matches inside words is not suited to Romanian.

**Supplements**

7. Let the person type the label once and reuse it: name, dose unit, amounts per dose. Barcode lookup can only prefill it; the open data is too thin to rely on.
8. Store amounts **per dose**, not per 100 g, and allow a supplement without energy. Today the app drops products without energy.
9. Keep supplement amounts separate from Food amounts in the Day's totals. Several EFSA limits count only the added part.
10. Show EFSA's upper level (UL) as the health limit. If the BfR value is shown at all, label it "per product", since it is not an intake limit.
11. Do not append Nutrients to the 138 positions without a data migration: `Amounts.fromBytes` reads 138 floats and treats all bytes after them as flags.

## Part A: Romanian

### 1. Sources of Romanian names

| Source | Romanian content | Licence, bundling | Mapping to BLS |
|---|---|---|---|
| Romanian national table | FAO tags three entries with Romania. The one I could open is a [1983 print-only book](https://www.fao.org/food-composition/tables-and-databases/detail/(romania--1983)-valoarea-nutritiva-a-produselor-agroalimentare---the-nutritive-value-of-agricultural-food-products/en). I found no open digital table | No open licence found | None |
| EFSA composition data 2026 | [16 countries](https://www.fao.org/food-composition/tables-and-databases/detail/(multiple-countries--2021)-efsa-food-composition-data/en), Romania is not one | "Free access"; no licence stated on [EFSA's page](https://www.efsa.europa.eu/en/data/food-composition) | Would be FoodEx2 |
| EuroFIR | 28 countries, list not readable for me | [Paid licence agreement](https://www.eurofir.org/?p=13720) | Not usable here |
| FoodEx2 (EFSA) | None. The public [MTX 12.0 file](https://github.com/openefsa/efsa-catalogues/releases/tag/12.0) has one term name per code, in English (measured). I did not see version 17.2 | n/a | **Official mapping exists**, see below |
| LanguaL | [Not among its languages](https://www.langual.org/langual_downloads.asp) | n/a | n/a |
| AGROVOC (FAO) | 34,540 preferred labels ([API](https://agrovoc.fao.org/browse/rest/v1/agrovoc/labelStatistics?lang=en)), but 22,868 equal the English one (measured), often scientific names | CC BY 4.0 covers only [six FAO languages](https://www.fao.org/agrovoc/maintenance). Other languages belong to their authoring institutions: **ask first** | By English name |
| Open Food Facts taxonomies | 423 of 14,992 [categories](https://static.openfoodfacts.org/data/taxonomies/categories.json), 1,537 of 6,901 [ingredients](https://static.openfoodfacts.org/data/taxonomies/ingredients.json) (measured) | Database is [ODbL](https://world.openfoodfacts.org/terms-of-use): attribution, derivatives under the same terms. I did not find a separate statement for the taxonomy files | By English or German name |
| Wikidata | 403 items have a FoodEx2 code (property P4637), 209 of them a Romanian label ([query service](https://query.wikidata.org/)) | [CC0](https://www.wikidata.org/wiki/Wikidata:Licensing), free to bundle | By FoodEx2 code |

The Max Rubner-Institut published [FoodEx2 codes for all 7,140 BLS 4.0 Foods](https://doi.org/10.5281/zenodo.25248857) on 2026-12-15, assigned by hand, CC BY 4.0. It uses 1,230 distinct base terms (measured).

Measured reach, by simple name or code matching and with matches not reviewed, so an upper bound:

| Source | BLS Foods reached |
|---|---|
| Wikidata, by FoodEx2 base term | 387 (5 %) |
| AGROVOC + Open Food Facts, by English name | 1,014 (14 %) |
| All three | 1,260 (18 %) |

Reach is best for vegetables and fruit, about half each, and poorest for bread, meat cuts and sausage. The labels need review: Wikidata lists "ridichea" (the radish) as an alias of carrot.

### 2. Machine translation

**Licence.** [DataCite](https://api.datacite.org/dois/10.25826/data20251217-134202-0) records BLS 4.0 as CC BY 4.0. [The licence](https://creativecommons.org/licenses/by/4.0/legalcode.en) counts a translation as Adapted Material. When sharing it, credit the source, link the licence and say that it was modified. The names have no share-alike condition. Suggested note: "Romanian names: machine translation of BLS 4.0, not by the Max Rubner-Institut." The terms of the translation service also need a check (not researched).

**Size (measured):**

| | German | English |
|---|---|---|
| Names (distinct) | 7,140 | 7,139 |
| Median / longest length | 32 / 132 characters | 32 / 125 characters |
| Total text | 249,000 characters | 245,000 characters |
| Distinct words | 3,685 | 1,785 |
| Distinct text before the first comma or bracket | 4,835 | 4,865 |

"Base foods" depends on the definition: 1,230 FoodEx2 base terms, or 2,646 distinct four-character BLS code prefixes. Structure is mostly `food, part, state, preparation`. Preparation words repeat heavily: "tiefgefroren" 430 times, "roh" 328, "gekocht" 281. Commas are not reliable separators ("3,5 % Fett", "Aubergine roh").

**Likely quality problems (inference):**

- German dishes and sausages have no Romanian name (Schinkenmettwurst, Fleischkäse). Keep the German name and add a short description.
- "Quark" is not simply "brânză de vaci", and "Schmand" is not simply "smântână". Fat content decides.
- The English side is ambiguous: "stewed" stands for "gedünstet", "fried without fat (oven)" for "gebraten ohne Fett (Ofen)". Translate from both languages together.
- Adjectives must agree in gender and number (măr crud, carne crudă, mere crude), so gluing translated parts together gives wrong grammar.

**Quality checks:**

1. Fix a glossary for the 100 or so most common preparation, cut and fat terms before translating.
2. Check by script: same numbers and percentages, no empty names, no two Foods with one name, glossary terms used, comma-below letters only.
3. Compare with the CC0 Wikidata labels and review the differences.
4. Have a Romanian speaker read the glossary, every plain Food (raw fruit, vegetables, meat, milk, bread) and a random sample of about 200 others.
5. Keep a small corrections file that the build applies on top, so a rebuild does not lose fixes.

### 3. Search behaviour

`fold` in `domain/FoodSearch.kt` lowercases, decomposes the text (NFD) and removes combining marks.

| Need | Today |
|---|---|
| ă â î ș ț typed or not | Works: all fold to a, a, i, s, t |
| Old cedilla forms ş ţ | Works: same result as ș ț |
| Capitals Ă Ș Ț | Works |
| Words in any order, start of a word | Works |
| Plural, article (măr, mere, mărul) | **Missing.** Typing "măr" finds "mărul", not the reverse; "mere" never finds "măr" |

I ran a copy of the scoring over the present BLS names. Romanian words mostly find nothing (mărul, pui, lapte, pâine, smântână, orez, cartofi: 0) or the wrong thing:

| Typed | Matches | Why |
|---|---|---|
| ou | 1,744 | "ou" inside other words, mainly English ones |
| măr | 257 | Marzipan, Marmelade |
| vită | 59 | Vitamin |
| porc | 15 | "porcini" |
| mere | 8 | "war**mer E**ssig" (warm vinegar) once spaces are removed |

What to change:

- Add Romanian names to `SearchName`, and store generated forms per base noun: măr, mărul, mere, merele. Build-time data is safer than a stemmer in the app, because Romanian changes the stem (măr/mere, ou/ouă, roșie/roșii). (Inference)
- Whole-word and word-start matches already rank first, so "măr" would put "Măr crud" above Marzipan. The lowest rank, 400 (text anywhere, spaces ignored), exists for German compounds. Do not use it for Romanian names.
- `Food` and Entry store `nameDe` and `nameEn`. Showing Romanian names in the diary needs a third column and a database migration. If Romanian is only for typing, `bls.db` and `SearchName` are enough.
- `bls.db` is copied once to `bls-4.0.db`. A new version needs a new file name, or existing installs keep the old one.

### 4. Romanian dishes

Checked in `bls.db`. "Open data" is an Open Food Facts text search; the energy values are user-entered examples per 100 g, not verified.

| Dish | In BLS | Nearest BLS Food | Open data |
|---|---|---|---|
| Sarmale | No | X538212 Kohlroulade mit Hackfleischfüllung (not sour cabbage) | 5 hits, none seen for ready sarmale with pork |
| Mămăligă | Yes, as polenta | X9A2050 Polenta with rapeseed oil and salt; C526000 | 2 hits |
| Ciorbă de burtă | No | V551132 Kutteln gekocht, for cooking it yourself | [5941341048496](https://world.openfoodfacts.org/product/5941341048496), 79 kcal |
| Other ciorbă | No | X469033 Borschtsch; X469113 Serbian bean soup | 7 hits for "ciorbă" |
| Zacuscă | No | G898400 Ajvar, X518543 Ratatouille | 21 hits, e.g. 162 kcal |
| Telemea | No | M012200 Feta | 505 hits, e.g. 198 kcal |
| Mici | No | Y036122 Frikadellen | 39 hits, 245 to 309 kcal |
| Cozonac | No | D4A6100 Hefezopf mit Sultaninen | Not searched |
| Papanași | No | D7A6600 Quarkbällchen | Not searched |
| Urdă | No | M741600 Ricotta | Not searched |
| Ardei umpluți | Yes, close | X554113 Paprikaschoten mit Hackfleischfüllung in Tomatensauce | n/a |

Nearest Foods are my suggestions. Add "mămăligă" as a search word to polenta. Do not add "sarmale" to Kohlroulade without showing that it is a different dish.

## Part B: Supplements

### 5. Product databases

**Open Food Facts.** Its [search service](https://search.openfoodfacts.org/) lists 3,185 products in the dietary supplement category for Germany. In the first 100 results (not a random sample; many are protein bars and shakes) 67 had any nutrition data, 66 energy and 57 a serving quantity. The index showed no vitamin or mineral for any of them, but it may leave fields out, so I read eight products through the API the app uses:

| Product | Vitamins or minerals given | Problem |
|---|---|---|
| [Vitamaze D3+K2 drops](https://world.openfoodfacts.org/product/00001737) | None | Serving 0.05 g, no vitamin D, no energy |
| [Doppelherz Magnesium 400](https://world.openfoodfacts.org/product/4009932004731) | Magnesium only | 0.2 g for a "serving" of 100 g, B vitamins missing |
| [Floradix Kräuterblut](https://world.openfoodfacts.org/product/4004148057274) | None | No nutrition data at all |
| [Salus Vitamin-B-Komplex](https://world.openfoodfacts.org/product/4004148345395) | None | Macros only |
| [Rotbäckchen Eisen +](https://world.openfoodfacts.org/product/4004191016501) | Iron, vitamin C per 100 ml | No serving; 298 kJ but 0 kcal |
| [Mivolis Vitamin C powder](https://world.openfoodfacts.org/product/4058172694493) | None | Serving given, no energy |
| Creatine, [Sportness](https://world.openfoodfacts.org/product/4067796100471) and [vetain](https://world.openfoodfacts.org/product/4262420250007) | None | Serving given, no creatine amount |

Consequences for the app:

- `toFood` returns null without energy, so three of the eight would show as "not found".
- Three others would load with all vitamins and minerals Unknown. That is honest, but useless for tracking.
- The Doppelherz values look wrong for a tablet (inference). Always ask the person to compare with the label.
- Values are per 100 g, while [EU law](https://www.legislation.gov.uk/eudr/2002/46/annex/I) fixes the label units, and labels state amounts [per daily portion](https://www.legislation.gov.uk/eudr/2002/46/article/8).
- The text search first answered 503 with a "users with an account" page and worked later. The [documentation](https://openfoodfacts.github.io/openfoodfacts-server/api/) says 503 also signals global limits. The app already reports this as Busy.

**NIH DSLD.** The [API](https://dsldapi.od.nih.gov/) states CC0 and labels carry a barcode field, but I found no hit for "Doppelherz" or its barcode. NIH's page describing its scope refused access (403); search results describe it as labels sold in the USA. Not useful for German products.

**BVL (Germany).** The authority says there is [no public list of notified supplements](https://www.bvl.bund.de/DE/Arbeitsbereiche/01_Lebensmittel/04_AntragstellerUnternehmen/13_FAQ/FAQ_NEM/FAQ_NEM_node.html). I found no other open German or EU source with amounts and barcodes.

### 6. Upper levels for adults

UL values: [EFSA overview, version 11, August 2025](https://www.efsa.europa.eu/sites/default/files/2024-05/ul-summary-report.pdf). BfR: [maximum per daily portion of one supplement](https://www.bfr.bund.de/cm/343/hoechstmengenempfehlungen-des-bfr.pdf), from age 15. BfR says [no binding maximum exists](https://www.bfr.bund.de/presseinformation/hoechstmengen-fuer-vitamine-und-mineralstoffe-in-nahrungsergaenzungsmitteln-und-angereicherten-lebensmitteln/) at German or EU level.

| Nutrient | EFSA UL per day | What counts | BfR per product |
|---|---|---|---|
| Vitamin A | 3,000 µg RE | Only retinol and its esters, all sources | None added, or 200 µg (r) |
| Beta-carotene | No UL | Smokers should avoid supplements with it | 3.5 mg (r) |
| Vitamin D | 100 µg | All sources | 20 µg |
| Vitamin E | 300 mg ([kept in 2024](https://doi.org/10.2903/j.efsa.2024.8953)) | Alpha-tocopherol, all sources; not valid with blood thinners | 30 mg (r) |
| Vitamin K | No UL | | K1 80 µg, K2 25 µg |
| B1, B2, biotin, pantothenic acid | No UL | | No maximum |
| Nicotinamide | 900 mg | Separate from nicotinic acid | 160 mg |
| Nicotinic acid | 10 mg | Separate from nicotinamide | 4 mg |
| Vitamin B6 | 12 mg | All sources | 0.9 mg |
| Folic acid + 5-MTHF salts | 1,000 µg | **Added forms only**, not natural folate | 200 µg; 400 µg for women who may become pregnant and in early pregnancy |
| Vitamin B12 | No UL, no defined adverse effects | | 25 µg |
| Vitamin C | No UL | | 250 mg |
| Calcium | 2,500 mg | All sources | 500 mg |
| Magnesium | 250 mg | **Added forms only** (supplements, water, fortified) | 250 mg, split over the day |
| Iron | No UL; safe level 40 mg | All sources | 6 mg (r) |
| Zinc | 25 mg | All sources | 6.5 mg |
| Selenium | 255 µg | All sources | 40 µg |
| Iodine | 600 µg | All sources | 100 µg; 150 µg pregnant or breastfeeding ([2025](https://doi.org/10.17590/20260120-150527-0)) |
| Copper | 5 mg | All sources; not defined in pregnancy or breastfeeding | 1 mg |
| Manganese | No UL; safe level 8 mg | All sources | 0.5 mg (r) |
| Molybdenum | 0.6 mg | All sources | 80 µg |
| Fluoride | No adult UL; safe level 3.3 mg | All sources | None added (r) |
| Boron | 10 mg | All sources | 0.5 mg |
| Chromium (III) | No UL | | 60 µg |
| Potassium | No UL | | 500 mg |
| Phosphorus, sodium, chloride | No UL | | None added (sodium: except sports-type drinks) |
| DHA taken alone | No UL; [safe level 1 g](https://doi.org/10.2903/j.efsa.2026.9858) (2026) | Supplements and added DHA | n/a |

(r) = marked "in revision" by BfR.

- Exceeding a **safe level** does not by itself mean a risk, says EFSA. Word it more softly than a UL.
- "No UL" means too little data, not "harmless at any dose".
- A UL covers long-term daily intake. Compare it with an average over days, not one Day alone. (Inference)
- Selenium, boron and nicotinic acid have a UL but no BLS amount, so only the supplement part can be shown.
- **Conflict in the present app:** `References.kt` aims for 3,400 µg fluoride for men (EFSA 2017), above EFSA's 2025 safe level of 3,300 µg.
- Pregnancy, illness and medicines change these limits. The app should say so and not advise doses.

### 7. Unit traps

EU labels must use µg RE (A), µg (D), mg α-TE (E), mg NE (niacin) and µg folic acid ([Directive 2002/46/EC, Annex I](https://www.legislation.gov.uk/eudr/2002/46/annex/I), read in the UK archive copy). IU appears on imports or as an extra. IU factors below come from the [FDA conversion guide](https://www.fda.gov/media/129863/download).

| Label | Conversion | BLS position to fill |
|---|---|---|
| Vitamin D, IU | IU × 0.025 = µg | 15, plus 16 (D3) or 17 (D2) |
| Vitamin A, IU retinol | IU × 0.3 = µg | 10, 11 and 12 |
| Beta-carotene, µg | RE: ÷ 6 as in [EFSA's tables](https://www.efsa.europa.eu/sites/default/files/2017_09_DRVs_summary_report.pdf). The FDA uses RAE: ÷ 12 from food, ÷ 2 from supplements | 13 and 10. Not 12, so it stays out of the retinol UL |
| Vitamin E, IU | natural × 0.67, synthetic × 0.45 = mg | 18 and 19 |
| Folic acid, µg | × 1.7 = folate equivalent | 36 = label amount, 34 = × 1.7 |
| 5-MTHF, µg | × 1.7 below 400 µg a day, × 2 from 400 µg ([BfR](https://www.bfr.bund.de/cm/343/aktualisierung-2024-hoechstmengenvorschlaege-fuer-folsaeure-in-lebensmitteln-inklusive-nahrungsergaenzungsmitteln.pdf)) | 34; there is no own position |
| Niacin, mg NE | 1 mg niacin = 1 mg NE = 60 mg tryptophan (EFSA tables) | 30 and 29. Store the form, because the ULs differ 90-fold |
| B6, copper, manganese, fluoride, molybdenum | Labels use mg for B6, manganese and fluoride; **BLS uses µg** for all five | 32, 50, 51, 52, 54 |

Measured in `bls.db`: folate equivalent = folate + 1.7 × folic acid; niacin equivalent = niacin + tryptophan ÷ 60; vitamin E = alpha-tocopherol only; vitamin A RE = retinol + beta-carotene ÷ 6 + other carotenoids ÷ 12 (most Foods within 3 %).

More traps:

- "Magnesium citrate 1,000 mg" is the compound, not the magnesium. Ask for the elemental amount, usually the one with a % NRV beside it. (Inference)
- "2 capsules daily contain ..." is the amount for two. Ask "how many units is this for?"
- Only 27 BLS Foods contain folic acid, so the folic acid limit is almost entirely a supplement question.
- Position 29 alone cannot be tested against a niacin UL, since it includes tryptophan from protein.

### 8. What BLS has no Nutrient for

Checked against all 138 components.

| Has a position | No position |
|---|---|
| Chromium (53), iodine (49), molybdenum (54), fluoride (52), K1 (25) and K2 (26) | **Selenium**, boron, silicon |
| EPA (106), DHA (108), ALA (104) | **Choline**, creatine, caffeine, taurine, carnitine |
| 18 amino acids (119 to 136, two of them combined), so BCAA, lysine and arginine fit | Coenzyme Q10, lutein, lycopene, collagen, glucosamine, curcumin and plant extracts |
| Water-soluble fibre in total (78), polyols (60 to 63) | Probiotics (counted in CFU, not mass), melatonin, enzymes |

EFSA values that would make some of these useful: selenium [adequate intake 70 µg](https://www.efsa.europa.eu/sites/default/files/2017_09_DRVs_summary_report.pdf), choline 400 mg (same report), caffeine [up to 400 mg a day and 200 mg at once](https://www.efsa.europa.eu/en/topics/topic/caffeine) for healthy, non-pregnant adults. Foods would always show these as an Unknown amount, so a Day total would be misleading. Show "from supplements" only.

Suggested shape (inference): known Nutrients go into the 138 positions; everything else is a named amount with its own unit on the supplement, not summed with Food. `GLOSSARY.md` has no word for a supplement or a dose yet. A supplement is not a Food as defined there ("per 100 g or 100 ml"), so the terms should be agreed first.

## Not verified

- The two other Romanian entries in FAO's list, EuroFIR's country list, and EFSA's 2026 composition dashboard (503).
- Whether FoodEx2 17.2 adds other languages (12.0 does not).
- The licence of the Open Food Facts taxonomy files as such, and who holds AGROVOC's Romanian labels.
- NIH's own statement on DSLD's scope.
- Romanian grammar examples and nearest dishes are my own knowledge, not from a source.
