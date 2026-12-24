"""Models of the distillation parts, which stand on top of each other: the column and its insulated and condensing modules.

A module has a socket for a conduit on the floor and a flange for a pipe in the middle of each side.

python agent-tools/modelstudio/distillation.py
"""

import materials as m
from studio import DISPLAY, Model, Texture

AXIS = (8, 8, 8)
SHELL_COLOR = (116, 130, 138)
SHELL = m.metal(SHELL_COLOR, grime=0.18, edges=False, settle=0.0)
FLANGE_COLOR = (92, 98, 104)
FLANGE = m.metal(FLANGE_COLOR, grime=0.2, edges=False, settle=0.0)
JACKET_COLOR = (190, 184, 166)
JACKET = m.metal(JACKET_COLOR, grime=0.16, rough=0.05, edges=False, settle=0.0)
STRAP = m.metal((150, 150, 150), grime=0.14, edges=False, settle=0.0)
FIN = m.metal((186, 192, 198), grime=0.12, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.2, rivets=4)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)


def vessel(texture, name, radius, color, material):
    model = Model(texture)
    top = m.radial(AXIS, "y", [(2.0, 0.2), (3.0, 0.7), (8.4, 1.0)], color, rim=material)
    model.drum(f"{name}_shell", AXIS, radius, 1.2, 14.8, top, axis="y", sides=16)

    for end, y in (("bottom", 0), ("top", 14.8)):
        face = m.radial(AXIS, "y", [(2.0, 0.2), (3.0, 0.65), (8.4, 1.0)], FLANGE_COLOR, rim=FLANGE)
        model.drum(f"flange_{end}", AXIS, 7.6, y, y + 1.2, face, axis="y", sides=16)

    for index, (x, z) in enumerate(((-1, -1), (1, -1), (-1, 1), (1, 1))):
        for end, y in (("bottom", 1.2), ("top", 14.2)):
            low = (8 + x * 5.0 - 0.45, y, 8 + z * 5.0 - 0.45)
            model.box(f"bolt_{end}_{index}", low, (low[0] + 0.9, y + 0.6, low[2] + 0.9), BOLT, share="bolt")

    return model


def add_ports(model):
    face = {
        axis: m.radial(AXIS, axis, [(1.1, 0.25), (1.9, 0.75), (3.0, 1.0)], (124, 130, 136), rim=FLANGE) for axis in "xz"
    }

    for name, axis, start, end in (("north", "z", 0, 2.4), ("south", "z", 13.6, 16), ("west", "x", 0, 2.4), ("east", "x", 13.6, 16)):
        model.drum(f"port_{name}", AXIS, 2.4, start, end, face[axis], axis=axis, sides=8)

    model.box("socket_north", (6, 0, 0), (10, 2.8, 2.6), COPPER, omit=("down",), share="socket")
    model.box("socket_south", (6, 0, 13.4), (10, 2.8, 16), COPPER, omit=("down",), share="socket")
    model.box("socket_west", (0, 0, 6), (2.6, 2.8, 10), COPPER, omit=("down",), share="socket_side")
    model.box("socket_east", (13.4, 0, 6), (16, 2.8, 10), COPPER, omit=("down",), share="socket_side")


def column(texture):
    model = vessel(texture, "column", 6.4, SHELL_COLOR, SHELL)

    for index, y in enumerate((4.4, 8.0, 11.6)):
        band = m.radial(AXIS, "y", [(8, 1.0)], FLANGE_COLOR, rim=FLANGE)
        model.drum(f"tray_{index}", AXIS, 6.7, y - 0.35, y + 0.35, band, axis="y", sides=16)

    model.box("glass_frame", (6.7, 2.8, 14.1), (9.3, 13.2, 14.8), FLANGE)
    model.box("glass", (7.3, 3.4, 14.8), (8.7, 12.6, 14.95), m.metal((94, 140, 158), grime=0.05, edges=False, settle=0.4))
    return model


def insulated(texture):
    model = vessel(texture, "insulated", 7.0, JACKET_COLOR, JACKET)

    for index, y in enumerate((3.6, 11.6)):
        band = m.radial(AXIS, "y", [(8, 1.0)], (150, 150, 150), rim=STRAP)
        model.drum(f"strap_{index}", AXIS, 7.2, y, y + 0.8, band, axis="y", sides=16)

    add_ports(model)
    return model


def condenser(texture):
    model = vessel(texture, "condenser", 5.2, SHELL_COLOR, SHELL)

    for index in range(7):
        y = 2.5 + index * 1.75
        fin = m.radial(AXIS, "y", [(5.4, 0.8), (8, 1.0)], (186, 192, 198), rim=FIN)
        model.drum(f"fin_{index}", AXIS, 7.2, y, y + 0.55, fin, axis="y", sides=8)

    add_ports(model)
    return model


def main():
    texture = Texture("block/distillation/distillation", size=256, density=2)

    parts = {
        "distillation_column": column(texture),
        "insulated_distillation_module": insulated(texture),
        "condenser_distillation_module": condenser(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"distillation/{name}", DISPLAY))

    print(texture.save())


if __name__ == "__main__":
    main()
