"""Model of the iron tank: a riveted vessel between two square plates, with a flange for a pipe on each side.

python agent-tools/modelstudio/iron_tank.py
"""

import materials as m
from studio import DISPLAY, Model, Texture

CENTER = (8, 8, 8)
SHELL_COLOR = (134, 138, 142)
SHELL = m.metal(SHELL_COLOR, grime=0.22, edges=False, settle=0.16, rivets=4)
FRAME = m.metal(m.DARK_IRON, grime=0.2, rivets=5)
POST = m.metal(m.DARK_IRON, grime=0.2)
STRAP = m.metal((88, 92, 96), grime=0.18, edges=False, settle=0.0)
FLANGE = m.metal((108, 112, 116), grime=0.18, edges=False, settle=0.0)
GLASS = m.metal((104, 152, 170), grime=0.05, edges=False, settle=0.5)
BRASS = m.metal(m.BRASS, grime=0.1, edges=False, settle=0.0)


def tank(texture):
    model = Model(texture)
    model.box("plate_bottom", (0.6, 0, 0.6), (15.4, 1.2, 15.4), FRAME)
    model.box("plate_top", (0.6, 14.4, 0.6), (15.4, 15.4, 15.4), FRAME)
    end = m.radial(CENTER, "y", [(8, 1.0)], SHELL_COLOR, rim=SHELL)
    model.drum("shell", CENTER, 6.6, 1.2, 14.4, end, axis="y", sides=16)

    for index, y in enumerate((3.0, 12.0)):
        band = m.radial(CENTER, "y", [(8, 1.0)], (88, 92, 96), rim=STRAP)
        model.drum(f"band_{index}", CENTER, 6.85, y, y + 0.8, band, axis="y", sides=16)

    for index, (x, z) in enumerate(((1.0, 1.0), (13.4, 1.0), (1.0, 13.4), (13.4, 13.4))):
        model.box(f"post_{index}", (x, 1.2, z), (x + 1.6, 14.4, z + 1.6), POST, share="post")

    for axis, first, second in (("x", "west", "east"), ("z", "north", "south")):
        face = m.radial(CENTER, axis, [(1.1, 0.22), (1.8, 0.7), (3.0, 1.0)], (108, 112, 116), rim=FLANGE)
        model.drum(f"flange_{first}", CENTER, 2.4, 0, 1.6, face, axis=axis, sides=8)
        model.drum(f"flange_{second}", CENTER, 2.4, 14.4, 16, face, axis=axis, sides=8)

    face = m.radial(CENTER, "y", [(1.1, 0.22), (1.8, 0.7), (3.0, 1.0)], (108, 112, 116), rim=FLANGE)
    model.drum("flange_top", CENTER, 2.4, 15.4, 16, face, axis="y", sides=8)

    for name, glass, holder in (("south", (14.1, 14.6), (13.0, 14.7)), ("north", (1.4, 1.9), (1.3, 3.0))):
        model.box(f"gauge_{name}", (11.2, 5.0, glass[0]), (12.0, 11.0, glass[1]), GLASS, share="gauge")
        model.box(f"gauge_low_{name}", (10.9, 4.4, holder[0]), (12.3, 5.0, holder[1]), BRASS, share="gauge_end")
        model.box(f"gauge_high_{name}", (10.9, 11.0, holder[0]), (12.3, 11.6, holder[1]), BRASS, share="gauge_end")

    return model


def main():
    texture = Texture("block/tanks/iron_tank", size=256, density=2)
    model = tank(texture)
    texture.reserve(model)
    print(model.save("tanks/iron_tank", DISPLAY))
    print(texture.save())


if __name__ == "__main__":
    main()
