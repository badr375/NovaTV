"""NovaTV wallpapers: layered bands of light with crisp edges, lit rims and soft cast shadows, rendered offline
in linear light (numpy) and shipped as WebP. One-time cost: the TV only decodes an image.

Usage: python3 nova/tools/make_wallpapers.py nova/src/main/assets/wallpapers [contact-sheet.jpg]
Needs numpy and Pillow. The output is deterministic (fixed random seed)."""
import numpy as np, sys, os
from PIL import Image

W, H = 1280, 720
OUT = sys.argv[1]
rng = np.random.default_rng(11)
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
u, v = xx / W, yy / H

def lin(c): c = np.asarray(c, np.float32) / 255.0; return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
def srgb(x): x = np.clip(x, 0, 1); return np.where(x <= 0.0031308, x * 12.92, 1.055 * x ** (1 / 2.4) - 0.055)
def smooth(e0, e1, x): t = np.clip((x - e0) / (e1 - e0), 0, 1); return t * t * (3 - 2 * t)

def curve(y0, waves):
    y = np.full_like(u, y0)
    for amp, freq, phase in waves:
        y = y + amp * np.sin(2 * np.pi * (u * freq) + phase)
    return y

def glow(cx, cy, r):
    d = np.sqrt(((u - cx) * W / H) ** 2 + (v - cy) ** 2)
    return np.exp(-(d / r) ** 2)

def render(bg_top, bg_bot, bands, glows=(), grain=0.010, light=False):
    t = v[..., None]
    img = lin(bg_top) * (1 - t) + lin(bg_bot) * t
    for cx, cy, r, col, k in glows:
        img = img + glow(cx, cy, r)[..., None] * lin(col) * k
    for b in bands:
        top = curve(b['y'], b['waves'])
        thick = b['thick'] * (1 + 0.35 * np.sin(2 * np.pi * u * b.get('tf', 0.7) + b.get('tp', 0)))
        d = v - top                                   # below the band's upper edge when > 0
        edge = 1.6 / H                                # crisp but anti-aliased edge
        inside = smooth(-edge, edge, d) * (1 - smooth(thick - edge * 6, thick + edge * 6, d))
        # Cast shadow under the band's lower edge, onto what lies behind.
        sh = np.exp(-np.clip(d - thick, 0, None) / b.get('shadow_len', 0.06)) * (d > thick)
        img = img * (1 - (sh * b.get('shadow', 0.35))[..., None])
        # Body: colour gradient along x, lit rim along the top edge, darker towards the bottom (a fold).
        cx = (u[..., None])
        body = lin(b['c0']) * (1 - cx) + lin(b['c1']) * cx
        depth = np.clip(d / np.maximum(thick, 1e-3), 0, 1)[..., None]
        body = body * (1.0 - b.get('fold', 0.45) * depth ** 1.4)
        rim = np.exp(-np.clip(d, 0, None) / b.get('rim_w', 0.012))[..., None] * lin(b.get('rim', (255, 255, 255))) * b.get('rim_k', 0.55)
        a = (inside * b.get('alpha', 0.92))[..., None]
        img = img * (1 - a) + (body + rim * (d[..., None] > 0)) * a
    img = img / (1 + img * 0.25) * 1.25               # soft shoulder
    out = srgb(img) + rng.normal(0, grain, (H, W, 1)).astype(np.float32)
    return Image.fromarray((np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8))

S = 0.0
walls = {
 'midnight': render((8, 10, 26), (2, 3, 9), [
    dict(y=0.50, waves=[(0.06, 0.55, 0.4), (0.02, 1.4, 2.0)], thick=0.20, c0=(34, 40, 120), c1=(70, 52, 150), rim=(150, 160, 255), rim_k=0.45, alpha=0.9),
    dict(y=0.64, waves=[(0.05, 0.65, 2.2), (0.015, 1.7, 0.3)], thick=0.22, c0=(48, 62, 190), c1=(98, 60, 190), rim=(190, 200, 255), rim_k=0.6),
    dict(y=0.80, waves=[(0.04, 0.6, 4.0), (0.012, 1.9, 1.2)], thick=0.30, c0=(22, 26, 80), c1=(40, 30, 96), rim=(140, 150, 255), rim_k=0.5)],
    glows=[(0.2, 0.55, 0.45, (60, 80, 255), 0.25)]),
 'aurora': render((4, 14, 20), (1, 4, 8), [
    dict(y=0.42, waves=[(0.07, 0.5, 1.0), (0.02, 1.5, 0.2)], thick=0.16, c0=(16, 120, 110), c1=(30, 70, 140), rim=(120, 255, 220), rim_k=0.55, alpha=0.85),
    dict(y=0.60, waves=[(0.06, 0.6, 3.0), (0.02, 1.3, 1.0)], thick=0.20, c0=(70, 50, 170), c1=(20, 140, 150), rim=(190, 170, 255), rim_k=0.55),
    dict(y=0.82, waves=[(0.035, 0.7, 5.0)], thick=0.30, c0=(10, 40, 50), c1=(30, 24, 70), rim=(100, 220, 200), rim_k=0.4)],
    glows=[(0.8, 0.3, 0.4, (40, 200, 170), 0.18)]),
 'sunset': render((36, 10, 16), (10, 3, 6), [
    dict(y=0.40, waves=[(0.06, 0.5, 2.5), (0.02, 1.6, 0.4)], thick=0.18, c0=(190, 70, 60), c1=(230, 120, 70), rim=(255, 210, 170), rim_k=0.55, alpha=0.9),
    dict(y=0.58, waves=[(0.05, 0.6, 0.5), (0.015, 1.8, 2.0)], thick=0.22, c0=(240, 140, 80), c1=(200, 70, 100), rim=(255, 230, 190), rim_k=0.6),
    dict(y=0.78, waves=[(0.04, 0.7, 3.5)], thick=0.30, c0=(110, 24, 44), c1=(150, 50, 40), rim=(255, 170, 140), rim_k=0.45)],
    glows=[(0.55, 0.45, 0.5, (255, 140, 80), 0.25)]),
 'ocean': render((3, 16, 34), (1, 5, 13), [
    dict(y=0.46, waves=[(0.05, 0.55, 3.2), (0.02, 1.5, 1.0)], thick=0.18, c0=(10, 70, 150), c1=(16, 110, 180), rim=(140, 220, 255), rim_k=0.5, alpha=0.9),
    dict(y=0.63, waves=[(0.045, 0.62, 1.1), (0.015, 1.8, 0.5)], thick=0.22, c0=(20, 130, 200), c1=(10, 70, 170), rim=(170, 240, 255), rim_k=0.6),
    dict(y=0.82, waves=[(0.035, 0.7, 4.4)], thick=0.30, c0=(5, 34, 80), c1=(6, 50, 110), rim=(110, 200, 255), rim_k=0.45)],
    glows=[(0.3, 0.3, 0.45, (30, 120, 230), 0.22)]),
 'graphite': render((26, 26, 29), (8, 8, 9), [
    dict(y=0.46, waves=[(0.05, 0.5, 0.8), (0.015, 1.6, 2.4)], thick=0.18, c0=(66, 66, 72), c1=(90, 90, 98), rim=(230, 230, 240), rim_k=0.35, alpha=0.92),
    dict(y=0.63, waves=[(0.045, 0.6, 2.6), (0.015, 1.8, 0.2)], thick=0.22, c0=(96, 96, 104), c1=(62, 62, 68), rim=(240, 240, 250), rim_k=0.42),
    dict(y=0.82, waves=[(0.03, 0.7, 4.8)], thick=0.30, c0=(34, 34, 38), c1=(44, 44, 49), rim=(200, 200, 210), rim_k=0.3)],
    glows=[(0.3, 0.1, 0.5, (160, 160, 175), 0.12)]),
 'forest': render((5, 20, 16), (1, 7, 5), [
    dict(y=0.45, waves=[(0.055, 0.5, 1.8), (0.018, 1.5, 0.6)], thick=0.18, c0=(20, 100, 70), c1=(40, 130, 90), rim=(170, 255, 200), rim_k=0.5, alpha=0.9),
    dict(y=0.62, waves=[(0.05, 0.62, 3.9), (0.015, 1.7, 1.4)], thick=0.22, c0=(50, 150, 100), c1=(16, 96, 84), rim=(200, 255, 210), rim_k=0.55),
    dict(y=0.81, waves=[(0.035, 0.7, 0.9)], thick=0.30, c0=(8, 50, 40), c1=(14, 60, 46), rim=(150, 230, 180), rim_k=0.4)],
    glows=[(0.25, 0.3, 0.45, (40, 190, 130), 0.18)]),
 'daylight': render((206, 222, 244), (236, 238, 246), [
    dict(y=0.46, waves=[(0.05, 0.5, 2.9), (0.015, 1.6, 0.7)], thick=0.18, c0=(190, 214, 250), c1=(222, 210, 248), rim=(255, 255, 255), rim_k=0.6, shadow=0.10, alpha=0.9),
    dict(y=0.63, waves=[(0.045, 0.62, 0.6), (0.015, 1.7, 2.2)], thick=0.22, c0=(236, 224, 250), c1=(200, 226, 252), rim=(255, 255, 255), rim_k=0.7, shadow=0.10),
    dict(y=0.82, waves=[(0.03, 0.7, 3.4)], thick=0.30, c0=(246, 240, 250), c1=(232, 240, 252), rim=(255, 255, 255), rim_k=0.6, shadow=0.08)],
    grain=0.007),
 'mist': render((236, 230, 222), (224, 220, 214), [
    dict(y=0.46, waves=[(0.05, 0.5, 1.4), (0.015, 1.6, 2.7)], thick=0.18, c0=(240, 214, 200), c1=(222, 232, 220), rim=(255, 252, 246), rim_k=0.6, shadow=0.10, alpha=0.9),
    dict(y=0.63, waves=[(0.045, 0.62, 3.3), (0.015, 1.7, 0.9)], thick=0.22, c0=(226, 236, 226), c1=(246, 222, 208), rim=(255, 252, 246), rim_k=0.7, shadow=0.10),
    dict(y=0.82, waves=[(0.03, 0.7, 5.2)], thick=0.30, c0=(244, 238, 230), c1=(236, 232, 226), rim=(255, 255, 250), rim_k=0.6, shadow=0.08)],
    grain=0.007),
}
for name, img in walls.items():
    img.save(os.path.join(OUT, name + '.webp'), 'WEBP', quality=90, method=6)
if len(sys.argv) < 3:
    sys.exit(0)
sheet = Image.new('RGB', (640 * 2, 360 * 4))
for i, (name, img) in enumerate(walls.items()):
    sheet.paste(img.resize((640, 360), Image.LANCZOS), ((i % 2) * 640, (i // 2) * 360))
sheet.save(sys.argv[2], quality=90)
print({n: os.path.getsize(os.path.join(OUT, n + '.webp')) // 1024 for n in walls})
