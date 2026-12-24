"""Parsing and page mapping of the Muhammadi page-image edition, on a tiny made-up mushaf."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "scripts"))
from build_muhammadi import End, REGULAR, SPECIAL, even, grid_for, header_lines, parse_ends, segments  # noqa: E402

# Four lines a page: centres at 0.125, 0.375, 0.625, 0.875.
GRID = even(0.125, 0.25, ((0.0, 1.0),) * 4)


def y(line: int) -> float:
    return 0.125 + 0.25 * line


def build(pages, headers=None):
    return segments(pages, headers or {}, grids=lambda page: GRID)


def lines_of(segs, surah, ayah):
    return [(s.page, s.line, s.left, s.right) for s in segs if (s.surah, s.ayah) == (surah, ayah)]


class MuhammadiTests(unittest.TestCase):
    def test_parse_uses_the_456_by_1032_grid(self):
        pages = parse_ends("//c\nexport  const x =[[],[[1,1,228,516]],[[2,1,114,258],[2,2,456,1032]]];\n")
        self.assertEqual(pages, [[End(1, 1, 0.5, 0.5)], [End(2, 1, 0.25, 0.25), End(2, 2, 1.0, 1.0)]])

    def test_ayahs_share_a_line_and_wrap(self):
        segs = build([[End(3, 7, 0.5, y(0)), End(3, 8, 0.25, y(2))]])
        self.assertEqual(lines_of(segs, 3, 7), [(1, 0, 0.472, 1.0)])
        self.assertEqual(lines_of(segs, 3, 8), [(1, 0, 0.0, 0.472), (1, 1, 0.0, 1.0), (1, 2, 0.222, 1.0)])
        self.assertEqual([s.first for s in segs if s.ayah == 8], [True, False, False])
        self.assertEqual((segs[0].top, segs[0].bottom), (0.0, 0.25))

    def test_marker_at_the_line_end_starts_the_next_ayah_on_the_next_line(self):
        segs = build([[End(3, 1 + 1, 0.04, y(0)), End(3, 3, 0.5, y(1))]])
        self.assertEqual(lines_of(segs, 3, 3), [(1, 1, 0.472, 1.0)])

    def test_ayah_continues_on_the_next_page(self):
        segs = build([[End(3, 7, 0.5, y(3))], [End(3, 8, 0.96, y(0))]])
        # Its text is on page 1; only the marker is on page 2.
        self.assertEqual(lines_of(segs, 3, 8), [(1, 3, 0.0, 0.472), (2, 0, 0.932, 1.0)])
        self.assertEqual([(s.page, s.first) for s in segs if s.ayah == 8], [(1, True), (2, False)])

    def test_title_mid_page_is_not_part_of_any_ayah(self):
        segs = build([[End(3, 200, 0.6, y(0)), End(4, 1, 0.5, y(3))]], {1: {1, 2}})
        self.assertEqual(lines_of(segs, 4, 1), [(1, 3, 0.472, 1.0)])
        self.assertEqual({s.line for s in segs}, {0, 3})

    def test_title_at_the_page_foot_starts_the_surah_on_the_next_page(self):
        segs = build([[End(3, 200, 0.04, y(1))], [End(4, 1, 0.5, y(0))]], {1: {2, 3}})
        self.assertEqual(lines_of(segs, 4, 1), [(2, 0, 0.472, 1.0)])

    def test_missing_title_is_an_error(self):
        with self.assertRaises(ValueError):
            build([[End(3, 200, 0.6, y(0)), End(4, 1, 0.5, y(3))]])

    def test_regular_pages_have_fifteen_lines_inside_the_image(self):
        self.assertEqual(len(REGULAR.centres), 15)
        self.assertLess(REGULAR.centres[-1] + REGULAR.half, 1.0)

    def test_titles_take_two_lines_and_special_pages_know_theirs(self):
        self.assertEqual(header_lines(50, [(REGULAR.centres[6] + REGULAR.centres[7]) / 2 + 0.01]), {6, 7})
        self.assertEqual(header_lines(638, [0.1, 0.4, 0.7]), {0, 3, 7})
        with self.assertRaises(SystemExit):
            header_lines(638, [0.1])
        # A marker never lands on a title.
        self.assertEqual(grid_for(638).line(0.35), 2)
        self.assertTrue(all(len(g.centres) == len(g.edges) for g in SPECIAL.values()))


if __name__ == "__main__":
    unittest.main()
