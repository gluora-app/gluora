"""Hand-made pictograms for the brand apps (no logos), Gluora dark style. Writes v2/<name>.svg/.png and a sheet."""
import math, os, subprocess, sys
sys.path.insert(0, "/home/claude/icons")
from tile import sheet

TABLER = "/home/claude/ext/tabler/package/icons/outline"
BG = "#1B1F27"; FG = "#5EC4A0"
SW = 1.6  # stroke in the 24 grid (same as the other icons)
os.makedirs("v2", exist_ok=True)


def glyph(name, x, y, scale, sw=SW):
    s = open(f"{TABLER}/{name}.svg").read()
    body = s[s.index(">", s.index("<svg")) + 1: s.rindex("</svg>")].replace('<path stroke="none" d="M0 0h24v24H0z" fill="none" />', "")
    return (f'<g transform="translate({x},{y}) scale({scale})" fill="none" stroke="{FG}" stroke-width="{sw}" '
            f'stroke-linecap="round" stroke-linejoin="round">{body}</g>')


def big(name):  # one glyph, same size as the plain icons
    return glyph(name, 40.8, 40.8, 4.6)


def line(d, w=7.4, extra=""):
    return f'<path d="{d}" fill="none" stroke="{FG}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" {extra}/>'


def svg(*parts):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="192" height="192" viewBox="0 0 192 192">'
            f'<rect width="192" height="192" rx="50" fill="{BG}"/>{"".join(parts)}</svg>')


def star(n, r_out, r_in, cx=96, cy=96, rot=-90):
    pts = []
    for i in range(2 * n):
        r = r_out if i % 2 == 0 else r_in
        a = math.radians(rot + i * 180 / n)
        pts.append(f"{cx + r * math.cos(a):.1f},{cy + r * math.sin(a):.1f}")
    return pts


T = 'font-family="DM Sans" text-anchor="middle"'
ICONS = {}

ICONS["raiffeisen"] = svg(
    line("M44 62 h104 a12 12 0 0 1 12 12 v52 a12 12 0 0 1 -12 12 h-104 a12 12 0 0 1 -12 -12 v-52 a12 12 0 0 1 12 -12 z"),
    line("M32 84 h128"),
    f'<text x="122" y="128" {T} font-weight="700" font-size="30" fill="{FG}">Kč</text>',
    line("M50 118 h24"))

# Claude: many-pointed filled star (regular, geometric), like the filled drop of the Gluora icon
pts = star(10, 62, 30)
ICONS["claude"] = svg(f'<polygon points="{" ".join(pts)}" fill="{FG}" stroke="{FG}" stroke-width="6" stroke-linejoin="round"/>',
                      f'<circle cx="96" cy="96" r="12" fill="{BG}"/>')

ICONS["whatsapp"] = svg(
    line("M52 44 h88 a16 16 0 0 1 16 16 v52 a16 16 0 0 1 -16 16 h-50 l-28 22 v-22 h-10 a16 16 0 0 1 -16 -16 v-52 a16 16 0 0 1 16 -16 z"),
    line("M58 90 l12 12 l24 -26"), line("M84 96 l6 6 l24 -26"))

ICONS["messenger"] = svg(
    line("M96 40 c32 0 58 22 58 52 s-26 52 -58 52 c-8 0 -16 -1.5 -23 -4 l-27 12 l6 -24 c-9 -10 -14 -22 -14 -36 c0 -30 26 -52 58 -52 z"))

ICONS["chatgpt"] = svg(glyph("robot", 18, 14, 6.5, 1.15))

ICONS["youtube"] = svg(big("device-tv-old").replace(f'stroke-width="{SW}"', f'stroke-width="{SW}"'),
                       f'<path d="M84 98 l26 15 l-26 15 z" fill="{FG}" transform="translate(-6 -6)"/>')

ICONS["librelink"] = svg(
    f'<circle cx="96" cy="96" r="58" fill="none" stroke="{FG}" stroke-width="7.4"/>',
    f'<circle cx="96" cy="96" r="44" fill="none" stroke="{FG}" stroke-width="2.5" opacity=".45"/>',
    line("M62 108 c8 0 10 -18 18 -18 s10 26 18 26 s10 -34 18 -34 s8 14 14 14", 6.5))

ICONS["instagram"] = svg(
    line("M48 44 h96 a8 8 0 0 1 8 8 v88 a8 8 0 0 1 -8 8 h-96 a8 8 0 0 1 -8 -8 v-88 a8 8 0 0 1 8 -8 z"),
    f'<path d="M96 128 l-22 -21 a13 13 0 0 1 22 -16 a13 13 0 0 1 22 16 z" fill="{FG}" stroke="{FG}" stroke-width="4" stroke-linejoin="round"/>')

ICONS["teams"] = svg(big("users"))

ICONS["regiojet"] = svg(
    line("M62 38 h68 a14 14 0 0 1 14 14 v66 a14 14 0 0 1 -14 14 h-68 a14 14 0 0 1 -14 -14 v-66 a14 14 0 0 1 14 -14 z"),
    line("M48 92 h96"), line("M66 54 h60"),
    f'<circle cx="70" cy="112" r="6" fill="{FG}"/><circle cx="122" cy="112" r="6" fill="{FG}"/>',
    line("M72 132 l-14 22 M120 132 l14 22 M62 146 h68"))

ICONS["litacka"] = svg(
    line("M96 26 v14 M80 26 h32"),
    line("M66 40 h60 a14 14 0 0 1 14 14 v68 a14 14 0 0 1 -14 14 h-60 a14 14 0 0 1 -14 -14 v-68 a14 14 0 0 1 14 -14 z"),
    line("M52 90 h88"), line("M70 58 h52 v18 h-52 z", 6),
    f'<circle cx="74" cy="112" r="6" fill="{FG}"/><circle cx="118" cy="112" r="6" fill="{FG}"/>',
    line("M78 136 l-10 18 M114 136 l10 18"))

ICONS["bolt"] = svg(glyph("car", 34, 62, 4.6), glyph("map-pin", 104, 26, 2.9, 2.2))

ICONS["bitwarden"] = svg(
    f'<circle cx="80" cy="96" r="42" fill="none" stroke="{FG}" stroke-width="7.4"/>',
    f'<circle cx="80" cy="96" r="18" fill="none" stroke="{FG}" stroke-width="6"/>',
    line("M80 54 v10 M80 128 v10 M38 96 h10 M112 96 h10", 6),
    glyph("key", 108, 98, 2.6, 2.4))

ICONS["netflix"] = svg(f'<text x="96" y="146" {T} font-weight="800" font-size="138" fill="{FG}">N</text>')

ICONS["suno"] = svg(line("M30 104 q10 -30 20 0 t20 0 t20 0", 6.5), glyph("music", 92, 40, 3.9, 1.8))

ICONS["pinterest"] = svg(
    line("M40 52 h112 a8 8 0 0 1 8 8 v80 a8 8 0 0 1 -8 8 h-112 a8 8 0 0 1 -8 -8 v-80 a8 8 0 0 1 8 -8 z"),
    f'<g fill="{FG}" opacity=".35"><circle cx="54" cy="128" r="3"/><circle cx="70" cy="116" r="3"/><circle cx="142" cy="130" r="3"/>'
    f'<circle cx="128" cy="70" r="3"/><circle cx="58" cy="76" r="3"/></g>',
    glyph("pin", 60, 56, 3.2, 2.2))

ICONS["temu"] = svg(glyph("shopping-bag", 30, 38, 4.4), glyph("discount", 104, 92, 2.6, 2.4))

ICONS["aliexpress"] = svg(glyph("package", 30, 52, 4.6), glyph("plane", 104, 24, 2.6, 2.2))

ICONS["ryanair"] = svg(big("plane"))


if __name__ == "__main__":
    names = list(ICONS)
    for n in names:
        open(f"v2/{n}.svg", "w").write(ICONS[n])
        subprocess.run(["rsvg-convert", "-o", f"v2/{n}.png", f"v2/{n}.svg"], check=True)
    half = (len(names) + 1) // 2
    sheet([f"v2/{n}.png" for n in names[:half]], "v2/sheet1.png", names[:half])
    sheet([f"v2/{n}.png" for n in names[half:]], "v2/sheet2.png", names[half:])
