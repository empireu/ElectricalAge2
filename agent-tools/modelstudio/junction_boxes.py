"""The junction boxes for micro-grid cables and signal cables.

python agent-tools/modelstudio/junction_boxes.py
"""

import materials as m
from studio import Model, Texture, item_model

CENTER = 8.0

ENAMEL = (118, 128, 126)
LID = (142, 152, 148)
BAKELITE = (58, 40, 32)
BAKELITE_LID = (74, 52, 40)

BOLT = [
    "....yyy",
    "...yyy.",
    "..yyy..",
    ".yyyyyy",
    "...yyy.",
    "..yyy..",
    ".yyy...",
    ".yy....",
    ".y.....",
]

WAVE = [
    "..gg........",
    ".g..g.......",
    "g....g.....g",
    "......g...g.",
    ".......g.g..",
    "........g...",
]


def plain(color):
    return m.metal(color, grime=0.05, rough=0.01, edges=False, settle=0.0)


def symmetric(size, low, high):
    return (CENTER - size, low, CENTER - size), (CENTER + size, high, CENTER + size)


def glands(model, body, reach, width, height, material, nut):
    """A gland on every side, where the cables go in."""
    half = width / 2

    for name, axis, side in (("north", 2, -1), ("south", 2, 1), ("west", 0, -1), ("east", 0, 1)):
        def part(label, start, end, half_width, top, paint):
            low, high = [CENTER - half_width, 0.1, CENTER - half_width], [CENTER + half_width, top, CENTER + half_width]
            low[axis], high[axis] = sorted((CENTER + side * start, CENTER + side * end))
            model.box(f"{label}_{name}", low, high, paint, share=f"{label}_{'x' if axis == 0 else 'z'}")

        part("nut", body, body + reach * 0.45, half + 0.25, height + 0.25, nut)
        part("gland", body + reach * 0.45, body + reach, half, height, material)


def screws(model, offset, top, size, material):
    for index, (x, z) in enumerate(((-1, -1), (1, -1), (-1, 1), (1, 1))):
        center_x, center_z = CENTER + x * offset, CENTER + z * offset
        model.box(f"screw_{index}", (center_x - size, top, center_z - size),
                  (center_x + size, top + 0.15, center_z + size), material, share="screw", omit=("down",))


def power_box(texture):
    model = Model(texture)
    model.box("base", *symmetric(3.2, 0, 0.5), m.metal(m.DARK_IRON, grime=0.12))
    model.box("body", *symmetric(2.9, 0.5, 2.3), m.painted(ENAMEL, chips=0.05, grime=0.1))
    model.box("lid", *symmetric(3.05, 2.3, 2.8), m.decal(
        m.painted(LID, chips=0.04, grime=0.06), BOLT, {"y": (214, 168, 40)}, ("up",)
    ))
    glands(model, 2.9, 1.0, 2.2, 2.15, plain(m.RUBBER), m.metal(m.BRASS, grime=0.1, edges=False))
    screws(model, 2.5, 2.8, 0.3, m.metal(m.STEEL, grime=0.05, edges=False))
    return model


def signal_box(texture):
    model = Model(texture)
    model.box("base", *symmetric(2.2, 0, 0.4), m.metal(m.DARK_IRON, grime=0.12))
    model.box("body", *symmetric(1.95, 0.4, 1.5), plain(BAKELITE))
    model.box("lid", *symmetric(2.05, 1.5, 1.85), m.decal(
        plain(BAKELITE_LID), WAVE, {"g": (226, 190, 84)}, ("up",)
    ))
    glands(model, 1.95, 0.8, 1.2, 1.1, plain(m.RUBBER), m.metal(m.BRASS, grime=0.1, edges=False))
    screws(model, 1.65, 1.85, 0.22, m.metal(m.BRASS, grime=0.05, edges=False))
    return model


def main():
    for name, build, density in (("micro_grid_interface", power_box, 3), ("signal_grid_interface", signal_box, 4)):
        texture = Texture(f"block/grid/{name}", density=density)
        print(build(texture).save(f"grid/{name}"))
        print(texture.save())
        item_model(name, f"grid/{name}")


if __name__ == "__main__":
    main()
