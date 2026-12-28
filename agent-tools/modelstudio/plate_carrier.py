"""Textures of the plate carrier: the item, and the armor layers with empty and with filled pockets.

python agent-tools/modelstudio/plate_carrier.py
"""

import json

import numpy as np
from PIL import Image

import exoskeleton
from exoskeleton import paint, save
from render import ASSETS

exoskeleton.COLORS.update({
    "O": (92, 98, 66), "L": (120, 126, 88), "D": (64, 69, 46), "W": (40, 43, 30), "T": (152, 140, 104),
    "K": (32, 33, 32), "S": (150, 152, 154), "P": (74, 78, 88), "H": (104, 110, 122),
})

ICON = [
    "................",
    "...WLO....OLW...",
    "...WLO....OLW...",
    "..WLOOW..WLOOW..",
    "..WLODWWWWLODW..",
    "..WLOOLLLLOODW..",
    ".WTWLOOOOOODWTW.",
    ".WTWLTTTTTTDWTW.",
    ".WTWLOOOOOODWTW.",
    ".WTWLTTTTTTDWTW.",
    ".WTWLOOOOOODWTW.",
    "..WWWWWWWWWWWW..",
    "..WLOWLOOWLODW..",
    "..WODWODDWODDW..",
    "..WWWWWWWWWWWW..",
    "................",
]

FRONT_EMPTY = [
    ".OL..LO.",
    ".OO..OO.",
    "DOOOOOOD",
    "DOLLLLOD",
    "DOOOOOOD",
    "DTTTTTTD",
    "DOOOOOOD",
    "DWWWWWWD",
    "WLOWWLOW",
    "WODWWODW",
    "........",
    "........",
]

FRONT_FILLED = [
    ".OL..LO.",
    ".OO..OO.",
    "DHHHHHPD",
    "DLLLLLOD",
    "DLOOOOOD",
    "DTTTTTTD",
    "DLOOOOOD",
    "DWWWWWWD",
    "WLOWWLOW",
    "WODWWODW",
    "........",
    "........",
]

BACK_EMPTY = [
    ".OO..OO.",
    ".OOSSOO.",
    "DOOOOOOD",
    "DOLLLLOD",
    "DOOOOOOD",
    "DTTTTTTD",
    "DOOOOOOD",
    "DTTTTTTD",
    "DOOOOOOD",
    "WWWWWWWW",
    "........",
    "........",
]

BACK_FILLED = [
    ".OO..OO.",
    ".OOSSOO.",
    "DHHHHHPD",
    "DLLLLLOD",
    "DLOOOOOD",
    "DTTTTTTD",
    "DLOOOOOD",
    "DTTTTTTD",
    "DLOOOOOD",
    "WWWWWWWW",
    "........",
    "........",
]

SIDE = ["....", "....", "....", "....", "....", "TWWT", "KTTK", "TWWT", "KKKK", "....", "....", "...."]

TOP = [".OL..LO.", ".OO..OO.", ".OO..OO.", ".OD..DO."]


def main():
    random = np.random.default_rng(41)
    icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    paint(icon, ICON, 0, 0, random.uniform(0.95, 1.05, (16, 16)))
    save(icon, "item/plate_carrier.png")

    path = ASSETS / "eln2/models/item/plate_carrier.json"
    model = {"parent": "item/generated", "textures": {"layer0": "eln2:item/plate_carrier"}}
    path.write_text(json.dumps(model, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)

    noise = random.uniform(0.92, 1.07, (32, 64))

    for name, fronts, backs in (
        ("plate_carrier", FRONT_EMPTY, BACK_EMPTY),
        ("plate_carrier_front", FRONT_FILLED, BACK_EMPTY),
        ("plate_carrier_back", FRONT_EMPTY, BACK_FILLED),
        ("plate_carrier_both", FRONT_FILLED, BACK_FILLED),
    ):
        layer = Image.new("RGBA", (64, 32), (0, 0, 0, 0))

        for rows, left, top in ((TOP, 20, 16), (SIDE, 16, 20), (fronts, 20, 20), (SIDE, 28, 20), (backs, 32, 20)):
            paint(layer, rows, left, top, noise)

        save(layer, f"models/armor/{name}_layer_1.png")


if __name__ == "__main__":
    main()
