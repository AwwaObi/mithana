"""Turns the Kaaba artwork into an Android adaptive-icon foreground layer.

Adaptive icons are 108dp; launchers show roughly the inner 72dp through their own mask
(One UI's squircle, a circle, etc.). So the artwork is fitted to that inner area and the
outer bleed is filled by stretching the edge pixels, which only shows during animations.
"""
import sys

sys.path.insert(0, sys.argv[1])
from PIL import Image, ImageDraw, ImageFilter

src_path, out_dir = sys.argv[2], sys.argv[3]
BOX = (127, 124, 1128, 1130)  # rounded square measured on the source image
RADIUS = 205                   # its corner radius, slightly under-measured on purpose
SKY = (30, 31, 37)
FLOOR = (231, 218, 200)

im = Image.open(src_path).convert("RGB")
art = im.crop(BOX).resize((1000, 1000), Image.LANCZOS)

# Replace the white page in the rounded corners: sky colour at the top, marble at the bottom.
base = Image.new("RGB", (1000, 1000), SKY)
base.paste(FLOOR, (0, 600, 1000, 1000))
mask = Image.new("L", (4000, 4000), 0)
ImageDraw.Draw(mask).rounded_rectangle((16, 16, 3984, 3984), radius=RADIUS * 4, fill=255)
mask = mask.resize((1000, 1000), Image.LANCZOS).filter(ImageFilter.GaussianBlur(1))
art = Image.composite(art, base, mask)

# Raise the Kaaba a little (SHIFT px of 1000): the top loses some sky, and the marble
# floor's last row is stretched to fill the bottom.
SHIFT = int(sys.argv[4]) if len(sys.argv) > 4 else 0
if SHIFT:
    raised = Image.new("RGB", (1000, 1000))
    raised.paste(art.crop((0, SHIFT, 1000, 1000)), (0, 0))
    raised.paste(art.crop((0, 999, 1000, 1000)).resize((1000, SHIFT)), (0, 1000 - SHIFT))
    art = raised


def layer(size):
    """size = 108dp in px for one density."""
    inner = round(size * 75 / 108)          # a touch over 72dp so the mask edge lands on artwork
    off = (size - inner) // 2
    content = art.resize((inner, inner), Image.LANCZOS)
    canvas = Image.new("RGB", (size, size))
    canvas.paste(content, (off, off))
    # Stretch edges into the bleed.
    left = content.crop((0, 0, 1, inner)).resize((off, inner))
    right = content.crop((inner - 1, 0, inner, inner)).resize((size - off - inner, inner))
    canvas.paste(left, (0, off))
    canvas.paste(right, (off + inner, off))
    top = canvas.crop((0, off, size, off + 1)).resize((size, off))
    bottom = canvas.crop((0, off + inner - 1, size, off + inner)).resize((size, size - off - inner))
    canvas.paste(top, (0, 0))
    canvas.paste(bottom, (0, off + inner))
    return canvas


for name, scale in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
    layer(round(108 * scale)).save(f"{out_dir}/fg-{name}.png", optimize=True)

# Previews of how launchers will show it (squircle-ish and circle), for checking.
full = layer(432)
view = full.crop((72, 72, 360, 360)).resize((288, 288))
sq = Image.new("L", (288, 288), 0)
ImageDraw.Draw(sq).rounded_rectangle((0, 0, 287, 287), radius=86, fill=255)
circ = Image.new("L", (288, 288), 0)
ImageDraw.Draw(circ).ellipse((0, 0, 287, 287), fill=255)
preview = Image.new("RGB", (288 * 2 + 60, 348), (240, 240, 240))
preview.paste(view, (20, 30), sq)
preview.paste(view, (288 + 40, 30), circ)
preview.save(f"{out_dir}/preview.png")

# Classic (non-adaptive) icons for Android 7.x: rounded square and round, ~8% padding.
def legacy(shape, px):
    m = Image.new("L", (4000, 4000), 0)
    d = ImageDraw.Draw(m)
    if shape == "round":
        d.ellipse((24, 24, 3976, 3976), fill=255)
    else:
        d.rounded_rectangle((24, 24, 3976, 3976), radius=820, fill=255)
    img = art.convert("RGBA")
    img.putalpha(m.resize((1000, 1000), Image.LANCZOS))
    canvas = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    inner = round(px * 0.92)
    icon = img.resize((inner, inner), Image.LANCZOS)
    canvas.paste(icon, ((px - inner) // 2, (px - inner) // 2), icon)
    return canvas

for name, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    legacy("square", px).save(f"{out_dir}/{name}-ic_launcher.png", optimize=True)
    legacy("round", px).save(f"{out_dir}/{name}-ic_launcher_round.png", optimize=True)
print("done")
