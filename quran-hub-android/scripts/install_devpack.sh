#!/bin/sh
# Copy the DEV/PROTOTYPE Hafs pack into the Android app's assets.
# Run after quran-hub-data/scripts/build_hafs_layout.py --pages 1-604.
# DEV ONLY: these files must not ship (see quran-hub-data/README.md). The full
# pack is git-ignored; only the pages 1-3 sample is committed.
set -eu
here="$(cd "$(dirname "$0")/.." && pwd)"
src="$here/../quran-hub-data/out"
dest="$here/app/src/main/assets/devpack"
if [ ! -f "$src/hafs_layout.db" ]; then
    echo "missing $src/hafs_layout.db - run quran-hub-data/scripts/build_hafs_layout.py first" >&2
    exit 1
fi
mkdir -p "$dest/fonts"
cp "$src/hafs_layout.db" "$dest/hafs_layout.db"
cp "$src"/fonts/p*.ttf "$dest/fonts/"
echo "installed hafs_layout.db and $(ls "$dest"/fonts/p*.ttf | wc -l | tr -d ' ') fonts into $dest"
du -sh "$dest"
