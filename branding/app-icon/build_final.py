"""Final app-icon files for direction A3 (Thuluth القرآن الكريم inside the open book).
Writes to /mnt/project-files/app-icon/final-thuluth/ and repo-staging-thuluth/ (same layout as the earlier final/ and repo-staging/)."""
import os, re, shutil, json
import cairosvg
import gen_lettering as G

ROOT = os.path.abspath(os.path.join(G.HERE, '..'))
FIN = os.path.join(ROOT, 'final-thuluth'); STG = os.path.join(ROOT, 'repo-staging-thuluth')
for d in (FIN, STG): os.makedirs(d, exist_ok=True)
W = {'thuluth': G.load_thuluth()}
IOS_BIG, ANDROID_BIG = 1.27, 0.85   # Android: book corners stay inside the 72dp area every launcher mask shows


def build(dark, big, bg=True):
    G.BIG = big
    s = G.dir_a_thuluth(dark, W)
    if not bg: s = s.replace('<rect width="1024" height="1024" fill="url(#bg)"/>\n', '')
    return s


def mono(big):
    """Themed (monochrome) layer: solid book, lettering and page frames cut out of it."""
    G.BIG = big
    full = G.dir_a_thuluth(False, W)
    text = [l for l in full.splitlines() if 'fill-rule' in l]
    frames = [l for l in G.book(False, frames=True).splitlines() if 'scale(.84' in l]
    text = [re.sub(r'fill="[^"]+"', 'fill="#000"', re.sub(r'stroke="[^"]+"', 'stroke="#000"', l)).replace(' filter="url(#shadow)"', '') for l in text]
    frames = [l.replace('url(#gold)', '#000') for l in frames]
    pages = (f'<g transform="{G.BOOK}"><path d="{G.L}" fill="#000"/><path d="{G.R}" fill="#000"/></g>')
    curves = (f'<g transform="{G.BOOK}"><path d="M512,744 C456,700 372,688 272,700" fill="none" stroke="#000" stroke-width="14" stroke-linecap="round"/>'
              f'<path d="M512,744 C568,700 652,688 752,700" fill="none" stroke="#000" stroke-width="14" stroke-linecap="round"/></g>')
    inner = (f'<mask id="cut" maskUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024"><rect width="1024" height="1024" fill="#fff"/>'
             f'<g transform="{G.BOOK}">{"".join(frames)}</g>{"".join(text)}</mask>')
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024"><defs></defs>'
            f'<g transform="translate(512 510) scale({big}) translate(-512 -510)">{inner}<g mask="url(#cut)">{pages}</g>{curves}</g></svg>\n')


def png(svg_text, path, size):
    cairosvg.svg2png(bytestring=svg_text.encode(), write_to=path, output_width=size, output_height=size)


def mono_png(path, size):
    """cairosvg ignores the SVG mask, so cut the lettering out of the book in raster."""
    from PIL import Image, ImageChops
    import io
    G.BIG = ANDROID_BIG
    full = G.dir_a_thuluth(False, W)
    text = ''.join(l for l in full.splitlines() if 'fill-rule' in l).replace(' filter="url(#shadow)"', '')
    frames = ''.join(l for l in G.book(False, frames=True).splitlines() if 'scale(.84' in l)
    wrap = lambda b: (f'<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">{G.defs(False)}'
                      f'<g transform="translate(512 510) scale({ANDROID_BIG}) translate(-512 -510)">{b}</g></svg>')
    def alpha(b):
        return Image.open(io.BytesIO(cairosvg.svg2png(bytestring=wrap(b).encode(), output_width=size, output_height=size))).convert('RGBA').split()[3]
    pages = alpha(f'<g transform="{G.BOOK}"><path d="{G.L}" fill="#000"/><path d="{G.R}" fill="#000"/></g>')
    cut = alpha(text + f'<g transform="{G.BOOK}">{frames}</g>')
    curves = alpha(f'<g transform="{G.BOOK}"><path d="M512,744 C456,700 372,688 272,700" fill="none" stroke="#000" stroke-width="14" stroke-linecap="round"/>'
                   f'<path d="M512,744 C568,700 652,688 752,700" fill="none" stroke="#000" stroke-width="14" stroke-linecap="round"/></g>')
    a = ImageChops.lighter(ImageChops.subtract(pages, cut), curves)
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0)); out.putalpha(a); out.save(path)


files = {
    'ios-icon-light': build(False, IOS_BIG), 'ios-icon-dark': build(True, IOS_BIG),
    'android-icon-full': build(False, IOS_BIG),  # Play Store: full square, only corner-rounded
    'android-adaptive-foreground': build(False, ANDROID_BIG, bg=False),
    'android-adaptive-background': G.svg('', False).replace('<g transform', '<g opacity="0" transform'),
    'android-adaptive-monochrome': mono(ANDROID_BIG),
}
for k, s in files.items(): open(os.path.join(FIN, k + '.svg'), 'w').write(s)
png(files['ios-icon-light'], os.path.join(FIN, 'ios-icon-light.png'), 1024)
png(files['ios-icon-dark'], os.path.join(FIN, 'ios-icon-dark.png'), 1024)
png(files['android-icon-full'], os.path.join(FIN, 'android-icon-full-playstore.png'), 512)
for k in ('foreground', 'background'):
    png(files[f'android-adaptive-{k}'], os.path.join(FIN, f'android-adaptive-{k}.png'), 432)
mono_png(os.path.join(FIN, 'android-adaptive-monochrome.png'), 432)

# repo staging: same layout as before
ios = os.path.join(STG, 'ios'); os.makedirs(ios, exist_ok=True)
shutil.copy(os.path.join(FIN, 'ios-icon-light.png'), os.path.join(ios, 'AppIcon.png'))
shutil.copy(os.path.join(FIN, 'ios-icon-dark.png'), os.path.join(ios, 'AppIcon-dark.png'))
shutil.copy(os.path.join(ROOT, 'repo-staging/ios/Contents.json'), ios)
for dpi, px in (('mdpi', 108), ('hdpi', 162), ('xhdpi', 216), ('xxhdpi', 324), ('xxxhdpi', 432)):
    d = os.path.join(STG, 'android', f'mipmap-{dpi}'); os.makedirs(d, exist_ok=True)
    for k in ('foreground', 'background'):
        png(files[f'android-adaptive-{k}'], os.path.join(d, f'ic_launcher_{k}.png'), px)
    mono_png(os.path.join(d, 'ic_launcher_monochrome.png'), px)
shutil.copytree(os.path.join(ROOT, 'repo-staging/android/mipmap-anydpi-v26'), os.path.join(STG, 'android/mipmap-anydpi-v26'), dirs_exist_ok=True)
br = os.path.join(STG, 'branding'); os.makedirs(br, exist_ok=True)
for k in files: shutil.copy(os.path.join(FIN, k + '.svg'), br)
for f in ('gen_lettering.py', 'build_final.py', 'thuluth_words.json', 'mushaf_words.json'): shutil.copy(os.path.join(G.HERE, f), br)
open(os.path.join(br, 'README.md'), 'w').write(
"""# App icon

Open mushaf with القرآن الكريم inside the pages in Thuluth (one word per page, gold on green; dark: green on cream).

- The lettering is pieced together from letter outlines of the surah-name font `sura_names.ttf` (Quran.com) used in the index:
  القرآن = ال+ق from القدر, ـران from آل عمران, hand-drawn madda; الكريم = ال+ك from الكوثر, ـر from آل عمران, يم from مريم.
  Outlines are stored in `thuluth_words.json`, so no font ships with the app. Confirm the font's licence before release.
- `ios-icon-light.svg`, `ios-icon-dark.svg`: 1024 full-bleed sources for the iOS AppIcon.
- `android-icon-full.svg`: Play Store source; the book is smaller so it stays inside the adaptive-icon 66dp safe zone.
- `android-adaptive-foreground/background/monochrome.svg`: the adaptive-icon layers (monochrome = solid book with the lettering cut out).
- Regenerate: `python3 gen_lettering.py && python3 build_final.py` (needs svgpathtools, cairosvg, Pillow; the paths in build_final.py point at the project folder).
""")
print('ok')
