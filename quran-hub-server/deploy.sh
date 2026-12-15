#!/usr/bin/env bash
#
# Publish the resource packs (public/manifest.json + public/packs/) to the production server.
#
#   ./deploy.sh
#
# Same setup as verathic.com: the Caddy container in /opt/flowise serves
# /opt/flowise/sites/quranhub as a static site (see "Production" in README.md), so publishing
# is a copy. No restart is needed. Packs first, manifest last: a phone never sees a manifest
# that points at a pack that is not there yet.

set -euo pipefail

readonly TARGET="deploy@169.58.74.238:/opt/flowise/sites/quranhub"

cd "$(dirname "${BASH_SOURCE[0]}")"

test -f public/manifest.json || { echo "No public/manifest.json: run quran-hub-data/scripts/build_packs.py first" >&2; exit 1; }
/usr/bin/python3 -c "import json,sys; json.load(open('public/manifest.json'))"

# Pack files are immutable (a new version gets a new name), so old ones stay for phones on an older manifest.
rsync -az public/packs/ "$TARGET/packs/"
rsync -az public/manifest.json "$TARGET/manifest.json"

echo "Published to https://quranhub.verathic.com/manifest.json"
