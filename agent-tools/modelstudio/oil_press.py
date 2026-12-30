"""Model of the Oil Press work-box machine. A screw expeller press with a top hopper and rear flywheel.

The oil leaves through the front flange (north, z = 0). The shaft or cable runs along X.

python agent-tools/modelstudio/oil_press.py
"""

import math

import materials as m
from menu import DARK as MENU_DARK
from menu import SLOT, Menu
from studio import Model, Texture

BASE_TOP = 1.3
CAGE_BARS = 8
CAGE_RADIUS = 2.45
BAR_SIZE = 0.8
PROGRESS_ARROW = (212, 160, 54, 255)

CENTER = (8, 8, 8)
FRAME_COLOR = (74, 92, 68)
FRAME = m.painted(FRAME_COLOR, chips=0.05, grime=0.16)
DARK = m.metal(m.DARK_IRON, grime=0.18)
IRON = m.metal(m.IRON, grime=0.18, rivets=8)
BRONZE = m.metal((176, 126, 70), grime=0.16, edges=True)
BRASS = m.metal(m.BRASS, grime=0.12, settle=0.0)
WHEEL = m.metal((96, 100, 106), grime=0.14, edges=False, settle=0.0)


def body(texture):
    model = Model(texture)
    model.box("base", (1.0, 0.0, 1.4), (15.0, BASE_TOP, 14.6), DARK)
    model.box("gearbox", (2.4, BASE_TOP, 4.2), (12.0, 5.0, 12.6), FRAME)
    model.box("support_front", (4.6, BASE_TOP, 1.8), (11.4, 4.6, 4.2), DARK)

    for index in range(CAGE_BARS):
        angle = math.tau * (index + 0.5) / CAGE_BARS
        x, y = 8.0 + CAGE_RADIUS * math.cos(angle), 7.8 + CAGE_RADIUS * math.sin(angle)
        model.box(
            f"bar_{index}", (x - BAR_SIZE / 2, y - BAR_SIZE / 2, 2.4), (x + BAR_SIZE / 2, y + BAR_SIZE / 2, 11.4), IRON,
            share="bar"
        )

    model.drum("collar_middle", (8.0, 7.8, 0.0), 2.9, 7.0, 9.0, BRONZE, axis="z", sides=16)
    model.drum("collar_front", (8.0, 7.8, 0.0), 3.1, 1.4, 2.4, BRONZE, axis="z", sides=16)
    model.drum("collar_back", (8.0, 7.8, 0.0), 3.1, 11.4, 12.4, BRONZE, axis="z", sides=16)

    outlet_face = m.radial((8.0, 5.0, 0.0), "z", [(1.1, 0.25), (1.7, 0.8), (2.6, 1.05)], (176, 126, 70), rim=BRASS)
    model.drum("oil_spout", (8.0, 5.0, 0.0), 2.4, 0.0, 1.4, outlet_face, axis="z", sides=8)
    model.box("drip_pan", (5.0, 5.0, 4.4), (11.0, 5.3, 11.2), BRONZE)

    model.box("hopper_neck", (6.0, 10.2, 5.6), (10.0, 11.6, 9.6), BRONZE)
    model.box("hopper_mid", (4.8, 11.6, 4.6), (11.2, 13.8, 10.6), BRONZE)
    model.box("hopper_floor", (4.9, 13.8, 4.7), (11.1, 14.1, 10.5), DARK)
    model.box("hopper_wall_front", (4.0, 13.6, 3.8), (12.0, 15.2, 4.7), IRON)
    model.box("hopper_wall_back", (4.0, 13.6, 10.5), (12.0, 15.2, 11.4), IRON)
    model.box("hopper_wall_left", (4.0, 13.6, 4.7), (4.9, 15.2, 10.5), IRON)
    model.box("hopper_wall_right", (11.1, 13.6, 4.7), (12.0, 15.2, 10.5), IRON)

    model.box("cake_chute", (6.0, 5.4, 12.4), (10.0, 9.2, 14.4), DARK)
    return model


def screw(texture):
    model = Model(texture)
    model.drum("auger_shaft", (8.0, 7.8, 0.0), 0.75, 1.0, 13.8, IRON, axis="z", sides=8)

    for index in range(4):
        z0 = 2.8 + index * 2.2
        model.box(f"flight_a_{index}", (6.2, 7.3, z0), (9.8, 8.3, z0 + 0.65), BRASS, share="flight_x")
        model.box(f"flight_b_{index}", (7.5, 6.0, z0 + 1.1), (8.5, 9.6, z0 + 1.75), BRASS, share="flight_y")

    return model


def wheel(texture):
    model = Model(texture)
    faces = m.radial(
        CENTER,
        "x",
        [(1.2, 1.1), (1.8, 0.7), (4.4, 0.4), (4.8, 0.75), (6.0, 1.1)],
        (120, 124, 130),
        spokes=5,
        spoke_color=(120, 124, 130),
        spoke_range=(1.6, 4.4),
        rim=WHEEL,
    )
    model.drum("wheel", CENTER, 5.4, 12.8, 14.4, faces, axis="x", sides=16)
    return model


def draw_menu():
    menu = Menu()
    menu.slots(36, 35, 1, 1)
    menu.arrow(61, 37, SLOT, length=34)
    menu.arrow(176, 0, PROGRESS_ARROW, length=34)
    menu.slots(104, 35, 1, 1)
    menu.recess(136, 22, 18, 44)

    for step in range(1, 4):
        y = 12 + 42 * step // 4
        menu.draw.rectangle((176, y, 176 + (6 if step == 2 else 3), y), fill=MENU_DARK)

    menu.player_slots()
    menu.save("oil_press")


def main():
    texture = Texture("block/oil_press/oil_press", size=256, density=2)
    parts = {"body": body(texture), "screw": screw(texture), "wheel": wheel(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"oil_press/{name}"))

    print(texture.save())
    draw_menu()


if __name__ == "__main__":
    main()
