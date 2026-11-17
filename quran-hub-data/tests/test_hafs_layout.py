"""Sanity checks for out/hafs_layout.db. Run after build_hafs_layout.py:

    python3 -m unittest discover -s tests
"""
import sqlite3
import unittest
from pathlib import Path

DB = Path(__file__).resolve().parent.parent / "out" / "hafs_layout.db"


@unittest.skipUnless(DB.exists(), "run scripts/build_hafs_layout.py first")
class HafsLayoutTests(unittest.TestCase):
    def setUp(self):
        self.con = sqlite3.connect(DB)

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
        for (page,) in self.con.execute("SELECT page FROM pages"):
            lines = self.con.execute(
                "SELECT line, COUNT(*), MAX(position) FROM words WHERE page = ? GROUP BY line",
                (page,)).fetchall()
            self.assertTrue(lines, f"page {page} has no words")
            for line, count, max_pos in lines:
                self.assertTrue(1 <= line <= 15, f"page {page} line {line}")
                self.assertTrue(1 <= count <= 25, f"page {page} line {line}: {count} words")
                self.assertEqual(count, max_pos, f"page {page} line {line}: gaps in positions")
            if page > 2:
                # Regular pages use all 15 lines (some may be surah headers with no words).
                self.assertGreaterEqual(len(lines), 12, f"page {page}")

    def test_glyphs_present(self):
        missing = self.con.execute(
            "SELECT COUNT(*) FROM words WHERE glyph_code IS NULL OR glyph_code = ''").fetchone()[0]
        self.assertEqual(missing, 0)


if __name__ == "__main__":
    unittest.main()
