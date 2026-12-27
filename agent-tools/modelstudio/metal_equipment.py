"""Textures of the metal tools and armor: the items, and the two armor layers that are drawn on the player.

A new metal needs one line in METALS and one call of metalEquipment in Eln2Tools.

python agent-tools/modelstudio/metal_equipment.py
"""

import numpy as np
from PIL import Image

from exoskeleton import save
from pixel_icons import parse, pixels

# Outline, dark, middle, light and highlight:
METALS = {
    "bronze": ("462409", "8c5124", "bd7b3b", "d99c57", "f8d394"),
    "steel": ("1c212a", "48525f", "6f7b8d", "97a4b6", "d3deea"),
}

WOOD = {"w": "3d2814", "b": "8b6237"}

HANDLE = [
    "........wbw.....",
    ".......wbw......",
    "......wbw.......",
    ".....wbw........",
    "....wbw.........",
    "...wbw..........",
    "..wbw...........",
    ".wbw............",
    "wbw.............",
    "ww..............",
]

EMPTY = "................"

ICONS = {
    "sword": [
        ".............kkk",
        "............kHLk",
        "...........kHLMk",
        "..........kHLMk.",
        ".........kHLMk..",
        "........kHLMk...",
        ".......kHLMk....",
        "..kk..kHLMk.....",
        "..kDkkHLMk......",
        "...kDkLMk.......",
        "...kMDkk........",
        "....kMDk........",
        "...wbkMDk.......",
        "..wbw.kkDk......",
        ".wbw....kk......",
        "www.............",
    ],
    "pickaxe": [
        ".....kkkkk......",
        "....kHLLLLkk.wk.",
        ".....kkkkMLLkbwk",
        ".........kkMLLwk",
        "..........wkMLLk",
        ".........wbwkMLk",
        "........wbw.kMLk",
        ".......wbw..kMLk",
        "......wbw...kMLk",
        ".....wbw....kDMk",
        "....wbw......kDk",
        "...wbw........k.",
    ] + HANDLE[6:],
    "axe": [
        EMPTY,
        ".......kkk......",
        ".....kkHLLk.k...",
        "....kHLLLMMkbwk.",
        "....kHLLLMMbwk..",
        "....kHLLMMbwMk..",
        "....kHLLkbwMMk..",
        "....kLMwbwkMDk..",
        ".....kwbw..kkk..",
    ] + HANDLE[3:],
    "shovel": [
        "............kkk.",
        "..........kkHLLk",
        ".........kHLLLMk",
        "........kHLLLMMk",
        "........kLLLMMk.",
        "........kLLMMDk.",
        ".........kMMDk..",
        ".......wbwkkk...",
    ] + HANDLE[2:],
    "hoe": [
        "......kkkkkk....",
        ".....kHLLLLMkwk.",
        ".....kMkkkLMMbwk",
        "......k....kbwk.",
        "..........wbw...",
        ".........wbw....",
    ] + HANDLE,
    "helmet": [EMPTY] * 3 + [
        "....kkkkkkkk....",
        "...kHLLLLLLMk...",
        "..kHLLLLLLLMMk..",
        "..kLLLLLLLLMMk..",
        "..kLLMMMMMMMDk..",
        "..kDDDDDDDDDDk..",
        "..kLMkkkkkkMDk..",
        "..kLMk....kMDk..",
        "..kLMk....kMDk..",
        "..kkkk....kkkk..",
    ] + [EMPTY] * 3,
    "chestplate": [
        EMPTY,
        ".kkkk......kkkk.",
        "kHLLMk....kLLMDk",
        "kHLLLMkkkkMLLMDk",
        "kLLMLLLLLLLLMMDk",
        "kkkkHLLLLLLMkkkk",
        "...kHLLLLLLMk...",
        "...kLLLLLLMMk...",
        "...kMDDDDDDMk...",
        "...kLLLLLLMMk...",
        "...kLLLLLMMMk...",
        "...kMDDDDDDDk...",
        "...kLLLLLMMDk...",
        "...kLLLMMMDDk...",
        "....kkkkkkkk....",
        EMPTY,
    ],
    "leggings": [
        EMPTY,
        "...kkkkkkkkkk...",
        "...kHLLLLLLMk...",
        "...kDDDLLDDDk...",
        "...kHLLLLLLMk...",
        "...kLLLMMLMMk...",
        "...kLLMkkLMMk...",
        "...kLLMkkLMDk...",
        "...kLLMkkLMDk...",
        "...kDDDkkDDDk...",
        "...kHLMkkHLMk...",
        "...kLLMkkLMDk...",
        "...kLLMkkLMDk...",
        "...kLMMkkMMDk...",
        "...kkkkkkkkkk...",
        EMPTY,
    ],
    "boots": [EMPTY] * 3 + [
        ".kkkkk....kkkkk.",
        ".kHLMk....kHLMk.",
        ".kDDDk....kDDDk.",
        ".kHLMk....kHLMk.",
        ".kLLMk....kLLMk.",
        ".kLLMk....kLLMk.",
        "kkLLMk....kLLMkk",
        "kHLLMk....kLLLMk",
        "kLLMMk....kLLMMk",
        "kDDDDk....kDDDDk",
        "kkkkkk....kkkkkk",
    ] + [EMPTY] * 2,
}


class Layer:
    def __init__(self, ramp):
        self.image = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
        self.ramp = [parse(color) for color in ramp]
        self.noise = np.random.default_rng(5).uniform(0.975, 1.025, (32, 64))

    def put(self, x, y, level):
        """A level between two colors of the ramp mixes them."""
        shade = self.noise[y, x]
        darker = self.ramp[int(level)]
        lighter = self.ramp[min(int(level) + 1, len(self.ramp) - 1)]
        mix = level - int(level)

        color = tuple(int(min(255, (a + (b - a) * mix) * shade)) for a, b in zip(darker[:3], lighter[:3]))
        self.image.putpixel((x, y), color + (255,))

    def plate(self, left, top, width, height, seams=(), rivets=()):
        """The seams are rows of dark metal, and the row below them catches the light."""
        for y in range(height):
            for x in range(width):
                level = 3.0 - 0.5 * y / height

                if x == 0:
                    level += 0.2
                elif x == width - 1:
                    level -= 0.5

                if y in seams or y == height - 1:
                    level = 1.6
                elif y == 0 or y - 1 in seams:
                    level += 0.35

                if (x, y) in rivets:
                    level = 3.6

                self.put(left + x, top + y, level)

    def cut(self, left, top, width, height):
        self.image.paste((0, 0, 0, 0), (left, top, left + width, top + height))


def outer_layer(ramp):
    layer = Layer(ramp)

    layer.plate(8, 0, 8, 8)
    layer.plate(0, 8, 8, 7, seams=(3,), rivets=((1, 3), (6, 3)))
    layer.plate(16, 8, 8, 7, seams=(3,), rivets=((1, 3), (6, 3)))
    layer.plate(24, 8, 8, 8, seams=(3,), rivets=((1, 3), (6, 3)))
    layer.plate(8, 8, 8, 7, seams=(3,), rivets=((1, 3), (6, 3)))
    layer.cut(10, 12, 4, 3)

    layer.plate(20, 16, 8, 4)
    layer.plate(20, 20, 8, 12, seams=(4, 8), rivets=((1, 4), (6, 4), (1, 8), (6, 8)))
    layer.plate(32, 20, 8, 12, seams=(4, 8), rivets=((1, 4), (6, 4), (1, 8), (6, 8)))
    layer.plate(16, 20, 4, 12, seams=(8,))
    layer.plate(28, 20, 4, 12, seams=(8,))
    layer.cut(22, 20, 4, 1)

    layer.plate(44, 16, 4, 4)

    for left in (40, 44, 48, 52):
        layer.plate(left, 20, 4, 5, seams=(2,), rivets=((1, 2),))

    for left in (0, 4, 8, 12):
        layer.plate(left, 27, 4, 5, seams=(2,))

    layer.plate(8, 16, 4, 4)
    return layer.image


def inner_layer(ramp):
    layer = Layer(ramp)

    for left, width in ((16, 4), (20, 8), (28, 4), (32, 8)):
        layer.plate(left, 27, width, 5, seams=(2,))

    for left in (0, 4, 8, 12):
        layer.plate(left, 20, 4, 10, seams=(5,), rivets=((1, 5),))

    layer.plate(4, 16, 4, 4)
    return layer.image


def main():
    for metal, ramp in METALS.items():
        colors = dict(zip("kDMLH", ramp), **WOOD)

        for name, rows in ICONS.items():
            save(pixels(rows, **colors), f"item/{metal}_{name}.png")

        save(outer_layer(ramp), f"models/armor/{metal}_layer_1.png")
        save(inner_layer(ramp), f"models/armor/{metal}_layer_2.png")


if __name__ == "__main__":
    main()
