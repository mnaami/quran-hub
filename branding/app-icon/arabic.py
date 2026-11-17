import uharfbuzz as hb
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen
def text_path(fontfile, text, cx, baseline_y, width):
    blob=hb.Blob.from_file_path(fontfile); face=hb.Face(blob); font=hb.Font(face)
    buf=hb.Buffer(); buf.add_str(text); buf.guess_segment_properties()
    hb.shape(font,buf,{})
    tt=TTFont(fontfile); gs=tt.getGlyphSet(); order=tt.getGlyphOrder()
    # measure in font units
    items=[]; x=0
    for info,pos in zip(buf.glyph_infos,buf.glyph_positions):
        items.append((order[info.codepoint],x+pos.x_offset,pos.y_offset)); x+=pos.x_advance
    bp=BoundsPen(gs)
    for g,dx,dy in items: gs[g].draw(TransformPen(bp,(1,0,0,1,dx,dy)))
    xmin,ymin,xmax,ymax=bp.bounds
    s=width/(xmax-xmin)
    sp=SVGPathPen(gs)
    for g,dx,dy in items:
        # map font units -> svg: x'=(x-xmin)*s + cx-width/2 ; y'=baseline - y*s
        t=(s,0,0,-s,(dx-xmin)*s+cx-width/2,baseline_y-dy*s)
        gs[g].draw(TransformPen(sp,t))
    return sp.getCommands(), (ymax-ymin)*s, ymax*s
