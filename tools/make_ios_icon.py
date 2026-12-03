#!/usr/bin/env python3
"""Builds the iOS app icons from the same drawing as tools/make_app_icon.py.

iOS rounds the corners itself and shows transparency as black, so the icon is a full
square here. Run from the repo root: python3 tools/make_ios_icon.py
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "app_pojavlauncher", "src", "main", "res")
OUT = os.path.join(HERE, "..", "ios", "Natives")

src = open(os.path.join(HERE, "make_app_icon.py"), encoding="utf-8").read()
drawing = src.split("\nfull = Image.alpha_composite")[0]
sys.argv = ["make_app_icon.py", RES]
scope = {"__file__": os.path.join(HERE, "make_app_icon.py")}
exec(compile(drawing, "make_app_icon.py", "exec"), scope)
Image = scope["Image"]

full = Image.alpha_composite(scope["background"](1024), scope["foreground"](1024)).convert("RGB")
for name in ("AppIcon-Light",):
    folder = os.path.join(OUT, "Assets.xcassets", name + ".appiconset")
    full.save(os.path.join(folder, "1024x1024.png"))
    full.save(os.path.join(folder, "1024x1024-Transparent.png"))
    full.convert("L").convert("RGB").save(os.path.join(folder, "1024x1024-Monochrome-White.png"))
full.save(os.path.join(OUT, "Assets.xcassets", "AppIcon-Dark.appiconset", "AppIcon-Dark_1024x1024.png"))
for prefix in ("AppIcon", "AppIcon-Light", "AppIcon-Dark"):
    full.resize((120, 120), Image.LANCZOS).save(os.path.join(OUT, "resources", prefix + "60x60@2x.png"))
    full.resize((152, 152), Image.LANCZOS).save(os.path.join(OUT, "resources", prefix + "76x76@2x~ipad.png"))
print("iOS icons written")
