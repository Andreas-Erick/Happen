"""Builds app/src/main/assets/names_ro.tsv from names_ro_source.txt.

Shown names must exist on Wikidata as a Romanian label or alias; unknown ones are dropped, never invented.
Usage: python tools/build_names_ro.py [--offline]   (--offline trusts tools/names_ro_checked.txt)
"""
import concurrent.futures
import json
import pathlib
import re
import sqlite3
import sys
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).parent
ASSETS = HERE.parent / "app/src/main/assets"
CHECKED = HERE / "names_ro_checked.txt"

# Words that only say how a food was prepared. Any other word means a different food: "Reis Mehl" is not rice.
STATE = set("""roh gekocht gebacken gebraten gegrillt gedünstet gedämpft druckgedämpft geschmort pochiert blanchiert
frittiert tiefgefroren getrocknet geröstet gemahlen geraspelt gesalzen ungesalzen gesüßt ungesüßt gezuckert frisch
konserve abgetropft ohne mit fett salz und haut pfanne ofen sauce mind höchstens max i tr pasteurisiert
ultrahocherhitzt sterilisiert laktosefrei ganz ganzes korn geschält ungeschält rot grün gelb weiß schwarz trocken
süß lieblich halbtrocken herb brut extra poliert unpoliert parboiled natur entrahmt fettarm teilentrahmt vollfett
gesäuert mild wasser zubereitet getränk stark schwach entölt aus entrahmter milch gehackt reif unreif in salzlake
c pepo instant alkoholfrei eigener brühe gar fettfrei""".split())


def lines():
    for line in (HERE / "names_ro_source.txt").read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            german, romanian = line.split("=")
            shown, *more = romanian.split("|")
            shown, _, label = shown.partition("<")
            heads = [german] if ", " in german else german.split(",")
            yield heads, shown, label or shown, [m for m in more if m != shown]


def ask(part):
    spelled = {v: n for n in part for v in (n, n[0].upper() + n[1:])}
    values = " ".join(f'"{v}"@ro' for v in spelled)
    query = ("SELECT ?l ?en WHERE { VALUES ?l { %s } { ?i rdfs:label ?l } UNION { ?i skos:altLabel ?l } "
             "OPTIONAL { ?i rdfs:label ?en FILTER(lang(?en)='en') } }" % values)
    request = urllib.request.Request(
        "https://query.wikidata.org/sparql", urllib.parse.urlencode({"query": query}).encode(),
        {"User-Agent": "Happen/1.0", "Accept": "application/sparql-results+json"})
    for attempt in (1, 2):
        try:
            rows = json.load(urllib.request.urlopen(request, timeout=20))["results"]["bindings"]
            return {spelled[r["l"]["value"]]: r.get("en", {}).get("value", "") for r in reversed(rows)}
        except OSError:
            if attempt == 2:
                raise


def on_wikidata(names):
    names = sorted(names)
    found = {}
    with concurrent.futures.ThreadPoolExecutor(3) as pool:
        for part in pool.map(ask, [names[i:i + 50] for i in range(0, len(names), 50)]):
            found.update(part)
    return found


def main():
    table = list(lines())
    if "--offline" not in sys.argv:
        found = on_wikidata({label for _, _, label, _ in table})
        CHECKED.write_text("".join(f"{k}\t{v}\n" for k, v in sorted(found.items())), encoding="utf-8")
    checked = {l.split("\t")[0] for l in CHECKED.read_text(encoding="utf-8").splitlines()}
    dropped = [shown for _, shown, label, _ in table if label not in checked]
    heads = {g: (shown, more) for german, shown, label, more in table if label in checked for g in german}
    database = sqlite3.connect(f"file:{(ASSETS / 'bls.db').as_posix()}?mode=ro", uri=True)
    out, used = [], set()
    for code, de in database.execute("SELECT code, de FROM food ORDER BY code"):
        for head in sorted((h for h in heads if de.startswith(h.rstrip("*"))), key=len, reverse=True):
            rest = de[len(head.rstrip("*")):]
            if rest[:1].isalpha() or rest[:1] == "-":
                continue
            rest = re.sub(r"^/[^ ,]+", "", rest)  # "Karotte/Möhre": a second name for the same food
            if head.endswith("*") or all(w in STATE for w in re.findall(r"[^\W\d_]+", rest.lower())):
                shown, more = heads[head]
                out.append("\t".join([code, shown[0].upper() + shown[1:], *more]))
                used.add(head)
            break
    (ASSETS / "names_ro.tsv").write_text("\n".join(out) + "\n", encoding="utf-8", newline="\n")
    print(len(out), "foods named; dropped:", ", ".join(dropped))
    print("no food:", ", ".join(h for h in heads if h not in used))


main()
