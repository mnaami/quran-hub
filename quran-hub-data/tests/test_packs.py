"""Checks for the pack builder output (run build_packs.py first)."""
import hashlib
import json
import unittest
import zipfile
from pathlib import Path

PUBLIC = Path(__file__).resolve().parent.parent.parent / "quran-hub-server" / "public"
MANIFEST = PUBLIC / "manifest.json"


@unittest.skipUnless(MANIFEST.exists(), "run scripts/build_packs.py first")
class PackTests(unittest.TestCase):
    def setUp(self):
        self.manifest = json.loads(MANIFEST.read_text())
        self.packs = {p["id"]: p for p in self.manifest["packs"]}

    def test_manifest_shape(self):
        self.assertEqual(self.manifest["schemaVersion"], 1)
        for p in self.manifest["packs"]:
            for key in ("id", "version", "riwayah", "kind", "url", "sha256", "size", "minAppVersion", "files"):
                self.assertIn(key, p, p["id"])
        expected = ({"core", "hafs-layout", "warsh-layout"} | {f"hafs-fonts-{j:02d}" for j in range(1, 31)}
                    | {f"warsh-fonts-{n:02d}" for n in range(2, 51)})
        self.assertEqual(set(self.packs), expected)

    def test_font_chunks_cover_every_page_once(self):
        pages = []
        for j in range(1, 31):
            first, last = self.packs[f"hafs-fonts-{j:02d}"]["pages"]
            pages += list(range(first, last + 1))
            self.assertEqual(self.packs[f"hafs-fonts-{j:02d}"]["files"],
                             [f"p{p}.ttf" for p in range(first, last + 1)])
        self.assertEqual(pages, list(range(1, 605)))

    def test_warsh_fonts_cover_pages_15_to_604_once(self):
        pages = []
        for n in range(2, 51):
            first, last = self.packs[f"warsh-fonts-{n:02d}"]["pages"]
            pages += list(range(first, last + 1))
            self.assertEqual(self.packs[f"warsh-fonts-{n:02d}"]["files"], [f"QCF4_Warsh_{n:02d}_W.ttf"])
        self.assertEqual(pages, list(range(15, 605)))

    def test_zips_match_manifest(self):
        for p in self.manifest["packs"]:
            path = PUBLIC / p["url"]
            data = path.read_bytes()
            self.assertEqual(len(data), p["size"], p["id"])
            self.assertEqual(hashlib.sha256(data).hexdigest(), p["sha256"], p["id"])
            with zipfile.ZipFile(path) as z:
                self.assertEqual(sorted(z.namelist()), sorted(p["files"]), p["id"])
                self.assertIsNone(z.testzip(), p["id"])


if __name__ == "__main__":
    unittest.main()
