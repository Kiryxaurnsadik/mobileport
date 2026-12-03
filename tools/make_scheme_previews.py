"""Draws the control scheme previews shown in the first-launch picker.

Usage: python3 make_scheme_previews.py <res/drawable-nodpi dir>
Simple schematic pictures, drawn here, no game art: sky, ground, hotbar, and where
the controls sit in each scheme.
"""
import sys
from PIL import Image, ImageDraw

W, H = 480, 270
out = sys.argv[1]
WHITE = (255, 255, 255, 230)
BTN = (0, 0, 0, 110)
ACCENT = (249, 115, 22, 230)


def base():
    img = Image.new("RGBA", (W, H))
    d = ImageDraw.Draw(img, "RGBA")
    for y in range(H):
        if y < H * 0.48:
            t = y / (H * 0.48)
            c = (int(120 + 40 * t), int(170 + 30 * t), 255)
        else:
            t = (y - H * 0.48) / (H * 0.52)
            c = (int(92 - 30 * t), int(150 - 40 * t), int(60 - 20 * t))
        d.line([(0, y), (W, y)], fill=c)
    # hotbar
    hx = W // 2 - 9 * 13
    for i in range(9):
        d.rectangle([hx + i * 26, H - 30, hx + i * 26 + 24, H - 8], fill=(0, 0, 0, 120), outline=(200, 200, 200, 200))
    d.rectangle([hx, H - 30, hx + 24, H - 8], outline=WHITE, width=2)
    return img, d


def rbtn(d, cx, cy, r, label=None, fill=BTN):
    d.rounded_rectangle([cx - r, cy - r, cx + r, cy + r], radius=r // 3, fill=fill, outline=WHITE, width=2)
    if label:
        d.text((cx, cy), label, fill=WHITE, anchor="mm")


def right_cluster(d):
    rbtn(d, W - 48, H - 110, 20, "^")   # jump
    rbtn(d, W - 48, H - 62, 18, "v")    # sneak
    rbtn(d, W - 96, H - 150, 18, "F", ACCENT)


def finger(d, x, y):
    d.ellipse([x - 14, y - 14, x + 14, y + 14], fill=(255, 255, 255, 70), outline=WHITE, width=2)
    d.ellipse([x - 5, y - 5, x + 5, y + 5], fill=WHITE)


def touch():
    img, d = base()
    # joystick
    d.ellipse([28, H - 130, 128, H - 30], fill=BTN, outline=WHITE, width=2)
    d.ellipse([60, H - 98, 96, H - 62], fill=(255, 255, 255, 160))
    right_cluster(d)
    # tap a block where it is
    d.rectangle([250, 120, 290, 160], fill=(120, 85, 50), outline=(60, 40, 20), width=2)
    finger(d, 272, 142)
    img.save(out + "/aw_scheme_touch.png")


def crosshair():
    img, d = base()
    d.ellipse([28, H - 130, 128, H - 30], fill=BTN, outline=WHITE, width=2)
    d.ellipse([60, H - 98, 96, H - 62], fill=(255, 255, 255, 160))
    right_cluster(d)
    cx, cy = W // 2, H // 2 - 10
    d.line([(cx - 10, cy), (cx + 10, cy)], fill=WHITE, width=3)
    d.line([(cx, cy - 10), (cx, cy + 10)], fill=WHITE, width=3)
    rbtn(d, W - 150, H - 70, 20, "LMB")
    rbtn(d, W - 150, H - 120, 20, "RMB")
    finger(d, W - 150, H - 70)
    img.save(out + "/aw_scheme_crosshair.png")


def classic():
    img, d = base()
    c = (78, H - 78)
    s = 22
    for dx, dy, l in ((0, -1, "^"), (-1, 0, "<"), (1, 0, ">"), (0, 1, "v")):
        rbtn(d, c[0] + dx * (2 * s + 2), c[1] + dy * (2 * s + 2), s, l)
    rbtn(d, c[0], c[1], s - 4, "o")
    right_cluster(d)
    d.rectangle([250, 120, 290, 160], fill=(120, 85, 50), outline=(60, 40, 20), width=2)
    finger(d, 272, 142)
    img.save(out + "/aw_scheme_classic.png")


touch()
crosshair()
classic()
