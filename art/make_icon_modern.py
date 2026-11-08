"""Draws the app icon: a white line drawing of the Kaaba, built from stacked layers, on a dark
ground lit by a soft gold glow at its edges. Writes the Android adaptive-icon foreground
layers, legacy icons and a preview, like make_icon.py.

Usage: python make_icon_modern.py <pillow path> <out dir>
"""
import sys

sys.path.insert(0, sys.argv[1])
from PIL import Image, ImageDraw, ImageFilter

out_dir = sys.argv[2]
S = 4000  # the whole 108dp adaptive canvas, drawn large then reduced (smooth lines)
# Launchers show about the middle 72dp (two thirds); everything that matters stays inside it.

# Dark ground with warm gold light along the left and right edges.
art = Image.new("RGB", (S, S), (14, 13, 12))
for box, strength in [((-700, 900, 1450, 3100), 160), ((2600, 1100, 4700, 2900), 120)]:
    glow = Image.new("L", (S, S), 0)
    ImageDraw.Draw(glow).ellipse(box, fill=strength)
    glow = glow.filter(ImageFilter.GaussianBlur(300))
    art = Image.composite(Image.new("RGB", (S, S), (150, 108, 40)), art, glow)

d = ImageDraw.Draw(art)
INK = (243, 240, 232)
LINE = 46

cx, cy = 2000, 1700       # centre of the top face
w, dep = 600, 258         # half width and half height of the top face
h = 700                   # height of the walls


def rhombus(y, inset=0):
    """The Kaaba's top outline at height y (a flattened square seen from a corner)."""
    ww, dd = w - inset, dep - inset * dep / w
    return [(cx, y - dd), (cx + ww, y), (cx, y + dd), (cx - ww, y), (cx, y - dd)]


# Two outlines for the roof, the upper a little smaller: a light, layered top.
d.line(rhombus(cy - 120, inset=50), fill=INK, width=LINE, joint="curve")
d.line(rhombus(cy), fill=INK, width=LINE, joint="curve")
# The walls: the front corner and both sides.
d.line([(cx, cy + dep), (cx, cy + dep + h)], fill=INK, width=LINE)
d.line([(cx - w, cy), (cx - w, cy + h)], fill=INK, width=LINE)
d.line([(cx + w, cy), (cx + w, cy + h)], fill=INK, width=LINE)
# Courses across the walls, like stacked stone and the kiswa's band; the base closes it.
for i, dy in enumerate([160, 330, 500, h]):
    width = LINE if i != 0 else int(LINE * 1.5)
    d.line([(cx - w, cy + dy), (cx, cy + dep + dy), (cx + w, cy + dy)], fill=INK, width=width, joint="curve")

art = art.resize((1000, 1000), Image.LANCZOS)
art.save(f"{out_dir}/icon-modern-1000.png")


def layer(size):
    """Adaptive foreground: the drawing already covers the whole 108dp canvas."""
    return art.resize((size, size), Image.LANCZOS)


for name, scale in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
    layer(round(108 * scale)).save(f"{out_dir}/fg-{name}.png", optimize=True)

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


def legacy(shape, px):
    """Classic icons for Android 7.x: rounded square or round, with a little padding."""
    m = Image.new("L", (4000, 4000), 0)
    dd = ImageDraw.Draw(m)
    if shape == "round":
        dd.ellipse((24, 24, 3976, 3976), fill=255)
    else:
        dd.rounded_rectangle((24, 24, 3976, 3976), radius=820, fill=255)
    third = art.size[0] // 6  # 18dp of 108 on each side
    img = art.crop((third, third, art.size[0] - third, art.size[0] - third)).resize((1000, 1000), Image.LANCZOS).convert("RGBA")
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
