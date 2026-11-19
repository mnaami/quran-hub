#!/bin/sh
# Copy the built DEV/PROTOTYPE pack into the iOS app's resources.
# Run after build_hafs_layout.py. Then run `xcodegen generate` in quran-hub-ios
# so Xcode picks up the new font files.
#
# DEV ONLY: these files must not ship (see ../README.md). They are git-ignored
# in the iOS app except for the small committed pages 1-3 fallback.
set -eu

here="$(cd "$(dirname "$0")/.." && pwd)"
src="$here/out"
dest="$here/../quran-hub-ios/QuranHub/Resources/DevPack"

if [ ! -f "$src/hafs_layout.db" ]; then
    echo "missing $src/hafs_layout.db - run scripts/build_hafs_layout.py first" >&2
    exit 1
fi

mkdir -p "$dest/fonts"
cp "$src/hafs_layout.db" "$dest/hafs_layout.db"
cp "$src"/fonts/p*.ttf "$dest/fonts/"
cp "$src/fonts/sura_names.ttf" "$dest/fonts/"
# Warsh (build_warsh_layout.py --sample 1-3), if built.
if [ -f "$src/warsh_layout.db" ]; then
    cp "$src/warsh_layout.db" "$dest/warsh_layout.db"
    [ -f "$src/warsh_layout_sample.db" ] && cp "$src/warsh_layout_sample.db" "$dest/warsh_layout_sample.db"
    cp "$src"/fonts/QCF4_*.ttf "$dest/fonts/"
fi

count=$(ls "$dest"/fonts/p*.ttf | wc -l | tr -d ' ')
echo "installed hafs_layout.db and $count fonts into $dest"
du -sh "$dest"
