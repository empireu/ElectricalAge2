"""Paints the 16 px textures of the sulfur spring blocks and writes their models.

Usage: python sulfur_blocks.py [preview.png]
With a path it only paints a preview of all tones, tiled like in the world.
"""

import sys

import numpy as np
from PIL import Image

from oil_blocks import SIZE, noise, write_json
from part_icons import pixels
from render import ASSETS

FOLDER = "eln2/textures/block/sulfur_spring"
MODELS = "eln2/models/block/sulfur_spring"
TEXTURE = "eln2:block/sulfur_spring/"
VARIANTS = 4
VENTS = 2
CRYSTALS = 2
DIRECTIONS = {
    "up": {},
    "down": {"x": 180},
    "north": {"x": 90},
    "south": {"x": 90, "y": 180},
    "west": {"x": 90, "y": 270},
    "east": {"x": 90, "y": 90},
}

TONES = {
    "native_sulfur": {
        "pale": [(214, 194, 112), (229, 216, 146), (239, 230, 174), (247, 241, 204), (253, 250, 232)],
        "lemon": [(214, 164, 14), (231, 191, 22), (240, 211, 42), (247, 225, 88), (252, 240, 152)],
        "golden": [(196, 132, 12), (218, 158, 18), (235, 182, 30), (244, 203, 62), (251, 224, 124)],
    },
    "sulfurous_rock": {
        "ochre": [(114, 74, 22), (142, 97, 31), (170, 119, 40), (200, 149, 60), (226, 186, 100)],
        "orange": [(158, 84, 14), (184, 104, 18), (207, 124, 26), (225, 148, 48), (239, 180, 92)],
        "rust": [(102, 50, 17), (128, 65, 21), (156, 82, 26), (186, 109, 38), (212, 148, 74)],
        "grey": [(76, 65, 57), (93, 80, 70), (108, 94, 82), (124, 109, 95), (142, 126, 110)],
    },
}
DEFAULT_TONES = {"native_sulfur": "lemon", "sulfurous_rock": "ochre"}
SHARES = (0.09, 0.33, 0.74, 0.94)
STAIN = [(122, 98, 56), (140, 114, 62), (160, 132, 70), (178, 150, 82), (196, 170, 100)]
STAIN_SHARES = (0.0, 0.05, 0.1, 0.16)


def ranked(values):
    return np.argsort(np.argsort(values, axis=None)).reshape(SIZE, SIZE) / SIZE ** 2


def shifted_noise(random, cell):
    """Noise whose grid is moved away from the edges of the block, where it would draw straight lines."""
    return np.roll(noise(random, cell), random.integers(1, SIZE, 2), axis=(0, 1))


def tone_texture(block, tone, variant):
    """Lumpy ground in the five colors of a tone, from dark to bright. All variants have the same share of every color."""
    random = np.random.default_rng([variant, *tone.encode()])
    height = 0.45 * shifted_noise(random, 4) + 0.4 * shifted_noise(random, 2) + 0.4 * shifted_noise(random, 2)
    height += random.uniform(-0.15, 0.15, (SIZE, SIZE))
    level = np.digitize(ranked(height), SHARES)
    colors = np.array(TONES[block][tone], dtype=float)[level]

    if tone == "grey":
        patches = noise(random, 4) + 0.5 * noise(random, 2) + random.uniform(-0.5, 0.5, (SIZE, SIZE))
        stained = ranked(patches) > 1.0 - STAIN_SHARES[variant]
        colors[stained] = np.array(STAIN, dtype=float)[level][stained]

    return colors


def vent(variant):
    """The top of a fumarole with a dark hole in a ring of sulfur."""
    random = np.random.default_rng(21 + variant)
    colors = tone_texture("sulfurous_rock", "ochre", variant)
    row, column = np.mgrid[0:SIZE, 0:SIZE] - 7.5
    distance = np.hypot(row, column) + 1.0 * noise(random, 4) + random.uniform(-0.35, 0.35, (SIZE, SIZE))
    golden = distance < 6.9
    colors[golden] = tone_texture("native_sulfur", "golden", variant)[golden]
    ring = distance < 5.6
    colors[ring] = tone_texture("native_sulfur", "lemon", variant)[ring]
    rim = distance < 3.9
    colors[rim] = tone_texture("native_sulfur", "pale", variant)[rim]
    colors[distance < 3.0] = np.array((104, 58, 20), dtype=float)
    colors[distance < 2.5] = np.array((62, 36, 18), dtype=float)
    colors[distance < 1.8] = np.array((30, 20, 16), dtype=float)
    return colors


def gypsum_crystals():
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


SULFUR_CRYSTALS = (
    [
        "................",
        "................",
        "................",
        "................",
        ".......ka.......",
        "......kabk......",
        ".....kaabck.....",
        "..k..kaabck.....",
        ".kak.kaabck..k..",
        "kabckkaabck.kak.",
        "kabckkaabckkabck",
        "kabbckaabckabbck",
        ".kabckaabckabck.",
        ".kabbcaabcabbck.",
        "..kabcaabcabck..",
        "...kbccabccbk...",
    ],
    [
        "................",
        "................",
        "................",
        "................",
        "................",
        "...kk...........",
        "..kabk....kk....",
        "..kabck..kabk...",
        "..kabck.kabbck..",
        "..kabbckkabbck..",
        "...kabckabbck.k.",
        ".k.kabckabbckkak",
        "kakkabbcabckkabc",
        "kabckabcabckabck",
        ".kabcabcabcabck.",
        "..kbccabccbbck..",
    ],
)


def sulfur_crystals(variant):
    return pixels(SULFUR_CRYSTALS[variant], a="fff6a8", b="f6d92e", c="dba018", k="9a5c10")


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


def to_image(colors):
    if isinstance(colors, Image.Image):
        return colors

    return Image.fromarray(np.clip(np.round(colors), 0, 255).astype(np.uint8), "RGB")


def save(name, colors):
    path = ASSETS / FOLDER / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    to_image(colors).save(path)


def turned(model, tilts=(0,)):
    """The model in every rotation around the vertical axis, and tilted so that other sides face up."""
    return [
        {"model": TEXTURE + model} | ({"x": tilt} if tilt else {}) | ({"y": angle} if angle else {})
        for tilt in tilts
        for angle in (0, 90, 180, 270)
    ]


def save_tones(block):
    states = {}

    for tone in TONES[block]:
        choices = []

        for variant in range(VARIANTS):
            name = f"{block}_{tone}_{variant}"
            save(name, tone_texture(block, tone, variant))
            write_json(
                ASSETS / MODELS / f"{name}.json",
                {"parent": "minecraft:block/cube_all", "textures": {"all": TEXTURE + name}},
            )
            choices += turned(name, tilts=(0, 90))

        states[f"tone={tone}"] = choices

    write_json(ASSETS / f"eln2/blockstates/{block}.json", {"variants": states})
    write_json(
        ASSETS / f"eln2/models/item/{block}.json",
        {"parent": f"{TEXTURE}{block}_{DEFAULT_TONES[block]}_0"},
    )


def save_fumarole():
    choices = []

    for variant in range(VENTS):
        name = f"fumarole_{variant}"
        rock = f"{TEXTURE}sulfurous_rock_ochre_{variant}"
        save(name, vent(variant))
        write_json(
            ASSETS / MODELS / f"{name}.json",
            {
                "parent": "minecraft:block/cube_bottom_top",
                "textures": {"side": rock, "bottom": rock, "top": TEXTURE + name},
            },
        )
        choices += turned(name)

    write_json(ASSETS / "eln2/blockstates/fumarole.json", {"variants": {"": choices}})
    write_json(ASSETS / "eln2/models/item/fumarole.json", {"parent": TEXTURE + "fumarole_0"})


def save_crystals(block, textures):
    for name, colors in textures.items():
        save(name, colors)
        write_json(
            ASSETS / MODELS / f"{name}.json",
            {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": TEXTURE + name}},
        )

    choices = {
        direction: [{"model": TEXTURE + name} | turn for name in textures]
        for direction, turn in DIRECTIONS.items()
    }
    write_json(
        ASSETS / f"eln2/blockstates/{block}.json",
        {"variants": {f"facing={key}": value if len(value) > 1 else value[0] for key, value in choices.items()}},
    )
    write_json(
        ASSETS / f"eln2/models/item/{block}.json",
        {"parent": "minecraft:item/generated", "textures": {"layer0": TEXTURE + next(iter(textures))}},
    )


def save_gypsum():
    path = ASSETS / "eln2/textures/item/gypsum.png"
    gypsum().save(path)
    write_json(
        ASSETS / "eln2/models/item/gypsum.json",
        {"parent": "minecraft:item/generated", "textures": {"layer0": "eln2:item/gypsum"}},
    )


def preview(path, columns=16, rows=2, scale=5):
    random = np.random.default_rng(1)
    bands = []

    for block, tones in TONES.items():
        for tone in tones:
            for _ in range(rows):
                tiles = [
                    np.rot90(tone_texture(block, tone, random.integers(VARIANTS)), random.integers(4))
                    for _ in range(columns)
                ]
                bands.append(np.concatenate(tiles, axis=1))

    sheet = to_image(np.concatenate(bands))
    draw = [to_image(vent(variant)) for variant in range(VENTS)]
    draw += [sulfur_crystals(variant) for variant in range(CRYSTALS)]
    canvas = Image.new("RGB", (sheet.width + SIZE + 2, sheet.height), (90, 90, 90))
    canvas.paste(sheet, (0, 0))

    for index, image in enumerate(draw):
        canvas.paste(image, (sheet.width + 2, index * (SIZE + 2)), image if image.mode == "RGBA" else None)

    canvas.resize((canvas.width * scale, canvas.height * scale), Image.NEAREST).save(path)


def main():
    if len(sys.argv) > 1:
        preview(sys.argv[1])
        return

    for block in TONES:
        save_tones(block)

    save_fumarole()
    save_crystals("gypsum_crystals", {"gypsum_crystals": gypsum_crystals()})
    save_crystals("sulfur_crystals", {f"sulfur_crystals_{index}": sulfur_crystals(index) for index in range(CRYSTALS)})
    save_gypsum()


if __name__ == "__main__":
    main()
