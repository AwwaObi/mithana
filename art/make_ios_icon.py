"""Makes the 1024×1024 iPhone app icon from the same Kaaba artwork as the Android icon.

iOS rounds the corners itself, so the icon is a full square with no transparency.
Usage: python make_ios_icon.py <pillow path> <icon-source.webp> <out.png> [shift]
"""
import sys

sys.path.insert(0, sys.argv[1])
from PIL import Image, ImageDraw, ImageFilter

src_path, out_path = sys.argv[2], sys.argv[3]
SHIFT = int(sys.argv[4]) if len(sys.argv) > 4 else 60
BOX = (127, 124, 1128, 1130)  # rounded square measured on the source image (see make_icon.py)
RADIUS = 205
SKY = (30, 31, 37)
FLOOR = (231, 218, 200)

im = Image.open(src_path).convert("RGB")
art = im.crop(BOX).resize((1000, 1000), Image.LANCZOS)

# Fill the source's rounded corners: sky at the top, marble at the bottom.
base = Image.new("RGB", (1000, 1000), SKY)
base.paste(FLOOR, (0, 600, 1000, 1000))
mask = Image.new("L", (4000, 4000), 0)
ImageDraw.Draw(mask).rounded_rectangle((16, 16, 3984, 3984), radius=RADIUS * 4, fill=255)
mask = mask.resize((1000, 1000), Image.LANCZOS).filter(ImageFilter.GaussianBlur(1))
art = Image.composite(art, base, mask)

# Raise the Kaaba a little, as on Android.
if SHIFT:
    raised = Image.new("RGB", (1000, 1000))
    raised.paste(art.crop((0, SHIFT, 1000, 1000)), (0, 0))
    raised.paste(art.crop((0, 999, 1000, 1000)).resize((1000, SHIFT)), (0, 1000 - SHIFT))
    art = raised

# The source square has a thin white rim along its rounded edge (its deepest point is
# ~60 px in from each corner); zoom past it so none of it reaches the icon.
zoom = 1.16
size = round(1000 * zoom)
off = (size - 1000) // 2
art = art.resize((size, size), Image.LANCZOS).crop((off, off, off + 1000, off + 1000))
art.resize((1024, 1024), Image.LANCZOS).save(out_path, optimize=True)
print("done")
