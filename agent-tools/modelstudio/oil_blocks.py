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


def gas_rock(pressure, seed=31):
    random = np.random.default_rng(seed)
    base = 1.0 + 0.14 * noise(random, 4) + 0.1 * noise(random, 2) + random.uniform(-0.05, 0.05, (SIZE, SIZE))
    colors = tinted((138, 134, 122), base)
    pores = noise(random, 2) + 0.2 * noise(random, 4) + random.uniform(-0.3, 0.3, (SIZE, SIZE))
    order = np.argsort(np.argsort(-pores, axis=None)).reshape(SIZE, SIZE) / SIZE ** 2
    holes = order < 0.2
    colors[holes] = tinted((70, 72, 66), 1.0 + 0.2 * noise(random, 2))[holes]
    rim = np.roll(holes, 1, axis=0) & ~holes
    colors[rim] *= 1.16

    if pressure > 0:
        stained = (order > 0.2) & (order < 0.2 + pressure)
        colors[stained] = tinted((176, 182, 132), base)[stained]

    return colors


def gas_seep(seed=37):
    random = np.random.default_rng(seed)
    base = 1.0 + 0.16 * noise(random, 4) + 0.12 * noise(random, 2) + random.uniform(-0.07, 0.07, (SIZE, SIZE))
    colors = tinted((128, 116, 92), base)
    ridges = np.abs(noise(random, 4) + 0.5 * noise(random, 2))
    cracks = ridges < 0.07
    colors[cracks] = tinted((48, 42, 34), 1.0 + 0.2 * noise(random, 2))[cracks]
    pale = np.roll(cracks, 1, axis=1) & ~cracks
    colors[pale] = tinted((186, 186, 140), base)[pale]
    return colors


def asphalt(marked, seed=23):
    random = np.random.default_rng(seed)
    base = 1.0 + 0.07 * noise(random, 4) + random.uniform(-0.09, 0.09, (SIZE, SIZE))
    colors = tinted((56, 56, 60), base, levels=0.05)
    stones = random.uniform(0, 1, (SIZE, SIZE))
    colors[stones < 0.09] = np.array((92, 91, 92), dtype=float)
    colors[stones > 0.93] = np.array((38, 38, 42), dtype=float)

    if marked:
        worn = random.uniform(0, 1, (SIZE, SIZE)) < 0.1
        stripe = np.zeros((SIZE, SIZE), dtype=bool)
        stripe[2:14, 7:9] = True
        colors[stripe] = tinted((222, 214, 190), 1.0 + random.uniform(-0.08, 0.05, (SIZE, SIZE)))[stripe]
        colors[stripe & worn] = np.array((120, 117, 110), dtype=float)

    return colors


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=4) + "\n", encoding="utf-8", newline="\n")


def save_marked_model():
    textures = {
        "side": "eln2:block/petroleum/asphalt",
        "bottom": "eln2:block/petroleum/asphalt",
        "top": "eln2:block/petroleum/marked_asphalt",
    }
    write_json(
        ASSETS / "eln2/models/block/petroleum/marked_asphalt.json",
        {"parent": "minecraft:block/cube_bottom_top", "textures": textures},
    )
    model = "eln2:block/petroleum/marked_asphalt"
    write_json(
        ASSETS / "eln2/blockstates/marked_asphalt.json",
        {"variants": {"axis=z": {"model": model}, "axis=x": {"model": model, "y": 90}}},
    )
    write_json(
        ASSETS / "eln2/blockstates/asphalt.json",
        {"variants": {"": [{"model": "eln2:block/petroleum/asphalt", "y": angle} for angle in (0, 90, 180, 270)]}},
    )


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
    save("gas_bearing_rock", gas_rock(0.34))
    save("gas_bearing_rock_low", gas_rock(0.14))
    save("gas_bearing_rock_dry", gas_rock(0.0))
    save("gas_seep", gas_seep())
    item("gas_bearing_rock", "gas_bearing_rock")
    item("gas_seep", "gas_seep")
    item("oil_bearing_rock", "oil_bearing_rock")
    item("oil_seep", "oil_seep")
    save("asphalt", asphalt(False))
    save("marked_asphalt", asphalt(True))
    save_marked_model()
    item("asphalt", "asphalt")
    item("marked_asphalt", "marked_asphalt")

    names = ["oil_bearing_rock", "oil_bearing_rock_low", "oil_bearing_rock_dry", "oil_seep", "asphalt", "marked_asphalt",
             "gas_bearing_rock", "gas_bearing_rock_low", "gas_bearing_rock_dry", "gas_seep"]
    sheet = Image.new("RGB", (len(names) * 200, 200))

    for index, name in enumerate(names):
        tile = Image.open(ASSETS / "eln2/textures/block/petroleum" / (name + ".png"))

        for x in range(2):
            for y in range(2):
                sheet.paste(tile.resize((96, 96), Image.NEAREST), (index * 200 + x * 96, y * 96))

    import sys

    if len(sys.argv) > 1:
        sheet.save(sys.argv[1])
