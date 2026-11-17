"""Sanity checks for out/warsh_text.db. Run after build_warsh_text.py:

    /usr/bin/python3 -m unittest discover -s tests
"""
import re
import sqlite3
import unittest
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "out"
DB = OUT / "warsh_text.db"
HAFS_DB = OUT / "hafs_layout.db"
ARABIC_INDIC = str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789")


@unittest.skipUnless(DB.exists(), "run scripts/build_warsh_text.py first")
class WarshTextTests(unittest.TestCase):
    def setUp(self):
        self.con = sqlite3.connect(DB)

    def tearDown(self):
        self.con.close()

    def test_114_surahs_and_6214_ayat(self):
        self.assertEqual(self.con.execute("SELECT COUNT(*) FROM surahs").fetchone()[0], 114)
        self.assertEqual(self.con.execute("SELECT COUNT(*) FROM ayahs").fetchone()[0], 6214)
        self.assertEqual(self.con.execute("SELECT SUM(verses_count) FROM surahs").fetchone()[0], 6214)

    def test_ayahs_are_contiguous_per_surah(self):
        for number, count in self.con.execute("SELECT number, verses_count FROM surahs"):
            ayat = [a for (a,) in self.con.execute(
                "SELECT ayah FROM ayahs WHERE surah = ? ORDER BY ayah", (number,))]
            self.assertEqual(ayat, list(range(1, count + 1)), f"surah {number}")

    def test_known_madani_counts(self):
        counts = dict(self.con.execute("SELECT number, verses_count FROM surahs"))
        # Madani (Warsh) vs Kufan (Hafs): al-Fatiha 7 (basmalah not counted, 1:7 split),
        # al-Baqarah 285, al-Kahf 105, al-Ikhlas 4.
        self.assertEqual((counts[1], counts[2], counts[18], counts[112]), (7, 285, 105, 4))

    def test_pages_and_lines(self):
        rows = self.con.execute(
            "SELECT page, page_end, line_start, line_end FROM ayahs ORDER BY surah, ayah").fetchall()
        pages = [r[0] for r in rows]
        self.assertEqual((min(pages), max(pages)), (1, 604))
        self.assertEqual(pages, sorted(pages))
        self.assertEqual(len(set(pages) | {r[1] for r in rows}), 604)
        for page, page_end, ls, le in rows:
            self.assertTrue(1 <= ls <= 15 and 1 <= le <= 15)
            self.assertIn(page_end - page, (0, 1))
            if page_end == page:
                self.assertLessEqual(ls, le)

    def test_text_sanity(self):
        for surah, ayah, text in self.con.execute("SELECT surah, ayah, text FROM ayahs"):
            self.assertTrue(text, f"{surah}:{ayah} empty")
            # Every ayah ends with its own number in Arabic-Indic digits.
            number = re.search(r"([٠-٩]+)\s*$", text)
            self.assertIsNotNone(number, f"{surah}:{ayah} has no ayah number")
            self.assertEqual(int(number.group(1).translate(ARABIC_INDIC)), ayah, f"{surah}:{ayah}")
            self.assertIsNone(re.search(r"[A-Za-z]", text), f"{surah}:{ayah} has Latin text")

    def test_every_word_is_shaped_with_positioned_marks(self):
        if self.con.execute("SELECT COUNT(*) FROM shaped").fetchone()[0] == 0:
            self.skipTest("built without hb-shape")
        words = sum(len([w for w in t.split(" ") if w]) for (t,) in self.con.execute("SELECT text FROM ayahs"))
        self.assertEqual(self.con.execute("SELECT COUNT(*) FROM shaped").fetchone()[0], words)
        glyphs = self.con.execute(
            "SELECT glyphs FROM shaped WHERE surah = 1 AND ayah = 1 AND word_index = 1").fetchone()[0]
        # al-hamdu: its harakat must carry vertical offsets (that is what CoreText loses).
        offsets = [int(g.split(":")[2]) for g in glyphs.split(",")]
        self.assertTrue(any(dy > 500 for dy in offsets), glyphs)
        self.assertEqual(self.con.execute("SELECT value FROM meta WHERE key = 'units_per_em'").fetchone()[0], "2048")

    @unittest.skipUnless(HAFS_DB.exists(), "needs hafs_layout.db for the comparison")
    def test_differences_from_hafs(self):
        warsh = dict(self.con.execute("SELECT number, verses_count FROM surahs"))
        hafs = dict(sqlite3.connect(HAFS_DB).execute("SELECT number, verses_count FROM surahs"))
        differing = {n for n in warsh if warsh[n] != hafs[n]}
        self.assertEqual(sum(hafs.values()) - sum(warsh.values()), 22)
        self.assertEqual(len(differing), 50)


if __name__ == "__main__":
    unittest.main()
