"""Model of the power cell charger: a socket for a cell between two busbars, with a voltmeter in the south.

The terminals are on the floor, minus in the west and plus in the east.

python agent-tools/modelstudio/power_cell_charger.py
"""

import materials as m
from studio import Model, Texture, facing_blockstate

SOCKET = (8, 8, 8)
CASE = m.painted((66, 92, 86), grime=0.16, chips=0.02, rivets=5)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BLACK = m.metal((38, 38, 40), grime=0.12, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.16, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, grime=0.1, edges=False, settle=0.0)
PLUS = m.metal((176, 50, 40), edges=False, settle=0.0)
MINUS = m.metal((48, 78, 130), edges=False, settle=0.0)


def charger(texture):
    model = Model(texture)
    model.box("base", (1.4, 0, 1.4), (14.6, 1.6, 14.6), FRAME)
    model.box("case", (2, 1.6, 2), (14, 8.4, 14), CASE)
    model.box("lid", (1.7, 8.4, 1.7), (14.3, 9.4, 14.3), FRAME)

    well = m.radial(SOCKET, "y", [(2.7, 0.14), (3.2, 0.5), (4.4, 1.0)], (120, 124, 128), rim=BLACK)
    model.drum("socket", SOCKET, 4.0, 9.4, 11.4, well, axis="y", sides=16)
    ring = m.radial(SOCKET, "y", [(2.75, 0.12), (3.3, 0.9), (4.2, 1.1)], m.BRASS, rim=BRASS)
    model.drum("contact_ring", SOCKET, 3.5, 11.4, 11.8, ring, axis="y", sides=16)

    for name, x, color in (("minus", 2.4, MINUS), ("plus", 11.8, PLUS)):
        model.box(f"insulator_{name}", (x, 9.4, 7.1), (x + 1.8, 11.6, 8.9), BLACK, share="insulator")
        model.box(f"terminal_{name}", (x + 0.3, 11.6, 7.4), (x + 1.5, 12.6, 8.6), color)
        reach = (x + 0.6, 4.8) if name == "minus" else (11.2, x + 1.2)
        model.box(f"busbar_{name}", (reach[0], 11.0, 7.65), (reach[1], 11.5, 8.35), COPPER)

    for index in range(3):
        z = 3 + index * 3.6

        for name, x in (("right", 1.5), ("left", 13.9)):
            model.box(f"fin_{name}_{index}", (x, 3, z), (x + 0.6, 7.4, z + 2.6), m.fins(m.DARK_IRON, 2), share="fin")

    model.box("meter", (4.6, 3.2, 14), (9.4, 7.4, 14.5), m.metal((224, 216, 190), grime=0.06))
    model.box("meter_frame", (4.2, 2.8, 13.9), (9.8, 7.8, 14.3), BLACK)
    model.box("needle", (7.1, 4.2, 14.5), (7.4, 6.8, 14.6), m.metal((176, 40, 32), edges=False), ("z", -22.5, (7.25, 4.2, 14.5)))
    model.box("lamp", (11, 5.6, 14), (12.4, 7, 14.6), m.metal((112, 206, 96), grime=0.02, edges=False, settle=0.0))
    model.box("knob", (11, 3.4, 14), (12.4, 4.8, 14.8), BLACK)

    for name, low, high in (("minus", 0, 1.4), ("plus", 14.6, 16)):
        contact = (-0.02, 0.6) if name == "minus" else (15.4, 16.02)
        model.box(f"port_{name}", (low, 0, 6.6), (high, 2.4, 9.4), BLACK, share="port")
        model.box(f"port_contact_{name}", (contact[0], 0.2, 7), (contact[1], 1.5, 9), COPPER, share="port_contact")
        mark = MINUS if name == "minus" else PLUS
        model.box(f"port_mark_{name}", (low + 0.2, 2.4, 7), (high - 0.2, 2.9, 9), mark)

    return model


def main():
    texture = Texture("block/power_cell_charger/power_cell_charger", size=128, density=2)
    model = charger(texture)
    texture.reserve(model)
    print(model.save("power_cell_charger/power_cell_charger"))
    print(texture.save())
    facing_blockstate("power_cell_charger", "power_cell_charger/power_cell_charger", faces_player=False)


if __name__ == "__main__":
    main()
