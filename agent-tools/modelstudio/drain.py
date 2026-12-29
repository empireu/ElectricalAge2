"""Model of the drain, a basin with a grate on top and a pipe flange on each side.

python agent-tools/modelstudio/drain.py
"""

import materials as m
from studio import Model, Texture, item_model

CONCRETE = m.metal((132, 130, 126), grime=0.16, rough=0.08)
DARK = m.metal((26, 28, 30), edges=False, settle=0.0)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BAR = m.metal((86, 88, 92), grime=0.2, edges=False, settle=0.0)
FLANGE_COLOR = (104, 108, 112)
FLANGE = m.metal(FLANGE_COLOR, grime=0.16, edges=False, settle=0.0)


def body(texture):
    model = Model(texture)
    model.box("basin", (1.2, 0, 1.2), (14.8, 11, 14.8), CONCRETE)
    model.box("frame", (0.8, 11, 0.8), (15.2, 12, 15.2), FRAME)
    model.box("shaft", (2.4, 12, 2.4), (13.6, 12.1, 13.6), DARK, omit=("down",))

    for name, low, high in (
        ("north", (0.8, 12, 0.8), (15.2, 13, 2.4)), ("south", (0.8, 12, 13.6), (15.2, 13, 15.2)),
        ("west", (0.8, 12, 2.4), (2.4, 13, 13.6)), ("east", (13.6, 12, 2.4), (15.2, 13, 13.6)),
    ):
        model.box(f"rim_{name}", low, high, FRAME, share="rim_z" if name in ("north", "south") else "rim_x")

    for index in range(6):
        x = 3.3 + index * 1.7
        model.box(f"bar_{index}", (x, 12.2, 2.4), (x + 0.9, 12.9, 13.6), BAR, share="bar")

    model.box("cross_bar", (2.4, 12.1, 7.5), (13.6, 12.7, 8.5), BAR)

    for name, axis, center, neck, plate in (
        ("south", "z", (8, 8, 0), (14.8, 15), (15, 16)), ("north", "z", (8, 8, 0), (1, 1.2), (0, 1)),
        ("west", "x", (0, 8, 8), (1, 1.2), (0, 1)), ("east", "x", (0, 8, 8), (14.8, 15), (15, 16)),
    ):
        face = m.radial(center, axis, [(1.5, 0.2), (2.4, 0.7), (4.5, 1.0)], FLANGE_COLOR, rim=FLANGE)
        model.drum(f"neck_{name}", center, 2.4, *neck, FLANGE, axis=axis, sides=8)
        model.drum(f"flange_{name}", center, 3.0, *plate, face, axis=axis, sides=8)

    return model


def main():
    texture = Texture("block/drain/drain", size=128)
    print(body(texture).save("drain/drain"))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("drain", "drain/drain")
