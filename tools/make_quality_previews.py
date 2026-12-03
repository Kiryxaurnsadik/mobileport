"""Draws the texture quality examples for the first-launch quality picker.

Usage: python3 make_quality_previews.py <res/drawable-nodpi dir>
Uses the launcher's own loading art (aw_load_2.jpg, drawn by tools/make_loading_art.py) as a
stand-in texture and shows how it looks shrunk 4x, 2x and as is, scaled back up without smoothing.
"""
import sys
from PIL import Image, ImageDraw, ImageFont

out = sys.argv[1]
src = Image.open(out + "/aw_load_2.jpg").convert("RGB")
w, h = src.size
crop = src.crop((w // 2 - 240, h // 2 - 135, w // 2 + 240, h // 2 + 135))
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
for name, factor, label in (("low", 8, "64 px"), ("medium", 4, "128 px"), ("high", 2, "256 px")):
    small = crop.resize((480 // factor, 270 // factor), Image.BOX)
    img = small.resize((480, 270), Image.NEAREST)
    d = ImageDraw.Draw(img, "RGBA")
    font = ImageFont.truetype(BOLD, 26)
    d.rounded_rectangle([10, 222, 24 + d.textlength(label, font=font), 260], radius=8, fill=(0, 0, 0, 170))
    d.text((17, 226), label, font=font, fill=(249, 115, 22))
    img.save(out + "/aw_quality_%s.png" % name)
