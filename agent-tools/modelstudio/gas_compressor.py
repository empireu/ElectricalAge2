"""Model of the gas compressor, a crankcase with two finned cylinders. The shaft or the cable goes from left to right.

The gas comes in at the front in the south and leaves at the back in the north.

python agent-tools/modelstudio/gas_compressor.py
"""

import materials as m
from studio import Model, Texture

CENTER = (8, 8, 8)
CASE_COLOR = (74, 104, 96)
CASE = m.painted(CASE_COLOR, chips=0.04, grime=0.14)
CASE_ROUND = m.painted(CASE_COLOR, chips=0.03, grime=0.14)
DARK = m.metal(m.DARK_IRON, grime=0.18)
FIN = m.metal((150, 154, 158), grime=0.14, edges=False, settle=0.0)
HEAD = m.metal((112, 116, 122), grime=0.16)
FLANGE_COLOR = (104, 108, 112)
FLANGE = m.metal(FLANGE_COLOR, grime=0.16, edges=False, settle=0.0)
PIPE = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
WHEEL = m.metal((96, 100, 106), grime=0.14, edges=False, settle=0.0)


def body(texture):
    model = Model(texture)
    model.box("base", (1.0, 0, 2.0), (15.0, 1.4, 14.0), DARK)
    model.box("case_low", (2.6, 1.4, 4.0), (12.0, 4.4, 12.0), CASE)
    model.drum("case", CENTER, 4.2, 2.6, 12.0, m.radial(CENTER, "x", [(1.4, 0.4), (2.2, 0.8), (5, 1.0)], CASE_COLOR,
               rim=CASE_ROUND), axis="x", sides=16)

    for name, x in (("a", 4.9), ("b", 9.7)):
        axis = (x, 0, 8)
        model.drum(f"cylinder_{name}", axis, 1.5, 11.6, 14.6, HEAD, axis="y", sides=8, omit=("down", "up"))

        for index in range(3):
            y = 12.0 + 0.95 * index
            model.drum(f"fin_{name}_{index}", axis, 2.2, y, y + 0.45, FIN, axis="y", sides=8)

        model.box(f"head_{name}", (x - 1.9, 14.6, 6.1), (x + 1.9, 15.8, 9.9), HEAD, share="head")

    for name, z, plate, neck in (("out", 0, (0.0, 1.2), (1.2, 4.2)), ("in", 16, (14.8, 16.0), (11.8, 14.8))):
        center = (8, 8, 0)
        face = m.radial(center, "z", [(1.5, 0.2), (2.4, 0.7), (4.5, 1.0)], FLANGE_COLOR, rim=FLANGE)
        model.drum(f"neck_{name}", center, 2.3, *neck, FLANGE, sides=8)
        model.drum(f"flange_{name}", center, 3.6, *plate, face, sides=8)

    model.box("riser_out", (6.7, 10.0, 2.0), (7.9, 15.2, 3.2), PIPE, share="riser")
    model.box("bend_out", (6.7, 14.2, 3.2), (7.9, 15.4, 6.1), PIPE, share="bend")
    model.box("riser_in", (6.7, 10.0, 12.8), (7.9, 15.2, 14.0), PIPE, share="riser")
    model.box("bend_in", (6.7, 14.2, 9.9), (7.9, 15.4, 12.8), PIPE, share="bend")
    return model


def wheel(texture):
    model = Model(texture)
    faces = m.radial(CENTER, "x", [(1.2, 1.1), (1.8, 0.7), (4.4, 0.4), (4.8, 0.75), (6.2, 1.1)], (120, 124, 130),
                     spokes=5, spoke_color=(120, 124, 130), spoke_range=(1.6, 4.6), rim=WHEEL)
    model.drum("wheel", CENTER, 5.6, 12.8, 14.4, faces, axis="x", sides=16)
    return model


def main():
    texture = Texture("block/gas_compressor/gas_compressor", size=256, density=2)
    parts = {"body": body(texture), "wheel": wheel(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"gas_compressor/{name}"))

    print(texture.save())


if __name__ == "__main__":
    main()
