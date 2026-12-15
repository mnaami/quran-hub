# quran-hub-server

Resource packs for the Quran Hub apps: a `manifest.json` plus versioned zip
packs, served as **static files**. In production they belong on a CDN /
object storage (Cloudflare R2 or S3 + CloudFront); no application server is
needed. For development, `dev_server.py` serves them locally with HTTP Range
so app downloads can resume.

> **Publish only packs you have permission to ship.** The Hafs and Warsh
> mushaf packs come from KFGQPC's official files, used with their permission;
> `deploy.sh` publishes only those. Tafsir books and the core pack stay local
> until their licences are confirmed. Never publish packs from the older QPC
> Hafs build (`build_hafs_layout.py`).

## Layout

```
public/                   generated, git-ignored
  manifest.json           schemaVersion 1, list of packs (see below)
  packs/<id>-v<N>.zip     immutable: a new version gets a new file name
```

Packs (built by `quran-hub-data/scripts/build_packs.py`):

| id | contents | size (zip) |
| --- | --- | --- |
| `core` | surah-name calligraphy font | ~0.2 MB |
| `hafs-layout` | `hafs_layout.db` (pages, words, surahs, juz, rub) | ~2.6 MB |
| `hafs-fonts-01` … `hafs-fonts-30` | QPC V2 page fonts, one pack per juz | 3-6 MB each |
| `warsh-text` | `warsh_text.db` (HarfBuzz-shaped) + KFGQPC Warsh font | ~2.8 MB |

Total about 141 MB (217 MB unpacked).

Manifest entry:

```json
{"id": "hafs-fonts-15", "version": 1, "riwayah": "hafs", "kind": "fonts",
 "title": "Hafs juz 15", "titleAr": "حفص - الجزء 15", "pages": [282, 301],
 "url": "packs/hafs-fonts-15-v1.zip", "sha256": "…", "size": 4791234,
 "installedSize": 7321098, "files": ["p282.ttf", "…"], "minAppVersion": "0.1.0"}
```

`url` is relative to the manifest. Clients verify `sha256` before unpacking,
keep the installed `version`, and offer an update when the manifest's
version is higher. A pack whose `minAppVersion` is above the app's version is
hidden.

## Build and run locally

```sh
cd quran-hub-data
/usr/bin/python3 scripts/build_packs.py            # writes ../quran-hub-server/public
/usr/bin/python3 -m unittest tests.test_packs      # sizes, sha256, zip contents, page coverage

cd ../quran-hub-server
/usr/bin/python3 dev_server.py                     # http://127.0.0.1:8080/manifest.json (localhost only)
/usr/bin/python3 dev_server.py --throttle 1        # 1 MB/s, to watch progress and resume
/usr/bin/python3 -m unittest test_dev_server       # Range / If-Range / 416 behaviour
```

Pointing the apps at it:

- **iOS simulator:** `http://localhost:8080/manifest.json` (the default in debug builds).
- **Android emulator:** `http://10.0.2.2:8080/manifest.json`.
- **A phone over USB:** `adb reverse tcp:8080 tcp:8080`, then `http://127.0.0.1:8080/manifest.json`
  (the Android default). This keeps the server on localhost.
- **Over Wi-Fi (not recommended while the data is unlicensed):** start with
  `--host 0.0.0.0` on a trusted network and enter the Mac's LAN address, e.g.
  `http://192.168.1.20:8080/manifest.json`, in Settings › Downloads › Server
  (the Mac firewall must allow incoming connections for Python).

To publish an update: rebuild with `--version N+1`; apps see the higher
version and offer "Update".

## Deploying (later, once data is licensed)

1. Build the packs with the licensed data and a new version number.
2. Upload `public/packs/*.zip` first (immutable, `Cache-Control: public,
   max-age=31536000, immutable`), then `public/manifest.json`
   (`Cache-Control: no-cache`) so clients never see a manifest pointing at
   missing files. Example with Cloudflare R2 (S3 API):

   ```sh
   aws s3 sync public/packs s3://quranhub-packs/packs --endpoint-url "$R2_ENDPOINT" \
       --cache-control "public, max-age=31536000, immutable"
   aws s3 cp public/manifest.json s3://quranhub-packs/manifest.json --endpoint-url "$R2_ENDPOINT" \
       --cache-control "no-cache" --content-type application/json
   ```

3. Put the bucket behind a custom domain (e.g. `packs.quranhub.app`) with
   HTTPS; R2 and CloudFront both support Range requests.
4. Set that manifest URL as the release default in the apps.

## Production

The packs are served by the Caddy container on the shared server (169.58.74.238, compose
project in `/opt/flowise`), the same way as verathic.com: Caddy mounts `/opt/flowise/sites`
read-only at `/srv/sites`, and `deploy.sh` rsyncs `public/` into `/opt/flowise/sites/quranhub`
as the `deploy` user. Caddy's `file_server` answers HTTP Range, so app downloads resume.

One-time setup:

1. Cloudflare DNS for verathic.com: an A record `quranhub` -> 169.58.74.238 (proxied, like
   verathic.com; Caddy still gets its Let's Encrypt certificate through the HTTP challenge).
2. On the server, `mkdir /opt/flowise/sites/quranhub` (owned by `deploy`) and add this block to
   `/opt/flowise/Caddyfile` after the verathic.com blocks (done 2026-12-15; backup
   Caddyfile.bak-20261215), then restart the caddy service
   (`docker compose -f compose.prod.yaml restart caddy`; the admin API is off, so no reload):

```
# --- quranhub.verathic.com (Quran Hub resource packs, static) ---------------------------
# Files are rsynced into /opt/flowise/sites/quranhub by quran-hub-server/deploy.sh.
quranhub.verathic.com {
	root * /srv/sites/quranhub
	@packs path /packs/*
	header @packs Cache-Control "public, max-age=31536000, immutable"
	header /manifest.json Cache-Control "no-cache"
	file_server
}
```

3. Build the app with `-PquranHubManifestUrl=https://quranhub.verathic.com/manifest.json`.

## Website

`site/` is the public website at https://quranhub.verathic.com/ (English at `/`, Arabic at
`/ar/`, privacy policy at `/privacy/`). `deploy.sh` rsyncs it into the server root next to
`manifest.json` and `packs/`, which it never touches. The two landing pages are generated from
one template with an English and an Arabic string table:

```sh
python3 website/build_site.py      # rewrites site/index.html, site/ar/index.html, robots.txt, sitemap.xml
```

Edit the copy in `website/build_site.py`, not the generated HTML. List only features cleared for
release (no mp3quran.net reciters or tafsir until their licences are confirmed). Fonts in
`site/fonts/` are Manrope, IBM Plex Sans Arabic and Amiri (SIL OFL), self-hosted so the site makes
no third-party requests. Screenshots in `site/assets/*.webp` are 640 px wide WebP.
