"""Model of a lead chamber: a box of soldered lead sheets in a wooden frame, with an opening to the next chamber on each side.

python agent-tools/modelstudio/lead_chamber.py
"""

import materials as m
from studio import DISPLAY, Model, Texture

CENTER = (8, 8, 8)
LEAD_COLOR = (104, 110, 126)
LEAD = m.metal(LEAD_COLOR, grime=0.3, rough=0.05, edges=False, settle=0.2)
SOLDER = m.metal((150, 156, 168), grime=0.16, edges=False, settle=0.0)
FLANGE = m.metal((84, 90, 104), grime=0.2, edges=False, settle=0.0)
TIMBER = m.wood((118, 86, 54))
STRAP = m.metal(m.DARK_IRON, grime=0.2)


def chamber(texture):
    model = Model(texture)
    model.box("sheets", (0.8, 0.8, 0.8), (15.2, 15.2, 15.2), LEAD)

    for index, (x, z) in enumerate(((0, 0), (13.6, 0), (0, 13.6), (13.6, 13.6))):
        model.box(f"post_{index}", (x, 0, z), (x + 2.4, 16, z + 2.4), TIMBER, share="post")

    for index, (y, z) in enumerate(((0, 0), (13.8, 0), (0, 13.8), (13.8, 13.8))):
        model.box(f"beam_x_{index}", (2.4, y, z), (13.6, y + 2.2, z + 2.2), TIMBER, share="beam_x")

    for index, (x, y) in enumerate(((0, 0), (13.8, 0), (0, 13.8), (13.8, 13.8))):
        model.box(f"beam_z_{index}", (x, y, 2.4), (x + 2.2, y + 2.2, 13.6), TIMBER, share="beam_z")

    for name, x in (("a", 4.0), ("b", 11.4)):
        model.box(f"seam_x_{name}", (x, 0.5, 0.5), (x + 0.6, 15.5, 15.5), SOLDER, share="seam_x")
        model.box(f"seam_z_{name}", (0.5, 0.56, x), (15.5, 15.44, x + 0.6), SOLDER, share="seam_z")

    for axis, ends in (("x", ("west", "east")), ("y", ("bottom", "top")), ("z", ("north", "south"))):
        rings = [(1.7, 0.18), (2.2, 0.55), (3.2, 1.0)]
        face = m.radial(CENTER, axis, rings, (84, 90, 104), rim=FLANGE)
        model.drum(f"opening_{ends[0]}", CENTER, 2.9, 0, 0.8, face, axis=axis, sides=8)
        model.drum(f"opening_{ends[1]}", CENTER, 2.9, 15.2, 16, face, axis=axis, sides=8)

    for index, (x, z) in enumerate(((0, 0), (13.4, 0), (0, 13.4), (13.4, 13.4))):
        low = (x - 0.05 if x == 0 else x, 3.0, z - 0.05 if z == 0 else z)
        model.box(f"strap_{index}", low, (low[0] + 2.65, 4.0, low[2] + 2.65), STRAP, share="strap")

    return model


def main():
    texture = Texture("block/lead_chamber/lead_chamber", size=256, density=2)
    model = chamber(texture)
    texture.reserve(model)
    print(model.save("lead_chamber/lead_chamber", DISPLAY))
    print(texture.save())


if __name__ == "__main__":
    main()
