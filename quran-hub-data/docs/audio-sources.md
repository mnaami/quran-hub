# Per-ayah audio sources (research, 2026-11-17)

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

## 6. Draft permission request (not sent)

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
