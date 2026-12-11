"""Gluora dark icon pack: renders PNG icons and an appfilter.xml.

Style A: dark rounded tile, green outline glyphs (Tabler icons, MIT).
Brand apps get a monogram with a small function glyph instead of their logo.
"""
import re, subprocess, sys, os, html

TABLER = "/home/claude/ext/tabler/package/icons/outline"
ARC = "/home/claude/ext/arc/app/src/main/res/xml/appfilter.xml"
OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
BG = "#1B1F27"
FG = "#5EC4A0"
S = 192

# name: (glyph, monogram or None, [packages or package/activity prefixes])
ICONS = {
    "idojaras":   ("cloud-rain", None, ["com.miui.weather2"]),
    "duolingo":   ("language", "D", ["com.duolingo"]),
    "ora":        ("clock", None, ["com.android.deskclock", "com.google.android.deskclock"]),
    "raiffeisen": ("building-bank", "R", ["cz.rb.app.smartphonebanking"]),
    "wallet":     ("wallet", None, ["com.google.android.apps.walletnfcrel"]),
    "galeria":    ("photo", None, ["com.miui.gallery"]),
    "claude":     ("sparkles", "C", ["com.anthropic.claude"]),
    "whatsapp":   ("message", "W", ["com.whatsapp"]),
    "terkep":     ("map-2", None, ["com.google.android.apps.maps"]),
    "gmail":      ("mail", None, ["com.google.android.gm"]),
    "messenger":  ("message-circle", "M", ["com.facebook.orca"]),
    "naptar":     ("calendar", None, ["com.android.calendar", "com.google.android.calendar"]),
    "fotok":      ("library-photo", None, ["com.google.android.apps.photos"]),
    "chatgpt":    ("message-chatbot", "G", ["com.openai.chatgpt"]),
    "youtube":    ("player-play", "Y", ["com.google.android.youtube"]),
    "librelink":  ("droplet", "L", ["com.freestylelibre.app"]),
    "instagram":  ("camera", "I", ["com.instagram.android"]),
    "teams":      ("users", "T", ["com.microsoft.teams"]),
    "regiojet":   ("train", "RJ", []),
    "litacka":    ("ticket", "PID", ["cz.dpp.praguepublictransport"]),
    "bolt":       ("car", "B", ["ee.mtakso.client"]),
    "bitwarden":  ("shield-lock", "B", ["com.x8bit.bitwarden"]),
    "jegyzetek":  ("notes", None, ["com.miui.notes", "com.google.android.keep"]),
    "netflix":    ("movie", "N", ["com.netflix.mediaclient"]),
    "suno":       ("music", "S", ["com.suno.android"]),
    "pinterest":  ("pin", "P", ["com.pinterest"]),
    "temu":       ("shopping-bag", "T", ["com.einnovation.temu"]),
    "aliexpress": ("shopping-cart", "A", ["com.alibaba.aliexpresshd"]),
    "beallitasok":("settings", None, ["com.android.settings"]),
    "fajlok":     ("folder", None, ["com.google.android.apps.nbu.files"]),
    "uzenetek":   ("messages", None, ["com.google.android.apps.messaging"]),
    "telefon":    ("phone", None, ["com.google.android.dialer", "com.android.contacts/.activities.TwelveKeyDialer",
                                   "com.android.contacts/com.android.contacts.activities.TwelveKeyDialer",
                                   "com.android.contacts/.activities.DialtactsActivity"]),
    "nevjegyek":  ("address-book", None, ["com.google.android.contacts", "com.android.contacts/.activities.PeopleActivity",
                                         "com.android.contacts/com.android.contacts.activities.PeopleActivity"]),
    "kamera":     ("camera", None, ["com.android.camera"]),
    "opera":      ("world", None, ["com.opera.browser", "com.opera.mini.native", "com.opera.gx", "com.opera.browser.beta"]),
    "ryanair":    ("plane", None, ["com.ryanair.cheapflights"]),
}


def glyph_inner(name):
    s = open(f"{TABLER}/{name}.svg").read()
    body = s[s.index(">", s.index("<svg")) + 1: s.rindex("</svg>")]
    return body.replace('<path stroke="none" d="M0 0h24v24H0z" fill="none" />', "")


def tile(name, glyph, mono):
    r = 50
    parts = [f'<rect width="{S}" height="{S}" rx="{r}" fill="{BG}"/>']
    g = glyph_inner(glyph)
    if mono is None:
        sc = 4.6  # glyph 24 -> ~110 px
        off = (S - 24 * sc) / 2
        parts.append(f'<g transform="translate({off},{off}) scale({sc})" fill="none" stroke="{FG}" stroke-width="1.6" '
                     f'stroke-linecap="round" stroke-linejoin="round">{g}</g>')
    else:
        size = {1: 104, 2: 84, 3: 62}[len(mono)]
        parts.append(f'<text x="{S/2 - 8}" y="{S/2 + size*0.36}" text-anchor="middle" font-family="DM Sans" '
                     f'font-weight="500" font-size="{size}" fill="{FG}">{html.escape(mono)}</text>')
        sc = 1.9
        parts.append(f'<g transform="translate(124,120) scale({sc})" fill="none" stroke="{FG}" stroke-width="2" '
                     f'stroke-linecap="round" stroke-linejoin="round">{g}</g>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{S}" height="{S}" viewBox="0 0 {S} {S}">{"".join(parts)}</svg>'


def main():
    os.makedirs(f"{OUT}/svg", exist_ok=True)
    os.makedirs(f"{OUT}/png", exist_ok=True)
    for name, (glyph, mono, _) in ICONS.items():
        svg = tile(name, glyph, mono)
        open(f"{OUT}/svg/{name}.svg", "w").write(svg)
        subprocess.run(["rsvg-convert", "-w", str(S), "-h", str(S), "-o", f"{OUT}/png/{name}.png", f"{OUT}/svg/{name}.svg"], check=True)
    # background for apps without an own icon
    back = f'<svg xmlns="http://www.w3.org/2000/svg" width="{S}" height="{S}"><rect width="{S}" height="{S}" rx="50" fill="{BG}"/></svg>'
    open(f"{OUT}/svg/iconback.svg", "w").write(back)
    subprocess.run(["rsvg-convert", "-o", f"{OUT}/png/iconback.png", f"{OUT}/svg/iconback.svg"], check=True)

    # appfilter: every component known for the package (from Arcticons' list) plus a main-activity guess
    known = re.findall(r'component="ComponentInfo\{([^}]*)\}"', open(ARC).read())
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>",
             '    <iconback img1="iconback" />', '    <scale factor="0.72" />']
    counts = {}
    for name, (_, _, targets) in ICONS.items():
        comps = set()
        for t in targets:
            if "/" in t:
                comps.add(t)
            else:
                comps |= {k for k in known if k.split("/")[0] == t or (t == "com.freestylelibre.app" and k.startswith(t + "."))}
        # phone & contacts share a package on Xiaomi: keep them apart
        if name in ("telefon", "nevjegyek"):
            pass
        for cmp in sorted(comps):
            if name not in ("telefon", "nevjegyek") and cmp.startswith("com.android.contacts/"):
                continue
            lines.append(f'    <item component="ComponentInfo{{{html.escape(cmp)}}}" drawable="{name}" />')
        counts[name] = len(comps)
    lines.append("</resources>")
    open(f"{OUT}/appfilter.xml", "w").write("\n".join(lines) + "\n")
    print({k: v for k, v in counts.items()})


main()
