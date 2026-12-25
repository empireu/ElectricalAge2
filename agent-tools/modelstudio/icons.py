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


# Tinted bases

@icon("dust_base", base=True)
def dust_base():
    grains = speckle(4, 0.2, 1.0)
    heap = merged(
        shifted(ball((6.6, 2.6, 4.0)), (0, -4.2, 0)),
        shifted(ball((4.6, 3.6, 3.4)), (-0.2, -2.4, 0)),
        shifted(ball((2.5, 3.2, 2.6)), (0.3, 0.2, 0)),
    )
    crumbs = merged(*(shifted(ball(0.75), at) for at in ((-6.6, -5.9, 2), (6.2, -5.4, 2), (3.9, -0.6, 2))))
    return render(Solid(heap, WHITE, shade=grains, gloss=0.0, level=-0.14), Solid(crumbs, WHITE, gloss=0.0, level=-0.1))


# Motor

SHAFT_START, SHAFT_END = np.array((-6.6, -6.6, -3.0)), np.array((6.6, 6.6, 3.0))


def on_shaft(start, end):
    return SHAFT_START + (SHAFT_END - SHAFT_START) * start, SHAFT_START + (SHAFT_END - SHAFT_START) * end


def shaft_piece(start, end, radius, *ramps, **options):
    return rod(*on_shaft(start, end), radius, *ramps, **options)


@icon("iron_shaft")
def iron_shaft():
    return render(
        shaft_piece(0.02, 0.22, 1.5, IRON, round_=0.3, gloss=0.6), shaft_piece(0.2, 0.8, 2.3, IRON, round_=0.2, gloss=0.6),
        shaft_piece(0.78, 0.98, 1.5, IRON, round_=0.3, gloss=0.6)
    )


@icon("copper_rod", texture="rod/copper_rod")
def copper_rod():
    return render(shaft_piece(0.04, 0.96, 1.6, COPPER, round_=0.3, gloss=0.8))


# Machine parts

@icon("rolling_assembly")
def rolling_assembly():
    plates = [Solid(box((0.95, 6.6, 2.6), 0.2), YELLOW, center=(x, 0, 0), gloss=0.2, level=-0.1) for x in (-6.4, 6.4)]
    return render(
        rod((-5.4, 3.5, 0), (5.4, 3.5, 0), 2.35, IRON, gloss=0.4, level=-0.06),
        rod((-5.4, -3.5, 0), (5.4, -3.5, 0), 2.35, IRON, gloss=0.4, level=-0.06),
        *plates, Solid(box((5.4, 0.55, 2.6)), GLOW, level=0.1)
    )


# Tools

def paint_brush(paint):
    def dipped(points):
        return (points[..., 2] > -0.6).astype(int)

    return render(
        shaft_piece(0.0, 0.42, 1.5, WOOD, round_=0.6), shaft_piece(0.4, 0.56, 2.4, IRON, gloss=0.4),
        shaft_piece(0.54, 0.98, 2.6, CREAM, paint, marks=dipped, taper=0.8, round_=0.3, shade=lambda p: np.where(
            ((p[..., 0] - p[..., 1]) / 1.7) % 1.0 < 0.4, -0.22, 0.0))
    )


@icon("creosote_brush")
def creosote_brush():
    return paint_brush(ramp("2c2708", "4d4610", "71681a", "958b27", "b7ad3e", "ded675"))


@icon("enamel_brush")
def enamel_brush():
    return paint_brush(ramp("240f08", "431d10", "672d18", "8a4223", "b0603a", "dc966a"))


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


# Electronics

@icon("capacitor", texture="capacitor_1")
def capacitor():
    frame = rotation(x=22) @ rotation(x=-90)

    def marks(points):
        angle = np.degrees(np.arctan2(points[..., 1], points[..., 0]))
        return np.where(points[..., 2] > 4.3, 2, np.where(np.abs(angle + 45) < 17, 1, 0))

    return render(
        Solid(disc(3.9, 4.6, 0.4), BLUE, WHITE, IRON, frame=frame, center=(0, 2.0, 0), marks=marks, gloss=0.25, level=-0.06),
        rod((-1.7, -1.0, 0), (-1.7, -7.4, 0), 0.75, IRON, gloss=0.4), rod((1.7, -1.0, 0), (1.7, -6.0, 0), 0.75, IRON, gloss=0.4)
    )


# Valves

def valve(arrow, points_away):
    direction = 1.0 if points_away else -1.0

    def pointer(points):
        x, y = np.abs(points[..., 0]), points[..., 1] * direction
        head = np.maximum(x - np.clip(3.2 - y, 0, 9), -y)
        stem = np.maximum(x - 1.15, np.abs(y + 1.6) - 1.8)
        return np.maximum(np.minimum(head, stem), np.abs(points[..., 2]) - 0.6) * 0.65

    return render(
        rod((-6.6, -4.4, 0), (6.6, -4.4, 0), 2.1, STEEL, gloss=0.3),
        *(rod((x - 0.9, -4.4, 0), (x + 0.9, -4.4, 0), 3.0, IRON, gloss=0.3) for x in (-5.6, 5.6)),
        rod((0, -3.4, 0.5), (0, -0.8, 0.5), 1.7, BRASS, gloss=0.4),
        Solid(pointer, arrow, center=(0, 3.4 if points_away else 3.6, 2), level=0.0, gloss=0.0)
    )


@icon("fluid_pipe_insertion_valve")
def fluid_pipe_insertion_valve():
    return valve(BLUE, False)


@icon("fluid_pipe_extraction_valve")
def fluid_pipe_extraction_valve():
    insertion = ICONS["fluid_pipe_insertion_valve"][0]()
    image = insertion.copy()
    arrow = insertion.crop((0, 0, 16, 8)).transpose(Image.FLIP_TOP_BOTTOM)
    rows = [y for y in range(8) if any(arrow.getpixel((x, y))[3] for x in range(16))]
    top = [y for y in range(8) if any(insertion.getpixel((x, y))[3] for x in range(16))][0]
    image.paste((0, 0, 0, 0), (0, 0, 16, 8))

    for y in rows:
        for x in range(16):
            red, green, blue, alpha = arrow.getpixel((x, y))

            if alpha:
                image.putpixel((x, top + y - rows[0]), (min(255, blue + 20), green // 2, red // 2, 255))

    return image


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
