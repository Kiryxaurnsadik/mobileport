#!/usr/bin/env python3
"""Converts the Android AtlantWorld control layouts for the iOS launcher.

Android draws "@id" buttons as pixel icons (PixelButtonStyle) and "#text" buttons as text.
The iOS launcher shows the name as plain text, so icons become short labels here.
Run from the repo root: python3 tools/make_ios_controls.py
"""
import json
import os

SRC = "app_pojavlauncher/src/main/assets"
DST = "ios/Natives/resources/atlantworld/controlmap"
FILES = {"atlantworld.json": "atlantworld.json", "atlantworld_classic.json": "atlantworld_classic.json"}

LABELS = {
    "@sneak": "Присед", "@sprint": "Бег", "@attack": "⚔", "@jump": "⬆", "@vehicle": "F",
    "@use": "ПКМ", "@player": "Игрок", "@emote": "Эмоции", "@chat": "Чат", "@pause": "II",
    "@mic": "Микр.", "@mute": "Звук", "@inventory": "•••", "@keyboard": "⌨",
    "@up": "▲", "@left": "◀", "@right": "▶", "@down": "▼", "@center": "●",
}


def label(name):
    if name.startswith("@"):
        return LABELS.get(name, name[1:])
    if name.startswith("#"):
        return name[1:]
    return name


def convert(button):
    button["name"] = label(button.get("name", ""))
    # Transparent buttons were drawn by the pixel style; give them a dark backing on iOS.
    if button.get("bgColor", 0) == 0:
        button["bgColor"] = -1442840576  # 0xAA000000
    return button


os.makedirs(DST, exist_ok=True)
for src, dst in FILES.items():
    layout = json.load(open(os.path.join(SRC, src), encoding="utf-8"))
    layout["mControlDataList"] = [convert(b) for b in layout.get("mControlDataList", [])]
    for drawer in layout.get("mDrawerDataList", []):
        convert(drawer["properties"])
        drawer["buttonProperties"] = [convert(b) for b in drawer.get("buttonProperties", [])]
    json.dump(layout, open(os.path.join(DST, dst), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("wrote", os.path.join(DST, dst))
