#!/usr/bin/env python3
"""Draws the sample pictures and feed icons the store screenshots use
(app/src/test/resources/screenshots). Made up, so nothing in the
screenshots belongs to anyone else. Needs Pillow; run from the repo root."""
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

OUT = Path("app/src/test/resources/screenshots")
W, H = 960, 540


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(img, top, bottom, y0=0, y1=None):
    d = ImageDraw.Draw(img)
    y1 = y1 or img.height
    for y in range(y0, y1):
        d.line([(0, y), (img.width, y)], fill=lerp(top, bottom, (y - y0) / max(1, y1 - y0 - 1)))


def ridge(img, base, amp, color, seed, roughness=3):
    rnd = random.Random(seed)
    phases = [(rnd.uniform(0, 6.28), rnd.uniform(0.6, 1.0) / (k + 1), (k + 1) * rnd.uniform(1.5, 2.5)) for k in range(roughness)]
    pts = [(0, img.height)]
    for x in range(0, img.width + 8, 8):
        y = base + sum(a * amp * math.sin(x / img.width * f * 6.28 + p) for p, a, f in phases)
        pts.append((x, y))
    pts.append((img.width, img.height))
    ImageDraw.Draw(img).polygon(pts, fill=color)


def sun(img, x, y, r, color, glow):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse([x - r * 3, y - r * 3, x + r * 3, y + r * 3], fill=glow + (70,))
    layer = layer.filter(ImageFilter.GaussianBlur(r))
    d = ImageDraw.Draw(layer)
    d.ellipse([x - r, y - r, x + r, y + r], fill=color + (255,))
    img.paste(layer, (0, 0), layer)


def landscape(name, sky, sun_c, layers, seed, sun_at=(0.7, 0.35), water=None, roughness=3):
    img = Image.new("RGB", (W, H))
    gradient(img, *sky)
    sun(img, int(W * sun_at[0]), int(H * sun_at[1]), 38, *sun_c)
    for i, (base, amp, color) in enumerate(layers):
        ridge(img, H * base, H * amp, color, seed + i, roughness)
    if water:
        top = int(H * water[0])
        gradient(img, water[1], water[2], top, H)
        d = ImageDraw.Draw(img)
        rnd = random.Random(seed)
        for _ in range(40):
            y = rnd.randint(top + 4, H - 4)
            x = rnd.randint(0, W)
            d.line([(x, y), (x + rnd.randint(20, 90), y)], fill=lerp(water[1], (255, 255, 255), 0.35), width=2)
    img.save(OUT / f"{name}.jpg", quality=85)


def city(name):
    img = Image.new("RGB", (W, H))
    gradient(img, (24, 28, 66), (233, 120, 94))
    rnd = random.Random(7)
    d = ImageDraw.Draw(img)
    for layer, color in enumerate([(70, 52, 92), (44, 34, 66), (24, 20, 40)]):
        x = -20
        while x < W:
            w = rnd.randint(40, 90)
            h = rnd.randint(120, 330) - layer * 40
            d.rectangle([x, H - h, x + w, H], fill=color)
            if layer == 2:
                for wy in range(H - h + 12, H - 10, 18):
                    for wx in range(x + 8, x + w - 8, 14):
                        if rnd.random() < 0.35:
                            d.rectangle([wx, wy, wx + 5, wy + 8], fill=(255, 214, 140))
            x += w + rnd.randint(2, 14)
    img.save(OUT / f"{name}.jpg", quality=85)


def icon(name, bg, fg, shape):
    s = 128
    img = Image.new("RGB", (s, s), bg)
    d = ImageDraw.Draw(img)
    if shape == "orbit":
        d.ellipse([34, 34, 94, 94], fill=fg)
        d.arc([14, 44, 114, 84], 200, 520, fill=fg, width=6)
    elif shape == "leaf":
        d.chord([28, 20, 108, 108], 90, 270, fill=fg)
        d.chord([20, 20, 100, 108], 270, 90, fill=fg)
        d.line([64, 30, 64, 104], fill=bg, width=5)
    elif shape == "wave":
        for k in range(3):
            pts = [(x, 44 + k * 20 + 8 * math.sin(x / 12)) for x in range(16, 113, 4)]
            d.line(pts, fill=fg, width=7)
    elif shape == "bolt":
        d.polygon([(72, 14), (34, 72), (60, 72), (50, 114), (94, 52), (66, 52)], fill=fg)
    elif shape == "lens":
        d.ellipse([24, 24, 104, 104], outline=fg, width=10)
        d.ellipse([50, 50, 78, 78], fill=fg)
    elif shape == "book":
        d.rectangle([26, 30, 62, 98], fill=fg)
        d.rectangle([66, 30, 102, 98], fill=fg)
    img.save(OUT / f"icon_{name}.png")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    landscape("dawn", ((255, 183, 140), (255, 236, 210)), ((255, 250, 235), (255, 214, 160)),
              [(0.55, 0.08, (160, 120, 150)), (0.68, 0.07, (110, 82, 120)), (0.82, 0.05, (62, 48, 80))], 1)
    landscape("alpine", ((92, 150, 220), (200, 228, 250)), ((255, 255, 240), (255, 255, 220)),
              [(0.45, 0.14, (180, 196, 220)), (0.62, 0.10, (90, 120, 150)), (0.8, 0.06, (40, 70, 60))], 2, sun_at=(0.25, 0.2))
    landscape("harbor", ((40, 60, 120), (250, 150, 110)), ((255, 220, 170), (255, 170, 120)),
              [(0.6, 0.05, (60, 50, 80))], 3, sun_at=(0.5, 0.52), water=(0.66, (70, 70, 120), (20, 26, 60)))
    landscape("forest", ((180, 220, 200), (240, 248, 230)), ((255, 255, 245), (230, 255, 230)),
              [(0.5, 0.06, (120, 170, 140)), (0.65, 0.07, (60, 120, 90)), (0.8, 0.06, (24, 70, 50))], 4, roughness=5)
    landscape("dunes", ((255, 200, 120), (255, 238, 200)), ((255, 248, 220), (255, 220, 150)),
              [(0.6, 0.06, (230, 160, 90)), (0.72, 0.05, (200, 120, 70)), (0.86, 0.04, (150, 80, 50))], 5, roughness=2)
    landscape("night", ((8, 12, 40), (40, 50, 110)), ((240, 240, 255), (150, 160, 255)),
              [(0.62, 0.08, (30, 34, 70)), (0.78, 0.06, (14, 16, 40))], 6, sun_at=(0.78, 0.25))
    city("city")
    icon("orbit", (46, 58, 135), (255, 214, 120), "orbit")
    icon("leaf", (36, 120, 80), (220, 250, 220), "leaf")
    icon("wave", (20, 110, 160), (220, 240, 255), "wave")
    icon("bolt", (250, 180, 40), (60, 40, 10), "bolt")
    icon("lens", (190, 60, 80), (255, 230, 230), "lens")
    icon("book", (110, 70, 150), (240, 225, 255), "book")


if __name__ == "__main__":
    main()
