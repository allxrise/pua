#!/usr/bin/env python3
"""Generates the pua adaptive icon (Android vector XML) and SVG previews from one geometry.

The mark is a geometric lowercase "p": a scalloped Material "cookie" bowl with a hole, a pill
stem, and a small coral accent dot. Everything sits inside the 66dp safe circle of the 108dp
adaptive-icon canvas, so it survives every launcher mask shape.

Usage: tools/make_icon.py <android res dir> [preview dir]
"""
import math, os, sys

# Palette (light Material You-ish tones that read well on any wallpaper).
BG_TOP, BG_BOTTOM = "#DCE4FF", "#C3D0FF"
BOWL, STEM, HOLE, ACCENT = "#3B5BDB", "#1E2F78", "#DCE4FF", "#FF8A7A"

CX, CY = 58.0, 49.0           # bowl centre
R, AMP, LOBES = 16.0, 1.5, 6   # cookie radius, scallop depth, scallop count
HOLE_R = 6.8
STEM_X, STEM_W, STEM_TOP, STEM_BOTTOM = 36.0, 12.0, 33.0, 79.0
DOT = (74.5, 72.5, 4.2)

def cookie(cx, cy, r, amp, n, steps=360):
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps
        rr = r + amp * math.cos(n * t)
        pts.append((cx + rr * math.cos(t), cy + rr * math.sin(t)))
    d = "M%.2f,%.2f " % pts[0] + " ".join("L%.2f,%.2f" % p for p in pts[1:]) + " Z"
    return d

def circle(cx, cy, r):
    # Two arcs; works in both SVG and Android pathData.
    return "M%.2f,%.2f A%.2f,%.2f 0 1,1 %.2f,%.2f A%.2f,%.2f 0 1,1 %.2f,%.2f Z" % (
        cx - r, cy, r, r, cx + r, cy, r, r, cx - r, cy)

def pill(x, y0, w, y1):
    r = w / 2
    return ("M%.2f,%.2f L%.2f,%.2f A%.2f,%.2f 0 0,0 %.2f,%.2f L%.2f,%.2f A%.2f,%.2f 0 0,0 %.2f,%.2f Z" %
            (x, y0 + r, x, y1 - r, r, r, x + w, y1 - r, x + w, y0 + r, r, r, x, y0 + r))

BOWL_D = cookie(CX, CY, R, AMP, LOBES) + " " + circle(CX, CY, HOLE_R)  # evenOdd → hole
STEM_D = pill(STEM_X, STEM_TOP, STEM_W, STEM_BOTTOM)
DOT_D = circle(*DOT)

def android(res):
    os.makedirs(f"{res}/drawable", exist_ok=True)
    os.makedirs(f"{res}/mipmap-anydpi-v26", exist_ok=True)
    head = '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"\n    android:width="108dp" android:height="108dp"\n    android:viewportWidth="108" android:viewportHeight="108">\n'
    with open(f"{res}/drawable/ic_launcher_background.xml", "w") as f:
        f.write(head + f'''    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="0" android:startY="0" android:endX="108" android:endY="108"
                android:startColor="{BG_TOP}" android:endColor="{BG_BOTTOM}" />
        </aapt:attr>
    </path>
</vector>
''')
    with open(f"{res}/drawable/ic_launcher_foreground.xml", "w") as f:
        f.write(head + f'''    <path android:fillColor="{STEM}" android:pathData="{STEM_D}" />
    <path android:fillColor="{BOWL}" android:fillType="evenOdd" android:pathData="{BOWL_D}" />
    <path android:fillColor="{ACCENT}" android:pathData="{DOT_D}" />
</vector>
''')
    # Themed icons: one colour, the launcher tints it. Same silhouette.
    with open(f"{res}/drawable/ic_launcher_monochrome.xml", "w") as f:
        f.write(head + f'''    <path android:fillColor="#FFFFFFFF" android:pathData="{STEM_D}" />
    <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{BOWL_D}" />
    <path android:fillColor="#FFFFFFFF" android:pathData="{DOT_D}" />
</vector>
''')
    for name in ("ic_launcher", "ic_launcher_round"):
        with open(f"{res}/mipmap-anydpi-v26/{name}.xml", "w") as f:
            f.write('''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
''')

def svg(mask, themed=False):
    bg = '<rect width="108" height="108" fill="url(#g)"/>' if not themed else '<rect width="108" height="108" fill="#2A3350"/>'
    fg = "#C9D4FF" if themed else None
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="288" height="288">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{BG_TOP}"/><stop offset="1" stop-color="{BG_BOTTOM}"/></linearGradient>
<clipPath id="m">{mask}</clipPath></defs>
<g clip-path="url(#m)">{bg}
<path fill="{fg or STEM}" d="{STEM_D}"/>
<path fill="{fg or BOWL}" fill-rule="evenodd" d="{BOWL_D}"/>
<path fill="{fg or ACCENT}" d="{DOT_D}"/></g></svg>'''

if __name__ == "__main__":
    android(sys.argv[1])
    if len(sys.argv) > 2:
        out = sys.argv[2]
        circle_mask = '<circle cx="54" cy="54" r="36"/>'
        squircle = '<rect x="18" y="18" width="72" height="72" rx="22"/>'
        cookie_mask = f'<path d="{cookie(54, 54, 34, 2.2, 12)}"/>'
        for name, m, th in [("circle", circle_mask, False), ("squircle", squircle, False), ("cookie", cookie_mask, False), ("themed", circle_mask, True)]:
            with open(f"{out}/icon_{name}.svg", "w") as f:
                f.write(svg(m, th))
