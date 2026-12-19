"""Generates HostBox illustrations as Android vector drawables plus SVG previews.
Usage: python3 art.py <res/drawable dir> <preview dir>"""
import os, sys

INK = "#1E2124"; PAPER = "#FFFDF8"
MINT = "#CDEFD9"; GREEN = "#22C55E"; SKY = "#CFE6FF"; BLUE = "#3B8EEA"
BUTTER = "#FFF1B8"; CORAL = "#FF8A5C"; LIME = "#B8F04A"; LIMESOFT = "#E4F9BE"; LILAC = "#E5DBFF"; PEACH = "#FFE1D3"


def rr(x, y, w, h, r):
    return (f"M{x+r},{y} h{w-2*r} a{r},{r} 0 0 1 {r},{r} v{h-2*r} a{r},{r} 0 0 1 -{r},{r} "
            f"h-{w-2*r} a{r},{r} 0 0 1 -{r},-{r} v-{h-2*r} a{r},{r} 0 0 1 {r},-{r} z")


def circle(cx, cy, r):
    return f"M{cx-r},{cy} a{r},{r} 0 1 0 {2*r},0 a{r},{r} 0 1 0 -{2*r},0 z"


def tile(bg, size=96):
    """Neobrutal tile: hard offset shadow, coloured fill, thick ink border."""
    return [
        (rr(8, 8, size - 12, size - 12, 18), INK, None, 0),
        (rr(3, 3, size - 12, size - 12, 18), bg, INK, 3),
    ]


def P(d, fill=None, stroke=None, w=0, cap="round"):
    return (d, fill, stroke, w, cap)


ART = {}

# Chat bot (WhatsApp card): bubble with a robot face. Original drawing, not a brand logo.
ART["ill_bot_chat"] = (96, tile(MINT) + [
    P("M28,24 h34 a12,12 0 0 1 12,12 v14 a12,12 0 0 1 -12,12 h-18 l-12,10 v-10 h-4 a12,12 0 0 1 -12,-12 v-14 a12,12 0 0 1 12,-12 z", PAPER, INK, 3),
    P("M45,24 v-7", None, INK, 3),
    P(circle(45, 15, 3.5), CORAL, INK, 2.5),
    P(circle(36, 42, 4), INK),
    P(circle(54, 42, 4), INK),
    P("M38,51 q7,5 14,0", None, INK, 3),
    P(circle(70, 70, 9), GREEN, INK, 3),
    P("M66,70 l3,3 l5,-6", None, PAPER, 3),
])

# Telegram-style card: generic paper plane with a dashed trail.
ART["ill_bot_plane"] = (96, tile(SKY) + [
    P("M18,50 L76,24 L62,72 L46,58 Z", PAPER, INK, 3),
    P("M46,58 L76,24 L40,54 L44,70 Z", "#E7F1FF", INK, 3),
    P("M14,66 q8,8 20,4", None, BLUE, 3),
    P("M20,78 h4 M30,78 h4", None, INK, 3),
])

# Website card: browser window with a globe.
ART["ill_web"] = (96, tile(BUTTER) + [
    P(rr(16, 20, 60, 52, 8), PAPER, INK, 3),
    P("M16,34 h60", None, INK, 3),
    P(circle(25, 27, 2.6), CORAL), P(circle(33, 27, 2.6), "#FFC247"), P(circle(41, 27, 2.6), GREEN),
    P(circle(46, 53, 13), LIMESOFT, INK, 3),
    P("M33,53 h26 M46,40 q-8,13 0,26 M46,40 q8,13 0,26", None, INK, 2.5),
])

# Small sparkle used as decoration next to headings.
ART["ill_sparkle"] = (48, [
    P("M24,4 q3,17 20,20 q-17,3 -20,20 q-3,-17 -20,-20 q17,-3 20,-20 z", LIME, INK, 3),
])

# Empty-state: sleeping server for "nothing running".
ART["ill_sleep"] = (120, [
    P(rr(26, 40, 74, 62, 12), INK),
    P(rr(20, 34, 74, 62, 12), PAPER, INK, 3.5),
    P(rr(30, 46, 54, 30, 6), LIMESOFT, INK, 3),
    P("M40,60 q5,4 10,0 M62,60 q5,4 10,0", None, INK, 3),
    P(circle(34, 86, 3), CORAL), P(circle(46, 86, 3), INK),
    P("M84,14 h12 l-12,14 h12", None, INK, 3.5),
    P("M70,24 h8 l-8,9 h8", None, INK, 3),
])

# Same server box, awake: bright screen, open eyes, smile, green LED, and a spark instead of "Zzz".
ART["ill_awake"] = (120, [
    P(rr(26, 40, 74, 62, 12), INK),
    P(rr(20, 34, 74, 62, 12), PAPER, INK, 3.5),
    P(rr(30, 46, 54, 30, 6), LIME, INK, 3),
    P(circle(45, 58, 4.5), INK), P(circle(67, 58, 4.5), INK),
    P(circle(43.6, 56.4, 1.5), PAPER), P(circle(65.6, 56.4, 1.5), PAPER),
    P("M51,66 q6,5 12,0", None, INK, 3),
    P(circle(37.5, 66, 2.6), CORAL), P(circle(74.5, 66, 2.6), CORAL),
    P(circle(34, 86, 3), GREEN), P(circle(46, 86, 3), INK),
    P("M92,8 l-10,14 h8 l-6,12 l14,-17 h-8 l6,-9 z", LIME, INK, 2.5),
    P("M73,16 l3,6 M104,34 l-6,2 M70,28 l5,2", None, INK, 3),
])

# Menu icons for the "Lainnya" list (24x24, stroke style).
S = 2.2
ICONS = {
    "ic_m_guide": [P("M4,5 q4,-2 8,1 q4,-3 8,-1 v14 q-4,-2 -8,1 q-4,-3 -8,-1 z M12,6 v14", None, INK, S)],
    "ic_m_backup": [P("M7,17 h10 a4,4 0 0 0 0,-8 a6,6 0 0 0 -11,1 a3.5,3.5 0 0 0 1,7 z M12,15 v-5 M9.5,12 l2.5,-2.5 l2.5,2.5", None, INK, S)],
    "ic_m_settings": [P(circle(12, 12, 3) + " M12,3 v3 M12,18 v3 M3,12 h3 M18,12 h3 M5.6,5.6 l2.1,2.1 M16.3,16.3 l2.1,2.1 M5.6,18.4 l2.1,-2.1 M16.3,7.7 l2.1,-2.1", None, INK, S)],
    "ic_m_terminal": [P(rr(3, 4, 18, 16, 3) + " M7,10 l3,2 l-3,2 M12,15 h5", None, INK, S)],
    "ic_m_files": [P("M3,7 a2,2 0 0 1 2,-2 h4 l2,2 h8 a2,2 0 0 1 2,2 v8 a2,2 0 0 1 -2,2 h-14 a2,2 0 0 1 -2,-2 z", None, INK, S)],
    "ic_m_workers": [P("M20,12 a8,8 0 1 1 -2.3,-5.7 M20,4 v4 h-4 M12,8 v4 l3,2", None, INK, S)],
    "ic_m_scripts": [P(rr(5, 3, 14, 18, 2) + " M10,3 v2 h2 v2 h-2 v2 h2 v2 h-2 M10,14 h4 v4 h-4 z", None, INK, S)],
    "ic_m_projects": [P(rr(3, 5, 18, 14, 2) + " M3,9 h18 M8,13 h8 M8,16 h5", None, INK, S)],
    "ic_m_database": [P("M5,6 a7,2.5 0 1 0 14,0 a7,2.5 0 1 0 -14,0 v12 a7,2.5 0 0 0 14,0 v-12 M5,12 a7,2.5 0 0 0 14,0", None, INK, S)],
    "ic_m_services": [P(rr(4, 4, 16, 6, 2) + " " + rr(4, 14, 16, 6, 2) + " M8,7 h.01 M8,17 h.01", None, INK, S)],
    "ic_m_packages": [P("M12,3 l8,4 v10 l-8,4 l-8,-4 v-10 z M4,7 l8,4 l8,-4 M12,11 v10", None, INK, S)],
    "ic_m_setup": [P(rr(6, 2, 12, 20, 3) + " M12,7 v7 M9,11 l3,3 l3,-3 M10,18 h4", None, INK, S)],
    "ic_m_tools": [P("M14,4 a5,5 0 0 0 -4.6,6.9 L4,16.3 L7.7,20 L13.1,14.6 A5,5 0 0 0 20,10 l-3,1 l-2,-2 l1,-3 z", None, INK, S)],
    "ic_m_logs": [P(rr(5, 3, 14, 18, 2) + " M9,8 h6 M9,12 h6 M9,16 h3", None, INK, S)],
    "ic_m_tunnel": [P("M10,14 a4,4 0 0 1 0,-5.6 l2,-2 a4,4 0 0 1 5.6,5.6 l-1,1 M14,10 a4,4 0 0 1 0,5.6 l-2,2 a4,4 0 0 1 -5.6,-5.6 l1,-1", None, INK, S)],
    "ic_m_about": [P(circle(12, 12, 9) + " M12,11 v5 M12,7.5 h.01", None, INK, S)],
}


def android(size, shapes):
    out = [f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{size}dp" android:height="{size}dp" '
           f'android:viewportWidth="{size}" android:viewportHeight="{size}">']
    for d, fill, stroke, w, *rest in shapes:
        cap = rest[0] if rest else "round"
        a = [f'android:pathData="{d}"']
        if fill: a.append(f'android:fillColor="{fill}"')
        if stroke:
            a += [f'android:strokeColor="{stroke}"', f'android:strokeWidth="{w}"',
                  f'android:strokeLineCap="{cap}"', 'android:strokeLineJoin="round"']
        out.append("    <path " + " ".join(a) + " />")
    out.append("</vector>\n")
    return "\n".join(out)


def svg(size, shapes):
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{size*3}" height="{size*3}" viewBox="0 0 {size} {size}">']
    for d, fill, stroke, w, *rest in shapes:
        cap = rest[0] if rest else "round"
        s = f' stroke="{stroke}" stroke-width="{w}" stroke-linecap="{cap}" stroke-linejoin="round"' if stroke else ""
        out.append(f'<path d="{d}" fill="{fill or "none"}"{s}/>')
    out.append("</svg>")
    return "\n".join(out)


if __name__ == "__main__":
    res, prev = sys.argv[1], sys.argv[2]
    os.makedirs(prev, exist_ok=True)
    items = dict(ART)
    items.update({k: (24, v) for k, v in ICONS.items()})
    for name, (size, shapes) in items.items():
        open(os.path.join(res, name + ".xml"), "w").write(android(size, shapes))
        open(os.path.join(prev, name + ".svg"), "w").write(svg(size, shapes))
    print("\n".join(items))
