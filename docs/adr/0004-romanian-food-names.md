# 4. Romanian food names come from Wikidata only

The food table has German and English names. Machine translation was rejected, because a wrong name leads to logging the wrong food. Open Food Facts was rejected because its licence would apply to the bundled names.

`tools/build_names_ro.py` starts from a hand-written list and keeps only names that Wikidata (CC0) confirms.

**Consequences**

- 1,310 of 7,140 foods have a Romanian name. The others show the English one.
- Everybody can add their own search names to any food.
