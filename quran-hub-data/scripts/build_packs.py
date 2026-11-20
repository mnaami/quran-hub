#!/usr/bin/env python3
"""Build versioned, downloadable resource packs + manifest.json from out/.

DEV/PROTOTYPE ONLY: the Hafs (Quran.com / QPC) data is not licensed for
distribution. Warsh (KFGQPC, official files) is used with KFGQPC's permission
(docs/warsh-sources.md). Packs are for local testing against quran-hub-server's
dev server. Do not upload them anywhere public.

Usage:
    /usr/bin/python3 scripts/build_packs.py                     # -> ../quran-hub-server/public
    /usr/bin/python3 scripts/build_packs.py --src ~/Data/apps/quran-hub-research/devpack-backup

Versions: each pack keeps its version from the existing manifest while its zip
is byte-identical, and gets version + 1 when its content changes, so clients
only re-download what changed. --version forces one version for every pack.
The search index (build_search.py) is added to the layout DBs first.

Packs (each a deterministic zip; files at the zip root):
    core              shared fonts (surah-name calligraphy)
    hafs-layout       hafs_layout.db (pages, words, surahs, juz, rub) - also feeds the index
    hafs-fonts-NN     QPC V2 page fonts for juz NN (pages by juz start), NN = 01..30
    warsh-layout      warsh_layout.db (build_warsh_layout.py) + QCF4_Warsh_01_W (pages 1-14 and
                      every basmalah) + QCF4_QBSML (surah names)
    warsh-fonts-NN    QCF4_Warsh_NN_W.ttf, NN = 02..50 (pages from page_fonts)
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


def juz_ranges(db: Path) -> list[tuple[int, int, int]]:
    starts = [p for (p,) in sqlite3.connect(db).execute("SELECT start_page FROM juz ORDER BY number")]
    if len(starts) != 30:
        raise SystemExit(f"{db}: expected 30 juz, found {len(starts)} (build all 604 pages first)")
    return [(i + 1, s, (starts[i + 1] - 1) if i + 1 < 30 else 604) for i, s in enumerate(starts)]


def warsh_font_ranges(db: Path) -> list[tuple[str, int, int]]:
    """(font file, first page, last page) of the QCF4 Warsh page fonts."""
    return sqlite3.connect(db).execute(
        "SELECT font_file, MIN(page), MAX(page) FROM page_fonts GROUP BY font_file ORDER BY MIN(page)").fetchall()


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--src", default=str(ROOT / "out"))
    ap.add_argument("--out", default=str(ROOT.parent / "quran-hub-server" / "public"))
    ap.add_argument("--version", type=int, default=None, help="force this version for every pack")
    ap.add_argument("--no-search", action="store_true", help="don't (re)build the search index first")
    ap.add_argument("--min-app-version", default="0.1.0")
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
        dict(id="hafs-layout", riwayah="hafs", kind="layout", title="Hafs page layout",
             titleAr="تخطيط صفحات حفص", pages=[1, 604], files=[src / "hafs_layout.db"]),
    ]
    for juz, first, last in juz_ranges(src / "hafs_layout.db"):
        specs.append(dict(
            id=f"hafs-fonts-{juz:02d}", riwayah="hafs", kind="fonts",
            title=f"Hafs juz {juz}", titleAr=f"حفص - الجزء {juz}", pages=[first, last],
            files=[fonts / f"p{p}.ttf" for p in range(first, last + 1)]))
    specs.append(dict(id="warsh-layout", riwayah="warsh", kind="layout", title="Warsh page layout",
                      titleAr="تخطيط صفحات ورش", pages=[1, 604],
                      files=[src / "warsh_layout.db", fonts / "QCF4_Warsh_01_W.ttf", fonts / "QCF4_QBSML.ttf"]))
    for font, first, last in warsh_font_ranges(src / "warsh_layout.db"):
        if font == "QCF4_Warsh_01_W.ttf":
            continue
        number = int(font.split("_")[2])
        specs.append(dict(
            id=f"warsh-fonts-{number:02d}", riwayah="warsh", kind="fonts",
            title=f"Warsh pages {first}-{last}", titleAr=f"ورش - الصفحات {first}-{last}", pages=[first, last],
            files=[fonts / font]))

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
            "minAppVersion": args.min_app_version,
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
