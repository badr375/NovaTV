"""Generates NovaTV's launcher icon and TV banner (run once; the outputs are committed).

Usage: python3 nova/tools/make_icon.py nova/src/main/assets/fonts/inter.ttf nova/src/main/res
Needs Pillow."""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

FONT, OUT = sys.argv[1], sys.argv[2]

def aurora(w, h):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / (h - 1)
        top, bot = (11, 16, 38), (5, 6, 15)
        c = tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(glow)
    for (cx, cy, r, col) in [(0.18, 0.1, 0.55, (31, 209, 178, 150)), (0.88, 0.35, 0.55, (123, 92, 255, 170)),
                             (0.55, 1.05, 0.45, (255, 92, 168, 110))]:
        R = r * w
        d.ellipse([cx * w - R, cy * h - R, cx * w + R, cy * h + R], fill=col)
    glow = glow.filter(ImageFilter.GaussianBlur(w * 0.12))
    img = Image.alpha_composite(img.convert("RGBA"), glow)
    return img

def font(size, weight):
    f = ImageFont.truetype(FONT, size)
    try:
        f.set_variation_by_axes([32, weight])
    except Exception:
        pass
    return f

def glass_mark(img, box, radius):
    """A frosted rounded square with a bright rim and an N, like the app's own glass tiles."""
    x0, y0, x1, y1 = box
    region = img.crop(box).filter(ImageFilter.GaussianBlur((x1 - x0) * 0.08))
    overlay = Image.new("RGBA", region.size, (255, 255, 255, 46))
    region = Image.alpha_composite(region, overlay)
    mask = Image.new("L", region.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, region.size[0] - 1, region.size[1] - 1], radius, fill=255)
    img.paste(region, (x0, y0), mask)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle(box, radius, outline=(255, 255, 255, 150), width=max(2, (x1 - x0) // 48))
    f = font(int((y1 - y0) * 0.62), 600)
    tw = d.textlength("N", font=f)
    asc, desc = f.getmetrics()
    d.text((x0 + (x1 - x0 - tw) / 2, y0 + (y1 - y0 - asc) / 2 - (y1 - y0) * 0.02), "N", font=f,
           fill=(255, 255, 255, 255))

# Banner, 320 x 180 dp at xhdpi.
w, h = 640, 360
b = aurora(w, h)
glass_mark(b, (64, 108, 208, 252), 36)
d = ImageDraw.Draw(b)
d.text((236, 128), "NovaTV", font=font(92, 600), fill=(255, 255, 255, 255))
b.convert("RGB").save(f"{OUT}/drawable-xhdpi/banner.png", optimize=True)

# Launcher icon, 48 dp at xhdpi.
s = 96
i = aurora(s, s)
mask = Image.new("L", (s, s), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, s - 1, s - 1], 22, fill=255)
glass_mark(i, (16, 16, 80, 80), 16)
out = Image.new("RGBA", (s, s), (0, 0, 0, 0))
out.paste(i, (0, 0), mask)
out.save(f"{OUT}/mipmap-xhdpi/ic_launcher.png", optimize=True)
print("ok")
