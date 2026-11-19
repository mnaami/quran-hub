"""Normalisation vectors (shared with the apps) and the search index in out/*.db."""
import json
import sqlite3
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "scripts"))
from arabic_normalize import normalize, search_key  # noqa: E402

CLITICS = ["", "و", "ف", "ب", "ل", "ك", "وب", "ول", "وك", "فب", "فل", "فك"]


def terms(text: str) -> list[str]:
    """As the apps: a standalone يا joins the next word (يا أيها -> يأيها)."""
    out, vocative = [], False
    for w in search_key(text).split():
        if vocative:
            out.append("ي" + w)
            vocative = False
        elif w == "ي":
            vocative = True
        else:
            out.append(w)
    return out + (["ي"] if vocative else [])


def fts_query(text: str) -> str:
    """Same query shape as the apps: every term must match, as a prefix, with optional clitics."""
    return " ".join("(" + " OR ".join(f"{c}{t}*" for c in CLITICS) + ")" for t in terms(text))


class NormalizeTests(unittest.TestCase):
    def test_vectors(self):
        for v in json.loads((ROOT / "tests" / "normalize_vectors.json").read_text()):
            self.assertEqual(normalize(v["input"]), v["expected"], v["input"])
            self.assertEqual(search_key(v["input"]), v["key"], v["input"])


class SearchIndexTests(unittest.TestCase):
    def search(self, db, text):
        con = sqlite3.connect(ROOT / "out" / db)
        rows = con.execute("SELECT a.surah, a.ayah FROM search_fts f JOIN search_ayahs a ON a.id = f.rowid "
                           "WHERE search_fts MATCH ? ORDER BY a.id", (fts_query(text),)).fetchall()
        con.close()
        return rows

    @unittest.skipUnless((ROOT / "out" / "hafs_layout.db").exists(), "build first")
    def test_hafs(self):
        con = sqlite3.connect(ROOT / "out" / "hafs_layout.db")
        self.assertEqual(con.execute("SELECT COUNT(*) FROM search_ayahs").fetchone()[0], 6236)
        self.assertEqual(con.execute("SELECT page FROM search_ayahs WHERE surah = 2 AND ayah = 255").fetchone()[0], 42)
        self.assertIn((2, 255), self.search("hafs_layout.db", "الله لا اله الا هو الحي القيوم"))
        self.assertIn((1, 2), self.search("hafs_layout.db", "الحمد لله رب العالمين"))  # everyday spelling
        self.assertIn((112, 1), self.search("hafs_layout.db", "قل هو الله احد"))
        hits = self.search("hafs_layout.db", "الذين")  # also والذين, فالذين ...
        self.assertGreater(len(hits), 800)
        self.check_spellings("hafs_layout.db")
        self.check_alt_aligned("hafs_layout.db")

    @unittest.skipUnless((ROOT / "out" / "warsh_layout.db").exists(), "build first")
    def test_warsh(self):
        con = sqlite3.connect(ROOT / "out" / "warsh_layout.db")
        self.assertEqual(con.execute("SELECT COUNT(*) FROM search_ayahs").fetchone()[0], 6214)
        self.assertIn((1, 1), self.search("warsh_layout.db", "الحمد لله رب العالمين"))
        self.assertIn((112, 1), self.search("warsh_layout.db", "قل هو الله احد"))
        self.check_spellings("warsh_layout.db")
        self.check_alt_aligned("warsh_layout.db")

    # Everyday (imla'i) spelling -> an ayah where the mushaf spells it the Uthmani way.
    SPELLINGS = [
        ("يقيمون الصلاة", (2, 3)), ("الصلوة", (2, 3)), ("وآتوا الزكاة", (2, 43)), ("الحياة الدنيا", (2, 85)),
        ("السماوات والأرض", (2, 164)), ("إبراهيم", (2, 124)), ("ذلك الكتاب", (2, 2)),
        ("يا أيها الذين آمنوا", (2, 104)), ("يأيها الذين ءامنوا", (2, 104)), ("الربا", (2, 275)),
        ("كمشكاة", (24, 35)), ("النبيين", (2, 61)), ("هذا", (2, 25)), ("أولئك", (2, 5)),
    ]

    def check_spellings(self, db):
        for text, ref in self.SPELLINGS:
            hits = self.search(db, text)
            if db.startswith("hafs"):
                self.assertIn(ref, hits, f"{db}: {text}")
            else:  # Warsh numbers some ayat differently; the surah is enough here
                self.assertIn(ref[0], {s for s, _ in hits}, f"{db}: {text}")

    def check_alt_aligned(self, db):
        con = sqlite3.connect(ROOT / "out" / db)
        for text, alt in con.execute("SELECT text, alt FROM search_ayahs"):
            self.assertEqual(len(text.split(" ")), len(alt.split(" ")), text)


if __name__ == "__main__":
    unittest.main()
