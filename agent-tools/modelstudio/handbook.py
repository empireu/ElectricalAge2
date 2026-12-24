"""Item texture of the handbook.

python agent-tools/modelstudio/handbook.py
"""

import json

import numpy as np
from PIL import Image

from render import ASSETS

COLORS = {
    "k": (44, 30, 24), "d": (104, 46, 32), "c": (138, 60, 40), "l": (164, 78, 52), "p": (222, 212, 186),
    "s": (184, 172, 146), "b": (184, 100, 60), "h": (228, 150, 100), "y": (240, 206, 84), "w": (252, 240, 180),
}

ICON = [
    "................",
    "...kkkkkkkkkk...",
    "..kbhllllllbhk..",
    "..kbllcccccbbk..",
    "..kdlccccwycck..",
    "..kdlcccwyccck..",
    "..kdlccwycccck..",
    "..kdlcwwwyycck..",
    "..kdlcccwyccck..",
    "..kdlccwycccck..",
    "..kdlcwyccccck..",
    "..kbllcccccbbk..",
    "..kbhccccccbhk..",
    "..kkpppppppppk..",
    "..kdssssssssk...",
    "...kkkkkkkkkk...",
]


def main():
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    noise = np.random.default_rng(5).uniform(0.95, 1.05, (16, 16))

    for y, row in enumerate(ICON):
        for x, letter in enumerate(row):
            if letter != ".":
                color = tuple(int(min(255, part * noise[y, x])) for part in COLORS[letter])
                image.putpixel((x, y), color + (255,))

    path = ASSETS / "eln2/textures/item/handbook.png"
    image.save(path)
    print(path)

    path = ASSETS / "eln2/models/item/handbook.json"
    model = {"parent": "item/generated", "textures": {"layer0": "eln2:item/handbook"}}
    path.write_text(json.dumps(model, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


if __name__ == "__main__":
    main()
