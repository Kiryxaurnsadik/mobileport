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


JAVA = __file__.rsplit("/", 1)[0] + "/../app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/atlantworld/PixelButtonStyle.java"


def load_icons():
    import re
    src = open(JAVA, encoding="utf-8").read()
    rows = lambda body: re.findall(r'"([.#]{12})"', body)
    icons = {}
    for name, body in re.findall(r'String\[\] (\w+) = \{(.*?)\};', src, re.S):
        icons[name] = rows(body)
    for name, body in re.findall(r'put\("(\w+)", new String\[\]\{(.*?)\}\);', src, re.S):
        icons[name] = rows(body)
    up = icons["up"]
    icons["down"] = up[::-1]
    icons["left"] = ["".join(r[y] for r in up) for y in range(12)]
    icons["right"] = [r[::-1] for r in icons["left"]]
    icons["jump"] = icons["sneak"][::-1]
    mute = [list(r) for r in icons["mic"]]
    for i in range(12):
        mute[i][i] = "#"
        if i + 1 < 12: mute[i][i + 1] = "."
        if i > 0: mute[i][i - 1] = "."
    icons["mute"] = ["".join(r) for r in mute]
    return icons


ICONS = load_icons()
OUTLINE, BODY, EDGE, GLYPH = (38, 42, 48, 230), (167, 173, 181, 170), (84, 90, 99, 200), (38, 42, 48, 240)
ACC_BODY, ACC_EDGE = (249, 115, 22, 220), (168, 74, 11, 220)


def rbtn(d, cx, cy, r, icon=None, accent=False):
    """Same pixel tile and icons as the in-game buttons (PixelButtonStyle)."""
    x0, y0, size = cx - r, cy - r, 2 * r
    u = max(1, round(size / 22))
    d.rectangle([x0 + u, y0, x0 + size - u - 1, y0 + size - 1], fill=OUTLINE)
    d.rectangle([x0, y0 + u, x0 + size - 1, y0 + size - u - 1], fill=OUTLINE)
    d.rectangle([x0 + u, y0 + u, x0 + size - u - 1, y0 + size - u - 1], fill=ACC_BODY if accent else BODY)
    d.rectangle([x0 + u, y0 + size - 3 * u, x0 + size - u - 1, y0 + size - u - 1], fill=ACC_EDGE if accent else EDGE)
    if icon in ICONS:
        g = max(1, (size - 5 * u) // 14)
        gx = cx - 6 * g
        gy = y0 + u + (size - 4 * u - 12 * g) // 2
        for y, row in enumerate(ICONS[icon]):
            for x, ch in enumerate(row):
                if ch == "#":
                    d.rectangle([gx + x * g, gy + y * g, gx + (x + 1) * g - 1, gy + (y + 1) * g - 1],
                                fill=(255, 255, 255, 255) if accent else GLYPH)


def right_cluster(d):
    rbtn(d, W - 48, H - 110, 22, "jump")
    rbtn(d, W - 48, H - 62, 20, "sneak")
    rbtn(d, W - 96, H - 150, 20, "vehicle", accent=True)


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
    rbtn(d, W - 150, H - 70, 22, "attack")
    rbtn(d, W - 150, H - 120, 22, "use")
    finger(d, W - 150, H - 70)
    img.save(out + "/aw_scheme_crosshair.png")


def classic():
    img, d = base()
    c = (78, H - 78)
    s = 22
    for dx, dy, l in ((0, -1, "up"), (-1, 0, "left"), (1, 0, "right"), (0, 1, "down")):
        rbtn(d, c[0] + dx * (2 * s + 2), c[1] + dy * (2 * s + 2), s, l)
    rbtn(d, c[0], c[1], s - 2, "center")
    right_cluster(d)
    d.rectangle([250, 120, 290, 160], fill=(120, 85, 50), outline=(60, 40, 20), width=2)
    finger(d, 272, 142)
    img.save(out + "/aw_scheme_classic.png")


touch()
crosshair()
classic()
