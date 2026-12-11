import subprocess, sys
BG="#1B1F27"; FG="#5EC4A0"
def tile(inner, out, extra=""):
    # inner drawn in a 24x24 grid, stroke style like Tabler, placed in the middle of a 192 tile
    svg=(f'<svg xmlns="http://www.w3.org/2000/svg" width="192" height="192" viewBox="0 0 192 192">'
         f'<rect width="192" height="192" rx="50" fill="{BG}"/>'
         f'<g transform="translate(36.8,36.8) scale(4.9)" fill="none" stroke="{FG}" stroke-width="1.5" '
         f'stroke-linecap="round" stroke-linejoin="round">{inner}</g>{extra}</svg>')
    open(out+".svg","w").write(svg)
    subprocess.run(["rsvg-convert","-o",out+".png",out+".svg"],check=True)
def sheet(files,out,labels=None):
    from PIL import Image, ImageDraw, ImageFont
    s=180; pad=24; W=len(files)*(s+pad)+pad
    im=Image.new("RGB",(W,s+pad*2+30),(240,240,240)); d=ImageDraw.Draw(im)
    f=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",22)
    for i,p in enumerate(files):
        t=Image.open(p).convert("RGBA").resize((s,s),Image.LANCZOS)
        x=pad+i*(s+pad); im.paste(t,(x,pad),t)
        if labels: d.text((x+s/2,pad+s+8),labels[i],fill=(60,60,60),font=f,anchor="mt")
    im.save(out)
