"""Paints the 16 px textures of the oil deposit blocks and writes their models."""

import json

import numpy as np
from PIL import Image

from render import ASSETS

SIZE = 16


def noise(random, cell):
    """Smooth noise in [-1, 1] that wraps around, so that the blocks tile."""
    count = SIZE // cell
    lattice = random.uniform(-1.0, 1.0, (count, count))
    row, column = np.mgrid[0:SIZE, 0:SIZE] / cell
    top, left = np.floor(row).astype(int), np.floor(column).astype(int)
    down, right = row - top, column - left
    down, right = down * down * (3 - 2 * down), right * right * (3 - 2 * right)
    upper = lattice[top % count, left % count] * (1 - right) + lattice[top % count, (left + 1) % count] * right
    lower = lattice[(top + 1) % count, left % count] * (1 - right) + lattice[(top + 1) % count, (left + 1) % count] * right
    return upper * (1 - down) + lower * down


def tinted(color, brightness, levels=0.06):
    brightness = np.round(brightness / levels) * levels
    return np.array(color, dtype=float)[None, None, :] * brightness[..., None]


def rock(wetness, seed=11):
    random = np.random.default_rng(seed)
    base = 1.0 + 0.16 * noise(random, 4) + 0.1 * noise(random, 2) + random.uniform(-0.05, 0.05, (SIZE, SIZE))
    colors = tinted((126, 116, 100), base)
    pores = noise(random, 2) + 0.25 * noise(random, 4) + random.uniform(-0.25, 0.25, (SIZE, SIZE))
    order = np.argsort(np.argsort(-pores, axis=None)).reshape(SIZE, SIZE) / SIZE ** 2
    pits = order < 0.16
    colors[pits] *= 0.62

    if wetness > 0:
        soaked = order < wetness
        sheen = 1.0 + 0.35 * noise(random, 2) + random.uniform(-0.1, 0.1, (SIZE, SIZE))
        colors[soaked] = tinted((38, 30, 24), sheen)[soaked]
        rim = soaked & ~np.roll(soaked, 1, axis=0)
        colors[rim] = np.array((74, 60, 46), dtype=float)
        glint = soaked & (np.roll(rim, 1, axis=0)) & (random.uniform(0, 1, (SIZE, SIZE)) < 0.35)
        colors[glint] = np.array((122, 108, 96), dtype=float)

    return colors


def seep(seed=5):
    random = np.random.default_rng(seed)
    base = 1.0 + 0.2 * noise(random, 4) + 0.12 * noise(random, 2) + random.uniform(-0.07, 0.07, (SIZE, SIZE))
    colors = tinted((60, 46, 34), base)
    pools = noise(random, 2) + 0.35 * noise(random, 4) + random.uniform(-0.2, 0.2, (SIZE, SIZE))
    order = np.argsort(np.argsort(-pools, axis=None)).reshape(SIZE, SIZE) / SIZE ** 2
    pool = order < 0.42
    colors[pool] = tinted((24, 19, 16), 1.0 + 0.2 * noise(random, 2))[pool]
    glint = pool & ~np.roll(pool, 1, axis=0) & (random.uniform(0, 1, (SIZE, SIZE)) < 0.6)
    colors[glint] = np.array((92, 84, 80), dtype=float)
    return colors


def save(name, colors):
    target = ASSETS / "eln2/textures/block/petroleum" / (name + ".png")
    target.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(np.clip(colors, 0, 255).astype(np.uint8), "RGB").save(target)
    model = ASSETS / "eln2/models/block/petroleum" / (name + ".json")
    model.parent.mkdir(parents=True, exist_ok=True)
    data = {"parent": "minecraft:block/cube_all", "textures": {"all": "eln2:block/petroleum/" + name}}
    model.write_text(json.dumps(data, indent=4) + "\n", encoding="utf-8", newline="\n")


def item(name, parent):
    target = ASSETS / "eln2/models/item" / (name + ".json")
    target.write_text('{\n    "parent": "eln2:block/petroleum/' + parent + '"\n}\n', encoding="utf-8", newline="\n")


if __name__ == "__main__":
    save("oil_bearing_rock", rock(0.62))
    save("oil_bearing_rock_low", rock(0.3))
    save("oil_bearing_rock_dry", rock(0.0))
    save("oil_seep", seep())
    item("oil_bearing_rock", "oil_bearing_rock")
    item("oil_seep", "oil_seep")

    names = ["oil_bearing_rock", "oil_bearing_rock_low", "oil_bearing_rock_dry", "oil_seep"]
    sheet = Image.new("RGB", (len(names) * 200, 200))

    for index, name in enumerate(names):
        tile = Image.open(ASSETS / "eln2/textures/block/petroleum" / (name + ".png"))

        for x in range(2):
            for y in range(2):
                sheet.paste(tile.resize((96, 96), Image.NEAREST), (index * 200 + x * 96, y * 96))

    import sys

    if len(sys.argv) > 1:
        sheet.save(sys.argv[1])
