"""Model of the pole that carries grid cables. It is three blocks tall and the cable attaches at a height of 2.5 blocks.

python agent-tools/modelstudio/grid_pole.py
"""

import json

import materials as m
from studio import DISPLAY, Model, Texture, item_model
from render import ASSETS

SCALE = 1.5
CABLE = 40.0

CONCRETE = m.metal((128, 126, 122), grime=0.1, rough=0.07, edges=True)
FRAME = m.metal(m.DARK_IRON, grime=0.12)
STEEL = m.metal((104, 108, 114), grime=0.1, rivets=0)
CERAMIC = m.metal((126, 62, 44), grime=0.05, settle=0.04)


def pole(texture):
    model = Model(texture)
    x = z = 8.0

    model.box("plinth", (1.5, 0, 1.5), (14.5, 5, 14.5), CONCRETE)
    model.box("footing", (3, 5, 3), (13, 9, 13), CONCRETE)
    model.box("flange", (4, 9, 4), (12, 10.2, 12), FRAME)

    for column in (4.6, 10.2):
        for row in (4.6, 10.2):
            model.box(f"bolt_{column}_{row}", (column, 10.2, row), (column + 1.2, 11.2, row + 1.2), m.metal(m.STEEL), share="bolt")

    model.box("post", (x - 2.2, 10.2, z - 2.2), (x + 2.2, 34, z + 2.2), STEEL)

    for height in (17.0, 27.0):
        model.box(f"band_{height}", (x - 2.5, height, z - 2.5), (x + 2.5, height + 1.2, z + 2.5), m.painted(m.ORANGE, chips=0.04), share="band")

    model.box("cap", (x - 2.8, 34, z - 2.8), (x + 2.8, 35.4, z + 2.8), FRAME)

    for index, radius in enumerate((2.6, 2.1, 2.6)):
        start = 35.4 + index * 0.9
        model.drum(f"lower_insulator_{index}", (x, 0, z), radius, start, start + 0.9, CERAMIC, axis="y", sides=8)

    model.box("clamp", (x - 1.9, CABLE - 1.9, z - 1.9), (x + 1.9, CABLE + 1.9, z + 1.9), m.painted(m.ORANGE, chips=0.05))
    model.drum("eye_z", (x, CABLE, 0), 1.3, z - 2.5, z + 2.5, m.brushed(m.COPPER, "z"), axis="z", sides=8)
    model.drum("eye_x", (0, CABLE, z), 1.24, x - 2.5, x + 2.5, m.brushed(m.COPPER, "x"), axis="x", sides=8)

    for index, radius in enumerate((2.6, 2.1, 2.6)):
        start = 41.9 + index * 0.9
        model.drum(f"upper_insulator_{index}", (x, 0, z), radius, start, start + 0.9, CERAMIC, axis="y", sides=8)

    model.box("top", (x - 1.2, 44.6, z - 1.2), (x + 1.2, 46, z + 1.2), FRAME)
    return model


def main():
    texture = Texture("block/grid_pole", size=128, density=2)
    model = Model(texture).extend(pole(texture), scale=1.0 / SCALE)
    texture.reserve(model)

    display = {
        **DISPLAY,
        "gui": {"rotation": [30, 225, 0], "translation": [0, -4.2, 0], "scale": [0.36] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [0.2] * 3},
        "fixed": {"translation": [0, -5, 0], "scale": [0.35] * 3},
    }

    print(model.save("grid_pass_pole", display, {"scale": SCALE, "origin": "corner"}))
    item_model("grid_pass_pole", "grid_pass_pole")
    rotations = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {
        f"facing={facing}": {"model": "eln2:block/grid_pass_pole", **({"y": angle} if angle else {})}
        for facing, angle in rotations.items()
    }
    target = ASSETS / "eln2/blockstates/grid_pass_pole.json"
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(texture.save())


if __name__ == "__main__":
    main()
