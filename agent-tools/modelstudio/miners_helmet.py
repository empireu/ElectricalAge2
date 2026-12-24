"""Textures of the miner's helmet and calcium carbide: the items, and the armor layer that is drawn on the player.

python agent-tools/modelstudio/miners_helmet.py
"""

import json

import numpy as np
from PIL import Image

import exoskeleton
from exoskeleton import paint, save
from render import ASSETS

exoskeleton.COLORS.update({
    "Y": (206, 160, 30), "L": (240, 204, 92), "Z": (150, 112, 20), "B": (171, 132, 62), "A": (214, 180, 104),
    "S": (176, 174, 176), "P": (236, 238, 238), "F": (255, 226, 130), "O": (255, 170, 60), "K": (38, 39, 41),
    "M": (92, 94, 95), "1": (74, 76, 80), "2": (104, 106, 110), "3": (136, 138, 142), "4": (178, 180, 184),
})

HELMET_ICON = [
    "................",
    "................",
    "......LLLL......",
    "....LLYYYYYZ....",
    "...LLYYYYYYYZ...",
    "..LLYYASSAYYYZ..",
    "..LYYASPPSAYYZ..",
    ".LYYYSPFFPSYYYZ.",
    ".LYYYSPFOPSYYYZ.",
    ".LYYYASPPSAYYYZ.",
    ".YYYYYASSAYYYYZ.",
    "ZZYYYYBAABYYYYZZ",
    "KZZZZZBBBBZZZZZK",
    ".KKKKKBBBBKKKKK.",
    "......KKKK......",
    "................",
]

CARBIDE_ICON = [
    "................",
    "................",
    "......333.......",
    ".....34432......",
    "....3443221.....",
    "....2332211.33..",
    "....122211.3432.",
    ".33..1111.34321.",
    "3432..33..23211.",
    "34321344321211..",
    "2321134332211...",
    "12112233221113..",
    ".111.1222111432.",
    "......111..2321.",
    "............11..",
    "................",
]

TOP = ["ZYYYYYYZ", "YLLLYYYY", "YLYYYYYY", "YLYYYYYY", "YYYYYYYY", "YYYYYYYY", "YYYYYYYY", "ZYYYYYYZ"]

FRONT = [
    "YLASSAYY",
    "YYSFFSYY",
    "YYASSAYY",
    "ZZZBBZZZ",
    "........",
    "........",
    "........",
    "........",
]

SIDE = [
    "YYLLYYYY",
    "YYYYYYYY",
    "YYYYYYYY",
    "ZZZZZZZZ",
    "K......K",
    "........",
    "........",
    "........",
]

BACK = [
    "YYYYYYYY",
    "YYYYYYYY",
    "YYYYYYYY",
    "ZZZZZZZZ",
    "KK....KK",
    "........",
    "........",
    "........",
]


def main():
    random = np.random.default_rng(31)

    for name, rows in (("miners_helmet", HELMET_ICON), ("calcium_carbide", CARBIDE_ICON)):
        icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        paint(icon, rows, 0, 0, random.uniform(0.94, 1.05, (16, 16)))
        save(icon, f"item/{name}.png")

        path = ASSETS / f"eln2/models/item/{name}.json"
        model = {"parent": "item/generated", "textures": {"layer0": f"eln2:item/{name}"}}
        path.write_text(json.dumps(model, indent=4) + "\n", encoding="utf-8", newline="\n")
        print(path)

    noise = random.uniform(0.94, 1.05, (32, 64))
    layer = Image.new("RGBA", (64, 32), (0, 0, 0, 0))

    for rows, left, top in ((TOP, 8, 0), (SIDE, 0, 8), (FRONT, 8, 8), (SIDE, 16, 8), (BACK, 24, 8)):
        paint(layer, rows, left, top, noise)

    save(layer, "models/armor/miners_helmet_layer_1.png")


if __name__ == "__main__":
    main()
