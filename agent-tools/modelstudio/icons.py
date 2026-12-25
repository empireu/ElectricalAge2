"""The item icons of ingredients and small tools.

python agent-tools/modelstudio/icons.py                  writes all icons
python agent-tools/modelstudio/icons.py a.png [name...]  only draws a sheet of them
"""

import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from PIL import Image, ImageDraw

from iconstudio import *
from part_icons import PART_ICONS
from pixel_icons import PIXEL_ICONS

ICONS = {}


def icon(name, texture=None, base=False):
    """base marks a texture that the game tints for a family of items, which has no model of its own."""

    def register(function):
        ICONS[name] = (function, texture, base)
        return function

    return register


def stripes(count, ramps=2, phase=0.0, width=0.5):
    """Marks stripes around the local z axis."""

    def marks(points):
        turn = (np.arctan2(points[..., 1], points[..., 0]) / (2 * np.pi) * count + phase) % 1.0
        return (turn < width).astype(int) * (ramps - 1)

    return marks


def bands(period, width=0.5, phase=0.0):
    """Marks bands along the local z axis."""
    return lambda points: ((points[..., 2] / period + phase) % 1.0 < width).astype(int)


# Motor

SHAFT_START, SHAFT_END = np.array((-6.6, -6.6, -3.0)), np.array((6.6, 6.6, 3.0))


def on_shaft(start, end):
    return SHAFT_START + (SHAFT_END - SHAFT_START) * start, SHAFT_START + (SHAFT_END - SHAFT_START) * end


def shaft_piece(start, end, radius, *ramps, **options):
    return rod(*on_shaft(start, end), radius, *ramps, **options)


@icon("copper_rod", texture="rod/copper_rod")
def copper_rod():
    return render(shaft_piece(0.04, 0.96, 1.6, COPPER, round_=0.3, gloss=0.8))


# Heating and fuses

DIGITS = {
    "0": ("###", "#.#", "#.#", "#.#", "###"), "1": (".#.", "##.", ".#.", ".#.", "###"), "2": ("###", "..#", "###", "#..", "###"),
    "5": ("###", "#..", "###", "..#", "###")
}


def stamp(image, text, colors):
    """Writes a number in the top left corner, with a shadow like the item counts of the game."""
    pixels = np.array(image)

    for offset, color in ((1, colors[0]), (0, colors[4])):
        for index, digit in enumerate(text):
            for row, line in enumerate(DIGITS[digit]):
                for column, character in enumerate(line):
                    if character == "#":
                        pixels[row + offset, index * 4 + column + offset] = (*color, 255)

    return Image.fromarray(pixels)


def cartridge(body, caps, **options):
    return render(
        rod((-4.0, -3.4, 0), (4.0, -3.4, 0), 2.7, body, gloss=0.3, **options),
        rod((-6.8, -3.4, 0), (-3.4, -3.4, 0), 3.3, caps, round_=0.3, gloss=0.4), rod((3.4, -3.4, 0), (6.8, -3.4, 0), 3.3, caps, round_=0.3, gloss=0.4)
    )


@icon("fuses/fuse_base", base=True)
def fuse_base():
    return cartridge(CREAM, IRON)


@icon("burnt_fuse", texture="fuses/burnt_fuse")
def burnt_fuse():
    return cartridge(ramp("17110e", "33271f", "544339", "7a6556", "a28b78", "cbb7a2"), DARK, shade=speckle(12, 0.35, 1.2))


LEAD = ramp("1c1c2c", "33334c", "4d4d6e", "6c6c92", "9292b8", "c2c2de")


def fuse(rating, metal):
    @icon(f"fuses/fuse_{rating}a", base=True)
    def draw_fuse():
        return stamp(cartridge(CREAM, metal), str(rating), metal)


for fuse_rating, fuse_metal in ((1, WHITE), (5, WHITE), (10, LEAD), (25, LEAD), (50, BRONZE), (100, COPPER), (150, COPPER)):
    fuse(fuse_rating, fuse_metal)


ICONS.update(PIXEL_ICONS)
ICONS.update(PART_ICONS)


def draw(name):
    return ICONS[name][0]()


def draw_all(names):
    with ProcessPoolExecutor(max_workers=6) as pool:
        return dict(zip(names, pool.map(draw, names)))


def draw_sheet(output, names):
    images = draw_all(names)
    cell, columns = 112, 9
    rows = (len(names) + columns - 1) // columns
    picture = Image.new("RGB", (columns * (cell + 8), rows * (cell + 24)), (107, 107, 107))
    canvas = ImageDraw.Draw(picture)

    for index, name in enumerate(names):
        left, top = index % columns * (cell + 8) + 4, index // columns * (cell + 24) + 2
        image = images[name].resize((cell, cell), Image.NEAREST)
        canvas.rectangle((left, top, left + cell, top + cell), fill=(139, 139, 139))
        picture.paste(image, (left, top), image)
        canvas.text((left, top + cell + 3), name.replace("_", " ")[:21], fill=(255, 255, 255))

    picture.save(output)


def main():
    if len(sys.argv) > 1:
        draw_sheet(sys.argv[1], sys.argv[2:] or list(ICONS))
        return

    images = draw_all(list(ICONS))

    for name, (_, texture, base) in ICONS.items():
        if base:
            images[name].save(ASSETS / f"textures/item/{name}.png")
        else:
            save(name, images[name], texture)

    print(f"Wrote {len(ICONS)} icons")


if __name__ == "__main__":
    main()
