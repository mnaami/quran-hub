"""Three lettering directions for القرآن الكريم inside the open book of the app icon.

Glyph outlines are reused from the earlier outlined SVGs (Amiri Bold, Reem Kufi,
Aref Ruqaa Bold, all OFL), so no font files are needed to regenerate.
Run: python3 gen_lettering.py  (needs svgpathtools, cairosvg, Pillow)
"""
import os, re
from svgpathtools import parse_path, Path
import cairosvg
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, '..', 'svg')
OUT_SVG = os.path.join(HERE, 'svg'); OUT_PNG = os.path.join(HERE, 'png')
os.makedirs(OUT_SVG, exist_ok=True); os.makedirs(OUT_PNG, exist_ok=True)


def load_words(style):
    """Return {'quran': d, 'karim': d, 'all': d} with bboxes, from the outlined SVG."""
    s = open(os.path.join(SRC, f'b2-mushaf-{style}-light.svg')).read()
    d = re.findall(r'<path d="([^"]+)"', s)[-1]
    p = parse_path(d)
    subs = p.continuous_subpaths()
    # split on the widest horizontal gap = the word space
    boxes = [(sp, sp.bbox()) for sp in subs]
    xs = sorted([(b[0], b[1]) for _, b in boxes])
    cut, best, reach = None, 0, xs[0][1]
    for x0, x1 in xs[1:]:
        if x0 - reach > best: best, cut = x0 - reach, (reach + x0) / 2
        reach = max(reach, x1)
    left = Path(*[seg for sp, b in boxes if (b[0] + b[1]) / 2 < cut for seg in sp])
    right = Path(*[seg for sp, b in boxes if (b[0] + b[1]) / 2 >= cut for seg in sp])
    # Arabic reads right-to-left: right word = القرآن, left word = الكريم
    return {'quran': (right.d(), right.bbox()), 'karim': (left.d(), left.bbox()), 'all': (d, p.bbox())}


def place(word, cx, cy, w=None, h=None):
    """Transform string that fits a word into width w (or height h) centred at cx, cy."""
    d, (x0, x1, y0, y1) = word
    s = (w / (x1 - x0)) if w else (h / (y1 - y0))
    if w and h: s = min(w / (x1 - x0), h / (y1 - y0))
    tx = cx - (x0 + x1) / 2 * s; ty = cy - (y0 + y1) / 2 * s
    return d, f'translate({tx:.2f} {ty:.2f}) scale({s:.4f})'


L = "M500,420 C440,372 360,356 272,368 L272,668 C360,656 440,670 500,716 Z"
R = "M524,420 C584,372 664,356 752,368 L752,668 C664,656 584,670 524,716 Z"
BIG = 1.27  # book + lettering enlarged around the icon centre (book ~77% of the width)
DY = 92  # nothing sits under the book any more, so centre it vertically
BOOK = f"translate(512 {410+DY}) scale(1.3) translate(-512 -550)"


def defs(dark):
    return f'''<defs>
<linearGradient id="bg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{'#1d2622' if dark else '#FBF6EA'}"/><stop offset="1" stop-color="{'#0e1412' if dark else '#EADFC5'}"/></linearGradient>
<linearGradient id="page" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#16705B"/><stop offset="1" stop-color="#0B4538"/></linearGradient>
<linearGradient id="pageD" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F4ECD8"/><stop offset="1" stop-color="#D9CBA8"/></linearGradient>
<linearGradient id="gold" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F7DD98"/><stop offset="1" stop-color="#C08D36"/></linearGradient>
<linearGradient id="goldText" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FBE6AE"/><stop offset=".55" stop-color="#E3B860"/><stop offset="1" stop-color="#B9852E"/></linearGradient>
<linearGradient id="plate" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FBF5E6"/><stop offset="1" stop-color="#EBDDBB"/></linearGradient>
<linearGradient id="plateD" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#16705B"/><stop offset="1" stop-color="#0B4538"/></linearGradient>
<filter id="shadow" x="-10%" y="-10%" width="120%" height="130%"><feDropShadow dx="0" dy="5" stdDeviation="4" flood-color="#04261E" flood-opacity=".55"/></filter>
<filter id="shadowL" x="-10%" y="-10%" width="120%" height="130%"><feDropShadow dx="0" dy="4" stdDeviation="3" flood-color="#6B5420" flood-opacity=".35"/></filter>
</defs>'''


def book(dark, frames=False):
    page = 'url(#pageD)' if dark else 'url(#page)'
    s = f'<g transform="{BOOK}">\n<path d="{L}" fill="{page}"/><path d="{R}" fill="{page}"/>\n'
    if frames:  # a thin gold rule inset inside each page, like a mushaf page border
        for cx, p in ((386, L), (638, R)):
            s += (f'<path d="{p}" transform="translate({cx} 542) scale(.84 .84) translate({-cx} -542)" '
                  f'fill="none" stroke="url(#gold)" stroke-width="3.2" opacity=".95"/>\n')
    s += ('<path d="M512,744 C456,700 372,688 272,700" fill="none" stroke="url(#gold)" stroke-width="14" stroke-linecap="round"/>\n'
          '<path d="M512,744 C568,700 652,688 752,700" fill="none" stroke="url(#gold)" stroke-width="14" stroke-linecap="round"/>\n</g>\n')
    return s


def svg(body, dark):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">\n'
            f'{defs(dark)}\n<rect width="1024" height="1024" fill="url(#bg)"/>\n'
            f'<g transform="translate(512 510) scale({BIG}) translate(-512 -510)">\n{body}</g></svg>\n')


# Page centres in icon space: left page ~ (348, 395+DY), right page ~ (676, 395+DY)
def dir_a(dark, W):
    """A · Split spread: Naskh, القرآن on the right page and الكريم on the left, gold on green."""
    W = W['naskh']
    ink = '#0F5745' if dark else 'url(#goldText)'
    flt = '' if dark else ' filter="url(#shadow)"'
    b = book(dark, frames=True)
    for key, cx in (('quran', 678), ('karim', 346)):
        d, t = place(W[key], cx, 398 + DY, w=200, h=190)
        b += f'<path d="{d}" transform="{t}" fill="{ink}"{flt}/>\n'
    return svg(b, dark)


def dir_b(dark, W):
    """B · Title plate: a framed cartouche across the spine with Kufi lettering."""
    W = W['kufi']
    plate = 'url(#plateD)' if dark else 'url(#plate)'
    ink = 'url(#goldText)' if dark else '#0F5745'
    b = book(dark)
    x, y, w, h, r = 244, 306 + DY, 536, 184, 92
    b += f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{plate}" stroke="url(#gold)" stroke-width="10" filter="url(#shadow)"/>\n'
    b += f'<rect x="{x+16}" y="{y+16}" width="{w-32}" height="{h-32}" rx="{r-16}" fill="none" stroke="url(#gold)" stroke-width="3"/>\n'
    # small gold lozenges at the plate's ends
    for cx in (x + 46, x + w - 46):
        b += f'<path d="M{cx},{y+h/2-11} l11,11 l-11,11 l-11,-11 Z" fill="url(#gold)"/>\n'
    d, t = place(W['all'], 512, y + h / 2 + 2, w=372, h=118)
    b += f'<path d="{d}" transform="{t}" fill="{ink}" stroke="{"#E3B860" if dark else "#0F5745"}" stroke-width="1.4"/>\n'
    return svg(b, dark)


def dir_c(dark, W):
    """C · Flowing gold foil: one Ruqaa line written across both pages, embossed."""
    W = W['ruqaa']
    b = book(dark)
    d, t = place(W['all'], 512, 392 + DY, w=580, h=250)
    if dark:
        b += f'<path d="{d}" transform="{t}" fill="#0F5745" stroke="url(#gold)" stroke-width="1.2" filter="url(#shadowL)"/>\n'
    else:
        b += f'<path d="{d}" transform="{t} translate(0 1.2)" fill="#05261E" opacity=".55"/>\n'
        b += f'<path d="{d}" transform="{t}" fill="url(#goldText)" filter="url(#shadow)"/>\n'
    return svg(b, dark)


def load_mushaf():
    """ٱلْقُرْءَانُ (2:185) and ٱلْكَرِيمُ (44:49) exactly as written in the KFGQPC mushaf (QPC V2 page fonts)."""
    import json
    m = json.load(open(os.path.join(HERE, 'mushaf_words.json')))
    return {k: (v['d'], parse_path(v['d']).bbox()) for k, v in m.items()}


def dir_a_mushaf(dark, W):
    """A · Split spread in the mushaf script: same layout as A, words taken from the mushaf itself."""
    M = W['mushaf']
    ink = '#0F5745' if dark else 'url(#goldText)'
    flt = '' if dark else ' filter="url(#shadow)"'
    b = book(dark, frames=True)
    # one shared scale so both words keep the same pen size, as on a mushaf page
    sc = min(min(240 / (bb[1] - bb[0]), 250 / (bb[3] - bb[2])) for _, bb in M.values())
    for key, cx in (('quran', 678), ('karim', 346)):
        d, (x0, x1, y0, y1) = M[key]
        t = f'translate({cx - (x0 + x1) / 2 * sc:.2f} {398 + DY - (y0 + y1) / 2 * sc:.2f}) scale({sc:.4f})'
        b += f'<path d="{d}" transform="{t}" fill="{ink}"{flt}/>\n'
    return svg(b, dark)


def load_thuluth():
    """القرآن الكريم pieced from the Thuluth letters of the index's sura_names.ttf (see thuluth-build/)."""
    import json
    m = json.load(open(os.path.join(HERE, 'thuluth_words.json')))['words']
    return {k: (parts, parse_path(''.join(p['d'] for p in parts)).bbox()) for k, parts in m.items()}


def dir_a_thuluth(dark, W):
    """A · Split spread in Thuluth, like the surah titles in the index."""
    T = W['thuluth']
    ink = '#0F5745' if dark else 'url(#goldText)'
    flt = '' if dark else ' filter="url(#shadow)"'
    b = book(dark, frames=True)
    sc = min(min(244 / (bb[1] - bb[0]), 250 / (bb[3] - bb[2])) for _, bb in T.values())
    for key, cx in (('quran', 678), ('karim', 346)):
        parts, (x0, x1, y0, y1) = T[key]
        t = f'translate({cx - (x0 + x1) / 2 * sc:.2f} {398 + DY - (y0 + y1) / 2 * sc:.2f}) scale({sc:.4f})'
        b += f'<g transform="{t}"{flt}>' + ''.join(
            f'<path d="{p["d"]}" fill="{ink}" fill-rule="{p["rule"]}" stroke="{ink}" stroke-width="4"/>' for p in parts) + '</g>\n'
    return svg(b, dark)


DIRS = [('a3-split-thuluth', 'A · Split spread (Thuluth, from the index font)', dir_a_thuluth),
        ('a2-split-mushaf', 'A · Split spread (mushaf script, KFGQPC)', dir_a_mushaf),
        ('a-split-naskh', 'A · Split spread (Naskh)', dir_a),
        ('b-title-plate-kufi', 'B · Title plate (Kufi)', dir_b),
        ('c-flowing-ruqaa', 'C · Flowing gold (Ruqaa)', dir_c)]

if __name__ == '__main__':
    W = {k: load_words(k) for k in ('naskh', 'kufi', 'ruqaa')}
    W['mushaf'] = load_mushaf()
    W['thuluth'] = load_thuluth()
    for slug, _, fn in DIRS:
        for mode in ('light', 'dark'):
            s = fn(mode == 'dark', W)
            sp = os.path.join(OUT_SVG, f'{slug}-{mode}.svg'); open(sp, 'w').write(s)
            cairosvg.svg2png(bytestring=s.encode(), write_to=os.path.join(OUT_PNG, f'{slug}-{mode}.png'),
                             output_width=1024, output_height=1024)
    # comparison sheet: each row = light big, dark big, then small sizes on a home-screen-like strip
    big, pad, sizes = 360, 40, (120, 87, 60, 40, 29)
    rowh = big + pad + 40
    sheet = Image.new('RGB', (pad + 2 * (big + pad) + 470, pad + 60 + rowh * len(DIRS)), '#F3EFE6')
    dr = ImageDraw.Draw(sheet)
    try: fnt = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 26); sm = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 18)
    except Exception: fnt = sm = None
    dr.text((pad, 20), 'Lettering inside the book: three directions (light, dark, small sizes)', fill='#222', font=fnt)

    def rounded(img, size):
        im = img.resize((size, size), Image.LANCZOS)
        m = Image.new('L', (size, size), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, size - 1, size - 1), radius=int(size * .225), fill=255)
        return im, m
    for i, (slug, title, _) in enumerate(DIRS):
        y = pad + 60 + i * rowh
        dr.text((pad, y), title, fill='#222', font=fnt)
        y += 40
        for j, mode in enumerate(('light', 'dark')):
            im, m = rounded(Image.open(os.path.join(OUT_PNG, f'{slug}-{mode}.png')).convert('RGB'), big)
            sheet.paste(im, (pad + j * (big + pad), y), m)
        x0 = pad + 2 * (big + pad)
        dr.rounded_rectangle((x0, y, x0 + 440, y + big), radius=24, fill='#4A5A55')
        cx = x0 + 20; cy = y + 20
        for k, sz in enumerate(sizes):
            for mode, yy in (('light', cy), ('dark', cy + 190)):
                im, m = rounded(Image.open(os.path.join(OUT_PNG, f'{slug}-{mode}.png')).convert('RGB'), sz)
                sheet.paste(im, (cx, yy), m)
            dr.text((cx, cy + 190 + 135), f'{sz}', fill='#ddd', font=sm)
            cx += sz + 14
    sheet.save(os.path.join(HERE, 'comparison-sheet.png'))
    print('done')
