"""Checks for out/warsh_layout.db (scripts/build_warsh_layout.py, KFGQPC official files)."""
import sqlite3
import unittest
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "out"
DB = OUT / "warsh_layout.db"


@unittest.skipUnless(DB.exists(), "run scripts/build_warsh_layout.py first")
class WarshLayoutTests(unittest.TestCase):
    def setUp(self):
        self.con = sqlite3.connect(DB)

    def tearDown(self):
        self.con.close()

    def one(self, sql, *args):
        return self.con.execute(sql, args).fetchone()[0]

    def test_madani_count(self):
        self.assertEqual(self.one("SELECT COUNT(*) FROM surahs"), 114)
        self.assertEqual(self.one("SELECT SUM(verses_count) FROM surahs"), 6214)
        self.assertEqual(self.one("SELECT COUNT(*) FROM (SELECT DISTINCT surah, ayah FROM words)"), 6214)
        self.assertEqual(self.one("SELECT COUNT(*) FROM words WHERE char_type = 'end'"), 6214)
        counts = dict(self.con.execute("SELECT number, verses_count FROM surahs"))
        self.assertEqual((counts[1], counts[2], counts[18], counts[67], counts[112]), (7, 285, 105, 31, 4))

    def test_every_ayah_has_one_marker_and_numbered_words(self):
        for surah, verses in self.con.execute("SELECT number, verses_count FROM surahs"):
            ayat = [a for (a,) in self.con.execute(
                "SELECT DISTINCT ayah FROM words WHERE surah = ? ORDER BY ayah", (surah,))]
            self.assertEqual(ayat, list(range(1, verses + 1)), f"surah {surah}")
        bad = self.con.execute("""SELECT surah, ayah FROM words WHERE char_type = 'word'
                                  GROUP BY surah, ayah HAVING MAX(word_index) != COUNT(*)""").fetchall()
        self.assertEqual(bad, [])

    def test_pages_and_lines(self):
        self.assertEqual(self.one("SELECT COUNT(DISTINCT page) FROM words"), 604)
        self.assertEqual(self.one("SELECT MIN(line) FROM words"), 1)
        self.assertEqual(self.one("SELECT MAX(line) FROM words"), 15)
        self.assertEqual(self.one("SELECT MAX(line) FROM words WHERE page <= 2"), 8)
        # Every line of every page is either words or a surah/basmalah glyph.
        for page in (3, 50, 300, 604):
            lines = {l for (l,) in self.con.execute("SELECT line FROM words WHERE page = ? UNION "
                                                    "SELECT line FROM line_glyphs WHERE page = ?", (page, page))}
            self.assertEqual(lines, set(range(1, 16)), f"page {page}")

    def test_mushaf_order(self):
        rows = self.con.execute("SELECT surah, ayah FROM words ORDER BY page, line, position").fetchall()
        self.assertEqual(rows, sorted(rows))

    def test_fonts(self):
        self.assertEqual(self.one("SELECT COUNT(*) FROM page_fonts"), 604)
        self.assertEqual(self.one("SELECT COUNT(DISTINCT font_file) FROM page_fonts"), 50)
        for (font,) in self.con.execute("SELECT DISTINCT font_file FROM page_fonts UNION SELECT DISTINCT font_file FROM line_glyphs"):
            self.assertTrue((OUT / "fonts" / font).exists(), font)

    def test_headers_and_juz(self):
        self.assertEqual(self.one("SELECT COUNT(*) FROM line_glyphs WHERE kind = 'surah'"), 114)
        # Every surah but at-Tawbah opens with a basmalah line (al-Fatiha's is not an ayah in Warsh).
        self.assertEqual(self.one("SELECT COUNT(*) FROM line_glyphs WHERE kind = 'basmalah'"), 113)
        self.assertEqual(self.one("SELECT COUNT(*) FROM juz"), 30)
        self.assertEqual(self.one("SELECT COUNT(*) FROM rub"), 240)
        starts = [p for (p,) in self.con.execute("SELECT start_page FROM juz ORDER BY number")]
        self.assertEqual(starts, sorted(starts))

    def test_known_words(self):
        first = [t for (t,) in self.con.execute(
            "SELECT text_uthmani FROM words WHERE surah = 1 AND ayah = 1 AND char_type = 'word' ORDER BY word_index")]
        self.assertEqual(len(first), 4)
        self.assertTrue(first[0].endswith("حَمْدُ"))


if __name__ == "__main__":
    unittest.main()
