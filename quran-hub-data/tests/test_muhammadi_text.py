"""Text pages of the Muhammadi mushaf: the sign mapping always, the built database when it exists."""
import json
import os
import sqlite3
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "scripts"))
import build_muhammadi_text as t  # noqa: E402

DB = ROOT / "out" / "muhammadi" / "muhammadi_text_layout.db"
WARSH = Path(os.environ.get("WARSH_LAYOUT_DB", ROOT / "out" / "warsh_layout.db"))


class GlyphText(unittest.TestCase):
    def test_tanwin_forms_are_swapped(self):
        self.assertEqual(t.glyph_text("هُديٗ"), "هُدي\u064b")
        self.assertEqual(t.glyph_text("خَبِيراً"), "خَبِيرا\u0657")

    def test_wasl_alefs(self):
        self.assertEqual(t.glyph_text("اِ۬للَّهِ"), "\u06f1للَّهِ")
        self.assertEqual(t.glyph_text("اُ۪هْدِنَا"), "\u06f5هْدِنَا")

    def test_lam_with_small_alef(self):
        self.assertEqual(t.glyph_text("أُوْلَٰٓئِكَ"), "\u0671\u064fوْ\ufbec\u200dكَ")
        self.assertEqual(t.glyph_text("إِلَٰهَ"), "إِ\ufb7c\u064e\u200dهَ")  # the fatha right after its letter
        self.assertEqual(t.glyph_text("ثَلَٰثَ"), "ثَ\u200d\ufb7d\u064e\u200dثَ")

    def test_small_alef_stands_beside_its_letter(self):
        self.assertEqual(t.glyph_text("ذَٰلِكَ"), "ذَ\u061bلِكَ")
        self.assertEqual(t.glyph_text("هَٰذَا"), "هَـ\u0670ذَا")
        self.assertEqual(t.glyph_text("كٰ۪فِرِينَ"), "ك\u06edـ\u0670فِرِينَ")
        self.assertEqual(t.glyph_text("عَلَىٰ"), "عَلَىٰ")  # on its own yeh: unchanged

    def test_lam_alef_marks_change_places(self):
        self.assertEqual(t.glyph_text("لَا"), "لا\u064e")
        self.assertEqual(t.glyph_text("لَأٓيَةٗ"), "ءَلا\u064eيَة\u064b")

    def test_signs(self):
        self.assertEqual(t.glyph_text("۞"), "\u061f")
        self.assertEqual(t.glyph_text("بِهِۦ"), "بِهِ\u200c\u0681")

    def test_title_rows(self):
        rows = t.page_rows({5: [(0, 0), (3, 0)]}, {5: [(2.5, 8)], })
        self.assertEqual(rows[5], [("text", 0), ("surah", 8), ("basmalah", 8), ("text", 3)])
        self.assertEqual(t.page_rows({5: [(0, 0)]}, {5: [(15, 9)]})[5], [("text", 0), None, ("surah", 9)])


@unittest.skipUnless(DB.exists(), "build_muhammadi_text.py has not run")
class Database(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.con = sqlite3.connect(f"file:{DB}?mode=ro", uri=True)

    def rows(self, sql, *args):
        return self.con.execute(sql, args).fetchall()

    def test_638_pages_of_at_most_15_rows(self):
        self.assertEqual(self.rows("SELECT COUNT(*), MIN(page), MAX(page) FROM pages"), [(638, 1, 638)])
        self.assertEqual(self.rows("SELECT MAX(line) FROM words"), [(15,)])
        filled = self.rows("SELECT page, COUNT(*), MAX(line) FROM (SELECT DISTINCT page, line FROM words UNION "
                           "SELECT page, line FROM line_glyphs) GROUP BY page")
        short = {p for p, n, _ in filled if n < 15 and p > 2}
        self.assertEqual(short, {186} | set(range(630, 639)))  # 186: at-Tawbah's title has no basmalah
        self.assertEqual(sum(map(len, json.loads(t.LINES.read_text())["pages"].values())),
                         self.rows("SELECT COUNT(*) FROM (SELECT DISTINCT page, line FROM words)")[0][0])

    def test_6214_ayahs_each_with_one_number(self):
        ends = self.rows("SELECT surah, ayah, glyph_code FROM words WHERE char_type = 'end' ORDER BY page, line, position")
        self.assertEqual(len(ends), 6214)
        self.assertEqual([e[:2] for e in ends], sorted({e[:2] for e in ends}))
        self.assertTrue(all(g == f"\ufd3f{a}\ufd3e" for _, a, g in ends))
        self.assertEqual(ends[-1][:2], (114, 6))
        self.assertEqual([len(self.rows("SELECT 1 FROM line_glyphs WHERE kind = ?", k)) for k in ("surah", "basmalah")], [114, 113])

    def test_words_are_numbered_in_order(self):
        last = {}
        for s, a, i in self.rows("SELECT surah, ayah, word_index FROM words WHERE char_type = 'word' ORDER BY page, line, position"):
            self.assertEqual(i, last.get((s, a), 0) + 1, (s, a))
            last[s, a] = i

    def test_ayahs_start_on_the_page_the_index_says(self):
        pages = {(s, a): p for s, a, p in self.rows("SELECT surah, ayah, page FROM search_ayahs")}
        for s, a, p in self.rows("SELECT surah, ayah, MIN(page) FROM words GROUP BY surah, ayah"):
            self.assertEqual(pages[s, a], p, (s, a))

    @unittest.skipUnless(WARSH.exists(), "needs warsh_layout.db")
    def test_every_word_once_and_in_order(self):
        """The whole text, word for word, is the KFGQPC text (hizb signs compared on their own)."""
        sql = ("SELECT surah, ayah, text_uthmani FROM words WHERE char_type != 'end' AND text_uthmani != '۞' "
               "ORDER BY page, line, position")
        warsh = sqlite3.connect(f"file:{WARSH}?mode=ro", uri=True)
        self.assertEqual(self.rows(sql), warsh.execute(sql).fetchall())
        hizb = "SELECT surah, ayah FROM words WHERE text_uthmani = '۞'"
        ours, theirs = set(self.rows(hizb)), set(warsh.execute(hizb))
        self.assertEqual(theirs - ours, set(t.MOVED_HIZB))
        self.assertEqual(ours - theirs, set(t.MOVED_HIZB.values()) | {(s, 1) for s in t.HIZB_AT_SURAH})


if __name__ == "__main__":
    unittest.main()
