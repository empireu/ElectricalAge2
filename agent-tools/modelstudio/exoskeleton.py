"""Textures of the exoskeleton: the item, and the armor layer that is drawn on the legs and the waist of the player.

python agent-tools/modelstudio/exoskeleton.py
"""

import json

import numpy as np
from PIL import Image

from render import ASSETS

COLORS = {
    "k": (38, 39, 41), "d": (58, 59, 60), "i": (92, 94, 95), "s": (150, 150, 152), "p": (196, 200, 201),
    "o": (214, 108, 24), "h": (240, 150, 60), "r": (142, 40, 34), "g": (90, 210, 110), "y": (206, 160, 30),
}

ICON = [
    "................",
    "...dddddddddd...",
    "..disssyysssid..",
    "..diiiiyyiiiid..",
    "..kookkkkkkook..",
    "..ohpo....ohpo..",
    "..kook....kook..",
    "...sk......sk...",
    "...sddd..dddsk..",
    "...sk......sk...",
    "..kook....kook..",
    "...oh......oh...",
    "...sk......sk...",
    "...sddd..dddsk..",
    "..dssk....dssk..",
    "..kkkk....kkkk..",
]

# Sides of one leg, 4 wide and 12 high. The other leg is mirrored by the game.
LEG_OUTSIDE = [
    ".oo.",
    "ohpo",
    ".oo.",
    ".sk.",
    "dskd",
    ".sk.",
    ".oo.",
    "ohpo",
    ".oo.",
    ".sk.",
    "dskd",
    "ssss",
]

LEG_FRONT = [
    "....",
    "....",
    "....",
    "....",
    "dddd",
    "....",
    "....",
    "iiii",
    "....",
    "....",
    "dddd",
    "ssss",
]

LEG_BACK = [
    "....",
    "....",
    "....",
    "....",
    "dkkd",
    "....",
    "....",
    "....",
    "....",
    "....",
    "dkkd",
    "ssss",
]

LEG_INSIDE = [
    "....",
    "....",
    "....",
    "....",
    "kkkk",
    "....",
    "....",
    "....",
    "....",
    "....",
    "kkkk",
    "ssss",
]

# The waist is the lower part of the body, 8 wide in front and behind, 4 wide at the sides.
WAIST_FRONT = [
    "dddddddd",
    "iisyysii",
    "kkkyykkk",
]

WAIST_SIDE = [
    "dddd",
    "isii",
    "kook",
]

WAIST_BACK = [
    ".iiiiii.",
    ".isssri.",
    ".isssgi.",
    ".iddddi.",
    "ddiiiidd",
    "iisssiii",
    "kkkkkkkk",
]


def paint(image, rows, left, top, noise):
    for y, row in enumerate(rows):
        for x, letter in enumerate(row):
            if letter != ".":
                shade = noise[top + y, left + x]
                color = tuple(int(min(255, part * shade)) for part in COLORS[letter])
                image.putpixel((left + x, top + y), color + (255,))


def save(image, name):
    path = ASSETS / "eln2/textures" / name
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)
    print(path)


def main():
    random = np.random.default_rng(11)
    icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    paint(icon, ICON, 0, 0, random.uniform(0.94, 1.06, (16, 16)))
    save(icon, "item/exoskeleton.png")

    layer = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    noise = random.uniform(0.92, 1.06, (32, 64))

    for rows, left in ((LEG_OUTSIDE, 0), (LEG_FRONT, 4), (LEG_INSIDE, 8), (LEG_BACK, 12)):
        paint(layer, rows, left, 20, noise)

    for rows, left in ((WAIST_SIDE, 16), (WAIST_FRONT, 20), (WAIST_SIDE, 28), (WAIST_BACK, 32)):
        paint(layer, rows, left, 32 - len(rows), noise)

    save(layer, "models/armor/exoskeleton_layer_2.png")

    path = ASSETS / "eln2/models/item/exoskeleton.json"
    model = {"parent": "item/generated", "textures": {"layer0": "eln2:item/exoskeleton"}}
    path.write_text(json.dumps(model, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


if __name__ == "__main__":
    main()
