#!/usr/bin/env python3
"""Copies the Android AtlantWorld control layouts for the iOS launcher.

Both launchers draw "@id" buttons as pixel icons and "#text" buttons as text on a pixel tile
(Android: PixelButtonStyle, iOS: ios/Natives/atlantworld/AWPixelButton.m), so the layouts are
shared unchanged. Run from the repo root after tools/make_atlantworld_controls.py:
python3 tools/make_ios_controls.py
"""
import json
import os

SRC = "app_pojavlauncher/src/main/assets"
DST = "ios/Natives/resources/atlantworld/controlmap"
FILES = ["atlantworld.json", "atlantworld_classic.json"]

os.makedirs(DST, exist_ok=True)
for name in FILES:
    layout = json.load(open(os.path.join(SRC, name), encoding="utf-8"))
    json.dump(layout, open(os.path.join(DST, name), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("wrote", os.path.join(DST, name))
