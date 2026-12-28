"""The dial of the miner's compass with every position of its needle.

python agent-tools/modelstudio/miners_compass.py            writes the textures and models
python agent-tools/modelstudio/miners_compass.py sheet.png  only draws a sheet of them
"""

import json
import math
import sys
from pathlib import Path

from PIL import Image

from pixel_icons import COPPER, parse, pixels

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2"
DIRECTIONS = 16
CENTER = 7.5
HALF_WIDTH = 0.8

# The length of the needle, the lit and the dark color of its tip.
STATES = {
    "north": (4.6, "8d93a0", "6a707d"),
    "ore": (4.6, "f0533b", "b92a1c"),
    "ore_below": (2.7, "f0533b", "b92a1c")
}

TAIL_LIT, TAIL_DARK = "4a4f5c", "2e323c"

DIAL = [
    "................",
    ".....kkkkkk.....",
    "...kkhhhhhckk...",
    "..khhkkkkkkcck..",
    "..khkFFFFFFkck..",
    ".khkFFFFFFFFkck.",
    ".khkFFFFFFFFkck.",
    ".khkFFFFFFFFkdk.",
    ".khkFFFFFFFFkdk.",
    ".kckFFFFFFFFkdk.",
    ".kckFFFFFFFFkdk.",
    "..kckFFFFFFkdk..",
    "..kcckkkkkkddk..",
    "...kkcdddddkk...",
    ".....kkkkkk.....",
    "................"
]


def draw(state, direction):
    length, lit, dark = STATES[state]
    image = pixels(DIAL, F="ece2c6", **COPPER)
    angle = 2.0 * math.pi * direction / DIRECTIONS
    forward = (math.sin(angle), -math.cos(angle))

    for y in range(16):
        for x in range(16):
            offset = (x - CENTER, y - CENTER)
            along = offset[0] * forward[0] + offset[1] * forward[1]
            across = offset[0] * forward[1] - offset[1] * forward[0]

            if DIAL[y][x] != "F" or abs(across) > HALF_WIDTH or abs(along) > length:
                continue

            is_lit = across * (forward[0] + forward[1]) >= 0.0 if abs(across) > 0.1 else True

            if along > 0.0:
                color = lit if is_lit else dark
            else:
                color = TAIL_LIT if is_lit else TAIL_DARK

            image.putpixel((x, y), parse(color))

    return image


def write():
    textures = ASSETS / "textures/item/miners_compass"
    models = ASSETS / "models/item/miners_compass"
    textures.mkdir(parents=True, exist_ok=True)
    models.mkdir(parents=True, exist_ok=True)
    overrides = []

    for index, state in enumerate(STATES):
        for direction in range(DIRECTIONS):
            name = f"{state}_{direction}"
            draw(state, direction).save(textures / f"{name}.png")
            model = {"parent": "minecraft:item/generated", "textures": {"layer0": f"eln2:item/miners_compass/{name}"}}
            (models / f"{name}.json").write_text(json.dumps(model, indent=2) + "\n", newline="\n")

        for step in range(DIRECTIONS + 1):
            overrides.append({
                "predicate": {"eln2:needle": index, "eln2:angle": max(0.0, (step - 0.5) / DIRECTIONS)},
                "model": f"eln2:item/miners_compass/{state}_{step % DIRECTIONS}"
            })

    model = {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": "eln2:item/miners_compass/north_0"},
        "overrides": overrides
    }
    (ASSETS / "models/item/miners_compass.json").write_text(json.dumps(model, indent=2) + "\n", newline="\n")


def draw_sheet(path, scale=6):
    sheet = Image.new("RGBA", (DIRECTIONS * 17 * scale, len(STATES) * 17 * scale), (139, 139, 139, 255))

    for row, state in enumerate(STATES):
        for direction in range(DIRECTIONS):
            image = draw(state, direction).resize((16 * scale, 16 * scale), Image.NEAREST)
            sheet.paste(image, (direction * 17 * scale, row * 17 * scale), image)

    sheet.save(path)


if __name__ == "__main__":
    if len(sys.argv) > 1:
        draw_sheet(sys.argv[1])
    else:
        write()
