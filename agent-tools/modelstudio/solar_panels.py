"""Models and icons of the coated and the passivated solar panel. Both are flat and fill one block.

python agent-tools/modelstudio/solar_panels.py
"""

import json

import numpy as np
from PIL import Image

import materials as m
from studio import ASSETS, Model, Texture

SIZE = 32
FRAME_WIDTH = 2
CELL_SIZE = 13
CELL_STARTS = (2, 17)
DISPLAY = {
    "thirdperson_righthand": {"rotation": [0, 90, 0]},
    "thirdperson_lefthand": {"rotation": [0, 90, 0]},
    "firstperson_righthand": {"rotation": [0, 90, 0]},
    "firstperson_lefthand": {"rotation": [0, -90, 0]},
}


def frame(light, middle, dark):
    image = np.zeros((SIZE, SIZE, 3))
    image[...] = middle
    image[0, :] = image[:, 0] = light
    image[-1, :] = image[:, -1] = dark
    return image


def cells(image):
    for row in CELL_STARTS:
        for column in CELL_STARTS:
            yield image[row:row + CELL_SIZE, column:column + CELL_SIZE]


def coated():
    """Deep blue crystals under a bluish coating, with two wide bus bars on every cell."""
    image = frame((214, 218, 222), (172, 177, 183), (120, 126, 133))
    image[FRAME_WIDTH:-FRAME_WIDTH, FRAME_WIDTH:-FRAME_WIDTH] = (146, 156, 172)
    random = np.random.default_rng(54)
    shades = np.array([(24, 42, 98), (28, 49, 112), (33, 58, 128), (42, 71, 148)])

    for cell in cells(image):
        seeds = random.uniform(0, CELL_SIZE, (11, 2))
        shade = random.integers(0, len(shades), len(seeds))

        for y in range(CELL_SIZE):
            for x in range(CELL_SIZE):
                cell[y, x] = shades[shade[np.argmin(np.hypot(seeds[:, 0] - y, seeds[:, 1] - x))]]

        cell[:, 3] = cell[:, 9] = (190, 200, 214)

    return image


def passivated():
    """Almost black single crystals with cut corners and three fine bus bars, in a black frame."""
    image = frame((74, 78, 84), (46, 49, 54), (24, 26, 30))
    image[FRAME_WIDTH:-FRAME_WIDTH, FRAME_WIDTH:-FRAME_WIDTH] = (62, 67, 76)

    for cell in cells(image):
        for y in range(CELL_SIZE):
            for x in range(CELL_SIZE):
                corner = min(x, CELL_SIZE - 1 - x) + min(y, CELL_SIZE - 1 - y)

                if corner < 2:
                    continue

                band = x + y
                cell[y, x] = (38, 46, 72) if band in (9, 10) else (27, 33, 54) if band in (8, 11, 14) else (16, 19, 34)

                if x in (2, 6, 10):
                    cell[y, x] = (92, 104, 128)

    return image


def panel(texture, name, paint, rim):
    image = paint()

    def top(surface):
        assert surface.width == surface.height == SIZE
        return image

    model = Model(texture)
    model.box(name, (0, 0, 0), (16, 2, 16), m.by_face(rim, up=top))
    return model


def main():
    texture = Texture("block/solar_panels", size=128)
    aluminium = m.metal((172, 177, 183), grime=0.06, settle=0.0)
    black = m.metal((46, 49, 54), grime=0.06, settle=0.0)
    panels = {
        "coated_photovoltaic_panel": (coated, aluminium),
        "passivated_photovoltaic_panel": (passivated, black),
    }
    models = {name: panel(texture, name, *entry) for name, entry in panels.items()}
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(name, DISPLAY))
        icon = Image.fromarray(panels[name][0]().astype(np.uint8), "RGB").convert("RGBA")
        icon.save(ASSETS / f"eln2/textures/item/{name}.png")
        item = {"parent": "minecraft:item/generated", "textures": {"layer0": f"eln2:item/{name}"}}
        path = ASSETS / f"eln2/models/item/{name}.json"
        path.write_text(json.dumps(item, indent=4) + "\n", encoding="utf-8", newline="\n")

    print(texture.save())


if __name__ == "__main__":
    main()
