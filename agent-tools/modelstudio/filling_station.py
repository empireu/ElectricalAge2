"""Models of the filling station: a low cabinet with a turntable on top, and an arm with a nozzle above it.

The container stands on the turntable, one block above the station. The arm and the nozzle are drawn one block higher too.
The pipe is at the back in the north. The shaft or the cable goes from left to right.

python agent-tools/modelstudio/filling_station.py
"""

import materials as m
from menu import SLOT, Menu
from studio import Model, Texture

CENTER = (8, 8, 8)
SHELL_COLOR = (150, 96, 44)
SHELL = m.painted(SHELL_COLOR, chips=0.03, grime=0.16)
DARK = m.metal(m.DARK_IRON, grime=0.18, rivets=5)
STEEL = m.metal(m.STEEL, grime=0.14, edges=False)
FLANGE_COLOR = (104, 108, 112)
FLANGE = m.metal(FLANGE_COLOR, grime=0.16, edges=False, settle=0.0)
PIPE = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
RUBBER = m.metal((40, 41, 44), grime=0.1, edges=False, settle=0.0)
DRAWN_ARROW = (110, 190, 120, 255)

DIAL = [
    "..XXXX..",
    ".XWWWWX.",
    "XWWWWRWX",
    "XWWWRWWX",
    "XWWRWWWX",
    "XWWWWWWX",
    ".XWWWWX.",
    "..XXXX..",
]


def body(texture):
    model = Model(texture)
    model.box("base", (0.8, 0, 1.6), (15.2, 1.6, 14.6), DARK)
    model.box("cabinet", (1.8, 1.6, 2.4), (14.2, 12.6, 13.6), SHELL)

    for name, low, high in (("left", 1.0, 1.8), ("right", 14.2, 15.0)):
        face = m.radial(CENTER, "x", [(1.2, 0.3), (2.2, 0.75), (3, 1.0)], FLANGE_COLOR, rim=FLANGE)
        model.drum(f"bearing_{name}", CENTER, 2.6, low, high, face, axis="x", sides=8)

    model.box("panel", (3.0, 4.2, 13.6), (13.0, 11.4, 14.1), DARK)
    dial = m.decal(m.metal((44, 46, 50), grime=0.08), DIAL, {
        "X": (150, 152, 156), "W": (232, 228, 214), "R": (190, 40, 34)
    }, ("south",))
    model.box("gauge", (3.8, 6.0, 14.1), (8.2, 10.4, 14.6), dial)
    model.box("switch_plate", (9.4, 6.0, 14.1), (12.2, 10.4, 14.4), STEEL)
    model.box("switch", (10.3, 7.6, 14.4), (11.3, 10.0, 15.3), m.metal(m.RED, grime=0.1, edges=False, settle=0.0))

    center = (8, 8, 0)
    face = m.radial(center, "z", [(1.5, 0.2), (2.4, 0.7), (4.5, 1.0)], FLANGE_COLOR, rim=FLANGE)
    model.drum("neck", center, 2.3, 1.2, 2.4, FLANGE, sides=8)
    model.drum("flange", center, 3.6, 0, 1.2, face, sides=8)

    model.box("deck", (0.8, 12.6, 1.6), (15.2, 14.2, 14.6), DARK)
    table = m.radial(CENTER, "y", [(1.4, 0.6), (5.6, 0.95), (6.2, 0.6), (7.2, 1.0)], (120, 124, 130), rim=STEEL)
    model.drum("turntable", CENTER, 7.0, 14.2, 15.98, table, axis="y")
    model.box("post_foot", (6.2, 14.1, 0.2), (9.8, 15.9, 1.6), DARK)
    return model


def arm(texture):
    model = Model(texture)
    model.box("post", (6.8, 0, 0.1), (9.2, 17.0, 1.3), SHELL)
    model.box("beam", (6.8, 17.0, 0.1), (9.2, 18.6, 9.4), SHELL)
    model.box("hose_back", (9.2, 4.0, 0.3), (10.2, 17.9, 1.3), RUBBER)
    model.box("hose_top", (9.2, 17.0, 1.3), (10.2, 17.9, 8.6), RUBBER)
    model.box("clamp", (9.1, 9.2, 0.15), (10.5, 10.2, 1.45), STEEL)
    return model


def nozzle(texture):
    model = Model(texture)
    model.drum("head", CENTER, 1.7, 17.2, 19.2, FLANGE, axis="y", sides=8)
    model.drum("tube", CENTER, 0.8, 15.7, 17.2, PIPE, axis="y", sides=8)
    return model


def draw_menu():
    menu = Menu()
    menu.recess(25, 16, 14, 42)
    menu.slots(80, 29, 1, 1)
    menu.recess(103, 16, 14, 42)
    menu.arrow(45, 31, SLOT, length=28)
    menu.arrow(176, 0, DRAWN_ARROW, length=28)
    arrow = menu.image.crop((176, 0, 204, 12)).transpose(0)
    menu.image.paste(arrow, (176, 12))
    empty_arrow = menu.image.crop((45, 31, 73, 43)).transpose(0)
    menu.image.paste(empty_arrow, (176, 24))
    menu.player_slots()
    menu.save("filling_station")


def main():
    texture = Texture("block/filling_station/filling_station", size=256, density=2)
    parts = {"body": body(texture), "arm": arm(texture), "nozzle": nozzle(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"filling_station/{name}"))

    print(texture.save())
    draw_menu()


if __name__ == "__main__":
    main()
