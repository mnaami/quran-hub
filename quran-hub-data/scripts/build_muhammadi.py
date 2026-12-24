#!/usr/bin/env python3
"""Build the "Warsh - Muhammadi" (المصحف المحمدي) page-image edition: a small layout DB and the page images.

PRIVATE TEST ONLY. The page images belong to the Mohammed VI Foundation for the Publication of the Holy
Quran, which has not given permission to redistribute them yet: never commit or publish the output (it goes
to the gitignored out/ folder, and quran-hub-server/deploy.sh does not publish these packs).

Source: a folder with three things from https://github.com/Zizwar/mushaf-mauri (MIT, Ibrahim BIDI):
    data/coordinateMuhammadi.js     per mushaf page, [surah, ayah, x, y] of the marker that ENDS each ayah
    pages/page1.png .. page640.png  the image of mushaf page p is page<p+2>.png
The .js file is parsed as text, never run.

The text is the same riwayah and ayah count as our Warsh pack, so the ayah text, search index and the
starts of the juz and quarters come from warsh_layout.db; only the page numbers are worked out again.

    python3 scripts/build_muhammadi.py --src <folder> --warsh out/warsh_layout.db     (needs Pillow, numpy, cwebp)

Output: out/muhammadi/muhammadi_layout.db and out/muhammadi/pages/muhammadi_p<N>.webp (lossless).
Then: build_packs.py --muhammadi out/muhammadi
"""
from __future__ import annotations

import argparse
import concurrent.futures
import json
import sqlite3
import subprocess
import sys
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parent.parent
PAGES = 638
IMAGE_OFFSET = 2  # mushaf page p is page<p+2>.png
# Size of the grid the source's coordinates are measured on (checked against the markers in the images;
# the source app itself uses 990 for the height, which drifts down the page).
GRID_WIDTH, GRID_HEIGHT = 456, 1032
MARKER_HALF = 0.028  # half an ayah marker's width, as a fraction of the page width
MIN_REST = 0.0715    # less room than this left of a marker: the next ayah starts on the next line (measured on the
                     # images: strips up to 0.069 hold no ink, from 0.074 they hold a word)
EMPTY_REST = {(37, 141)}  # the one wider strip that is empty


class End(NamedTuple):
    """An ayah's end marker, its centre as fractions of the page image."""
    surah: int
    ayah: int
    x: float
    y: float


class Segment(NamedTuple):
    """The part of one line an ayah covers, as fractions of the page image. `first`: the ayah starts here."""
    page: int
    line: int
    surah: int
    ayah: int
    left: float
    top: float
    right: float
    bottom: float
    first: bool


class Grid(NamedTuple):
    """Lines of a page: their centres (None: a surah title), half a line's height, and their (left, right) edges."""
    centres: tuple[float | None, ...]
    half: float
    edges: tuple[tuple[float, float], ...]

    def line(self, y: float) -> int:
        return min((i for i, c in enumerate(self.centres) if c is not None), key=lambda i: abs(self.centres[i] - y))


# 15 equal lines, fitted to all the markers of pages 3-638. A surah title takes two of them.
FIRST, STEP = 0.04272, 0.065065
EDGES = (0.005, 0.995)


def even(first: float, step: float, edges: tuple[tuple[float, float], ...]) -> Grid:
    return Grid(tuple(first + step * i for i in range(len(edges))), step / 2, edges)


REGULAR = even(FIRST, STEP, (EDGES,) * 15)
# The two decorated opening pages: centred lines inside the frame. Page 1's basmalah line is left out.
SPECIAL = {
    1: even(0.3791, 0.0545, ((0.22, 0.77), (0.19, 0.81), (0.18, 0.82), (0.20, 0.80), (0.25, 0.75), (0.32, 0.70))),
    2: even(0.3376, 0.0522, ((0.31, 0.68), (0.24, 0.75), (0.20, 0.79), (0.19, 0.81), (0.21, 0.79), (0.25, 0.76),
                             (0.31, 0.70))),
}
# Pages 630-638 have fewer lines, spread over the page. Read off the images, in regular line steps; None: a title.
T = None
for _page, _lines in {
    630: (0.04, 1.14, 2.15, 3.2, 4.21, T, 7.55, 8.58, 9.62, 10.65, T, 13.8),
    631: (-0.1, 1.04, 2.13, 3.19, 4.24, 5.29, 6.4, 7.59, 8.7, 9.76, 10.9, 12.01, T),
    632: (0.13, 1.17, 2.22, 3.3, 4.37, 5.43, T, 8.87, 9.82, 10.83, 11.9, 12.97, 14.0),
    633: (T, 2.79, 4.04, 5.11, 6.33, 7.52, 8.75, T, 12.54, 13.77),
    634: (0.08, 1.06, 2.17, T, 5.55, 6.66, 7.95, T, 11.45, 12.7, 14.0),
    635: (0.21, 1.26, T, 4.65, 5.8, 7.0, 8.3, T, 11.86, 13.03, 14.02),
    636: (T, 2.55, 3.84, 5.01, 6.27, T, 10.37, 11.62, T),
    637: (-0.07, 1.06, 2.06, 3.14, T, 6.38, 7.54, 8.64, T, 12.02, 13.17, 14.21),
    638: (T, 2.04, 3.2, T, 6.56, 7.6, 8.66, T, 11.93, 13.02, 14.1),
}.items():
    SPECIAL[_page] = Grid(tuple(None if n is None else FIRST + STEP * n for n in _lines), STEP / 2, (EDGES,) * len(_lines))


def grid_for(page: int) -> Grid:
    return SPECIAL.get(page, REGULAR)


def parse_ends(js: str) -> list[list[End]]:
    """[page 1's ends, page 2's ends, ...] from coordinateMuhammadi.js (whose index 0 is an empty page)."""
    rows = json.loads(js[js.index("=") + 1:].strip().rstrip(";"))
    if rows[0]:
        raise ValueError("expected an empty page 0")
    return [[End(int(s), int(a), x / GRID_WIDTH, y / GRID_HEIGHT) for s, a, x, y in page] for page in rows[1:]]


def segments(pages: list[list[End]], headers: dict[int, set[int]], grids=grid_for) -> list[Segment]:
    """Line rectangles of every ayah: from the previous ayah's marker to its own, right to left.

    `headers`: page -> its lines taken by a surah title. A surah's ayah 1 starts on the line after its title.
    """
    out: list[Segment] = []
    page, line, right = 1, 0, None  # where the next ayah starts; right None = the line's right edge

    def advance():
        nonlocal page, line, right
        line, right = line + 1, None
        if line >= len(grids(page).edges):
            page, line = page + 1, 0

    for number, ends in enumerate(pages, start=1):
        for end in ends:
            if end.ayah == 1 and end.surah > 2:  # surahs 1 and 2 have their title in the page's frame
                while line not in headers.get(page, ()):
                    if page > number:
                        raise ValueError(f"no title before {end.surah}:1")
                    advance()
                while line in headers.get(page, ()):
                    advance()
            target = (number, grids(number).line(end.y))
            if (page, line) > target:
                raise ValueError(f"{end.surah}:{end.ayah} ends before it starts")
            first = True
            while True:
                g = grids(page)
                low, high = g.edges[line]
                at_end = (page, line) == target
                if line in headers.get(page, ()):
                    raise ValueError(f"{end.surah}:{end.ayah} crosses a surah title on page {page}")
                left = max(end.x - MARKER_HALF, low) if at_end else low
                centre = g.centres[line]
                out.append(Segment(page, line, end.surah, end.ayah, round(left, 4), round(centre - g.half, 4),
                                   round(high if right is None else right, 4), round(centre + g.half, 4), first))
                first = False
                if at_end:
                    break
                advance()
            if left - low < MIN_REST or (end.surah, end.ayah) in EMPTY_REST:
                advance()
            else:
                right = left
    return out


def title_centres(image: Path) -> list[float]:
    """Centres of the surah titles on a page, as fractions of its height: tall bands of colour across the page."""
    import numpy as np
    from PIL import Image
    rgb = np.asarray(Image.open(image).convert("RGB")).astype(int)
    height, width = rgb.shape[:2]
    coloured = rgb.max(axis=2) - rgb.min(axis=2) > 90
    rows = np.flatnonzero(coloured[:, int(0.06 * width):int(0.94 * width)].mean(axis=1) > 0.10)
    if not len(rows):
        return []
    bands = np.split(rows, np.flatnonzero(np.diff(rows) > 25) + 1)
    return [float(b[0] + b[-1]) / 2 / height for b in bands if b[-1] - b[0] > 0.08 * height]


def header_lines(page: int, centres: list[float]) -> set[int]:
    """The lines those titles take."""
    if page in SPECIAL:
        lines = {i for i, c in enumerate(SPECIAL[page].centres) if c is None}
        if len(lines) != len(centres):
            raise SystemExit(f"page {page}: expected {len(lines)} surah titles, found {len(centres)}")
        return lines
    tops = [round((c - FIRST) / STEP - 0.5) for c in centres]
    return {line for top in tops for line in (top, top + 1)}


def write_db(db: Path, warsh: Path, pages: list[list[End]], segs: list[Segment]) -> None:
    start_page: dict[tuple[int, int], int] = {}
    for s in segs:
        start_page.setdefault((s.surah, s.ayah), s.page)
    src = sqlite3.connect(f"file:{warsh}?mode=ro", uri=True)
    ayahs = src.execute("SELECT id, surah, ayah, text, alt FROM search_ayahs ORDER BY id").fetchall()
    refs = [(e.surah, e.ayah) for page in pages for e in page]
    if refs != [(s, a) for _, s, a, _, _ in ayahs]:
        raise SystemExit("the ayahs differ from our Warsh pack")
    db.unlink(missing_ok=True)
    con = sqlite3.connect(db)
    for table in ("surahs", "juz", "rub"):
        con.execute(src.execute("SELECT sql FROM sqlite_master WHERE name = ?", (table,)).fetchone()[0])
        rows = src.execute(f"SELECT * FROM {table}").fetchall()
        columns = [c[1] for c in src.execute(f"PRAGMA table_info({table})")]
        at = columns.index("start_page")
        for row in rows:
            cells = dict(zip(columns, row))
            ref = (cells["number"], 1) if table == "surahs" else (cells["start_surah"], cells["start_ayah"])
            row = list(row)
            row[at] = start_page[ref]
            con.execute(f"INSERT INTO {table} VALUES ({','.join('?' * len(row))})", row)
    import build_search
    con.executescript(build_search.SCHEMA)
    con.executemany("INSERT INTO search_ayahs VALUES (?,?,?,?,?,?)",
                    [(i, s, a, start_page[(s, a)], text, alt) for i, s, a, text, alt in ayahs])
    con.executemany("INSERT INTO search_fts(rowid, norm) VALUES (?,?)", src.execute("SELECT docid, c0norm FROM search_fts_content"))
    con.executescript("""
        CREATE TABLE segments (page INTEGER NOT NULL, line INTEGER NOT NULL, surah INTEGER NOT NULL, ayah INTEGER NOT NULL,
            left REAL NOT NULL, top REAL NOT NULL, right REAL NOT NULL, bottom REAL NOT NULL, -- fractions of the image
            first INTEGER NOT NULL);                                                          -- 1: the ayah starts here
        CREATE INDEX segments_page ON segments(page);
        CREATE TABLE ayah_ends (surah INTEGER NOT NULL, ayah INTEGER NOT NULL, page INTEGER NOT NULL,
            x REAL NOT NULL, y REAL NOT NULL, PRIMARY KEY (surah, ayah));
        CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);""")
    con.executemany("INSERT INTO segments VALUES (?,?,?,?,?,?,?,?,?)", [(*s[:-1], int(s.first)) for s in segs])
    con.executemany("INSERT INTO ayah_ends VALUES (?,?,?,?,?)",
                    [(e.surah, e.ayah, p, round(e.x, 4), round(e.y, 4)) for p, page in enumerate(pages, 1) for e in page])
    con.executemany("INSERT INTO meta VALUES (?,?)", [
        ("riwayah", "warsh"), ("edition", "muhammadi"),
        ("source", "Page images: Mohammed VI Foundation for the Publication of the Holy Quran. "
                   "Ayah positions: github.com/Zizwar/mushaf-mauri (MIT, Ibrahim BIDI). Text: KFGQPC.")])
    con.commit()
    con.execute("VACUUM")
    con.close()


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--src", type=Path, required=True)
    ap.add_argument("--warsh", type=Path, default=ROOT / "out" / "warsh_layout.db")
    ap.add_argument("--out", type=Path, default=ROOT / "out" / "muhammadi")
    args = ap.parse_args()
    sys.path.insert(0, str(Path(__file__).resolve().parent))

    pages = parse_ends((args.src / "data" / "coordinateMuhammadi.js").read_text(encoding="utf-8"))
    if len(pages) != PAGES:
        raise SystemExit(f"expected {PAGES} pages, found {len(pages)}")
    images = {p: args.src / "pages" / f"page{p + IMAGE_OFFSET}.png" for p in range(1, PAGES + 1)}
    missing = [p for p, f in images.items() if not f.exists()]
    if missing:
        raise SystemExit(f"{len(missing)} page images missing, first: page {missing[0]}")
    regular = range(3, PAGES + 1)
    with concurrent.futures.ProcessPoolExecutor(4) as pool:
        titles = dict(zip(regular, pool.map(title_centres, (images[p] for p in regular), chunksize=20)))
    if sum(map(len, titles.values())) != 112:
        raise SystemExit(f"expected 112 surah titles, found {sum(map(len, titles.values()))}")
    headers = {p: header_lines(p, centres) for p, centres in titles.items() if centres}
    segs = segments(pages, headers)

    out = args.out
    (out / "pages").mkdir(parents=True, exist_ok=True)
    write_db(out / "muhammadi_layout.db", args.warsh, pages, segs)

    def encode(p: int) -> None:
        target = out / "pages" / f"muhammadi_p{p}.webp"
        if not target.exists():
            tmp = target.with_suffix(".tmp")
            subprocess.run(["cwebp", "-quiet", "-lossless", "-z", "9", str(images[p]), "-o", str(tmp)], check=True)
            tmp.replace(target)

    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        list(pool.map(encode, images))
    size = sum(f.stat().st_size for f in (out / "pages").glob("*.webp"))
    print(f"{out}: {len(segs)} segments, {PAGES} pages, {size / 1e6:.1f} MB", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
