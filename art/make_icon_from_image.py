"""Makes the app icon from icon-source-kaaba.jpg (a gold line-art Kaaba on a black rounded square,
1024 px, chosen by the app's owner). The rounded square and its rim are left out: launchers
cut their own shape. The picture is placed on a larger black canvas so the Kaaba sits well
inside the part every launcher shows (the middle 72dp of 108dp).

Usage: python make_icon_from_image.py <pillow path> <icon-source-kaaba.jpg> <out dir>
"""
import sys

sys.path.insert(0, sys.argv[1])
from PIL import Image, ImageDraw, ImageFilter

src = Image.open(sys.argv[2]).convert("RGB")
out_dir = sys.argv[3]

BLACK = (8, 10, 9)        # the square's own black, measured
KAABA = (240, 230, 785, 795)  # the drawing's bounds in the source
SHARE = 0.6               # the Kaaba's width as a share of what launchers show

kw = KAABA[2] - KAABA[0]
canvas_px = round(kw / SHARE * 108 / 72)
cx = (KAABA[0] + KAABA[2]) // 2
cy = (KAABA[1] + KAABA[3]) // 2

# Inside of the rounded square only (no grey page, no shiny rim), with a soft edge.
mask = Image.new("L", src.size, 0)
ImageDraw.Draw(mask).rounded_rectangle((115, 115, 909, 909), radius=340, fill=255)
mask = mask.filter(ImageFilter.GaussianBlur(45))

art = Image.new("RGB", (canvas_px, canvas_px), BLACK)
# A faint warm glow on the left, continuing the source's own lighting past its edge.
glow = Image.new("L", art.size, 0)
ImageDraw.Draw(glow).ellipse((-canvas_px // 3, canvas_px // 5, canvas_px // 3, canvas_px * 4 // 5), fill=90)
glow = glow.filter(ImageFilter.GaussianBlur(canvas_px // 8))
art = Image.composite(Image.new("RGB", art.size, (70, 52, 18)), art, glow)
ox, oy = canvas_px // 2 - cx, canvas_px // 2 - cy
art.paste(src, (ox, oy), mask)
art.save(f"{out_dir}/icon-from-image-full.png")


def layer(size):
    """Adaptive foreground: the whole 108dp canvas."""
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
    """Classic icons for Android 7.x: the visible middle, rounded square or round."""
    sixth = canvas_px // 6
    img = art.crop((sixth, sixth, canvas_px - sixth, canvas_px - sixth)).resize((1000, 1000), Image.LANCZOS).convert("RGBA")
    m = Image.new("L", (4000, 4000), 0)
    d = ImageDraw.Draw(m)
    if shape == "round":
        d.ellipse((24, 24, 3976, 3976), fill=255)
    else:
        d.rounded_rectangle((24, 24, 3976, 3976), radius=820, fill=255)
    img.putalpha(m.resize((1000, 1000), Image.LANCZOS))
    canvas = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    inner = round(px * 0.92)
    icon = img.resize((inner, inner), Image.LANCZOS)
    canvas.paste(icon, ((px - inner) // 2, (px - inner) // 2), icon)
    return canvas


for name, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    legacy("square", px).save(f"{out_dir}/{name}-ic_launcher.png", optimize=True)
    legacy("round", px).save(f"{out_dir}/{name}-ic_launcher_round.png", optimize=True)

# iPhone: a full square, no transparency (iOS rounds it).
sixth = canvas_px // 6
art.crop((sixth, sixth, canvas_px - sixth, canvas_px - sixth)).resize((1024, 1024), Image.LANCZOS).save(f"{out_dir}/ios-1024.png")
print("done", canvas_px)
