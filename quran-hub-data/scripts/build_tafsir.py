#!/usr/bin/env python3
"""Build one SQLite database per tafsir book from Quranpedia's open data dumps.

Source: https://quranpedia.net/dumps (Quranpedia.net Data License, see
docs/tafsir-sources.md). Republishing the data as a downloadable database
requires crediting Quranpedia.net with a link and the dump version, which the
`meta` table and the apps' Sources page carry. Al-Muyassar is a King Fahd
Complex work: DEV ONLY until KFGQPC grants permission.

Usage:
    /usr/bin/python3 scripts/build_tafsir.py                 # downloads dumps into out/cache/quranpedia
    /usr/bin/python3 scripts/build_tafsir.py --dumps <dir>   # use already downloaded tafsir-book-N.json.gz

Output: out/tafsir-<id>.db, schema
    meta(key TEXT PRIMARY KEY, value TEXT)        id, name, author, edition, publisher, source, dumpVersion
    entries(id INTEGER PRIMARY KEY, surah, first_ayah, last_ayah, text)
    ayahs(surah, ayah, entry_id, PRIMARY KEY(surah, ayah))   every Hafs ayah -> the entry covering it

Text is plain: paragraphs separated by "\\n", Quran quotes kept inside ﴿ ﴾ so
the apps can style them. Editor footnotes and page images are dropped.
Ayah numbers follow Hafs (Kufi count, 6236 ayahs).
"""
from __future__ import annotations

import argparse
import gzip
import html
import json
import re
import sqlite3
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DUMPS = "https://quranpedia.net/dumps/"

# Ibn Kathir and Al-Baghawi: Quranpedia maps them by printed page, so they are
# re-split at their own numbered ayah headings (split="headings").
# app id -> Quranpedia book id, display names (credits on Settings > Sources)
BOOKS = [
    dict(id="muyassar", book=2012, name="التفسير الميسر", nameEn="Al-Muyassar",
         author="نخبة من العلماء، مجمع الملك فهد لطباعة المصحف الشريف", authorEn="King Fahd Glorious Quran Printing Complex"),
    dict(id="saadi", book=3, name="تفسير السعدي", nameEn="As-Sa'di",
         author="عبد الرحمن بن ناصر السعدي", authorEn="Abd al-Rahman al-Sa'di"),
    dict(id="ibnkathir", book=136, split="headings", name="تفسير ابن كثير", nameEn="Ibn Kathir",
         author="إسماعيل بن عمر بن كثير", authorEn="Ibn Kathir"),
    dict(id="baghawi", book=2, split="headings", name="تفسير البغوي", nameEn="Al-Baghawi",
         author="الحسين بن مسعود البغوي", authorEn="Al-Husayn ibn Mas'ud al-Baghawi"),
    dict(id="ukbari", book=309, dump="e3rab-book", split="headings", heading="paren",
         name="التبيان في إعراب القرآن", nameEn="At-Tibyan fi I'rab al-Qur'an",
         author="أبو البقاء العكبري", authorEn="Abu al-Baqa' al-'Ukbari"),
    # From QUL (Quranic Universal Library, Tarteel), via the spa5k/tafsir_api mirror.
    dict(id="qurtubi", qul="ar-tafseer-al-qurtubi", name="تفسير القرطبي", nameEn="Al-Qurtubi",
         author="محمد بن أحمد القرطبي", authorEn="Muhammad ibn Ahmad al-Qurtubi"),
    dict(id="tabari", qul="ar-tafsir-al-tabari", name="تفسير الطبري", nameEn="At-Tabari",
         author="محمد بن جرير الطبري", authorEn="Muhammad ibn Jarir at-Tabari"),
    dict(id="jalalayn", book=272, name="تفسير الجلالين", nameEn="Al-Jalalayn",
         author="جلال الدين المحلي وجلال الدين السيوطي", authorEn="Al-Mahalli and Al-Suyuti"),
]

# Ayah count per surah (Hafs / Kufi).
AYAH_COUNTS = [7, 286, 200, 176, 120, 165, 206, 75, 129, 109, 123, 111, 43, 52, 99, 128, 111, 110, 98, 135,
               112, 78, 118, 64, 77, 227, 93, 88, 69, 60, 34, 30, 73, 54, 45, 83, 182, 88, 75, 85, 54, 53, 89,
               59, 37, 35, 38, 29, 18, 45, 60, 49, 62, 55, 78, 96, 29, 22, 24, 13, 14, 11, 11, 18, 12, 12, 30,
               52, 52, 44, 28, 28, 20, 56, 40, 31, 50, 40, 46, 42, 29, 19, 36, 25, 22, 17, 19, 26, 30, 20, 15,
               21, 11, 8, 8, 19, 5, 8, 8, 11, 11, 8, 3, 9, 5, 4, 7, 3, 6, 3, 5, 4, 5, 6]
assert len(AYAH_COUNTS) == 114 and sum(AYAH_COUNTS) == 6236


def clean(raw: str) -> str:
    s = raw.replace("\r", "")
    s = re.sub(r'<div class="foot-notes">.*?</div>', "", s, flags=re.S)       # editor footnotes
    s = re.sub(r'<a class="foot-note[^"]*"[^>]*>.*?</a>', "", s, flags=re.S)  # footnote markers
    s = re.sub(r"</td>\s*<td>", "  …  ", s)                                    # poem hemistichs
    s = re.sub(r"<br\s*/?>|</p>|</tr>|</h\S*>|<hr[^>]*>|</table>", "\n", s)
    s = re.sub(r"<[^>]+>", "", s)
    s = html.unescape(s)
    s = re.sub(r"-\[[\d٠-٩]+\]-", "", s)                                          # printed page markers
    s = re.sub(r"\{([^{}\n]{1,400})\}",                                                # Quran quotes in braces
               lambda m: f"﴿{m.group(1)}﴾" if re.search("[\u0621-\u064A]", m.group(1)) else m.group(0), s)
    s = re.sub(r"[ \t ]+", " ", s)
    lines = [line.strip() for line in s.split("\n")]
    s = "\n".join(l for l in lines if not re.fullmatch(r"[\d٠-٩\s\-–]*", l))  # page-number debris ("٤ -")
    s = re.sub(r"\n{2,}", "\n", s).strip()
    return s


LABEL = re.compile(r"[{﴿]\s*([\d٠-٩]+)(?:\s*[-–،,]\s*[\d٠-٩]+)*\s*[}﴾]\.?\s*")
ARABIC_DIGITS = str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789")


# Shown for an ayah the book does not discuss (the apps treat a missing row as "not downloaded").
NO_TEXT = "لم يتكلم المؤلف في هذا الموضع من الكتاب على هذه الآية."


def own_part(text: str, ayah: int) -> str:
    """Sa'di's text is cut by printed page, so a group's text can start with the end
    of the previous group and run into the next one. Each group opens with an ayah
    label ("{١١ - ١٢}"): keep from this group's label to the next label."""
    labels = list(LABEL.finditer(text))
    starts = [m for m in labels if int(m.group(1).translate(ARABIC_DIGITS)) <= ayah]
    if not starts:
        return text
    mine = starts[-1]
    after = [m for m in labels if m.start() > mine.start()]
    end = after[0].start() if after else len(text)
    return text[mine.end():end].strip() or text


def load_dump(path: Path) -> dict[tuple[int, int], str]:
    data = json.load(gzip.open(path))
    texts: dict[tuple[int, int], str] = {}
    for e in data["ayahs"]:
        # pieces are printed pages; a page can end in its page-number debris ("٤ -")
        pieces = [re.sub(r"\s*[\d٠-٩]+\s*-\s*$", "", c["text"].strip()) for c in e["content"]]
        text = clean(" ".join(pieces))
        if text:
            texts[(e["surah"], e["ayah"])] = text
    return texts


def _loose(word: str) -> str:
    """Regex for an Arabic word with any harakat."""
    return "".join(re.escape(ch) + "[\u064B-\u0652\u0670]*" for ch in word)


# A surah's title line: "تفسير سورة آل عمران" (Ibn Kathir), "سورة آل عمران" (Al-Baghawi).
SURAH_TITLE = re.compile(r"(?m)^(?:" + _loose("تفسير") + r"\s+)?" + _loose("سور") + "[\u0629\u0647]")
HEADING = re.compile(r"﴿([^﴿﴾]*)﴾")
INTRO = re.compile(r"(?:" + "|".join(_loose(w) for w in ("قال", "قوله")) + r")\s+" + _loose("تعالى") + r"\s*:?\s*$")
# Al-'Ukbari quotes ayahs in parentheses: قَوْلُهُ تَعَالَى: (الم (١))
PAREN_HEADING = re.compile(r"\(((?:[^()]*\(\s*[٠-٩\d]+\s*\))+[^()]*)\)")
AYAH_NUMBER = re.compile(r"\(\s*([٠-٩\d]+)\s*\)")


def load_by_headings(path: Path, heading: re.Pattern = HEADING) -> dict[tuple[int, int], str]:
    """For books Quranpedia maps by printed page (Ibn Kathir, Al-Baghawi): an ayah's
    pages start and end mid-discussion. Join each surah's pages in order and cut
    at the book's own ayah headings, quotes that carry ayah numbers: ﴿... (٦) ... (٧)﴾.
    The text from one heading to the next explains the ayahs it numbers."""
    data = json.load(gzip.open(path))
    by_surah: dict[int, list[str]] = {}
    seen: set[str] = set()
    entries = sorted(data["ayahs"], key=lambda e: (e["surah"], e["ayah"]))

    def place(c: dict) -> tuple[int, int] | None:
        if c.get("page") is None:
            return None
        return int(re.sub(r"\D", "", str(c.get("part", ""))) or 0), int(c["page"])

    # Pages before the tafsir of Al-Fatiha (the editor's introduction) are filed under the last surah.
    start = next((p for e in entries for c in e["content"] if (p := place(c))), (0, 0))
    for e in entries:
        for c in e["content"]:
            raw = c["text"].strip()
            if raw in seen:
                continue
            seen.add(raw)
            if (here := place(c)) is not None and here < start:
                continue
            by_surah.setdefault(e["surah"], []).append(re.sub(r"\s*[\d٠-٩]+\s*-\s*$", "", raw))
    texts: dict[tuple[int, int], str] = {}
    carry = ""  # the next surah's opening found at the end of a surah's last page
    for surah in sorted(by_surah):
        stream = carry + clean("\n".join(by_surah[surah]))
        carry = ""
        count = AYAH_COUNTS[surah - 1]
        cuts: list[tuple[int, int, int]] = []  # (position, first ayah, last ayah)
        last = 0
        for m in heading.finditer(stream):
            numbers = [int(n.translate(ARABIC_DIGITS)) for n in AYAH_NUMBER.findall(m.group(1))]
            if not numbers or not (last < numbers[0] <= min(last + 3, count)):
                continue
            top = max(n for n in numbers if n <= count)
            # an introducing "قال تعالى:" just before the quote belongs to it
            lead = INTRO.search(stream, max(0, m.start() - 30), m.start())
            cuts.append((lead.start() if lead else m.start(), numbers[0], top))
            last = top
        if not cuts:
            continue
        # A page can hold the end of this surah and the title of the next: move that on.
        title = SURAH_TITLE.search(stream, cuts[-1][0])
        if title and surah < 114:
            carry, stream = stream[title.start():].lstrip() + "\n", stream[:title.start()]
        for i, (start, first, top) in enumerate(cuts):
            end = cuts[i + 1][0] if i + 1 < len(cuts) else len(stream)
            begin = 0 if i == 0 else start  # the surah's introduction goes with its first ayahs
            text = stream[begin:end].strip()
            if heading is PAREN_HEADING:  # show the quoted ayahs like the other books: ﴿…﴾
                text = PAREN_HEADING.sub(lambda q: f"﴿{q.group(1)}﴾", text)
            # ayahs a heading skipped belong to the group before the next heading
            stop = (cuts[i + 1][1] - 1) if i + 1 < len(cuts) else count
            for ayah in range(1 if i == 0 else first, stop + 1):
                texts[(surah, ayah)] = text
    return texts


SPA5K = "https://cdn.jsdelivr.net/gh/spa5k/tafsir_api@main/tafsir/"


def load_qul(slug: str, cache: Path) -> dict[tuple[int, int], str]:
    """A QUL (qul.tarteel.ai) tafsir, already split per ayah, through spa5k/tafsir_api's
    static JSON mirror: tafsir/<slug>/<surah>.json = [{"surah", "ayah", "text"}]."""
    folder = cache / slug
    folder.mkdir(parents=True, exist_ok=True)
    texts: dict[tuple[int, int], str] = {}
    for surah in range(1, 115):
        path = folder / f"{surah}.json"
        if not path.exists():
            request = urllib.request.Request(f"{SPA5K}{slug}/{surah}.json", headers={"User-Agent": "Mozilla/5.0"})
            path.write_bytes(urllib.request.urlopen(request, timeout=120).read())
        data = json.loads(path.read_text())
        for row in data["ayahs"] if isinstance(data, dict) else data:
            text = clean(row.get("text") or "")
            if text:
                texts[(int(row.get("surah", surah)), int(row["ayah"]))] = text
    return texts


def build(book: dict, dump: Path, out: Path, version: str) -> None:
    if "qul" in book:
        texts = load_qul(book["qul"], dump)
    else:
        texts = load_dump(dump)
    if book.get("split") == "headings" and "qul" not in book:
        split = load_by_headings(dump, PAREN_HEADING if book.get("heading") == "paren" else HEADING)
        # surahs where no heading was found keep Quranpedia's own (page-based) mapping
        done = {surah for surah, _ in split}
        texts = {k: v for k, v in texts.items() if k[0] not in done} | split
    target = out / f"tafsir-{book['id']}.db"
    target.unlink(missing_ok=True)
    con = sqlite3.connect(target)
    con.executescript("""
        CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
        CREATE TABLE entries(id INTEGER PRIMARY KEY, surah INTEGER, first_ayah INTEGER, last_ayah INTEGER, text TEXT);
        CREATE TABLE ayahs(surah INTEGER, ayah INTEGER, entry_id INTEGER, PRIMARY KEY(surah, ayah)) WITHOUT ROWID;
    """)
    entries: list[list] = []  # [surah, first, last, text]
    missing = 0
    for surah, count in enumerate(AYAH_COUNTS, start=1):
        for ayah in range(1, count + 1):
            text = texts.get((surah, ayah))
            last = entries[-1] if entries and entries[-1][0] == surah else None
            if text is None:
                missing += 1
                if last is None:  # nothing before it in this surah: say so rather than leave a gap
                    entries.append([surah, ayah, ayah, NO_TEXT])
                else:
                    last[2] = ayah
            else:
                text = own_part(text, ayah) if book.get("split") != "headings" else text
            if text is None:
                pass
            elif last is not None and last[3] == text and last[2] == ayah - 1:
                last[2] = ayah  # same text repeated for a group of ayahs
            else:
                entries.append([surah, ayah, ayah, text])
    rows = []
    for i, (surah, first, last, text) in enumerate(entries, start=1):
        con.execute("INSERT INTO entries VALUES (?,?,?,?,?)", (i, surah, first, last, text))
        rows += [(surah, a, i) for a in range(first, last + 1)]
    con.executemany("INSERT INTO ayahs VALUES (?,?,?)", rows)
    meta = dict(id=book["id"], name=book["name"], nameEn=book["nameEn"], author=book["author"],
                authorEn=book["authorEn"],
                source="https://qul.tarteel.ai" if "qul" in book else "https://quranpedia.net",
                sourceBook=str(book.get("book", book.get("qul"))),
                dumpVersion=version)
    con.executemany("INSERT INTO meta VALUES (?,?)", meta.items())
    con.commit()
    con.execute("VACUUM")
    con.close()
    print(f"{target.name}: {len(entries)} entries, {len(rows)} ayahs covered, {missing} without own text, "
          f"{target.stat().st_size / 1e6:.1f} MB", file=sys.stderr)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--dumps", default=str(ROOT / "out" / "cache" / "quranpedia"))
    ap.add_argument("--out", default=str(ROOT / "out"))
    args = ap.parse_args()
    dumps, out = Path(args.dumps).expanduser(), Path(args.out).expanduser()
    dumps.mkdir(parents=True, exist_ok=True)
    manifest = dumps / "manifest.json"
    if not manifest.exists():
        urllib.request.urlretrieve(DUMPS + "manifest.json", manifest)
    version = json.loads(manifest.read_text())["version"]
    for book in BOOKS:
        if "qul" in book:
            build(book, dumps.parent / "qul", out, version)
            continue
        path = dumps / f"{book.get('dump', 'tafsir-book')}-{book['book']}.json.gz"
        if not path.exists():
            print(f"downloading {path.name}", file=sys.stderr)
            urllib.request.urlretrieve(DUMPS + path.name, path)
        build(book, path, out, version)
    return 0


if __name__ == "__main__":
    sys.exit(main())
