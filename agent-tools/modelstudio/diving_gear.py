"""Textures of the diving helmet and the oxygen tank: the items, and the armor layers that are drawn on the player.

python agent-tools/modelstudio/diving_gear.py
"""

import json

import numpy as np
from PIL import Image

from exoskeleton import paint, save
from render import ASSETS
import exoskeleton

exoskeleton.COLORS.update({
    "C": (184, 100, 60), "L": (222, 144, 98), "D": (128, 66, 40), "B": (171, 132, 62), "A": (206, 170, 92),
    "G": (112, 168, 178), "W": (178, 220, 224), "Y": (214, 172, 38), "Z": (160, 122, 24), "S": (150, 150, 152),
    "P": (196, 200, 201), "R": (142, 40, 34), "K": (38, 39, 41), "M": (92, 94, 95),
})

HELMET_ICON = [
    "................",
    ".....DCCCCD.....",
    "....CLLCCCCD....",
    "...CLCCCCCCCD...",
    "..DCCABBBBACCD..",
    "..CCABWWGGBACC..",
    ".BCCBWWGGGGBCCB.",
    ".BLCBWGGGGGBCDB.",
    ".BCCBGGGGGWBCDB.",
    "..CCABGGGWBACD..",
    "..DCCABBBBACCD..",
    "...DCCCCCCCCD...",
    "..ABBBBBBBBBBA..",
    "..BKBBKBBKBBKB..",
    "..DDDDDDDDDDDD..",
    "................",
]

TANK_ICON = [
    "................",
    ".....KBBBBK.....",
    "....KRBKKBRK....",
    "....MSM..MSM....",
    "...YYYYKKYYYY...",
    "..ZYYYYZZYYYYZ..",
    "..ZYPYYZZYPYYZ..",
    "..KKKKKKKKKKKK..",
    "..ZYPYYZZYPYYZ..",
    "..ZYPYYZZYPYYZ..",
    "..ZYYYYZZYYYYZ..",
    "..KKKKKKKKKKKK..",
    "..ZYYYYZZYYYYZ..",
    "..ZZYYZZZZYYZZ..",
    "...KKKK..KKKK...",
    "................",
]

HELMET_TOP = ["DCCCCCCD", "CCLLLCCC", "CLLCCCCC", "CLCBBCCC", "CCCBBCCC", "CCCCCCCC", "CCCCCCCC", "DCCCCCCD"]
HELMET_BOTTOM = ["BBBBBBBB"] + ["B......B"] * 6 + ["BBBBBBBB"]

HELMET_FRONT = [
    "DCLLCCCD",
    "CABBBBAC",
    "CB....BC",
    "CB....BC",
    "CB....BC",
    "CABBBBAC",
    "CCCCCCCC",
    "BABBBBAB",
]

HELMET_SIDE = [
    "DCLLCCCD",
    "CCCCCCCC",
    "CCABBACC",
    "CCBWGBCC",
    "CCBGGBCC",
    "CCABBACC",
    "CCCCCCCC",
    "BABBBBAB",
]

HELMET_BACK = [
    "DCCCCCCD",
    "CCCCCCCC",
    "CCCCCCCC",
    "CCCMMCCC",
    "CCMKKMCC",
    "CCCMMCCC",
    "CCCCCCCC",
    "BABBBBAB",
]

BODY_FRONT = [
    ".K....K.",
    ".K....K.",
    ".K....K.",
    ".M....M.",
    ".K....K.",
    ".K....K.",
    ".KK..KK.",
    "..K..K..",
    "KKKSSKKK",
    "KKKSSKKK",
    "........",
    "........",
]

BODY_SIDE = ["....", "....", "....", "....", "....", "....", "....", "....", "KKKK", "KKKK", "....", "...."]

BODY_BACK = [
    ".SBKKBS.",
    "YYYRRYYY",
    "ZPYYZPYY",
    "ZPYYZPYY",
    "KKKKKKKK",
    "ZPYYZPYY",
    "ZYYYZYYY",
    "ZYYYZYYY",
    "KKKKKKKK",
    "ZYYYZYYY",
    "ZZYYZZYY",
    ".KK..KK.",
]

BODY_TOP = [".K....K.", ".K....K.", ".K....K.", ".K....K."]


def main():
    random = np.random.default_rng(23)

    for name, rows in (("diving_helmet", HELMET_ICON), ("oxygen_tank", TANK_ICON)):
        icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        paint(icon, rows, 0, 0, random.uniform(0.95, 1.05, (16, 16)))
        save(icon, f"item/{name}.png")

        path = ASSETS / f"eln2/models/item/{name}.json"
        model = {"parent": "item/generated", "textures": {"layer0": f"eln2:item/{name}"}}
        path.write_text(json.dumps(model, indent=4) + "\n", encoding="utf-8", newline="\n")
        print(path)

    noise = random.uniform(0.93, 1.06, (32, 64))
    helmet = Image.new("RGBA", (64, 32), (0, 0, 0, 0))

    for rows, left, top in (
        (HELMET_TOP, 8, 0), (HELMET_BOTTOM, 16, 0), (HELMET_SIDE, 0, 8), (HELMET_FRONT, 8, 8), (HELMET_SIDE, 16, 8),
        (HELMET_BACK, 24, 8)
    ):
        paint(helmet, rows, left, top, noise)

    save(helmet, "models/armor/diving_helmet_layer_1.png")

    tank = Image.new("RGBA", (64, 32), (0, 0, 0, 0))

    for rows, left, top in (
        (BODY_TOP, 20, 16), (BODY_SIDE, 16, 20), (BODY_FRONT, 20, 20), (BODY_SIDE, 28, 20), (BODY_BACK, 32, 20)
    ):
        paint(tank, rows, left, top, noise)

    save(tank, "models/armor/oxygen_tank_layer_1.png")


if __name__ == "__main__":
    main()
