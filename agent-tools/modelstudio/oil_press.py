"""Model of the Oil Press work-box machine. A screw expeller press with a top hopper and rear flywheel.

The oil leaves through the front flange (north, z = 0). The shaft or cable runs along X.

python agent-tools/modelstudio/oil_press.py
"""

import materials as m
from studio import Model, Texture

CENTER = (8, 8, 8)
FRAME_COLOR = (74, 92, 68)
FRAME = m.painted(FRAME_COLOR, chips=0.05, grime=0.16)
DARK = m.metal(m.DARK_IRON, grime=0.18)
IRON = m.metal(m.IRON, grime=0.18, rivets=8)
BARREL = m.fins(m.IRON, 2, horizontal=False, gap=0.55)
BRONZE = m.metal((176, 126, 70), grime=0.16, edges=True)
BRASS = m.metal(m.BRASS, grime=0.12, settle=0.0)
WHEEL = m.metal((96, 100, 106), grime=0.14, edges=False, settle=0.0)


def body(texture):
    model = Model(texture)
    model.box("base", (1.0, 0.0, 1.4), (15.0, 1.5, 14.6), DARK)
    model.box("gearbox", (2.4, 1.5, 4.2), (12.0, 6.2, 12.6), FRAME)
    model.box("support_front", (4.6, 1.5, 1.8), (11.4, 5.4, 4.2), DARK)

    model.drum("barrel", (8.0, 7.8, 0.0), 2.55, 2.4, 11.4, BARREL, axis="z", sides=16)
    model.drum("collar_front", (8.0, 7.8, 0.0), 3.1, 1.4, 2.4, BRONZE, axis="z", sides=16)
    model.drum("collar_back", (8.0, 7.8, 0.0), 3.1, 11.4, 12.4, BRONZE, axis="z", sides=16)

    outlet_face = m.radial((8.0, 5.0, 0.0), "z", [(1.1, 0.25), (1.7, 0.8), (2.6, 1.05)], (176, 126, 70), rim=BRASS)
    model.drum("oil_spout", (8.0, 5.0, 0.0), 2.4, 0.0, 1.4, outlet_face, axis="z", sides=8)
    model.box("drip_pan", (5.4, 1.5, 1.4), (10.6, 2.6, 4.0), BRONZE)

    model.box("hopper_neck", (6.0, 10.2, 5.6), (10.0, 11.6, 9.6), BRONZE)
    model.box("hopper_mid", (4.8, 11.6, 4.6), (11.2, 13.8, 10.6), BRONZE)
    model.box("hopper_rim", (4.0, 13.8, 3.8), (12.0, 15.2, 11.4), IRON)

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


def main():
    texture = Texture("block/oil_press/oil_press", size=256, density=2)
    parts = {"body": body(texture), "screw": screw(texture), "wheel": wheel(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"oil_press/{name}"))

    print(texture.save())


if __name__ == "__main__":
    main()
