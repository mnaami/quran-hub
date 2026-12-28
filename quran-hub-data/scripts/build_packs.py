#!/usr/bin/env python3
"""Build versioned, downloadable resource packs + manifest.json from out/.

Hafs and Warsh come from KFGQPC's official files (build_warsh_layout.py
--riwayah hafs|warsh), used with KFGQPC's permission (docs/warsh-sources.md).
The older Hafs build (build_hafs_layout.py, Quran.com / QPC) is not licensed
for distribution: never publish packs built from it. Tafsir books carry their
own licences (docs/); publish only those cleared for release.

Usage:
    /usr/bin/python3 scripts/build_packs.py                     # -> ../quran-hub-server/public
    /usr/bin/python3 scripts/build_packs.py --src ~/Data/apps/quran-hub-research/devpack-backup

Versions: each pack keeps its version from the existing manifest while its zip
is byte-identical, and gets version + 1 when its content changes, so clients
only re-download what changed. --version forces one version for every pack.
The search index (build_search.py) is added to the layout DBs first.

Packs (each a deterministic zip; files at the zip root):
    core              shared fonts (surah-name calligraphy)
    hafs-layout       hafs_layout.db (KFGQPC) + QCF4_Hafs_01_W (pages 1-15 and every basmalah)
                      + QCF4_QBSML (surah names); also feeds the index
    hafs-fonts-NN     QCF4_Hafs_NN_W.ttf, NN = 02..47 (pages from page_fonts); for the older
                      QPC build: p<N>.ttf for juz NN, NN = 01..30
    warsh-layout      warsh_layout.db (build_warsh_layout.py) + QCF4_Warsh_01_W (pages 1-14 and
                      every basmalah) + QCF4_QBSML (surah names)
    warsh-fonts-NN    QCF4_Warsh_NN_W.ttf, NN = 02..50 (pages from page_fonts)
    muhammadi-layout  only with --muhammadi (build_muhammadi.py; PRIVATE TEST, not cleared for release): the
                      DB of the Warsh page-image edition, riwayah "muhammadi" so older apps skip it
    muhammadi-text      the same mushaf as text (build_muhammadi_text.py, also private): DB and font, riwayah
                      "muhammaditext"
    muhammadi-pages-NN  its page images for juz NN, kind "pages"
    tafsir-<id>       tafsir-<id>.db (build_tafsir.py), riwayah null, kind "tafsir"; Hafs ayah numbers

manifest.json (schemaVersion 1):
    {"schemaVersion": 1, "generatedAt": ..., "minAppVersion": "0.1.0",
     "packs": [{"id", "version", "riwayah", "kind", "title", "titleAr",
                "pages": [first, last] | null, "url", "sha256", "size",
                "installedSize", "files": [...], "minAppVersion"}]}
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import sqlite3
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
FIXED_TIME = (2026, 1, 1, 0, 0, 0)  # deterministic zips: same input -> same sha256


def zip_files(target: Path, files: list[Path]) -> None:
    tmp = target.with_suffix(".zip.tmp")
    with zipfile.ZipFile(tmp, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for f in files:
            info = zipfile.ZipInfo(f.name, FIXED_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            z.writestr(info, f.read_bytes())
    tmp.replace(target)


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def juz_ranges(db: Path, last_page: int = 604) -> list[tuple[int, int, int]]:
    starts = [p for (p,) in sqlite3.connect(db).execute("SELECT start_page FROM juz ORDER BY number")]
    if len(starts) != 30:
        raise SystemExit(f"{db}: expected 30 juz, found {len(starts)} (build all pages first)")
    return [(i + 1, s, (starts[i + 1] - 1) if i + 1 < 30 else last_page) for i, s in enumerate(starts)]


def font_ranges(db: Path) -> list[tuple[str, int, int]]:
    """(font file, first page, last page) of a KFGQPC layout's QCF4 page fonts; [] for the QPC build."""
    if not sqlite3.connect(db).execute("SELECT 1 FROM sqlite_master WHERE name = 'page_fonts'").fetchone():
        return []
    return sqlite3.connect(db).execute(
        "SELECT font_file, MIN(page), MAX(page) FROM page_fonts GROUP BY font_file ORDER BY MIN(page)").fetchall()


def kfgqpc_specs(riwayah: str, name: str, name_ar: str, db: Path, ranges, fonts: Path) -> list[dict]:
    """Layout pack (DB + the first page font, which also has every basmalah, + surah names) and one
    pack per other QCF4 page font."""
    first_font = ranges[0][0]
    specs = [dict(id=f"{riwayah}-layout", riwayah=riwayah, kind="layout", title=f"{name} page layout",
                  titleAr=f"تخطيط صفحات {name_ar}", pages=[1, 604],
                  files=[db, fonts / first_font, fonts / "QCF4_QBSML.ttf"])]
    for font, first, last in ranges:
        if font == first_font:
            continue
        number = int(font.split("_")[2])
        specs.append(dict(
            id=f"{riwayah}-fonts-{number:02d}", riwayah=riwayah, kind="fonts",
            title=f"{name} pages {first}-{last}", titleAr=f"{name_ar} - الصفحات {first}-{last}",
            pages=[first, last], files=[fonts / font]))
    return specs


def muhammadi_specs(src: Path) -> list[dict]:
    """The Muhammadi mushaf: its text pages (one pack), and as page images its DB and a pack of images per juz."""
    db, last = src / "muhammadi_layout.db", 638
    text = [src / "muhammadi_text_layout.db", src / "AALMAGHRIBI.otf"]  # build_muhammadi_text.py, when it has run
    texts = [dict(id="muhammadi-text", riwayah="muhammaditext", kind="layout", title="Warsh – Muhammadi text pages",
                  titleAr="المصحف المحمدي - صفحات نصية", pages=[1, last], files=text)] if all(f.exists() for f in text) else []
    return texts + [dict(id="muhammadi-layout", riwayah="muhammadi", kind="layout", title="Warsh – Muhammadi page layout",
                 titleAr="تخطيط صفحات المصحف المحمدي", pages=[1, last], files=[db])] + [
        dict(id=f"muhammadi-pages-{juz:02d}", riwayah="muhammadi", kind="pages",
             title=f"Muhammadi pages {start}-{end}", titleAr=f"المصحف المحمدي - الصفحات {start}-{end}", pages=[start, end],
             files=[src / "pages" / f"muhammadi_p{p}.webp" for p in range(start, end + 1)])
        for juz, start, end in juz_ranges(db, last)]


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--src", default=str(ROOT / "out"))
    ap.add_argument("--out", default=str(ROOT.parent / "quran-hub-server" / "public"))
    ap.add_argument("--version", type=int, default=None, help="force this version for every pack")
    ap.add_argument("--no-search", action="store_true", help="don't (re)build the search index first")
    ap.add_argument("--min-app-version", default="0.1.0")
    ap.add_argument("--muhammadi", type=Path, help="also pack this build_muhammadi.py output (private test only)")
    args = ap.parse_args()

    src, out = Path(args.src).expanduser(), Path(args.out)
    packs_dir = out / "packs"
    packs_dir.mkdir(parents=True, exist_ok=True)
    if not args.no_search:
        import build_search
        for name, rows_of in build_search.DATABASES:
            if (src / name).exists():
                build_search.add_search(src / name, rows_of)
    previous = {}
    if (out / "manifest.json").exists():
        previous = {p["id"]: p for p in json.loads((out / "manifest.json").read_text())["packs"]}
    fonts = src / "fonts"

    specs: list[dict] = [
        dict(id="core", riwayah=None, kind="core", title="Core", titleAr="الأساسيات",
             pages=None, files=[fonts / "sura_names.ttf"]),
    ]
    hafs_fonts = font_ranges(src / "hafs_layout.db")
    if hafs_fonts:
        specs += kfgqpc_specs("hafs", "Hafs", "حفص", src / "hafs_layout.db", hafs_fonts, fonts)
    else:
        specs.append(dict(id="hafs-layout", riwayah="hafs", kind="layout", title="Hafs page layout",
                          titleAr="تخطيط صفحات حفص", pages=[1, 604], files=[src / "hafs_layout.db"]))
        for juz, first, last in juz_ranges(src / "hafs_layout.db"):
            specs.append(dict(
                id=f"hafs-fonts-{juz:02d}", riwayah="hafs", kind="fonts",
                title=f"Hafs juz {juz}", titleAr=f"حفص - الجزء {juz}", pages=[first, last],
                files=[fonts / f"p{p}.ttf" for p in range(first, last + 1)]))
    specs += kfgqpc_specs("warsh", "Warsh", "ورش", src / "warsh_layout.db",
                          font_ranges(src / "warsh_layout.db"), fonts)

    if args.muhammadi:
        specs += muhammadi_specs(args.muhammadi)

    # Tafsir books (build_tafsir.py): one pack each, any riwayah, fetched from the ayah sheet.
    import build_tafsir
    words = dict(id="words", name="إعراب الكلمات", nameEn="Word-by-word i'rab")  # build_word_irab.py
    for book in build_tafsir.BOOKS + [words]:
        db = src / f"tafsir-{book['id']}.db"
        if db.exists():
            specs.append(dict(id=f"tafsir-{book['id']}", riwayah=None, kind="tafsir", title=book["nameEn"],
                              titleAr=book["name"], pages=None, files=[db]))

    entries = []
    for spec in specs:
        missing = [f for f in spec["files"] if not f.exists()]
        if missing:
            raise SystemExit(f"{spec['id']}: missing {missing[0]}")
        staging = packs_dir / f".{spec['id']}.zip"
        zip_files(staging, spec["files"])
        digest = sha256(staging)
        old = previous.get(spec["id"])
        if args.version is not None:
            version = args.version
        elif old is None:
            version = 1
        else:
            version = old["version"] if old["sha256"] == digest else old["version"] + 1
        name = f"{spec['id']}-v{version}.zip"
        target = packs_dir / name
        staging.replace(target)
        entries.append({
            "id": spec["id"],
            "version": version,
            "riwayah": spec["riwayah"],
            "kind": spec["kind"],
            "title": spec["title"],
            "titleAr": spec["titleAr"],
            "pages": spec["pages"],
            "url": f"packs/{name}",
            "sha256": sha256(target),
            "size": target.stat().st_size,
            "installedSize": sum(f.stat().st_size for f in spec["files"]),
            "files": [f.name for f in spec["files"]],
            # The iPhone app (0.1.0) would list these among its shared packs.
            "minAppVersion": "1.0.0" if spec["id"].startswith("muhammadi-") else args.min_app_version,
        })
        changed = "" if old and old["version"] == version else "  (new version)"
        print(f"{name}: {entries[-1]['size'] / 1e6:.1f} MB{changed}", file=sys.stderr)

    manifest = {
        "schemaVersion": 1,
        "generatedAt": dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat(),
        "minAppVersion": args.min_app_version,
        "packs": entries,
    }
    (out / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=1) + "\n")
    # Older versions of rebuilt packs are no longer referenced.
    current = {e["url"].split("/")[-1] for e in entries}
    for old in packs_dir.glob("*.zip"):
        if old.name not in current:
            old.unlink()
    total = sum(e["size"] for e in entries)
    print(f"wrote {out / 'manifest.json'}: {len(entries)} packs, {total / 1e6:.1f} MB", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
