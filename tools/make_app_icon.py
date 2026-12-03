"""Builds the AtlantWorld Mobile app icon.

Usage: python3 make_app_icon.py <res dir> [background picture] [preview.png]
Blurred dark background picture, the AtlantWorld logo with ATLANTWORLD text,
and an orange MOBILE plate in a pixel font drawn here. Writes the adaptive icon
layers (background + foreground) and legacy square/round icons for every density.
"""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageEnhance

RES = sys.argv[1]
BG = sys.argv[2] if len(sys.argv) > 2 else __file__.rsplit("/", 1)[0] + "/icon/background.jpg"
PREVIEW = sys.argv[3] if len(sys.argv) > 3 else None
LOGO = RES + "/drawable/aw_logo.png"
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
S = 1024

ORANGE, ORANGE_LIGHT, ORANGE_DARK = (249, 115, 22), (253, 186, 116), (154, 52, 18)

# 5x7 pixel letters
FONT = {
    "M": ["#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"],
    "O": [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
    "B": ["####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."],
    "I": ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "#####"],
    "L": ["#....", "#....", "#....", "#....", "#....", "#....", "#####"],
    "E": ["#####", "#....", "#....", "####.", "#....", "#....", "#####"],
}


def background(size):
    img = Image.open(BG).convert("RGB")
    w, h = img.size
    side = min(w, h)
    img = img.crop(((w - side) // 2, (h - side) // 2, (w + side) // 2, (h + side) // 2)).resize((size, size), Image.LANCZOS)
    img = img.filter(ImageFilter.GaussianBlur(size / 60))
    img = ImageEnhance.Brightness(img).enhance(0.8)
    shade = Image.radial_gradient("L").resize((size, size))
    black = Image.new("RGB", (size, size), (0, 0, 0))
    img = Image.composite(black, img, shade.point(lambda v: int(v * 0.4)))
    return img.convert("RGBA")


def pixel_text(d, text, x, y, cell, fill, shadow):
    for k, ch in enumerate(text):
        for r, row in enumerate(FONT[ch]):
            for c, on in enumerate(row):
                if on == "#":
                    px, py = x + (k * 6 + c) * cell, y + r * cell
                    d.rectangle([px + cell // 3, py + cell // 3, px + cell + cell // 3 - 1, py + cell + cell // 3 - 1], fill=shadow)
    for k, ch in enumerate(text):
        for r, row in enumerate(FONT[ch]):
            for c, on in enumerate(row):
                if on == "#":
                    px, py = x + (k * 6 + c) * cell, y + r * cell
                    d.rectangle([px, py, px + cell - 1, py + cell - 1], fill=fill)


def foreground(size, scale=1.0):
    """Logo, ATLANTWORLD and the MOBILE plate, centred; scale < 1 for the adaptive safe zone."""
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    k = size / 1024 * scale
    off = size * (1 - scale) / 2
    d = ImageDraw.Draw(layer)
    # logo with soft shadow
    logo_size = int(380 * k)
    logo = Image.open(LOGO).convert("RGBA").resize((logo_size, logo_size), Image.LANCZOS)
    lx, ly = int(off + (1024 * k - logo_size) / 2), int(off + 130 * k)
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    glow.paste((0, 0, 0, 200), (lx, ly + int(14 * k)), logo)
    layer = Image.alpha_composite(layer, glow.filter(ImageFilter.GaussianBlur(18 * k)))
    layer.alpha_composite(logo, (lx, ly))
    d = ImageDraw.Draw(layer)
    # ATLANTWORLD
    font = ImageFont.truetype(BOLD, max(8, int(92 * k)))
    text = "ATLANTWORLD"
    tw = d.textlength(text, font=font)
    tx, ty = off + (1024 * k - tw) / 2, off + 545 * k
    d.text((tx + 5 * k, ty + 6 * k), text, font=font, fill=(0, 0, 0, 170))
    d.text((tx, ty), text, font=font, fill=(255, 255, 255, 255))
    # MOBILE plate
    cell = max(1, int(17 * k))
    text_w = (6 * 6 - 1) * cell
    pw, ph = text_w + 10 * cell, 7 * cell + 6 * cell
    px, py = int(off + (1024 * k - pw) / 2), int(off + 700 * k)
    d.rectangle([px + cell, py + cell, px + pw + cell, py + ph + cell], fill=(0, 0, 0, 140))
    d.rectangle([px, py, px + pw, py + ph], fill=ORANGE_LIGHT + (255,))
    d.rectangle([px + cell, py + cell, px + pw - cell, py + ph - cell], fill=ORANGE + (255,))
    pixel_text(d, "MOBILE", px + 5 * cell, py + 3 * cell, cell, (255, 255, 255, 255), ORANGE_DARK + (255,))
    return layer


def rounded(img, radius_frac, circle=False):
    size = img.size[0]
    mask = Image.new("L", (size * 4, size * 4), 0)
    d = ImageDraw.Draw(mask)
    if circle:
        d.ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
    else:
        d.rounded_rectangle([0, 0, size * 4 - 1, size * 4 - 1], radius=int(size * 4 * radius_frac), fill=255)
    mask = mask.resize((size, size), Image.LANCZOS)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


full = Image.alpha_composite(background(S), foreground(S))
if PREVIEW:
    full.save(PREVIEW)
DENS = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
bg_big = background(432)
fg_big = foreground(432, scale=0.72)  # inside the adaptive icon safe zone
for name, f in DENS.items():
    legacy = int(48 * f)
    adaptive = int(108 * f)
    folder = "%s/mipmap-%s/" % (RES, name)
    small = full.resize((legacy, legacy), Image.LANCZOS)
    rounded(small, 0.18).save(folder + "ic_launcher.webp", lossless=True)
    rounded(small, 0, circle=True).save(folder + "ic_launcher_round.webp", lossless=True)
    fg_big.resize((adaptive, adaptive), Image.LANCZOS).save(folder + "ic_launcher_foreground.webp", lossless=True)
    bg_big.resize((adaptive, adaptive), Image.LANCZOS).save(folder + "ic_launcher_background.webp", lossless=True)
