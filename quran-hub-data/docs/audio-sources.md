# Audio sources (research, 2026-11-17; surah files and timings added 2026-11-18)

Goal: per-ayah MP3 recitation for Hafs and Warsh, and what we may do with it.
Data file: `data/reciters.json`. **Nothing here comes with a licence that
lets us redistribute the audio. Treat all of it as dev / prototype only**
until we have written permission.

## Summary

| Question | Finding |
| --- | --- |
| Source used | everyayah.com per-ayah files, `https://everyayah.com/data/<folder>/SSSAAA.mp3` |
| Hafs reciters | Alafasy 128k, Husary 128k (murattal), Minshawi murattal 128k, Abdul Basit murattal 192k. All 200 `audio/mpeg`. |
| Warsh reciters | Abdul Basit (Warsh) 128k, Ibrahim Al-Dosary (Warsh) 128k, Yassin Al-Jazaery (Warsh) 64k. Those are the only three in `/data/warsh/`. All 200 `audio/mpeg`. |
| Warsh numbering | **Abdul Basit Warsh uses the Madani count (6214 files, matching our text) except in surahs 26 and 67. Dosary and Jazaery use the Hafs/Kufi count (6236 files)** even though the recitation is Warsh. |
| Terms of use | everyayah.com publishes none. quranicaudio.com: personal use only, no commercial use. mp3quran.net: "all rights available to everyone", developers may copy. |
| Permission needed | Streaming: written OK from the everyayah operator. Packs server (re-hosting): their OK **and** the recording rights holders' OK. |
| Surah files + timings (2026-11-18) | mp3quran.net: one gapless MP3 per surah plus per-ayah start/end times. 5 Warsh reciters and Saad Al-Ghamdi (Hafs). See section 7. **Ask mp3quran for permission before release: https://www.mp3quran.net/eng/contact-us** |

## 1. Folders checked (everyayah.com)

Checked with HTTP HEAD on 2026-11-17, plus the folder listing at
https://everyayah.com/data/ and https://everyayah.com/data/warsh/, and
https://everyayah.com/data/recitations.js (the site's own reciter list).

| id | Folder | kbps | Files* | 001001 | 002255 | 002285 | 002286 | 067031 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| alafasy | `Alafasy_128kbps` | 128 | 6236 + 112 `SSS000` | 200 | 200 | 200 | 200 | 404 |
| husary | `Husary_128kbps` | 128 | 6236 + `001000` | 200 | 200 | 200 | 200 | 404 |
| minshawi | `Minshawy_Murattal_128kbps` | 128 | 6236 + 113 `SSS000` | 200 | 200 | 200 | 200 | 404 |
| abdulbasit | `Abdul_Basit_Murattal_192kbps` | 192 | 6236 + 114 `SSS000` | 200 | 200 | 200 | 200 | 404 |
| abdulbasit_warsh | `warsh/warsh_Abdul_Basit_128kbps` | 128 | **6214** | 200 | 200 | 200 | **404** | 404 |
| aldosary_warsh | `warsh/warsh_ibrahim_aldosary_128kbps` | 128 | 6236 | 200 | 200 | 200 | 200 | 404 |
| aljazaery_warsh | `warsh/warsh_yassin_al_jazaery_64kbps` | 64 | 6236 + `001000` | 200 | 200 | 200 | 200 | 404 |

\* Counted from the directory listing. Every 200 response was `audio/mpeg`.
Each folder also has `000_versebyverse.zip` and a checksum file.

Why these folders. Each was the highest bitrate offered for the murattal
recitation (Alafasy 128 vs 64; Husary 128 vs 64; Minshawi murattal has
only 128; Abdul Basit murattal 192 vs 64). We left out `Husary_128kbps_Mujawwad`,
`Husary_Muallim_128kbps`, `Minshawy_Mujawwad_*` and `Abdul_Basit_Mujawwad_128kbps`
because they are mujawwad or teaching recitations. Warsh offers only one
folder per reciter.

## 2. Warsh numbering (important)

Our Warsh text (KFGQPC Warsh v10) has **6214 ayat**, Madani count
(al-Baqarah 285, al-Fatiha 7 with the basmala not counted). The Hafs/Kufi
count is 6236. The two counts differ in 50 surahs.

How we checked:
1. Counted the files per surah in each folder and compared them with both counts.
2. Probed the ayat on the boundaries (002285/002286, 067030/067031 and others).
3. Correlated each file's size (a proxy for duration, since the files are
   CBR) with the letter count of each ayah, using the Hafs text and the
   Warsh text. We did this for surahs 1, 2, 5, 18, 26 and 67.

| Folder | Surah 2 files | Size vs length correlation (surahs 2 / 5 / 18) | Verdict |
| --- | --- | --- | --- |
| Abdul Basit Warsh | 285 | Warsh text 0.97 / 0.95 / 0.95; Hafs text below 0.5 | **Madani (Warsh) count** |
| Dosary Warsh | 286 | Hafs text 0.97 / 0.96 / 0.95; Warsh text below 0.6 | **Hafs/Kufi count** |
| Jazaery Warsh | 286 | Hafs text 0.96 / 0.95 / 0.75; Warsh text below 0.35 | **Hafs/Kufi count** |

**Abdul Basit Warsh** matches our text in 112 of 114 surahs. al-Fatiha
follows the Madani split. 001001 is al-ḥamdu lillāh, and the longest of the
short ayat falls at 1:4 (iyyāka naʿbudu), not 1:5. 002001 is alif-lām-mīm
together with dhālika l-kitābu … lil-muttaqīn, so 002286 does not exist. The
two exceptions:
- **Surah 26**: 227 files against our 226 ayat. The files follow our text
  until about ayah 205-210, then run one ahead. One extra split, not yet
  pinpointed, so an ear check is needed.
- **Surah 67**: 30 files (Kufi split) against our 31 ayat. Our 67:9 and 67:10
  are both inside `067009.mp3`. Our 67:N for N ≥ 11 is file `067(N-1)`.

**Dosary and Jazaery Warsh** are cut on Hafs/Kufi ayah boundaries. To play
them against our 6214-ayah text, the app needs a Madani-to-Kufi ayah map.
Some of our ayat span two files and some files hold two of our ayat. Until
that map exists, only `abdulbasit_warsh` can play ayah by ayah against our
Warsh text (with the 26/67 fixups).

In `reciters.json`, `numbering` is `"warsh"` for Abdul Basit Warsh (with
`numbering_exceptions`) and `"hafs"` for Dosary and Jazaery.

## 3. Basmala handling

| Folder | Basmala |
| --- | --- |
| Husary | `001001` is the basmala and is byte-identical (MD5) to `bismillah.mp3`. `001000` is byte-identical to `audhubillah.mp3` (taʿawwudh). No per-surah basmala files. |
| Alafasy | `001001` is the basmala. `SSS000` exists for surahs 2-114 except 9 (presumably the basmala). Also has `bismillah.mp3` and `audhubillah.mp3`, which differ from `001001`. |
| Minshawi | `001001` is the basmala. `SSS000` exists for every surah except 9. `001000` is longer than the basmala, probably the taʿawwudh. |
| Abdul Basit (Hafs) | `001001` is the basmala. `SSS000` exists for **all 114** surahs, including 9, so it is not a pure basmala. |
| Abdul Basit Warsh | **No basmala anywhere.** There is no `SSS000` or `bismillah.mp3`, and `001001` is al-ḥamdu. |
| Dosary Warsh | Kufi cut, so `001001` is the basmala (going by the duration pattern). No `SSS000`. |
| Jazaery Warsh | Has `001000` (not identified). Pause analysis suggests `SSS001` of the other surahs **starts with the basmala** (002001 is about 3.6 s of speech, a pause, then alif-lām-mīm). |

In every folder, `SSS001` of the other surahs starts with the ayah itself,
except possibly Jazaery. Recommended approach: before surahs 2-114 (except 9),
play the reciter's own `001001` for Hafs folders. For Abdul Basit Warsh, play
no basmala or take one from another source. The `SSS000` files were not
checked by ear, so don't rely on them.

## 4. Who runs the sites, and their terms

### everyayah.com
- The site has no About, Terms or Copyright page. The home page
  (https://everyayah.com/) and the old index (https://everyayah.com/old_index.html)
  only list file folders and a "Contact Us" link.
- That "Contact Us" link goes to **https://quran.zendesk.com/hc/en-us**,
  the Quran.com help desk, the same one quranicaudio.com uses. This suggests
  Quran Foundation runs the site or is closely tied to it, but no page we
  read says so.
- RDAP (https://rdap.org/domain/everyayah.com): registered 2008-08-24 through
  Squarespace Domains II LLC. The registrant is redacted.
- **No licence or terms of use are stated** for the files, so we have no
  permission to stream, bundle or redistribute them. A default of "all rights
  reserved" applies.

### quranicaudio.com
- Its About page (https://quranicaudio.com/about) says the MP3s may be
  downloaded for **personal use free of charge**, and must **not be used
  for commercial purposes**, because many files carry rules that stop
  anyone but the publishing companies from selling them. It also says
  files come from many sources: some ripped from CDs, some taken from other
  sites (HidayahOnline, DawahAcademy, mp3quran, tvquran, among others),
  some sent in by users.
- The Quran.com footer (https://quran.com/about-us) lists "Quran Audio" among
  the "non-profit projects owned, managed, or sponsored by Quran Foundation".
  quranicaudio.com links its apps as "Quran Audio by Quran.com".
- Quran.com terms (https://quran.com/terms-and-conditions, last updated
  2026-07-28): Quran.com is "provided and managed by Quran Foundation, Inc."
  Content, including sound recordings, is for "personal, non-commercial use
  only".

### Quran Foundation API (the sanctioned route to their audio)
- Developer terms (https://api-docs.quran.foundation/legal/developer-terms/,
  last updated 2026-10-11). "QF Content" includes audio. Developers may show
  it in their app but **may not sell, sublicense or redistribute** it.
  "Redistribution" means offering it to others as data, for example a
  download or a content package. Serving it from our own backend inside our
  app is "not, by itself, redistribution".
- They **forbid caching QF Content for more than 1 week** unless it comes
  through their Content Sync APIs, and font files and Mushaf images have a
  separate rule (allowed with credit to Quran Foundation). A free app is
  allowed under these terms.
- These terms cover content fetched through their API. They don't
  explicitly cover everyayah.com, but they show what the operator is likely
  to accept.

### mp3quran.net
- Pages read: https://www.mp3quran.net/eng/about,
  https://www.mp3quran.net/eng/privacy, https://www.mp3quran.net/eng/api.
  None of these pages names the operator. The privacy page lists
  mp3quran.org and qurango.net as sister sites.
- Its privacy page has a "Copyrights" line: "All rights are available to everyone, and we
  allow any visitor or developer to copy any material or use any link on
  the websites". The Arabic text says the same. This is the most permissive
  statement we found. It is mostly **full-surah** audio (plus a timing API),
  not per-ayah files. It is also one line in a privacy policy, not a
  licence, and says nothing on whether the reciters agreed.
- RDAP: registered 2006-06-17 through GoDaddy. The registrant is redacted.

### Who owns the recordings
None of the sites claims to own the recordings. quranicaudio says outright
that publishers hold rights over many files. Rights normally sit with the
reciter (or his heirs) and the producer or broadcaster of the original
recording. For the classic Egyptian murattal sets (Husary, Minshawi, Abdul
Basit), the producer is generally believed to be a state broadcaster or
record label. Alafasy publishes his own recordings. **We have not verified
these owners.** That is the main open item.

## 5. What permission we need

| Use | Permission needed from |
| --- | --- |
| Stream from everyayah.com in the app (hotlink), with the device cache | Written OK from the everyayah.com operator (ask through https://quran.zendesk.com, which is presumably Quran Foundation). Ideally also the reciter or publisher, but the site operator is the minimum. |
| Re-host on our packs server, or bundle in the app | (a) The site operator, for their segmented per-ayah files and checksums, **and** (b) each recording's rights holder (the reciter, his estate or his publisher or broadcaster), because re-hosting is redistribution. Per reciter, in writing, naming the use (free, non-commercial, attribution, offline caching). |
| Use the Quran Foundation API instead | Accept their developer terms. No bundling or re-hosting packs. Caching is limited to 1 week unless done through Content Sync. |
| Use mp3quran.net | Their stated policy allows developers to copy, but get a confirming email that covers re-hosting, and check the rights for each reciter. |

## 6. Surah files with ayah timings (mp3quran.net, 2026-11-18)

The apps have a second playback mode, `"mode": "surah"` in `data/reciters.json`: one
gapless MP3 per surah (`<base_url>SSS.mp3`) and the start/end of each ayah in ms. Playing
an ayah seeks in the surah file, highlighting follows the timings, next/previous and
repeats seek, downloads are one file per surah. Ayah 1 starts from 0 ms so the basmala
(and any isti'adha) before it is heard. Per-ayah reciters (`"mode": "ayah"`) are unchanged.

- Audio: moshaf `server` + 3-digit surah + `.mp3`, e.g.
  https://cdn.mp3quran.net/audio/yassen-jazairi/r1/002.mp3. HEAD 200 `audio/mpeg` for
  001, 002, 067, 114 of every reciter below (2026-11-18).
- Timing: https://mp3quran.net/api/v3/ayat_timing?surah=S&read=R (R = moshaf id), list of
  reads with timing: https://mp3quran.net/api/v3/ayat_timing/reads. We keep `ayah`,
  `start_time`, `end_time` and drop `page`, `polygon`, `x`, `y`. No reciter below had an
  ayah-0 entry.
- The files are CBR MP3 with an ID3 tag but **no Xing/VBRI seek table**. Android needs
  `DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)` or ExoPlayer can't
  seek in them. AVPlayer seeks fine.
- Surah 2 is large (85-147 MB per reciter), so streaming is the default; downloading is per surah.

Scripts:
- `scripts/fetch_timings.py [id ...]` downloads the 114 timing lists per reciter
  (cached in `out/timing-cache/<read>/`) into `data/timings/<id>.json`
  (`{"read", "riwayah", "untimed": {surah: reason}, "intro": {}, "surahs": {surah: [[start, end], ...]}}`).
  A surah whose timed ayah count differs from our text (Hafs 6236, Warsh 6214, Madani
  count) goes to `untimed`.
- `scripts/check_timing_alignment.py --hafs <hafs_layout.db> --warsh <warsh_text.db> [--fix]`
  checks the boundaries too: equal counts can still be split differently (al-Fatiha has 7
  ayat in both counts). It correlates each ayah's duration with its letter count in our text
  and in the other riwayah's text, and flags a surah when the other text fits clearly better
  (+0.15). `--fix` moves flagged surahs to `untimed`.
- `scripts/app_reciters.py` copies the timings into the apps (iOS
  `Resources/Timings/timing_<id>.json`, Android `assets/timings/<id>.json`) as
  `{"surahs": ..., "untimed": [...]}`.

In the apps, an **untimed surah plays whole from its start with no ayah highlighted** (and the
reader doesn't follow it), rather than highlighting the wrong ayah. The reciter list says how
many surahs that is.

| id | Reciter | Riwayah | read | Folder | kbps | Count check | Boundary check | Timed surahs |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| yassin_warsh | Yassin Al-Jazairi / القارئ ياسين | Warsh | 14 | `yassen-jazairi/r1` | 96 mono 22 kHz | 114/114 match | ok | 114 |
| kouchi_warsh | Laayoun El Kouchi / العيون الكوشي | Warsh | 16 | `laayoun-kouchi/r1` | 128 | 114/114 match | ok | 114 |
| qazabri_warsh | Omar Al-Qazabri / عمر القزابري | Warsh | 80 | `omar-kazabri/r1` | 128 | 114/114 match | ok | 114 |
| husary_warsh | Mahmoud Khalil Al-Husary (Warsh) / محمود خليل الحصري | Warsh | 120 | `mahmoud-husary/r3` | 64 mono 11 kHz | 114/114 match | ok | 114 |
| saayed_warsh | Mohammad Saayed / محمد سايد | Warsh | 134 | `muhammad-saayed/r1` | 128 | **50 surahs differ** | **8 more on Kufi boundaries** | **56** |
| ghamdi | Saad Al-Ghamdi / سعد الغامدي | Hafs | 30 | `saad-ghamdi/r1` | 96 | 114/114 match | ok | 114 |

**Removed from the apps on 2026-11-19** (no Madani-count timings exist for him anywhere: mp3quran is the only per-ayah timing source; EveryAyah, Quran.com, QuranicAudio and alquran.cloud don't carry him).

**Mohammad Saayed's timings are cut on Hafs/Kufi ayah boundaries** even though he recites Warsh:
the timed counts equal the Hafs counts in every surah, and differ from our Warsh text in the
50 surahs where the two counts differ (2, 4, 5, 6, 8, 9, 11, 13, 14, 17, 18, 19, 20, 21, 22, 23,
24, 26, 27, 30, 31, 35, 36, 38, 39, 40, 41, 42, 44, 45, 46, 47, 52, 53, 55, 56, 57, 58, 67, 71,
73, 74, 75, 79, 89, 96, 99, 101, 106, 107). Of the surahs with equal counts, the boundary check
flags 3, 7, 28, 29, 32, 43, 69 (duration fits the Hafs text at r≈0.9, our Warsh text at
0.3-0.65), and al-Fatiha by hand (his longest of ayat 2-6 is the 5th, *iyyāka naʿbudu*, which is
Hafs 1:5 and our Warsh 1:4). Those 58 surahs play whole. Fixing them would need a Madani-to-Kufi
map of where our ayat start inside his Kufi segments.

Alignment checks (2026-11-18):
- Boundary check, median duration~letters correlation per reciter: Ghamdi 0.94, Husary Warsh 0.92,
  Qazabri 0.91, Kouchi 0.89, Yassin 0.87. Surahs 88, 94, 96, 104, 105 score low for every reciter
  (short, even ayat), so a low score alone is not used as a flag.
- Silence check on surah 67 (31 ayat in our Warsh text, 30 in Hafs): the start of each ayah
  2..N lies in one of the quietest 10% of 50 ms frames within ±0.15 s for Yassin 29/30, Kouchi
  28/30, Qazabri 28/30, Husary Warsh 29/30, Ghamdi 29/29; random times score 14-21%.
- Al-Fatiha for the four good Warsh reciters starts ayah 1 after 5-14 s of isti'adha + basmala,
  and the longest of ayat 2-6 is the 4th (*iyyāka naʿbudu*, Madani 1:4): Warsh split.
- In the apps (iOS simulator, Android emulator), Yassin's ayah changes land within 20-40 ms of
  the timings (1:2 at 17801 ms for 17800, 2:2 at 22200 for 22180, 67:2 at 13884 for 13880).

Not ear-checked: where the basmala ends inside each surah file, and the Ghamdi files are a Hafs
murattal from mp3quran (everyayah only has Ghamdi at 40 kbps).

### More Hafs reciters (everyayah per-ayah, 2026-11-18)

From https://everyayah.com/data/recitations.js, highest-bitrate murattal folder. HEAD 200
`audio/mpeg` for 001001, 002255, 002286, 114006 (and 002001); Kufi count, so 001001 is the
basmala and is played before surahs 2-114 except 9, like the other Hafs folders.

| id | Reciter | Folder | kbps | SSS000 |
| --- | --- | --- | --- | --- |
| maher | Maher Al-Muaiqly / ماهر المعيقلي | `MaherAlMuaiqly128kbps` (also 64k) | 128 | 002000 exists (not ear-checked) |
| sudais | Abdur-Rahman As-Sudais / عبد الرحمن السديس | `Abdurrahmaan_As-Sudais_192kbps` (also 64k) | 192 | 002000 exists (not ear-checked) |
| yasser_dosari | Yasser Al-Dosari / ياسر الدوسري | `Yasser_Ad-Dussary_128kbps` | 128 | 002000 exists (not ear-checked) |

Saad Al-Ghamdi is only on everyayah as `Ghamadi_40kbps`, so he comes from mp3quran (surah
files, 96 kbps, all 114 surahs timed) instead.

### Imams of the Haram (2026-11-19)

Imams (current or former) of Masjid al-Haram and Masjid an-Nabawi, Hafs only, and only where
ayah highlighting works: an everyayah folder whose directory listing has SSS001..SSSNNN for
every surah with our Hafs count, or mp3quran surah files whose ayat_timing has our Hafs count
(`fetch_timings.py`) and passes `check_timing_alignment.py` (0 surahs flagged).

| id | Reciter | Source | kbps | Notes |
| --- | --- | --- | --- | --- |
| shuraim | Saud Al-Shuraim / سعود الشريم | everyayah `Saood_ash-Shuraym_128kbps` | 128 | extra files 012112-012116, 091016 ignored |
| budair | Salah Al-Budair / صلاح البدير | everyayah `Salah_Al_Budair_128kbps` | 128 | |
| juhany | Abdullah Awad Al-Juhany / عبدالله عواد الجهني | everyayah `Abdullaah_3awwaad_Al-Juhaynee_128kbps` | 128 | |
| hudhaify | Ali Al-Hudhaify / علي بن عبدالرحمن الحذيفي | everyayah `Hudhaify_128kbps` | 128 | |
| qasim | Abdulmohsen Al-Qasim / عبدالمحسن القاسم | everyayah `Muhsin_Al_Qasim_192kbps` | 192 | |
| ayyub | Muhammad Ayyub / محمد أيوب | everyayah `Muhammad_Ayyoub_128kbps` | 128 | |
| ali_jaber | Ali Jaber / علي جابر | everyayah `Ali_Jaber_64kbps` | 64 | mp3quran read 76 is 320 kbps (~250 MB for al-Baqarah) |
| thubaiti | Abdulbari Al-Thubaiti / عبدالباري الثبيتي | mp3quran read 49 | 128 | 114 timed, median r=0.92 |
| buaijan | Abdullah Al-Buaijan / عبدالله البعيجان | mp3quran read 58 | 128 | 114 timed, median r=0.91 |
| khayyat | Abdullah Khayyat / عبدالله خياط | mp3quran read 61 | 128 | 114 timed, median r=0.91 |
| akhdar | Ibrahim Al-Akhdar / إبراهيم الأخضر | mp3quran read 1 | 80 | 111 timed; 19, 36, 93 untimed (last ayah's end_time is before its start) |

Not added: Bandar Baleela, Faisal Ghazzawi, Badr Al-Turki (no everyayah folder, no mp3quran
ayah timings); Ahmad Talib bin Humaid (mp3quran read 137 times only 107 surahs).

### Ahmed Kaseb (2026-12-28)

`kaseb`, Ahmed Kaseb / أحمد كاسب, Hafs murattal. Not on everyayah or mp3quran.

- **Audio:** way2quran.com, `https://media.way2quran.com/ahmed-kaseb/hafs-an-asim/SSS.mp3`, about 120 kbps VBR.
  Surah 99 is named `99.mp3` (`file_map`). No reuse terms are published: dev only until cleared. Before a
  release, also add way2quran.com to the audio hosts on the website's privacy page.
- **Timings:** [Quranic Universal Audio](https://github.com/QUD-Technologies/quranic-universal-audio) v5.2.0,
  QUA Dataset License 1.0, accepted by Mohammed on 2026-12-28. The app must be free, ads may not interrupt the
  recitation, QUD Technologies is credited on the Sources screen, and **the timings may not be published, raw or
  converted**. They are gitignored; make them with `scripts/fetch_qua_timings.py kaseb`, then
  `scripts/app_reciters.py`. A build without them plays his surahs whole.
- **VBR:** seeking by the Xing table is off by up to 36 s in al-Baqarah. The timing file has a `points` table
  (byte and time of an MP3 frame just before each ayah) and the apps open the file there (Android
  `OffsetDataSource`, iOS `OffsetAudio`). Sampled audio was within 34 ms of the stated time.
- **Checks:** 114 surahs timed, median r=0.94, 0 flagged. 37:179 is missing from the dataset but recited: it
  uses the 4 s gap between 37:178 and 37:180. Not ear-checked.

### Reciter picker

The picker lists only the reciters of the current mushaf's riwayah (this was already the
behaviour) and its header now names it ("Reciter · Warsh").

## 7. Draft permission request (not sent)

### English

> **Subject:** Permission request: streaming per-ayah recitations in a free Quran app
>
> Assalamu alaykum wa rahmatullah,
>
> We are building a free, non-commercial Quran reading app for iOS and
> Android. It has no ads and no paid features. It shows the mushaf in the Hafs and
> Warsh riwayat, and we would like users to be able to listen ayah by ayah.
>
> We would like your permission to:
> 1. Stream the per-ayah MP3 files from your site (for example
>    https://everyayah.com/data/Alafasy_128kbps/) inside the app;
> 2. Cache the files on the user's device, so that ayat a user has already
>    played or chosen to download work offline;
> 3. If possible, host copies of the same files on our own server, to reduce
>    load on yours.
>
> We will credit your site and each reciter by name inside the app, and on
> the store listing if you wish. We will not change the audio and will not
> sell it. We will follow any conditions you set, including bandwidth limits or a
> required credit line.
>
> If some recordings belong to other rights holders (reciters, their
> families or publishers), could you tell us whom we should contact?
>
> JazakumAllahu khayran,
> [Name] - [App name] - [contact email]

### العربية

> **الموضوع:** طلب إذن باستخدام تلاوات الآيات في تطبيق قرآن مجاني
>
> السلام عليكم ورحمة الله وبركاته،
>
> نعمل على تطبيق مجاني غير ربحي لقراءة القرآن الكريم على iOS وAndroid، بلا
> إعلانات ولا مزايا مدفوعة. يعرض التطبيق المصحف بروايتي حفص وورش، ونرغب
> في تمكين المستخدمين من الاستماع إلى التلاوة آيةً آية.
>
> نرجو التكرم بالإذن لنا بما يلي:
> ١. بثّ ملفات MP3 الخاصة بكل آية من موقعكم (مثل
>    https://everyayah.com/data/Alafasy_128kbps/) داخل التطبيق؛
> ٢. حفظ الملفات مؤقتاً على جهاز المستخدم ليتمكن من الاستماع دون اتصال إلى
>    الآيات التي استمع إليها أو اختار تنزيلها؛
> ٣. وإن أمكن، استضافة نسخة من الملفات نفسها على خادمنا لتخفيف الضغط عن خادمكم.
>
> سنذكر اسم موقعكم واسم كل قارئ بوضوح داخل التطبيق، وفي صفحة المتجر إن
> رغبتم، ولن نعدّل التسجيلات ولن نبيعها، وسنلتزم بأي شروط تحددونها، كحدود
> الاستهلاك أو صيغة نسبة معيّنة.
>
> وإن كانت حقوق بعض التسجيلات تعود لجهات أخرى (القرّاء أو ورثتهم أو جهات
> النشر)، فنرجو إرشادنا إلى من ينبغي مراسلته.
>
> جزاكم الله خيراً،
> [الاسم] - [اسم التطبيق] - [البريد الإلكتروني]

## Sources read

- https://everyayah.com/, https://everyayah.com/old_index.html,
  https://everyayah.com/data/, https://everyayah.com/data/warsh/,
  https://everyayah.com/data/recitations.js
- https://quranicaudio.com/, https://quranicaudio.com/about
- https://quran.com/about-us, https://quran.com/terms-and-conditions
- https://api-docs.quran.foundation/legal/developer-terms/
- https://www.mp3quran.net/eng/about, https://www.mp3quran.net/eng/privacy,
  https://www.mp3quran.net/eng/api
- RDAP: https://rdap.org/domain/everyayah.com, /quranicaudio.com, /mp3quran.net

### From the Ayat app's list (2026-11-19)

The reciter list of the Ayat app (King Saud University, `sa.edu.ksu.Ayat`, read from
`assets/www/js/mobile.js` on Mohammed's phone) uses everyayah-style folder names. 14 of its
reciters were already here; the others, from everyayah at the highest bitrate, with the Hafs
count in every surah (directory listing):

| id | Reciter | Folder | kbps |
| --- | --- | --- | --- |
| basfar | Abdullah Basfar / عبدالله بصفر | `Abdullah_Basfar_192kbps` | 192 |
| tablawi | Mohammad Al-Tablawi / محمد محمود الطبلاوي | `Mohammad_al_Tablaway_128kbps` | 128 |
| shatri | Abu Bakr Al-Shatri / أبو بكر الشاطري | `Abu_Bakr_Ash-Shaatree_128kbps` | 128 |
| qatami | Nasser Al-Qatami / ناصر القطامي | `Nasser_Alqatami_128kbps` | 128 |
| tunaiji | Khalifa Al-Tunaiji / خليفة الطنيجي | `khalefa_al_tunaiji_64kbps` | 64 |
| yasser_salamah | Yasser Salamah / ياسر سلامة | `Yaser_Salamah_128kbps` | 128 |
| jibreel | Muhammad Jibreel / محمد جبريل | `Muhammad_Jibreel_128kbps` | 128 |
| ajmi | Ahmed Al-Ajmi / أحمد بن علي العجمي | `ahmed_ibn_ali_al_ajamy_128kbps` | 128 |
| hani_rifai | Hani Al-Rifai / هاني الرفاعي | `Hani_Rifai_192kbps` | 192 |
| banna | Mahmoud Ali Al-Banna / محمود علي البنا | `mahmoud_ali_al_banna_32kbps` | 32 |
| husary_mujawwad | Al-Husary, Mujawwad | `Husary_128kbps_Mujawwad` | 128 |
| minshawi_mujawwad | Al-Minshawi, Mujawwad | `Minshawy_Mujawwad_192kbps` | 192 |
| abdulbasit_mujawwad | Abdul Basit, Mujawwad | `Abdul_Basit_Mujawwad_128kbps` | 128 |
| husary_muallim | Al-Husary, teacher | `Husary_Muallim_128kbps` | 128 |
| minshawi_teacher | Al-Minshawi, teacher | `Minshawy_Teacher_128kbps` | 128 |
| ayman_sowaid | Ayman Suwayd, teacher | `Ayman_Sowaid_64kbps` | 64 |

Basmala: Al-Banna's SSS001 already starts with the basmala (the Ayat app skips the separate
basmala for him too; `wal-asr` 103001 is 0.88x the size of 001001), so `basmala_in_ayah1`
gives him no basmala_file. The other everyayah Ajmi folder (`..._ketaballah.net`) has the same
trait, so the plain folder is used. Size ratios of 103001/001001 for the others look normal
(0.15-0.79, Mujawwad highest); not ear-checked.

Not added: Fares Abbad (`Fares_Abbad_64kbps` has 43 files in surah 80 and 31 in surah 89, one
more than the Hafs count, so later ayat there are off by one); Khalifa Al-Tunaiji teacher
(`khaleefa_96kbps`) and Husary qasr (`husary_qasr_64kbps`) are only on the Ayat app's own server.
