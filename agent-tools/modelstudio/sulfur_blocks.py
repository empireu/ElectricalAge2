"""Paints the 16 px textures of the sulfur spring blocks and writes their models."""

import numpy as np
from PIL import Image

from oil_blocks import SIZE, noise, tinted, write_json
from part_icons import pixels
from render import ASSETS

FOLDER = "eln2/textures/block/sulfur_spring"
DIRECTIONS = {
    "up": {},
    "down": {"x": 180},
    "north": {"x": 90},
    "south": {"x": 90, "y": 180},
    "west": {"x": 90, "y": 270},
    "east": {"x": 90, "y": 90},
}


def ranked(values):
    return np.argsort(np.argsort(-values, axis=None)).reshape(SIZE, SIZE) / SIZE ** 2


def crust(seed=3):
    """Lumpy yellow sulfur with pale edges on the lumps."""
    random = np.random.default_rng(seed)
    lumps = noise(random, 4) + 0.6 * noise(random, 2) + random.uniform(-0.12, 0.12, (SIZE, SIZE))
    colors = tinted((222, 192, 58), 1.0 + 0.13 * lumps, levels=0.05)
    order = ranked(lumps)
    deep = order > 0.84
    colors[deep] = tinted((160, 124, 34), 1.0 + 0.1 * noise(random, 2))[deep]
    top = order < 0.2
    colors[top] = tinted((244, 226, 112), 1.0 + 0.05 * noise(random, 2))[top]
    glint = top & np.roll(~top, 1, axis=0) & (random.uniform(0, 1, (SIZE, SIZE)) < 0.55)
    colors[glint] = np.array((255, 247, 186), dtype=float)
    return colors


def stained_rock(seed=9, share=0.2):
    """Bleached volcanic rock with specks of sulfur."""
    random = np.random.default_rng(seed)
    base = 1.0 + 0.13 * noise(random, 4) + 0.1 * noise(random, 2) + random.uniform(-0.06, 0.06, (SIZE, SIZE))
    colors = tinted((136, 128, 112), base)
    specks = noise(random, 2) + 0.4 * noise(random, 4) + random.uniform(-0.25, 0.25, (SIZE, SIZE))
    order = ranked(specks)
    pits = order > 0.9
    colors[pits] *= 0.68
    halo = order < share + 0.1
    colors[halo] = tinted((168, 152, 92), base)[halo]
    stained = order < share
    colors[stained] = tinted((210, 180, 62), 1.0 + 0.12 * noise(random, 2))[stained]
    return colors


def vent():
    """The top of a fumarole with a dark hole in a ring of sulfur."""
    random = np.random.default_rng(21)
    colors = stained_rock(seed=9, share=0.3)
    row, column = np.mgrid[0:SIZE, 0:SIZE] - 7.5
    distance = np.hypot(row, column) + 0.9 * noise(random, 4) + random.uniform(-0.35, 0.35, (SIZE, SIZE))
    ring = distance < 6.2
    colors[ring] = crust()[ring]
    rim = distance < 3.9
    colors[rim] = tinted((248, 232, 130), 1.0 + 0.06 * noise(random, 2))[rim]
    hole = distance < 3.0
    colors[hole] = tinted((74, 58, 34), 1.0 + 0.15 * noise(random, 2))[hole]
    colors[distance < 1.9] = np.array((34, 26, 20), dtype=float)
    return colors


def crystals():
    return pixels([
        "........aa......",
        "........abk.....",
        "...a....abk...a.",
        "...ab...abk..ab.",
        "...abk..abk..abk",
        "a..abk..abck.abk",
        "ab..abk.abckabk.",
        "abk.abk.abckabk.",
        ".abkabckabckabk.",
        ".abkabckabcabck.",
        "..abkabcabcabk..",
        "..abcabcabcabk..",
        "..kabcabcabck...",
        "...abcabcabck...",
        "...kabcbcbck....",
        "....kkckckk.....",
    ], a="fbfdff", b="dfe9ee", c="bccbd4", k="93a4b0")


def gypsum():
    return pixels([
        "................",
        "..........kk....",
        ".........kabk...",
        "........kabck...",
        "...kk..kabck....",
        "..kabkkabckkk...",
        "..kabckabkabbk..",
        "...kabckkabbck..",
        "...kabbkabbck...",
        "....kabcabckkk..",
        ".kkkkabcbckabck.",
        ".kabbkabckabck..",
        ".kbbbckbckbck...",
        "..kcccckkkkk....",
        "...kkkkk........",
        "................",
    ], a="ffffff", b="e4ecf0", c="b9c7d0", k="74848f")


def save(path, colors):
    path.parent.mkdir(parents=True, exist_ok=True)

    if isinstance(colors, Image.Image):
        colors.save(path)
        return

    Image.fromarray(np.clip(np.round(colors), 0, 255).astype(np.uint8), "RGB").save(path)


def save_models():
    for name in ("native_sulfur", "sulfurous_rock"):
        texture = "eln2:block/sulfur_spring/" + name
        write_json(
            ASSETS / f"eln2/models/block/sulfur_spring/{name}.json",
            {"parent": "minecraft:block/cube_all", "textures": {"all": texture}},
        )
        write_json(
            ASSETS / f"eln2/blockstates/{name}.json",
            {"variants": {"": [{"model": texture} | ({"y": angle} if angle else {}) for angle in (0, 90, 180, 270)]}},
        )
        write_json(ASSETS / f"eln2/models/item/{name}.json", {"parent": texture})

    rock = "eln2:block/sulfur_spring/sulfurous_rock"
    model = "eln2:block/sulfur_spring/fumarole"
    write_json(
        ASSETS / "eln2/models/block/sulfur_spring/fumarole.json",
        {"parent": "minecraft:block/cube_bottom_top", "textures": {"side": rock, "bottom": rock, "top": model}},
    )
    write_json(ASSETS / "eln2/blockstates/fumarole.json", {"variants": {"": {"model": model}}})
    write_json(ASSETS / "eln2/models/item/fumarole.json", {"parent": model})

    crystal = "eln2:block/sulfur_spring/gypsum_crystals"
    write_json(
        ASSETS / "eln2/models/block/sulfur_spring/gypsum_crystals.json",
        {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": crystal}},
    )
    write_json(
        ASSETS / "eln2/blockstates/gypsum_crystals.json",
        {"variants": {f"facing={name}": {"model": crystal} | turn for name, turn in DIRECTIONS.items()}},
    )
    write_json(
        ASSETS / "eln2/models/item/gypsum_crystals.json",
        {"parent": "minecraft:item/generated", "textures": {"layer0": crystal}},
    )
    write_json(
        ASSETS / "eln2/models/item/gypsum.json",
        {"parent": "minecraft:item/generated", "textures": {"layer0": "eln2:item/gypsum"}},
    )


def main():
    save(ASSETS / FOLDER / "native_sulfur.png", crust())
    save(ASSETS / FOLDER / "sulfurous_rock.png", stained_rock())
    save(ASSETS / FOLDER / "fumarole.png", vent())
    save(ASSETS / FOLDER / "gypsum_crystals.png", crystals())
    save(ASSETS / "eln2/textures/item/gypsum.png", gypsum())
    save_models()


if __name__ == "__main__":
    main()
