#!/usr/bin/env bash
#
# Publish the resource packs to the production server.
#
#   ./deploy.sh
#
# Same setup as verathic.com: the Caddy container in /opt/flowise serves
# /opt/flowise/sites/quranhub as https://quranhub.verathic.com (see "Production" in README.md),
# so publishing is a copy and needs no restart.
#
# Only packs cleared for release go out: the Hafs and Warsh mushaf packs (KFGQPC, used with
# permission) and the tafsir books (published 2026-12-17 at Mohammed's request). The core pack
# (Quran.com surah-name font; the apps bundle it) stays local until its licence is confirmed.
# The Muhammadi page images went out on 2026-12-28 (Mohammed: "I have the permission"); its text pack stays
# local, because it holds a font whose permission isn't confirmed.
# Packs go first and the manifest last, so a phone never sees a manifest that points at a
# missing pack. Pack files are immutable (a new version gets a new name); old ones stay for
# phones on an older manifest.

set -euo pipefail

readonly TARGET="deploy@169.58.74.238:/opt/flowise/sites/quranhub"
readonly RELEASED='^((hafs|warsh)-(layout|fonts-[0-9]+)|tafsir-[a-z]+|muhammadi-(layout|pages-[0-9]+))$'

cd "$(dirname "${BASH_SOURCE[0]}")"
test -f public/manifest.json || { echo "No public/manifest.json: run quran-hub-data/scripts/build_packs.py first" >&2; exit 1; }

stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/packs"
/usr/bin/python3 -I - "$RELEASED" public "$stage" <<'PY'
import json, re, shutil, sys
from pathlib import Path
pattern, public, stage = re.compile(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
manifest = json.loads((public / "manifest.json").read_text())
manifest["packs"] = [p for p in manifest["packs"] if pattern.match(p["id"])]
for p in manifest["packs"]:
    shutil.copy2(public / p["url"], stage / p["url"])
(stage / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=1) + "\n")
print(f"{len(manifest['packs'])} packs, {sum(p['size'] for p in manifest['packs']) / 1e6:.1f} MB", file=sys.stderr)
PY

rsync -az "$stage/packs/" "$TARGET/packs/"
rsync -az "$stage/manifest.json" "$TARGET/manifest.json"
# Static pages (privacy policy for the store listing).
rsync -az site/ "$TARGET/"

echo "Published to https://quranhub.verathic.com/manifest.json"
