"""Model of the centrifugal pump. The shaft enters from the north, at z = 0, and turns around the z axis.

The hose is one block long and repeated by the game, down to the strainer.

python agent-tools/modelstudio/centrifugal_pump.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 8, 0)
SUCTION = (8, 0, 8)
PAINT = (52, 104, 150)

FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
PAINTED = m.painted(PAINT, grime=0.12)
SHAFT_STEEL = m.brushed(m.STEEL, "z")
BOLTS = m.metal(m.PALE, edges=False, settle=0.0)


def flange_bolts(model, name, axis, center, radius, start, end):
    along = "xyz".index(axis)
    across = [index for index in range(3) if index != along]

    for index, (first, second) in enumerate(((-1, -1), (-1, 1), (1, -1), (1, 1))):
        low, high = [0, 0, 0], [0, 0, 0]
        low[along], high[along] = start, end

        for direction, sign in zip(across, (first, second)):
            middle = center[direction] + sign * radius
            low[direction], high[direction] = middle - 0.3, middle + 0.3

        model.box(f"{name}_{index}", low, high, BOLTS, share=name)


def body(texture):
    model = Model(texture)

    model.box("skid_left", (2.5, 0, 1), (4, 1.2, 14.5), FRAME, share="skid")
    model.box("skid_right", (12, 0, 1), (13.5, 1.2, 14.5), FRAME, share="skid")
    model.box("cross_front", (4, 0.2, 2.6), (12, 1, 4), FRAME, share="cross")
    model.box("cross_back", (4, 0.2, 12.4), (12, 1, 13.8), FRAME, share="cross")

    # Bearing bracket:
    model.box("pedestal", (6, 1, 2.8), (10, 5.8, 6.2), CASTING)
    housing = m.radial(AXIS, "z", [(1.1, 0.35), (2.0, 0.9), (2.8, 1.1)], m.IRON, rim=CASTING)
    model.drum("housing", AXIS, 2.6, 2.4, 7.2, housing, axis="z", sides=8)
    model.drum("housing_cap", AXIS, 3.1, 2.2, 3.0, m.radial(AXIS, "z", [(1.1, 0.35), (3.2, 0.9)], m.STEEL), axis="z", sides=8)
    model.box("oil_cup", (7.4, 10.6, 4), (8.6, 12, 5.2), m.metal(m.BRASS, settle=0.0))

    # Volute:
    face = m.radial(AXIS, "z", [(1.6, 0.8), (2.0, 0.55), (4.4, 1.0), (4.9, 0.75), (5.8, 1.05)], PAINT, rim=PAINTED)
    model.drum("volute", AXIS, 5.7, 7.6, 12.4, face, axis="z", sides=16)
    rim = m.radial(AXIS, "z", [(5.0, 0.7), (6.4, 0.9)], m.IRON)
    model.drum("split_flange", AXIS, 6.2, 7.0, 7.6, rim, axis="z", sides=16)
    cover = m.radial(AXIS, "z", [(1.0, 0.9), (1.4, 0.6), (3.0, 1.0)], m.PALE)
    model.drum("cover", AXIS, 3.2, 12.4, 13.0, cover, axis="z", sides=8)
    model.box("arrow_stem", (7.6, 9.4, 13), (8.4, 10.8, 13.05), m.metal(m.BRASS, edges=False, settle=0.0), omit=("north",))

    # Suction elbow from below:
    pipe = m.radial(SUCTION, "y", [(2.4, 1.0)], PAINT, rim=PAINTED)
    model.drum("suction", SUCTION, 2.2, 0.9, 3.6, pipe, axis="y", sides=8)
    plate = m.radial(SUCTION, "y", [(1.4, 0.3), (3.4, 1.0)], m.IRON)
    model.drum("suction_flange", SUCTION, 3.1, 0.02, 0.9, plate, axis="y", sides=8)

    # Discharge upwards:
    top = (8, 0, 10)
    riser = m.radial(top, "y", [(2.0, 0.4), (2.6, 1.0)], PAINT, rim=PAINTED)
    model.drum("riser", top, 2.1, 12.6, 15, riser, axis="y", sides=8)
    mouth = m.radial(top, "y", [(1.4, 0.25), (3.2, 1.0)], m.IRON)
    model.drum("riser_flange", top, 3.0, 15, 16, mouth, axis="y", sides=8)
    flange_bolts(model, "riser_bolt", "y", top, 1.55, 14.7, 15)

    # Discharge towards the player:
    outlet = m.radial(AXIS, "z", [(2.0, 0.4), (2.6, 1.0)], PAINT, rim=PAINTED)
    model.drum("outlet", AXIS, 2.1, 13, 15, outlet, axis="z", sides=8)
    outlet_mouth = m.radial(AXIS, "z", [(1.4, 0.25), (3.2, 1.0)], m.IRON)
    model.drum("outlet_flange", AXIS, 3.0, 15, 16, outlet_mouth, axis="z", sides=8)
    flange_bolts(model, "outlet_bolt", "z", AXIS, 1.55, 14.7, 15)

    # Drain cock and gauge:
    model.box("gauge_stem", (13.0, 9.6, 9.6), (13.8, 10.2, 10.2), m.metal(m.BRASS, settle=0.0))
    model.box("gauge", (13.8, 8.8, 8.8), (14.4, 11, 11), m.by_face(FRAME, east=m.metal((226, 222, 206), edges=True, settle=0.0)))
    return model


def rotor(texture):
    model = Model(texture)
    model.box("shaft", (7, 7, 0), (9, 9, 7), SHAFT_STEEL)
    coupling = m.radial(AXIS, "z", [(1.4, 0.7), (1.9, 1.0), (2.6, 0.8), (3.0, 1.05)], m.STEEL)
    model.drum("coupling", AXIS, 2.9, 0.5, 1.5, coupling, axis="z", sides=8)
    flange_bolts(model, "coupling_bolt", "z", AXIS, 1.5, 0.2, 0.5)
    return model


def hose(texture):
    model = Model(texture)
    model.box("hose", (6.7, 0, 6.7), (9.3, 16, 9.3), m.fins((58, 60, 62), 8), omit=("up", "down"))
    return model


def strainer(texture):
    model = Model(texture)
    model.box("collar", (6.3, 14, 6.3), (9.7, 16, 9.7), m.metal(m.BRASS, grime=0.2))
    model.box("basket", (6, 8, 6), (10, 14, 10), m.fins(m.IRON, 3))
    model.box("bottom", (5.8, 7.4, 5.8), (10.2, 8, 10.2), FRAME)
    return model


def main():
    texture = Texture("block/centrifugal_pump/centrifugal_pump", size=128, density=2)
    parts = {
        "body": body(texture),
        "rotor": rotor(texture),
        "hose": hose(texture),
        "strainer": strainer(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"centrifugal_pump/{name}"))

    inventory = Model(texture).extend(parts["body"], parts["rotor"])

    print(inventory.save("centrifugal_pump/inventory"))
    print(texture.save())
    item_model("centrifugal_pump", "centrifugal_pump/inventory")


if __name__ == "__main__":
    main()
