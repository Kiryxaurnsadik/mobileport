"""Builds assets/atlantworld.json, a Bedrock-style touch layout for AtlantWorld.

Usage: python3 make_atlantworld_controls.py default.json atlantworld.json atlantworld_tc.json atlantworld_classic.json

atlantworld_tc.json is the slim variant used together with the TouchController
mod, which draws the Bedrock movement controls itself. It keeps only the
AtlantWorld keys and the command buttons.

Bedrock placement: joystick bottom-left, jump/sneak/sprint bottom-right,
emote/chat/pause at the top centre, inventory next to the hotbar, tap the screen
to look around, use and attack. Buttons carry Bedrock-like icons (▲ jump, ▼ sneak,
» sprint, ⚔ attack (LMB), 🎯 use/aim (RMB), ☺ emotes, 💬 chat, ❚❚ pause, 👤 player menu, 🎙 voice, 🔇 mute).
Everything stays editable in the controls editor.

Keys follow the official AtlantWorld options.txt: F = swap hand (starts vehicles
and other server actions), G = quick actions, B = emote wheel, V = voice chat,
M = mute microphone, Shift + right click = player interaction menu.
"""
import copy
import json
import sys

src, dst, dst_tc, dst_classic = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
stock = json.load(open(src, encoding="utf-8"))

DARK = 0x66000000            # translucent black like Bedrock
ACCENT = 0xCCF97316 - (1 << 32)  # AtlantWorld orange
WHITE = -1

# GLFW key codes and launcher specials
K = {"W": 87, "A": 65, "S": 83, "D": 68, "SPACE": 32, "F": 70, "G": 71, "B": 66, "V": 86, "M": 77, "T": 84, "E": 69, "Q": 81,
     "L": 76, "TAB": 258, "ESC": 256, "LSHIFT": 340, "LCTRL": 341, "F3": 292, "F5": 294,
     "F1": 290, "SLASH": 47, "KEYBOARD": -1, "RMB": -4, "LMB": -3, "MOUSE": -5}


def s(v):
    return "(px(%s) / 100.0 * ${preferred_scale})" % v


def btn(name, keys, x, y, w=56, h=56, toggle=False, accent=False, game=True, menu=False, radius=30, command=None):
    d = {
        "bgColor": ACCENT if accent else 0,
        "cornerRadius": radius,
        "displayInGame": game,
        "displayInMenu": menu,
        "dynamicX": x,
        "dynamicY": y,
        "height": h,
        "width": w,
        "isSwipeable": False,
        "isToggle": toggle,
        "keycodes": (keys + [0, 0, 0, 0])[:4],
        "name": name,
        "opacity": 1,
        "passThruEnabled": False,
        "strokeColor": WHITE,
        "strokeWidth": 0,
    }
    if command:
        d["command"] = command
    return d


R = "${screen_width} - ${margin}"
B = "${screen_height} - ${margin}"
controls = [
    # Right cluster: jump above sneak, sprint to the left, like Bedrock
    btn("@jump", [K["SPACE"]], R + " - ${width} * 1.5", B + " - ${height} * 2.1", w=64, h=64, radius=100),
    btn("@sneak", [K["LSHIFT"]], R + " - ${width} * 1.5", B + " - ${height}", w=64, h=56, toggle=True, radius=100),
    btn("@sprint", [K["LCTRL"]], R + " - ${width} * 2.6", B + " - ${height} * 1.7", w=60, h=60, toggle=True, radius=100),
    # AtlantWorld actions above the cluster
    btn("@vehicle", [K["F"]], R + " - ${width} * 1.6", B + " - ${height} * 3.2", w=64, h=64, accent=True, radius=100),
    btn("@player", [K["LSHIFT"], K["RMB"]], R + " - ${width} * 2.6", B + " - ${height} * 3.0", w=64, h=56, radius=40),
    # Weapon buttons left of the cluster, like Bedrock's split controls: attack (LMB) and use/aim (RMB).
    # Both hold while pressed, so bows, crossbows, shields and eating work.
    btn("@attack", [K["LMB"]], R + " - ${width} * 4.0", B + " - ${height} * 1.6", w=60, h=60, radius=100),
    btn("@use", [K["RMB"]], R + " - ${width} * 4.0", B + " - ${height} * 2.9", w=60, h=60, radius=100),
    # Top centre: emote, chat, pause
    btn("@emote", [K["B"]], "${screen_width} / 2 - ${width} * 1.6", "${margin}", w=52, h=40, radius=20),
    btn("@chat", [K["T"]], "${screen_width} / 2 - ${width} * 0.5", "${margin}", w=52, h=40, radius=20),
    btn("@pause", [K["ESC"]], "${screen_width} / 2 + ${width} * 0.6", "${margin}", w=52, h=40, radius=20),
    # Inventory "..." next to the hotbar
    btn("@inventory", [K["E"]], "${screen_width} / 2 + " + s(200), B + " - ${height}", w=44, h=40, radius=20),
    # Voice chat quick access on the right edge
    btn("@mic", [K["V"]], R + " - ${width}", "${margin} * 2 + " + s(44), w=56, h=40, radius=20),
    btn("@mute", [K["M"]], R + " - ${width}", "${margin} * 3 + " + s(88), w=56, h=40, toggle=False, radius=20),
    # Menus (inventory, chests): close, shift-click, keyboard
    btn("#Закрыть", [K["ESC"]], R + " - ${width}", "${margin}", w=96, h=40, game=False, menu=True, radius=20),
    btn("#Shift", [K["LSHIFT"]], "${margin}", B + " - ${height}", w=64, h=48, toggle=True, game=False, menu=True, radius=20),
    btn("@keyboard", [K["KEYBOARD"]], "${margin} * 2 + " + s(64), B + " - ${height}", w=64, h=48, game=False, menu=True, radius=20),
]


def drawer(name, x, y, items, accent=False):
    props = btn(name, [0], x, y, w=80, h=40, accent=accent, menu=True, radius=20)
    buttons = []
    for label, keys, command in items:
        b = btn("#" + label, keys, "0", "0", w=80, h=40, menu=True, radius=20, command=command)
        buttons.append(b)
    return {"orientation": "DOWN", "properties": props, "buttonProperties": buttons}


drawers = [
    drawer("#Ещё", "${margin}", "${margin}", [
        ("G", [K["G"]], None),
        ("Вид F5", [K["F5"]], None),
        ("Игроки", [K["TAB"]], None),
        ("Выбросить", [K["Q"]], None),
        ("Клав.", [K["KEYBOARD"]], None),
        ("Мышь", [K["MOUSE"]], None),
        ("F3", [K["F3"]], None),
        ("HUD F1", [K["F1"]], None),
        ("Ачивки L", [K["L"]], None),
    ]),
    drawer("#Команды", "${margin} * 2 + " + s(80), "${margin}", [
        ("/sit", [0], "/sit"),
        ("/lay", [0], "/lay"),
    ], accent=True),
]

joystick = copy.deepcopy(stock["mJoystickDataList"][0])
joystick.update({
    "name": "joystick",
    "forwardLock": True,  # push past the ring to sprint, like Bedrock
    "dynamicX": "${margin} * 2",
    "dynamicY": "${screen_height} - ${height} - ${margin} * 2",
    "width": 170,
    "height": 170,
    # Same palette as the pixel buttons (PixelButtonStyle)
    "bgColor": 0x8CA7ADB5 - (1 << 32),
    "strokeColor": 0xE6262A30 - (1 << 32),
    "strokeWidth": 3,
})

layout = {
    "scaledAt": stock.get("scaledAt", 100),
    "version": stock["version"],
    "mControlDataList": controls,
    "mDrawerDataList": drawers,
    "mJoystickDataList": [joystick],
}
json.dump(layout, open(dst, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("buttons:", len(controls), "drawers:", len(drawers))

TC_KEEP = {"@vehicle", "@player", "@attack", "@use", "@mic", "@mute", "@emote", "#Закрыть", "#Shift", "@keyboard"}
slim = dict(layout)
slim["mControlDataList"] = [c for c in controls if c["name"] in TC_KEEP]
slim["mJoystickDataList"] = []
json.dump(slim, open(dst_tc, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("touchcontroller variant buttons:", len(slim["mControlDataList"]))

# Classic scheme: a D-pad with jump in the middle instead of the joystick, the rest stays.
P = 56          # pad button size
GAP = 4
LX = "${margin} * 2"
TY = "${screen_height} - ${margin} * 2 - " + s(3 * P + 2 * GAP)


def pad(label, key, col, row):
    b = btn(label, [key], LX + " + " + s(col * (P + GAP)), TY + " + " + s(row * (P + GAP)), w=P, h=P, radius=20)
    b["isSwipeable"] = True  # slide a finger between arrows like Bedrock
    return b


classic = dict(layout)
classic["mControlDataList"] = [
    pad("@up", K["W"], 1, 0), pad("@left", K["A"], 0, 1), pad("@right", K["D"], 2, 1), pad("@down", K["S"], 1, 2),
    pad("@center", K["SPACE"], 1, 1),
] + [c for c in controls if c["name"] != "@jump"]
classic["mJoystickDataList"] = []
json.dump(classic, open(dst_classic, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("classic variant buttons:", len(classic["mControlDataList"]))
