"""Models of the pressure boiler, 3 blocks wide, 3 tall and 5 deep. It is drawn at half size and the game scales it up.

The drum lies along z on a brick firebox with five heat ports on each side. The front is in the south.
The feed water comes in at the back, the steam leaves the dome on top. The safety valve stands in front of the dome.
The tubes behind the grate are white, the game tints them with their temperature.

python agent-tools/modelstudio/pressure_boiler.py
"""

import materials as m
from studio import Model, Texture, item_model

DRUM = (12, 13, 0)
DOME = (12, 0, 12)
VALVE = (12, 0, 20)
FEED = (12, 4, 0)
BACK, FRONT = -8, 32

CLADDING = m.painted((44, 56, 52), grime=0.18, chips=0.03, edges=False)
BAND = m.metal(m.BRASS, grime=0.16, edges=False, settle=0.0)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
PLATE = m.metal(m.IRON, grime=0.22, rivets=6)
IRON = m.metal(m.IRON, grime=0.2, edges=False, settle=0.0)
STEEL = m.metal(m.STEEL, grime=0.14, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.22)
RED = m.painted((168, 52, 40), chips=0.05, edges=False)
BLUE = m.painted((52, 98, 158), chips=0.05, edges=False)
SOOT = m.metal((38, 32, 30), grime=0.3, edges=False, settle=0.0)
HOT = m.metal((236, 104, 34), grime=0.12, rough=0.04, edges=False, settle=0.0)
WHITE = m.metal((255, 255, 255), grime=0.08, rough=0.04, edges=False, settle=0.0)


def body(texture):
    model = Model(texture)
    model.box("bed", (1, 0, BACK + 0.6), (23, 1, FRONT - 0.4), FRAME)
    model.box("wall_west", (1.4, 1, BACK + 1.4), (4, 8.4, FRONT - 1.2), m.by_face(m.bricks, east=SOOT))
    model.box("wall_east", (20, 1, BACK + 1.4), (22.6, 8.4, FRONT - 1.2), m.by_face(m.bricks, west=SOOT))
    model.box("wall_back", (4, 1, BACK + 1.4), (20, 8.4, BACK + 4), m.bricks)
    model.box("floor", (4, 1, 18), (20, 1.4, FRONT - 1.25), SOOT)
    model.box("bridge", (4, 1, 17), (20, 8.4, 18), SOOT)
    model.box("front_west", (4, 1, FRONT - 3.6), (7, 8.4, FRONT - 1.2), m.bricks)
    model.box("front_east", (17, 1, FRONT - 3.6), (20, 8.4, FRONT - 1.2), m.bricks)
    model.box("lintel", (7, 7.4, FRONT - 3.6), (17, 8.4, FRONT - 1.2), m.bricks)

    model.box("coping_west", (1, 8.4, BACK + 1), (5.8, 9.2, FRONT - 0.8), FRAME, share="coping")
    model.box("coping_east", (18.2, 8.4, BACK + 1), (23, 9.2, FRONT - 0.8), FRAME, share="coping")

    # Grate:
    model.box("grate_top", (6.4, 7.2, FRONT - 1.2), (17.6, 8.2, FRONT - 0.6), FRAME, share="grate_level")
    model.box("grate_sill", (6.4, 1, FRONT - 1.2), (17.6, 2, FRONT - 0.6), FRAME, share="grate_level")
    model.box("grate_west", (6.4, 2, FRONT - 1.2), (7.4, 7.2, FRONT - 0.6), FRAME, share="grate_side")
    model.box("grate_east", (16.6, 2, FRONT - 1.2), (17.6, 7.2, FRONT - 0.6), FRAME, share="grate_side")

    for index in range(6):
        x = 8.4 + 1.32 * index
        model.box(f"grate_bar_{index}", (x, 2, FRONT - 1.1), (x + 0.6, 7.2, FRONT - 0.7), FRAME, share="grate_bar")

    for side, low, high in (("west", 0, 1.4), ("east", 22.6, 24)):
        for index in range(5):
            z = BACK + 8 * index
            model.box(f"heat_port_{side}_{index}", (low, 1, z + 1.6), (high, 7, z + 6.4), COPPER, share="heat_port")

        for index in range(4):
            z = BACK + 8 * index + 6.8
            x = low if side == "west" else 23
            model.box(f"buckstay_{side}_{index}", (x + (0.6 if side == "west" else 0), 1, z), (x + (1.4 if side == "west" else 0.4), 8.4, z + 2.4), FRAME, share="buckstay")

    # Drum:
    cap = m.radial(DRUM, "z", [(1.4, 0.75), (2.9, 1.05), (3.3, 0.6), (6.6, 0.95), (7.1, 0.7), (8, 1.05)], (92, 100, 98), rim=PLATE)
    model.drum("drum", DRUM, 7.7, BACK + 2, FRONT - 2, m.by_face(CLADDING), axis="z", sides=16)
    model.drum("cap_front", DRUM, 8, FRONT - 3, FRONT - 1.6, cap, axis="z", sides=16)
    model.drum("cap_back", DRUM, 8, BACK + 1.6, BACK + 3, cap, axis="z", sides=16)

    for index, z in enumerate((3.4, 11.4, 21.8)):
        model.drum(f"band_{index}", DRUM, 7.95, z, z + 1, BAND, axis="z", sides=16)

    manhole = m.radial(DRUM, "z", [(0.8, 1.1), (2.1, 0.85), (2.5, 1.1)], m.IRON, rim=IRON)
    model.drum("manhole", DRUM, 2.5, FRONT - 1.6, FRONT - 0.8, manhole, axis="z", sides=8)
    model.box("manhole_bar", (9, 12.6, FRONT - 0.8), (15, 13.4, FRONT - 0.3), FRAME)

    # Steam dome and outlet:
    dome = m.radial(DOME, "y", [(2.2, 0.8), (4, 1.0)], (92, 100, 98), rim=BAND)
    model.drum("dome", DOME, 3.8, 19.6, 22.2, dome, axis="y", sides=16)
    outlet = m.radial(DOME, "y", [(1.0, 0.18), (1.5, 1.0), (1.8, 0.7), (2.3, 1.1)], m.IRON, rim=RED)
    model.drum("outlet", DOME, 2.2, 22.2, 24, outlet, axis="y", sides=8)

    # Safety valve:
    model.drum("valve_seat", VALVE, 1.9, 20, 21.4, STEEL, axis="y", sides=8)
    model.drum("valve_body", VALVE, 1.1, 21.4, 23.2, BAND, axis="y", sides=8)
    model.drum("valve_cap", VALVE, 1.5, 23.2, 24, m.radial(VALVE, "y", [(0.8, 0.15), (1.5, 1.0)], m.IRON, rim=RED), axis="y", sides=8)
    model.box("valve_lever", (11.7, 22.2, 14.6), (12.3, 22.8, 20), RED)
    model.box("valve_weight", (11.2, 21, 15.9), (12.8, 22.1, 17.3), FRAME)

    # Feed water:
    face = m.radial(FEED, "z", [(1.0, 0.18), (1.5, 1.0), (1.8, 0.7), (2.3, 1.1)], m.IRON, rim=BLUE)
    model.drum("feed", FEED, 2.2, BACK, BACK + 0.8, face, axis="z", sides=8)
    model.drum("feed_pipe", FEED, 1.4, BACK + 0.8, BACK + 1.6, BLUE, axis="z", sides=8)
    return model


def tubes(texture, material=WHITE):
    model = Model(texture)

    for row, y in enumerate((3, 5.8)):
        for column in range(5):
            x = 7 + 2.5 * column + (1.25 if row else 0)

            if x > 17.5:
                continue

            model.drum(f"tube_{row}_{column}", (x, y, 0), 0.9, 18, FRONT - 2.4, material, axis="z", sides=8)

    return model


def main():
    texture = Texture("block/pressure_boiler/pressure_boiler", 512)
    parts = {"body": body(texture), "tubes": tubes(texture)}
    hot_tubes = tubes(texture, HOT)
    texture.reserve(*parts.values(), hot_tubes)

    for name, model in parts.items():
        print(model.save(f"pressure_boiler/{name}"))

    display = {
        "gui": {"rotation": [30, 40, 0], "translation": [0, -0.5, 0], "scale": [0.38] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [0.18] * 3},
        "fixed": {"translation": [0, 0, 0], "scale": [0.32] * 3},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.22] * 3},
    }
    inventory = Model(texture).extend(parts["body"], hot_tubes, offset=(-4, -4, -4))
    print(inventory.save("pressure_boiler/inventory", display))
    print(texture.save())
    item_model("pressure_boiler", "pressure_boiler/inventory")


if __name__ == "__main__":
    main()
