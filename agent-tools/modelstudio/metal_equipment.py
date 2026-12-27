"""Textures of the metal tools and armor: the items, and the two armor layers that are drawn on the player.

All metals share the gray base textures of the items, which the game tints. The wooden handle is a layer of its own.
Only the armor layers are painted for each metal.
A new metal needs one line in METALS and one call of metalEquipment in Eln2Tools with the same tint.

python agent-tools/modelstudio/metal_equipment.py
"""

import numpy as np
from PIL import Image

from exoskeleton import save
from pixel_icons import pixels

# Tints of the metals. The same ones are in Eln2Tools:
METALS = {
    "bronze": (255, 182, 100),
    "steel": (205, 218, 238),
}

# Outline, dark, middle, light and highlight, before the tint:
GRAYS = dict(k="2c2c2c", D="666666", M="949494", L="c2c2c2", H="ffffff")
WOOD = dict(w="26190e", x="543c24", c="86653f")

HANDLE = [
    ".......xcw......",
    "......xcw.......",
    ".....xcw........",
    "....xcw.........",
    "...xcw..........",
    "..xcw...........",
    ".xcw............",
    "xcw.............",
    "ww..............",
]

EMPTY = "................"

TOOLS = {
    "sword": [
        ".............kkk",
        "............kHLk",
        "...........kHLMk",
        "..........kHLMk.",
        ".........kHLMk..",
        "........kHLMk...",
        ".......kHLMk....",
        "..kk..kHLMk.....",
        "..kHkkHLMk......",
        "...kLMLMk.......",
        "....kMLDk.......",
        "...xckMDk.......",
        "..xcw.kDDk......",
        "kkcw...kk.......",
        "kLDk............",
        ".kk.............",
    ],
    "pickaxe": [
        EMPTY,
        "....kkkkk....xw.",
        "...kHHHLLkk.xcw.",
        "....kkLLLLLkcw..",
        "......kkMLLLkw..",
        "........kMLLLk..",
        "........xkMLLk..",
        ".......xcwkMLLk.",
        "......xcw..kMLk.",
        ".....xcw...kDMk.",
        "....xcw.....kMk.",
        "...xcw......kDk.",
        "..xcw........k..",
    ] + HANDLE[6:],
    "axe": [
        EMPTY,
        "....kkkk.....xw.",
        "...kHHLLkk..xcw.",
        "..kHHLLLLMkxcw..",
        "..kHLLLLLLMMDk..",
        "..kHLLLLLMMMDDk.",
        "..kHLLMkxcwkDDk.",
        "..kHLMkxcw.kkk..",
        "...kMkxcw.......",
        "....kxcw........",
    ] + HANDLE[3:],
    "shovel": [
        "...........kkkk.",
        ".........kkHHLLk",
        "........kHHLLLLk",
        ".......kHLLLMLLk",
        ".......kHLLMLLMk",
        "........kLMLLMk.",
        "........xkLLMMk.",
        ".......xcwkMDk..",
        "......xcw..kk...",
    ] + HANDLE[2:],
    "hoe": [
        EMPTY,
        ".....kkkkkk..xw.",
        "....kHHLLLLkxcw.",
        "....kLMMMLLLMk..",
        "....kMkkkkMLMk..",
        "....kMk..xkkk...",
        ".....k..xcw.....",
    ] + HANDLE,
}

ARMOR = {
    "helmet": [EMPTY] * 3 + [
        ".....kkkkkk.....",
        "...kkHHLLLLkk...",
        "..kHHHLLLLLMMk..",
        "..kHHLLLLLLMMk..",
        ".kHHLLLLLLLMMDk.",
        ".kHLLLLLLLLMMDk.",
        ".kDHDDHDDHDDHDk.",
        ".kLLMkkLMkkMMDk.",
        ".kLLk..kk..kMDk.",
        ".kLMk......kMDk.",
        ".kkkk......kkkk.",
    ] + [EMPTY] * 2,
    "chestplate": [
        EMPTY,
        ".kkkk......kkkk.",
        "kHHLMk....kHLMDk",
        "kHLLMkkkkkkLLMDk",
        "kLLMkHHLDLLkMMDk",
        "kDDkHHLLDLLMkDDk",
        ".kkkHLLLDLLMkkk.",
        "...kLLLMDLMMk...",
        "...kDDDDDDDDk...",
        "...kHLLLLLLMk...",
        "...kLLLLLLMMk...",
        "...kDDDDDDDDk...",
        "...kHLLLLLLMk...",
        "...kLMMMMMMDk...",
        "....kkkkkkkk....",
        EMPTY,
    ],
    "leggings": [
        EMPTY,
        "...kkkkkkkkkk...",
        "...kHHLLLLLMk...",
        "...kDDDHLDDDk...",
        "...kHLLLMLLMk...",
        "...kHLLkkLLMk...",
        "...kHLLkkLLMk...",
        "...kLMMkkMMDk...",
        "...kHHLkkHLMk...",
        "...kHLMkkLLMk...",
        "...kDDDkkDDDk...",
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
        ".kHLMk....kLLMk.",
        ".kLLMk....kLLMk.",
        "kkLLMk....kLLMkk",
        "kHHLLMk..kHLLLMk",
        "kHLLLMk..kLLLMDk",
        "kDDDDDk..kDDDDDk",
        "kkkkkkk..kkkkkkk",
    ] + [EMPTY] * 2,
}


class Layer:
    def __init__(self, ramp):
        self.image = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
        self.ramp = ramp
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


def keep(rows, letters):
    return ["".join(character if character in letters else "." for character in row) for row in rows]


def tinted_ramp(tint):
    """The colors that the item textures have after the tint, from dark to light."""
    grays = [int(GRAYS[letter][:2], 16) for letter in "kDMLH"]
    return [tuple(gray * channel // 255 for channel in tint) + (255,) for gray in grays]


def main():
    for name, rows in TOOLS.items():
        save(pixels(keep(rows, GRAYS), **GRAYS), f"item/{name}_base.png")
        save(pixels(keep(rows, WOOD), **WOOD), f"item/{name}_handle.png")

    for name, rows in ARMOR.items():
        save(pixels(rows, **GRAYS), f"item/{name}_base.png")

    for metal, tint in METALS.items():
        ramp = tinted_ramp(tint)
        save(outer_layer(ramp), f"models/armor/{metal}_layer_1.png")
        save(inner_layer(ramp), f"models/armor/{metal}_layer_2.png")


if __name__ == "__main__":
    main()
