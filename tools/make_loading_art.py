"""Draws the loading screen illustrations (flat, poster-like, our own art).

Usage: python3 make_loading_art.py <res/drawable-nodpi dir>
Kirill will send his own pictures later; drop them in with the same names
(aw_load_1..4.jpg) to replace these.
"""
import math
import random
import sys
from PIL import Image, ImageDraw, ImageFilter

W, H = 1280, 720
OUT = sys.argv[1]
random.seed(7)


def grad(d, top, bottom, y0=0, y1=H):
    for y in range(y0, y1):
        t = (y - y0) / max(1, y1 - y0 - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (W, y)], fill=c)


def blocky_person(d, x, y, s, shirt, pants, skin=(214, 170, 130), hair=(60, 40, 25), sit=False):
    """Simple block character standing on (x, y), s = block size."""
    if sit:
        d.rectangle([x - s, y - s, x + 3 * s, y], fill=pants)            # legs forward
        d.rectangle([x - s, y - 4 * s, x + s, y - s], fill=shirt)        # body
        d.rectangle([x - 2 * s, y - 4 * s, x - s, y - 2 * s], fill=shirt)  # arm
        top = y - 4 * s
    else:
        d.rectangle([x - s, y - 3 * s, x + s, y], fill=pants)
        d.line([(x, y - 3 * s), (x, y)], fill=tuple(max(0, c - 30) for c in pants), width=2)
        d.rectangle([x - s, y - 6 * s, x + s, y - 3 * s], fill=shirt)
        d.rectangle([x - 2 * s, y - 6 * s, x - s, y - 3.5 * s], fill=shirt)
        d.rectangle([x + s, y - 6 * s, x + 2 * s, y - 3.5 * s], fill=shirt)
        top = y - 6 * s
    d.rectangle([x - s, top - 2 * s, x + s, top], fill=skin)
    d.rectangle([x - s, top - 2 * s, x + s, top - 1.5 * s], fill=hair)


def ocean():
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    grad(d, (255, 120, 60), (255, 200, 120), 0, 400)
    grad(d, (20, 90, 140), (5, 30, 60), 400, H)
    d.ellipse([820, 230, 1000, 410], fill=(255, 230, 160))
    for i in range(14):  # sun reflection
        y = 410 + i * 18
        w = 120 - i * 6
        d.rectangle([910 - w, y, 910 + w, y + 5], fill=(255, 190, 120))
    # island and lighthouse
    d.polygon([(120, 470), (260, 380), (520, 380), (640, 470)], fill=(40, 70, 45))
    d.rectangle([180, 380, 600, 400], fill=(70, 120, 60))
    for x in range(220, 560, 40):  # blocky trees
        d.rectangle([x, 330, x + 30, 380], fill=(30, 90, 40))
        d.rectangle([x + 12, 380, x + 18, 395], fill=(90, 60, 30))
    d.rectangle([420, 190, 470, 380], fill=(235, 235, 235))
    for y in range(200, 380, 40):
        d.rectangle([420, y, 470, y + 18], fill=(220, 60, 50))
    d.rectangle([410, 170, 480, 192], fill=(40, 40, 40))
    d.polygon([(445, 180), (1280, 110), (1280, 250)], fill=(255, 245, 200))
    img = Image.blend(img, img.filter(ImageFilter.GaussianBlur(1)), 0.3)
    return img


def city():
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    grad(d, (20, 15, 50), (120, 40, 90), 0, 520)
    for _ in range(120):
        x, y = random.randint(0, W), random.randint(0, 300)
        d.point((x, y), fill=(255, 255, 255))
    d.ellipse([1040, 70, 1120, 150], fill=(250, 240, 210))
    for layer, col, hmin, hmax in ((0, (45, 30, 75), 200, 330), (1, (25, 18, 45), 250, 460)):
        x = -20
        while x < W:
            w = random.randint(60, 130)
            h = random.randint(hmin, hmax)
            d.rectangle([x, 560 - h, x + w, 560], fill=col)
            if layer == 1:
                for wy in range(560 - h + 15, 540, 26):
                    for wx in range(x + 10, x + w - 14, 22):
                        if random.random() < 0.55:
                            d.rectangle([wx, wy, wx + 10, wy + 12], fill=(255, 200, 90))
            x += w + random.randint(4, 20)
    d.rectangle([0, 560, W, H], fill=(20, 20, 28))
    for x in range(0, W, 120):
        d.rectangle([x, 630, x + 60, 638], fill=(240, 200, 60))
    return img


def car():
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    grad(d, (250, 150, 80), (120, 60, 120), 0, 470)
    d.polygon([(0, 470), (300, 300), (520, 470)], fill=(90, 50, 100))
    d.polygon([(380, 470), (760, 260), (1100, 470)], fill=(70, 40, 90))
    d.rectangle([0, 470, W, H], fill=(45, 45, 55))
    d.polygon([(560, 470), (720, 470), (1100, H), (200, H)], fill=(60, 60, 72))
    for i in range(6):
        y = 490 + i * 40
        w = 6 + i * 4
        d.rectangle([640 - w, y, 640 + w, y + 18 + i * 4], fill=(240, 200, 60))
    # blocky car
    cx, cy = 640, 600
    d.rectangle([cx - 230, cy - 90, cx + 230, cy + 10], fill=(220, 50, 40))
    d.rectangle([cx - 140, cy - 170, cx + 140, cy - 90], fill=(200, 40, 35))
    d.rectangle([cx - 120, cy - 160, cx + 120, cy - 100], fill=(120, 190, 230))
    d.rectangle([cx - 4, cy - 160, cx + 4, cy - 100], fill=(200, 40, 35))
    for wx in (cx - 160, cx + 160):
        d.rectangle([wx - 50, cy - 10, wx + 50, cy + 60], fill=(25, 25, 25))
        d.rectangle([wx - 20, cy + 10, wx + 20, cy + 40], fill=(150, 150, 150))
    d.rectangle([cx - 225, cy - 70, cx - 180, cy - 45], fill=(255, 240, 180))
    d.rectangle([cx + 180, cy - 70, cx + 225, cy - 45], fill=(255, 240, 180))
    # big "F" key badge
    d.rounded_rectangle([1050, 90, 1190, 230], radius=26, fill=(249, 115, 22))
    d.rectangle([1095, 120, 1110, 200], fill=(255, 255, 255))
    d.rectangle([1095, 120, 1150, 135], fill=(255, 255, 255))
    d.rectangle([1095, 152, 1140, 167], fill=(255, 255, 255))
    return img


def campfire():
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    grad(d, (10, 20, 45), (40, 50, 90), 0, 480)
    for _ in range(160):
        x, y = random.randint(0, W), random.randint(0, 380)
        d.point((x, y), fill=(230, 230, 255))
    d.polygon([(0, 480), (250, 360), (520, 480)], fill=(20, 30, 45))
    d.polygon([(700, 480), (1000, 330), (1280, 480)], fill=(18, 26, 40))
    d.rectangle([0, 480, W, H], fill=(30, 55, 35))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    for r in range(260, 0, -20):
        gd.ellipse([640 - r, 600 - r * 0.6, 640 + r, 600 + r * 0.6], fill=(255, 140, 40, 10))
    img.paste(glow, (0, 0), glow)
    d = ImageDraw.Draw(img)
    d.rectangle([590, 610, 690, 630], fill=(90, 60, 30))
    d.polygon([(600, 610), (640, 520), (680, 610)], fill=(255, 150, 40))
    d.polygon([(615, 610), (640, 555), (665, 610)], fill=(255, 230, 120))
    blocky_person(d, 420, 640, 22, (60, 110, 200), (40, 40, 70), sit=True)
    blocky_person(d, 860, 640, 22, (200, 60, 90), (50, 40, 40), hair=(230, 190, 90), sit=True)
    d.rounded_rectangle([1010, 80, 1220, 150], radius=18, fill=(0, 0, 0))
    d.text((1115, 115), "/sit", fill=(255, 255, 255), anchor="mm", font_size=40)
    return img


for i, fn in enumerate((ocean, city, car, campfire), 1):
    fn().save(f"{OUT}/aw_load_{i}.jpg", quality=85)
