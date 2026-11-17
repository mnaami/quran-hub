"""Sanity checks for out/hafs_layout.db. Run after build_hafs_layout.py:

    /usr/bin/python3 -m unittest discover -s tests

The full-mushaf checks run only when all 604 pages were built.
"""
import sqlite3
import unittest
from pathlib import Path

DB = Path(__file__).resolve().parent.parent / "out" / "hafs_layout.db"


@unittest.skipUnless(DB.exists(), "run scripts/build_hafs_layout.py first")
class HafsLayoutTests(unittest.TestCase):
    def setUp(self):
        self.con = sqlite3.connect(DB)
        self.pages = [p for (p,) in self.con.execute("SELECT page FROM pages ORDER BY page")]

    def tearDown(self):
        self.con.close()

    def test_page1_is_fatiha_with_7_ayat(self):
        rows = self.con.execute(
            "SELECT DISTINCT surah, ayah FROM words WHERE page = 1 ORDER BY surah, ayah").fetchall()
        self.assertEqual(rows, [(1, a) for a in range(1, 8)])
        ends = self.con.execute(
            "SELECT COUNT(*) FROM words WHERE page = 1 AND char_type = 'end'").fetchone()[0]
        self.assertEqual(ends, 7)

    def test_lines_are_sane(self):
        for page in self.pages:
            lines = self.con.execute(
                "SELECT line, COUNT(*), MAX(position) FROM words WHERE page = ? GROUP BY line",
                (page,)).fetchall()
            self.assertTrue(lines, f"page {page} has no words")
            for line, count, max_pos in lines:
                self.assertTrue(1 <= line <= 15, f"page {page} line {line}")
                self.assertTrue(1 <= count <= 25, f"page {page} line {line}: {count} words")
                self.assertEqual(count, max_pos, f"page {page} line {line}: gaps in positions")

    def test_glyphs_present(self):
        missing = self.con.execute(
            "SELECT COUNT(*) FROM words WHERE glyph_code IS NULL OR glyph_code = ''").fetchone()[0]
        self.assertEqual(missing, 0)

    def test_surahs_table(self):
        rows = self.con.execute(
            "SELECT number, name_arabic, name_simple, translated_name_en, revelation_place, verses_count "
            "FROM surahs ORDER BY number").fetchall()
        self.assertEqual(len(rows), 114)
        self.assertEqual([r[0] for r in rows], list(range(1, 115)))
        self.assertEqual(sum(r[5] for r in rows), 6236)
        for number, arabic, simple, english, place, _ in rows:
            self.assertTrue(arabic and simple and english, f"surah {number}")
            self.assertIn(place, ("makkah", "madinah"), f"surah {number}")


@unittest.skipUnless(DB.exists(), "run scripts/build_hafs_layout.py first")
class FullMushafTests(unittest.TestCase):
    def setUp(self):
        self.con = sqlite3.connect(DB)
        if self.con.execute("SELECT COUNT(*) FROM pages").fetchone()[0] != 604:
            self.skipTest("built a subset of pages; run with --pages 1-604")

    def tearDown(self):
        self.con.close()

    def test_604_pages(self):
        pages = [p for (p,) in self.con.execute("SELECT page FROM pages ORDER BY page")]
        self.assertEqual(pages, list(range(1, 605)))

    def test_15_lines_per_page(self):
        # Lines without words are surah headers or basmalah lines; the rest must
        # account for all 15 rows. Pages 1 and 2 are the short opening pages.
        surah_starts = dict(self.con.execute(
            "SELECT page, COUNT(*) FROM words WHERE ayah = 1 AND word_index = 1 GROUP BY page"))
        for page in range(3, 605):
            lines = {l for (l,) in self.con.execute(
                "SELECT DISTINCT line FROM words WHERE page = ?", (page,))}
            self.assertTrue(lines <= set(range(1, 16)), f"page {page}")
            empty = 15 - len(lines)
            # Each surah start (here or at the top of the next page) adds at most 2 empty lines.
            budget = 2 * (surah_starts.get(page, 0) + surah_starts.get(page + 1, 0))
            self.assertLessEqual(empty, budget, f"page {page}: {empty} empty lines")

    def test_total_ayat_6236(self):
        n = self.con.execute("SELECT COUNT(*) FROM (SELECT DISTINCT surah, ayah FROM words)").fetchone()[0]
        self.assertEqual(n, 6236)
        ends = self.con.execute("SELECT COUNT(*) FROM words WHERE char_type = 'end'").fetchone()[0]
        self.assertEqual(ends, 6236)

    def test_surah_start_pages(self):
        starts = [p for (p,) in self.con.execute("SELECT start_page FROM surahs ORDER BY number")]
        self.assertEqual(len(starts), 114)
        self.assertTrue(all(p is not None and 1 <= p <= 604 for p in starts), starts)
        self.assertEqual(starts, sorted(starts))
        self.assertEqual((starts[0], starts[1], starts[-1]), (1, 2, 604))

    def test_juz_table(self):
        rows = self.con.execute("SELECT number, start_page, start_surah, start_ayah FROM juz ORDER BY number").fetchall()
        self.assertEqual([r[0] for r in rows], list(range(1, 31)))
        self.assertEqual(rows[0][1:], (1, 1, 1))
        self.assertEqual(rows[1][2:], (2, 142))  # Juz 2 starts at al-Baqarah 142
        pages = [r[1] for r in rows]
        self.assertEqual(pages, sorted(pages))

    def test_rub_table(self):
        rows = self.con.execute("SELECT number, start_page FROM rub ORDER BY number").fetchall()
        self.assertEqual([r[0] for r in rows], list(range(1, 241)))
        pages = [r[1] for r in rows]
        self.assertEqual(pages, sorted(pages))
        rub = lambda n: self.con.execute(
            "SELECT start_page, start_surah, start_ayah FROM rub WHERE number = ?", (n,)).fetchone()
        self.assertEqual(rub(2), (5, 2, 26))   # first quarter mark, al-Baqarah 26
        self.assertEqual(rub(5), (11, 2, 75))  # hizb 2 starts at al-Baqarah 75


if __name__ == "__main__":
    unittest.main()
