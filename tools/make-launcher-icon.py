# Builds the launcher icons from the framed mascot tile (the same image shown next to "HostBox" in the app header).
# Usage (from the repo root): python3 tools/make-launcher-icon.py
#
# Adaptive icon (Android 8+): paper background + the framed tile, sized so its black frame stays fully
# visible under every launcher mask (circle, squircle, rounded square). Legacy icons use the tile as is.
from PIL import Image, ImageDraw
import os

RES = "app/src/main/res"
PAPER = (246, 244, 238, 255)
tile = Image.open(f"{RES}/drawable-nodpi/img_mascot.png").convert("RGBA")

# The visible part of an adaptive icon is the centre 72dp of 108dp. A 56dp tile with ~13% corner radius
# fits inside the 72dp circle mask, so no launcher cuts the frame.
TILE_DP = 56
dens = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

for d, k in dens.items():
    px = round(108 * k); a = round(TILE_DP * k); o = (px - a) // 2
    fg = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    art = tile.resize((a, a), Image.LANCZOS)
    fg.alpha_composite(art, (o, o))
    fg.save(f"{RES}/mipmap-{d}/ic_launcher_foreground.png")

    # Legacy square icon: the framed tile itself, like the header.
    lp = round(48 * k)
    tile.resize((lp, lp), Image.LANCZOS).save(f"{RES}/mipmap-{d}/ic_launcher.png")

    # Legacy round icon: paper disc with the tile inside.
    big = lp * 4
    disc = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    ImageDraw.Draw(disc).ellipse((0, 0, big - 1, big - 1), fill=PAPER)
    inner = round(big * 0.70)
    disc.alpha_composite(tile.resize((inner, inner), Image.LANCZOS), ((big - inner) // 2, (big - inner) // 2))
    disc.resize((lp, lp), Image.LANCZOS).save(f"{RES}/mipmap-{d}/ic_launcher_round.png")

# Preview: circle, squircle and rounded-square masks as a launcher would draw them.
fg = Image.open(f"{RES}/mipmap-xxxhdpi/ic_launcher_foreground.png")
full = Image.new("RGBA", fg.size, PAPER); full.alpha_composite(fg)
c = int(432 * 18 / 108); vis = full.crop((c, c, 432 - c, 432 - c)).resize((180, 180), Image.LANCZOS)
prev = Image.new("RGB", (580, 200), (120, 124, 130))
for i, r in enumerate([90, 60, 40]):
    m = Image.new("L", (180, 180), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, 179, 179), radius=r, fill=255)
    prev.paste(vis, (10 + i * 190, 10), m)
os.makedirs("build", exist_ok=True)
prev.save("build/icon-preview.png")
