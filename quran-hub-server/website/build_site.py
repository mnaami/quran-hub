#!/usr/bin/env python3
"""Builds the Quran Hub landing page in English (site/index.html) and Arabic (site/ar/index.html).

One template, two string tables, so both languages always carry the same sections.
Run:  python3 website/build_site.py   (writes into quran-hub-server/site/)

Only list features that are cleared for release: recitations from mp3quran.net and the
tafsir books stay out until their licences are confirmed.
"""
from html import escape
from pathlib import Path

SITE = Path(__file__).resolve().parent.parent / "site"
URL = "https://quranhub.verathic.com/"

ICON = {
    "book": '<path d="M12 6.5C10 5 7 4.5 3.5 5v13c3.5-.5 6.5 0 8.5 1.5 2-1.5 5-2 8.5-1.5V5C17 4.5 14 5 12 6.5zM12 6.5v13"/>',
    "list": '<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"/>',
    "audio": '<path d="M4 14v-2a8 8 0 0 1 16 0v2"/><rect x="3" y="14" width="4" height="6" rx="1.5"/><rect x="17" y="14" width="4" height="6" rx="1.5"/>',
    "mic": '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',
    "down": '<path d="M12 4v11m0 0l-4.5-4.5M12 15l4.5-4.5M5 20h14"/>',
    "globe": '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c2.5 2.6 3.8 5.6 3.8 9s-1.3 6.4-3.8 9c-2.5-2.6-3.8-5.6-3.8-9S9.5 5.6 12 3z"/>',
    "moon": '<path d="M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"/>',
    "bookmark": '<path d="M7 4h10v16l-5-3.5L7 20z"/>',
    "lock": '<rect x="5" y="10.5" width="14" height="10" rx="2.5"/><path d="M8 10.5V8a4 4 0 0 1 8 0v2.5"/>',
    "nouser": '<circle cx="12" cy="8" r="3.5"/><path d="M5 20c.8-3.6 3.6-5.5 7-5.5s6.2 1.9 7 5.5M3 3l18 18"/>',
    "chip": '<rect x="6" y="6" width="12" height="12" rx="2"/><path d="M9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4"/>',
    "seal": '<path d="M12 2.5l2.4 1.8 3-.2.9 2.9 2.4 1.8-1 2.8 1 2.8-2.4 1.8-.9 2.9-3-.2L12 21.5l-2.4-1.8-3 .2-.9-2.9-2.4-1.8 1-2.8-1-2.8 2.4-1.8.9-2.9 3 .2z"/><path d="M8.5 12l2.3 2.3 4.7-4.6"/>',
    "phone": '<rect x="6.5" y="2.5" width="11" height="19" rx="2.5"/><path d="M10.5 18.5h3"/>',
    "scroll": '<path d="M12 4v16M8 16l4 4 4-4M8 8l4-4 4 4"/>',
}


def icon(name, cls=""):
    c = f' class="{cls}"' if cls else ""
    return (f'<svg{c} viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" '
            f'stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">{ICON[name]}</svg>')


T = {
"en": dict(
    lang="en", dir="ltr", prefix="", other="ar/", other_lang="ar", other_label="العربية",
    title="Quran Hub – The Mushaf in Hafs and Warsh",
    desc="Quran Hub is a free Quran app for Android and iPhone: the Madinah Mushaf page by page in Hafs and Warsh, recitations with the ayah highlighted, and Hifz practice that listens on your phone. No ads, no accounts, no tracking.",
    search="The Quran Hub app's home page. Visitors read about the app's features (Mushaf pages in Hafs and Warsh, recitation, memorisation practice), its privacy, and where to download it. Deep green with paper-coloured phone screenshots and gold accents, in English and Arabic.",
    skip="Skip to content", nav=[("#riwayat", "Riwayat"), ("#features", "Features"), ("#hifz", "Hifz"), ("#privacy", "Privacy"), ("#faq", "FAQ")],
    get="Get the app",
    kicker="Free · Android and iPhone",
    h1="The Mushaf, in Hafs and Warsh.",
    lead="Read the Madinah Mushaf page by page exactly as printed, listen with the ayah highlighted, and practise your hifz with an app that listens. No ads, no accounts, no tracking.",
    store_play=("Coming soon on", "Google Play"), store_ios=("Later on the", "App Store"),
    facts=["Free, with no ads", "Works offline", "Arabic and English"],
    alt_hero1="Quran Hub on Android: Surah Al-Baqarah with the recited ayat highlighted and the player at the bottom",
    alt_hero2="Quran Hub on iPhone: the first page of Surah Al-Baqarah",
    riw_eyebrow="Two riwayat, one app",
    riw_h2="Hafs or Warsh, the way you learned it.",
    riw_p="Each riwayah has its own Mushaf with its own lines and pages. Choose yours when you start, and switch at any time.",
    riw=[("حفص عن عاصم", "Hafs ʿan ʿĀṣim", "The most widely read riwayah in the world", "604", "6,236", "Kufan count"),
         ("ورش عن نافع", "Warsh ʿan Nāfiʿ", "Read across North and West Africa", "604", "6,214", "Madani count")],
    pages="Pages", ayat="Ayat",
    source_b="From the official files of the King Fahd Complex.",
    source_t="The pages and fonts are KFGQPC’s own Madinah Mushaf, used with their permission and shown without changes.",
    feat_eyebrow="Made for reading",
    feat_h2="Everything stays out of the way of the page.",
    feat_p="The page fills the screen. Controls appear when you need them and step back when you don’t.",
    steps=[
        ("read-hafs", "book", "A Mushaf that feels like paper",
         "Fifteen lines a page, just as in print, with gold ayah markers and calm surah headers. Choose white, sepia or night paper.",
         ["Turn pages sideways like a book, or scroll up and down", "Pinch to zoom, and auto-scroll for long reading", "Arabic-Indic or Western digits"]),
        ("quick-index", "list", "Find any surah in a moment",
         "Touch the page slider and the surah index follows your finger, with a preview of the page. Lift to open it.",
         ["Search by surah name or number", "Juz and surah lists in Arabic and English", "Bookmarks for the places you return to"]),
        ("listen", "audio", "Listen, and follow along",
         "Choose a reciter and each ayah is highlighted on the page as it is recited.",
         ["The mini player stays out of the way", "Played audio is kept for offline listening", "Downloads only on Wi-Fi, if you prefer"]),
    ],
    hifz_id="hifz",
    hifz=("test-me", "mic", "Test me: recite, and the app listens",
          "Recite from memory and the words appear as you say them. A missed word or skipped passage is marked on the page, so you know exactly what to review.",
          ["Strict or relaxed checking", "Works without internet once the model is downloaded", "Your voice never leaves your phone"]),
    hifz_note="Hifz practice is on Android first.",
    grid_h2="And the small things, done properly.",
    grid=[("down", "Offline by design", "Download a riwayah once and read anywhere. Downloads resume, and every file is checked before use."),
          ("globe", "Arabic and English", "The whole app in either language, right to left or left to right."),
          ("moon", "Easy on the eyes", "Light, sepia and dark themes, with text weight tuned for long reading."),
          ("bookmark", "Picks up where you left off", "Your page, bookmarks and settings stay on your phone."),
          ("scroll", "Your way of reading", "Swipe direction, page turning and long-press actions are all yours to choose."),
          ("seal", "Free, with no catch", "No ads, no subscription, no paid tier.")],
    priv_eyebrow="Privacy",
    priv_h2="What you read stays between you and your phone.",
    priv_p="Quran Hub has no accounts, no ads and no analytics. It doesn’t collect, sell or share personal data.",
    priv=[("nouser", "No account, ever", "Open the app and read. There is nothing to sign up for."),
          ("chip", "Your voice stays on the phone", "Recitation checking runs on the device. Audio is never recorded, uploaded or shared."),
          ("lock", "Nothing tracked", "Bookmarks, settings and your reading position live only on your device.")],
    priv_link="Read the privacy policy",
    faq_h2="Questions",
    faq=[("Is Quran Hub really free?", "Yes. There are no ads, no subscriptions and no in-app purchases, and there won’t be."),
         ("When can I download it?", "Quran Hub is coming to Google Play first, and to the App Store after that. This page will link to the stores as soon as each one is live."),
         ("Where does the Quran text come from?", "From the King Fahd Glorious Quran Printing Complex in Madinah (KFGQPC). Both the Hafs and the Warsh Mushaf use their official pages and fonts, with their permission and without changes."),
         ("Does it work without internet?", "Yes. After you download a riwayah, reading needs no connection. Audio you have played is kept for offline listening too."),
         ("Is my voice recorded when I use Test me?", "No. Your recitation is processed entirely on your phone and is never recorded, uploaded or sent anywhere."),
         ("How much space does it need?", "The app downloads only what you choose. The Hafs Mushaf is about 140 MB, and you can remove any download in Settings.")],
    dl_h2="Quran Hub is almost here.",
    dl_p="Coming soon on Google Play, then on the App Store.",
    credit_b="Mushaf pages and fonts:",
    credit_t="King Fahd Glorious Quran Printing Complex, Madinah. Used with permission.",
    foot_nav=[("privacy/", "Privacy policy"), ("mailto:contact@verathic.com", "contact@verathic.com")],
    copy="© 2026 Verathic. Quran Hub is free and has no ads.",
),
"ar": dict(
    lang="ar", dir="rtl", prefix="../", other="../", other_lang="en", other_label="English",
    title="Quran Hub – المصحف الشريف بروايتي حفص وورش",
    desc="Quran Hub تطبيق مجاني للقرآن الكريم على أندرويد وآيفون: مصحف المدينة النبوية صفحةً صفحة بروايتي حفص وورش، وتلاوات تُظلِّل الآية، ومراجعة للحفظ تستمع إليك على جهازك. بلا إعلانات ولا حسابات ولا تتبّع.",
    search="الصفحة الرئيسية لتطبيق Quran Hub. يقرأ الزائر عن مزايا التطبيق (صفحات المصحف بروايتي حفص وورش، التلاوة، مراجعة الحفظ) وعن الخصوصية ومكان التنزيل. أخضر داكن مع لقطات شاشة بلون الورق ولمسات ذهبية، بالعربية والإنجليزية.",
    skip="انتقل إلى المحتوى", nav=[("#riwayat", "الروايات"), ("#features", "المزايا"), ("#hifz", "الحفظ"), ("#privacy", "الخصوصية"), ("#faq", "أسئلة")],
    get="حمّل التطبيق",
    kicker="مجاني · أندرويد وآيفون",
    h1="المصحف الشريف بروايتي حفص وورش",
    lead="اقرأ مصحف المدينة النبوية صفحةً صفحة كما طُبع، واستمع إلى التلاوة والآية مُظلَّلة أمامك، وراجع حفظك مع تطبيق يستمع إليك. بلا إعلانات ولا حسابات ولا تتبّع.",
    store_play=("قريبًا على", "Google Play"), store_ios=("لاحقًا على", "App Store"),
    facts=["مجاني بلا إعلانات", "يعمل دون اتصال", "بالعربية والإنجليزية"],
    alt_hero1="Quran Hub على أندرويد: سورة البقرة والآيات المتلوّة مُظلَّلة والمشغّل في الأسفل",
    alt_hero2="Quran Hub على آيفون: الصفحة الأولى من سورة البقرة",
    riw_eyebrow="روايتان في تطبيق واحد",
    riw_h2="حفص أو ورش، كما تعلّمتَ.",
    riw_p="لكل رواية مصحفها بأسطره وصفحاته. اختر روايتك عند البدء، وبدّلها متى شئت.",
    riw=[("حفص عن عاصم", "Hafs ʿan ʿĀṣim", "الرواية الأوسع انتشارًا في العالم", "٦٠٤", "٦٢٣٦", "العدّ الكوفي"),
         ("ورش عن نافع", "Warsh ʿan Nāfiʿ", "المقروءة في شمال أفريقيا وغربها", "٦٠٤", "٦٢١٤", "العدّ المدني")],
    pages="صفحة", ayat="آية",
    source_b="من الملفات الرسمية لمجمع الملك فهد.",
    source_t="الصفحات والخطوط هي مصحف المدينة النبوية الصادر عن مجمع الملك فهد لطباعة المصحف الشريف، تُستخدم بإذنه ودون أي تعديل.",
    feat_eyebrow="صُمّم للقراءة",
    feat_h2="كل شيء يفسح المجال للصفحة.",
    feat_p="الصفحة تملأ الشاشة، والأدوات تظهر حين تحتاجها وتختفي حين لا تحتاجها.",
    steps=[
        ("read-hafs", "book", "مصحف كأنه من ورق",
         "خمسة عشر سطرًا في الصفحة كما في المطبوع، بعلامات آيات ذهبية وعناوين سور هادئة. اختر ورقًا أبيض أو عاجيًّا أو ليليًّا.",
         ["قلّب الصفحات أفقيًّا ككتاب، أو مرّرها رأسيًّا", "كبّر بإصبعين، واستخدم التمرير التلقائي للقراءة الطويلة", "أرقام عربية مشرقية أو غربية"]),
        ("quick-index", "list", "اذهب إلى أي سورة في لحظة",
         "المس شريط الصفحات فيتبع فهرسُ السور إصبعك مع معاينة للصفحة، وارفع إصبعك لتفتحها.",
         ["ابحث باسم السورة أو رقمها", "قوائم السور والأجزاء بالعربية والإنجليزية", "علامات مرجعية للمواضع التي تعود إليها"]),
        ("listen", "audio", "استمع وتابع",
         "اختر القارئ، وتُظلَّل كل آية على الصفحة أثناء تلاوتها.",
         ["مشغّل صغير لا يحجب الصفحة", "ما استمعتَ إليه يبقى للاستماع دون اتصال", "التنزيل عبر Wi-Fi فقط إن شئت"]),
    ],
    hifz_id="hifz",
    hifz=("test-me", "mic", "اختبر حفظي: اقرأ والتطبيق يستمع",
          "اقرأ من حفظك فتظهر الكلمات كلما نطقتها. وتُعلَّم الكلمة الفائتة أو المقطع المتجاوَز على الصفحة، فتعرف بالضبط ما تراجعه.",
          ["تصحيح دقيق أو متسامح", "يعمل دون إنترنت بعد تنزيل النموذج", "صوتك لا يغادر هاتفك أبدًا"]),
    hifz_note="مزايا الحفظ متاحة على أندرويد أولًا.",
    grid_h2="والتفاصيل الصغيرة، متقنة.",
    grid=[("down", "يعمل دون اتصال", "نزّل الرواية مرة واحدة واقرأ في أي مكان. التنزيل يُستأنف إن انقطع، وكل ملف يُتحقَّق منه قبل استخدامه."),
          ("globe", "بالعربية والإنجليزية", "التطبيق كله بأيٍّ من اللغتين، من اليمين إلى اليسار أو العكس."),
          ("moon", "مريح للعين", "مظهر فاتح وعاجيّ وداكن، بسماكة خط مضبوطة للقراءة الطويلة."),
          ("bookmark", "يكمل من حيث توقفت", "صفحتك وعلاماتك وإعداداتك تبقى على هاتفك."),
          ("scroll", "على طريقتك", "اتجاه التقليب وطريقة الانتقال وما يظهر عند الضغط المطوّل على الآية، كلها باختيارك."),
          ("seal", "مجاني بلا مقابل", "بلا إعلانات ولا اشتراكات ولا نسخة مدفوعة.")],
    priv_eyebrow="الخصوصية",
    priv_h2="ما تقرؤه يبقى بينك وبين هاتفك.",
    priv_p="لا حسابات في Quran Hub ولا إعلانات ولا أدوات تحليل، ولا يجمع أي بيانات شخصية ولا يبيعها ولا يشاركها.",
    priv=[("nouser", "بلا حساب أبدًا", "افتح التطبيق واقرأ، فلا شيء تحتاج إلى التسجيل فيه."),
          ("chip", "صوتك يبقى على هاتفك", "تصحيح التلاوة يعمل على الجهاز، ولا يُسجَّل الصوت ولا يُرفع ولا يُشارك."),
          ("lock", "لا تتبّع", "العلامات والإعدادات وموضع القراءة تبقى على جهازك وحده.")],
    priv_link="اقرأ سياسة الخصوصية",
    faq_h2="أسئلة",
    faq=[("هل Quran Hub مجاني فعلًا؟", "نعم. لا إعلانات ولا اشتراكات ولا مشتريات داخل التطبيق، ولن تكون."),
         ("متى يمكنني تنزيله؟", "يصدر Quran Hub على Google Play أولًا، ثم على App Store. وستضع هذه الصفحة رابط كل متجر فور توفّره."),
         ("ما مصدر نص القرآن؟", "مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة. مصحفا حفص وورش كلاهما بصفحاته وخطوطه الرسمية، بإذن المجمع ودون أي تعديل."),
         ("هل يعمل دون إنترنت؟", "نعم. بعد تنزيل الرواية لا تحتاج القراءة إلى اتصال، وما استمعتَ إليه من تلاوات يبقى للاستماع دون اتصال أيضًا."),
         ("هل يُسجَّل صوتي في «اختبر حفظي»؟", "لا. تُعالَج تلاوتك بالكامل على هاتفك، ولا تُسجَّل ولا تُرفع ولا تُرسل إلى أي جهة."),
         ("كم مساحة يحتاج؟", "لا ينزّل التطبيق إلا ما تختاره. مصحف حفص نحو ١٤٠ ميغابايت، ويمكنك حذف أي تنزيل من الإعدادات.")],
    dl_h2="Quran Hub على وشك الصدور.",
    dl_p="قريبًا على Google Play، ثم على App Store.",
    credit_b="صفحات المصحف وخطوطه:",
    credit_t="بإذن المجمع.",
    foot_nav=[("../privacy/", "سياسة الخصوصية"), ("mailto:contact@verathic.com", "contact@verathic.com")],
    copy="جميع الحقوق محفوظة © ٢٠٢٦ Verathic",
),
}


def page(t):
    e = escape
    p = t["prefix"]
    other_url = URL + ("ar/" if t["lang"] == "en" else "")
    self_url = URL + ("" if t["lang"] == "en" else "ar/")

    def phone(shot, alt, cls="", lazy=True):
        return (f'<div class="phone {cls}"><img src="{p}assets/{shot}.webp" width="640" height="1422" '
                f'alt="{e(alt)}"{" loading=lazy" if lazy else ""} decoding="async"></div>')

    def step(s, sid=""):
        shot, ic, h, body, items = s
        idattr = f' id="{sid}"' if sid else ""
        lis = "".join(f"<li>{e(i)}</li>" for i in items)
        note = f'<span class="note">{e(t["hifz_note"])}</span>' if sid == "hifz" else ""
        return (f'<article class="step" data-shot="{shot}"{idattr}><span class="num">{icon(ic)}</span>'
                f'<h3>{e(h)}</h3><p>{e(body)}</p><ul>{lis}</ul>{note}'
                f'{phone(shot, h, "inline")}</article>')

    steps = [*t["steps"], t["hifz"]]
    store = lambda s, cls="": (f'<span class="store soon {cls}" role="note">{icon("phone")}'
                               f'<span><small>{e(s[0])}</small><b>{e(s[1])}</b></span></span>')
    stores = f'<div class="stores">{store(t["store_play"])}{store(t["store_ios"])}</div>'
    redirect = ("<script>try{if(!localStorage.getItem('qh-lang')&&/^ar\\b/i.test(navigator.language||''))"
                "location.replace('ar/')}catch(e){}</script>") if t["lang"] == "en" else ""
    credit_ar = "مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة"
    ld = ('{"@context":"https://schema.org","@type":"MobileApplication","name":"Quran Hub",'
          '"operatingSystem":"Android, iOS","applicationCategory":"BookApplication",'
          f'"inLanguage":["ar","en"],"url":"{self_url}","offers":{{"@type":"Offer","price":"0","priceCurrency":"USD"}},'
          '"publisher":{"@type":"Organization","name":"Verathic"}}')

    return f'''<!DOCTYPE html>
<html lang="{t["lang"]}" dir="{t["dir"]}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>{e(t["title"])}</title>
<meta name="claude:search" content="{e(t["search"])}">
<meta name="description" content="{e(t["desc"])}">
<meta name="theme-color" content="#0b4538">
<link rel="canonical" href="{self_url}">
<link rel="alternate" hreflang="en" href="{URL}">
<link rel="alternate" hreflang="ar" href="{URL}ar/">
<link rel="alternate" hreflang="x-default" href="{URL}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="Quran Hub">
<meta property="og:title" content="{e(t["title"])}">
<meta property="og:description" content="{e(t["desc"])}">
<meta property="og:url" content="{self_url}">
<meta property="og:image" content="{URL}assets/og.jpg">
<meta property="og:locale" content="{"en_US" if t["lang"] == "en" else "ar_AR"}">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="{p}favicon.ico" sizes="32x32">
<link rel="icon" href="{p}assets/icon-192.png" type="image/png" sizes="192x192">
<link rel="apple-touch-icon" href="{p}assets/apple-touch-icon.png">
<link rel="preload" href="{p}fonts/{"Manrope-latin-400-800" if t["lang"] == "en" else "IBMPlexSansArabic-arabic-400"}.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="{p}assets/site.css">
<script type="application/ld+json">{ld}</script>
{redirect}
</head>
<body>
<a class="skip" href="#main">{e(t["skip"])}</a>
<header class="top">
  <div class="wrap">
    <a class="brand" href="{"./" if t["lang"] == "en" else "./"}"><img src="{p}assets/icon-64.png" width="36" height="36" alt="">Quran Hub</a>
    <nav class="nav" aria-label="{e(t["get"])}">{"".join(f'<a href="{h}">{e(l)}</a>' for h, l in t["nav"])}</nav>
    <a class="lang" href="{t["other"]}" hreflang="{t["other_lang"]}" lang="{t["other_lang"]}" data-lang="{t["other_lang"]}">{t["other_label"]}</a>
    <a class="cta-s" href="#download">{e(t["get"])}</a>
  </div>
</header>

<main id="main">
<section class="hero">
  <div class="wrap">
    <div>
      <span class="kicker"><span class="ar">بسم الله الرحمن الرحيم</span></span>
      <h1>{e(t["h1"])}</h1>
      <p class="lead">{e(t["lead"])}</p>
      {stores}
      <ul class="facts">{"".join(f"<li>{e(f)}</li>" for f in t["facts"])}</ul>
    </div>
    <div class="hero-art">
      {phone("read-ios", t["alt_hero2"], "p2", lazy=False)}
      {phone("read-hafs", t["alt_hero1"], "p1", lazy=False)}
    </div>
  </div>
</section>

<section class="band" id="riwayat">
  <div class="wrap">
    <div class="sec-head"><span class="eyebrow">{e(t["riw_eyebrow"])}</span><h2>{e(t["riw_h2"])}</h2><p>{e(t["riw_p"])}</p></div>
    <div class="riwayat">
      {"".join(f'<article class="riw"><div class="name" lang="ar">{e(a)}</div><div class="latin" lang="en">{e(b)}</div><p class="where">{e(c)}</p><dl><div><dt>{e(t["pages"])}</dt><dd>{e(d)}</dd></div><div><dt>{e(t["ayat"])} · {e(g)}</dt><dd>{e(f)}</dd></div></dl></article>' for a, b, c, d, f, g in t["riw"])}
    </div>
    <p class="source">{icon("seal")}<span><b>{e(t["source_b"])}</b> {e(t["source_t"])}</span></p>
  </div>
</section>

<section class="band feat-band" id="features">
  <div class="wrap">
    <div class="sec-head"><span class="eyebrow">{e(t["feat_eyebrow"])}</span><h2>{e(t["feat_h2"])}</h2><p>{e(t["feat_p"])}</p></div>
    <div class="show">
      <div class="steps">{"".join(step(s, "hifz" if s is t["hifz"] else "") for s in steps)}</div>
      <div class="stage" aria-hidden="true"><div class="phone">{"".join(f'<img src="{p}assets/{s[0]}.webp" data-shot="{s[0]}" alt="" loading="lazy" decoding="async">' for s in steps)}</div></div>
    </div>
  </div>
</section>

<section class="band">
  <div class="wrap">
    <div class="sec-head"><h2>{e(t["grid_h2"])}</h2></div>
    <div class="grid">{"".join(f'<article class="tile">{icon(i)}<h3>{e(h)}</h3><p>{e(b)}</p></article>' for i, h, b in t["grid"])}</div>
  </div>
</section>

<section class="band priv" id="privacy">
  <div class="wrap">
    <div class="sec-head"><span class="eyebrow" style="color:var(--gold)">{e(t["priv_eyebrow"])}</span><h2>{e(t["priv_h2"])}</h2><p>{e(t["priv_p"])}</p>
      <a class="textlink" href="{p}privacy/">{e(t["priv_link"])} <span aria-hidden="true">{"→" if t["dir"] == "ltr" else "←"}</span></a></div>
    <ul>{"".join(f"<li>{icon(i)}<span><b>{e(h)}</b><span>{e(b)}</span></span></li>" for i, h, b in t["priv"])}</ul>
  </div>
</section>

<section class="band" id="faq">
  <div class="wrap">
    <div class="sec-head"><h2>{e(t["faq_h2"])}</h2></div>
    <div class="faq">{"".join(f"<details><summary>{e(q)}</summary><p>{e(a)}</p></details>" for q, a in t["faq"])}</div>
  </div>
</section>

<section class="band dl" id="download">
  <div class="wrap">
    <div class="box">
      <img src="{p}assets/icon-192.png" width="96" height="96" alt="">
      <div><h2>{e(t["dl_h2"])}</h2><p>{e(t["dl_p"])}</p></div>
      {stores}
    </div>
  </div>
</section>
</main>

<footer>
  <div class="wrap">
    <div class="credit">{icon("seal")}<span><b>{e(t["credit_b"])}</b> <span class="ar" lang="ar">{credit_ar}</span>{e(t["credit_t"])}</span></div>
    <nav aria-label="Footer">{"".join(f'<a href="{h}">{e(l)}</a>' for h, l in t["foot_nav"])}<a href="{t["other"]}" hreflang="{t["other_lang"]}" lang="{t["other_lang"]}" data-lang="{t["other_lang"]}">{t["other_label"]}</a></nav>
    <p class="copy">{e(t["copy"])}</p>
  </div>
</footer>
<script src="{p}assets/site.js" defer></script>
</body>
</html>
'''


def nbsp(t):
    """Keeps store and app names on one line, which matters most inside Arabic text."""
    if isinstance(t, str):
        for n in ("Google Play", "App Store", "Quran Hub"):
            t = t.replace(n, n.replace(" ", "\u00a0"))
        return t
    if isinstance(t, (list, tuple)):
        return type(t)(nbsp(x) for x in t)
    if isinstance(t, dict):
        return {k: (v if k in ("title", "search", "desc") else nbsp(v)) for k, v in t.items()}
    return t


def main():
    (SITE / "ar").mkdir(parents=True, exist_ok=True)
    (SITE / "index.html").write_text(page(nbsp(T["en"])), encoding="utf-8")
    (SITE / "ar" / "index.html").write_text(page(nbsp(T["ar"])), encoding="utf-8")
    (SITE / "robots.txt").write_text(f"User-agent: *\nAllow: /\nSitemap: {URL}sitemap.xml\n")
    (SITE / "sitemap.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
        + "".join(f"  <url><loc>{URL}{u}</loc></url>\n" for u in ("", "ar/", "privacy/"))
        + "</urlset>\n")


if __name__ == "__main__":
    main()
