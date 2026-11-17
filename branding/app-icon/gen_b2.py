import sys,os;sys.path.insert(0,os.path.dirname(__file__))
from arabic import text_path
OUT="/mnt/project-files/app-icon/svg"
def mushaf_text(dark, font, tw=420, base=None, bs=1.0, by=372, ty=640):
    bg = ('#1d2622','#0e1412') if dark else ('#FBF6EA','#EADFC5')
    page = 'url(#pageD)' if dark else 'url(#page)'
    ink = 'url(#gold)' if dark else '#0F5745'
    L = "M500,420 C440,372 360,356 272,368 L272,668 C360,656 440,670 500,716 Z"
    R = "M524,420 C584,372 664,356 752,368 L752,668 C664,656 584,670 524,716 Z"
    # measure then place text so its box is 600..740
    d,h,top=text_path(font,'القرآن الكريم',512,0,tw)
    base = ty+top
    d,h,top=text_path(font,'القرآن الكريم',512,base,tw)
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">
<defs><linearGradient id="bg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{bg[0]}"/><stop offset="1" stop-color="{bg[1]}"/></linearGradient>
<linearGradient id="page" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#16705B"/><stop offset="1" stop-color="#0B4538"/></linearGradient>
<linearGradient id="pageD" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F4ECD8"/><stop offset="1" stop-color="#D9CBA8"/></linearGradient>
<linearGradient id="gold" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F2D48A"/><stop offset="1" stop-color="#C08D36"/></linearGradient></defs>
<rect width="1024" height="1024" fill="url(#bg)"/>
<g transform="translate(512 {by}) scale({bs}) translate(-512 -550)">
<path d="{L}" fill="{page}"/><path d="{R}" fill="{page}"/>
<path d="M512,744 C456,700 372,688 272,700" fill="none" stroke="url(#gold)" stroke-width="14" stroke-linecap="round"/>
<path d="M512,744 C568,700 652,688 752,700" fill="none" stroke="url(#gold)" stroke-width="14" stroke-linecap="round"/>
</g>
<path d="{d}" fill="{ink}"/>
</svg>
'''
if __name__=='__main__':
    fonts={'amiri':'fonts/Amiri-Bold.ttf.ttf','ruqaa':'fonts/ArefRuqaa-Bold.ttf.ttf','kufi':'fonts/ReemKufi.ttf'}
    os.makedirs('try',exist_ok=True)
    for k,f in fonts.items():
        for m in ('light','dark'):
            open(f'try/{k}-{m}.svg','w').write(mushaf_text(m=='dark',f))
