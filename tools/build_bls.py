"""Build app/src/main/assets/bls.db from the official BLS 4.0 workbooks.

Usage: python build_bls.py <folder with the BLS xlsx files> <output.db>
Needs openpyxl. Data: Max Rubner-Institut (2025), BLS 4.0, CC BY 4.0, DOI 10.25826/Data20251217-134202-0
Amounts are little-endian float32 per 100 g in component order. NaN means the source gives no amount.
Traces and values below the detection or quantification limit are stored as 0.
"""
import math, os, sqlite3, struct, sys, unicodedata
import openpyxl

BELOW_LIMIT = {"TR", "<LOD", "<LOQ", "<LOD or <LOQ"}

def amount(cell):
    if cell is None: return math.nan
    if isinstance(cell, (int, float)): return float(cell)
    text = cell.strip()
    if text in BELOW_LIMIT: return 0.0
    if text in ("-", ""): return math.nan
    return float(text.replace(",", "."))

def fold(text):
    text = text.lower().replace("ß", "ss")
    return "".join(c for c in unicodedata.normalize("NFD", text) if not unicodedata.combining(c))

def main(src, out):
    comp = openpyxl.load_workbook(os.path.join(src, "BLS_4_0_Components_DE_EN.xlsx"), read_only=True).worksheets[0]
    comps = [[str(x or "").strip().replace("\u2011", "-") for x in r[1:7]] for r in comp.iter_rows(min_row=2, values_only=True) if r[1]]
    rows = openpyxl.load_workbook(os.path.join(src, "BLS_4_0_Daten_2025_DE.xlsx"), read_only=True).worksheets[0].iter_rows(values_only=True)
    column = {str(h).split()[0]: i for i, h in enumerate(next(rows)) if i >= 3 and (i - 3) % 3 == 0}
    if os.path.exists(out): os.remove(out)
    db = sqlite3.connect(out)
    db.execute("CREATE TABLE component(pos INTEGER PRIMARY KEY, code TEXT, de TEXT, en TEXT, unit TEXT, group_de TEXT, group_en TEXT)")
    db.execute("CREATE TABLE food(code TEXT PRIMARY KEY, de TEXT NOT NULL, en TEXT NOT NULL, search TEXT NOT NULL, amounts BLOB NOT NULL) WITHOUT ROWID")
    db.executemany("INSERT INTO component VALUES(?,?,?,?,?,?,?)", [(i, *c) for i, c in enumerate(comps)])
    n = 0
    for r in rows:
        if not r[0]: continue
        values = [amount(r[column[c[0]]]) for c in comps]
        db.execute("INSERT INTO food VALUES(?,?,?,?,?)", (r[0], r[1], r[2], fold(f"{r[1]} | {r[2]}"), struct.pack(f"<{len(values)}f", *values)))
        n += 1
    db.commit(); db.execute("VACUUM"); db.close()
    print(n, "foods,", len(comps), "components,", os.path.getsize(out), "bytes")

main(sys.argv[1], sys.argv[2])
