"""Model of the coilgun. The barrel points north, towards negative z.

python agent-tools/modelstudio/coilgun.py
"""

import materials as m
from studio import DISPLAY, Model, Texture, item_model

BARREL_AXIS = (8, 8.4, 0)
MUZZLE = -7.0
RECEIVER_FRONT = 9.0
COILS = 5
COIL_SPACING = 3.0
COIL_WIDTH = 1.7

PAINT = (74, 78, 86)
CHARGE = (96, 196, 232)

FRAME = m.metal(m.DARK_IRON, grime=0.14)
BODY = m.painted(PAINT, chips=0.05, grime=0.1)
STEEL = m.brushed(m.STEEL, "z")
GRIP = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)


def coilgun(texture):
    x, y, _ = BARREL_AXIS
    model = Model(texture)

    bore = m.radial(BARREL_AXIS, "z", [(0.42, 0.18), (0.8, 1.0)], m.STEEL, grime=0.06)
    model.drum("barrel", BARREL_AXIS, 0.8, MUZZLE, RECEIVER_FRONT, bore, sides=8)

    turns = m.fins(m.COPPER, 2)
    wire = m.by_face(m.fins(m.COPPER, 2, horizontal=False), up=turns, down=turns)
    winding = m.radial(BARREL_AXIS, "z", [(1.1, 0.45), (1.7, 0.95)], m.COPPER, grime=0.12, rim=wire)
    flange = m.radial(BARREL_AXIS, "z", [(0.9, 0.6), (1.95, 1.0)], m.DARK_IRON, grime=0.1)

    for index in range(COILS):
        start = MUZZLE + 1.2 + index * COIL_SPACING
        model.drum(f"coil_{index}", BARREL_AXIS, 1.7, start, start + COIL_WIDTH, winding, sides=8)
        model.drum(f"flange_{index}", BARREL_AXIS, 1.95, start + COIL_WIDTH, start + COIL_WIDTH + 0.45, flange, sides=8)

    model.box("top_rail", (x - 0.45, y + 1.95, MUZZLE + 1.4), (x + 0.45, y + 2.5, RECEIVER_FRONT), FRAME)
    model.box("front_sight", (x - 0.2, y + 2.5, MUZZLE + 1.8), (x + 0.2, y + 3.3, MUZZLE + 2.4), STEEL)

    model.box("receiver", (x - 1.7, y - 2.3, RECEIVER_FRONT), (x + 1.7, y + 2.1, 18.5), BODY)
    model.box("receiver_lid", (x - 1.2, y + 2.1, RECEIVER_FRONT + 0.5), (x + 1.2, y + 2.7, 17.5), FRAME)
    model.box("rear_sight_left", (x - 0.7, y + 2.7, 16.2), (x - 0.25, y + 3.4, 16.9), STEEL)
    model.box("rear_sight_right", (x + 0.25, y + 2.7, 16.2), (x + 0.7, y + 3.4, 16.9), STEEL)

    lamp = m.metal(CHARGE, grime=0.0, edges=False, settle=0.0)

    for side, low in (("left", x - 1.85), ("right", x + 1.7)):
        model.box(f"magazine_{side}", (low, y - 1.4, 13.6), (low + 0.15, y + 0.2, 17.2), FRAME)

        for index in range(3):
            start = 10.0 + index * 1.1
            model.box(f"lamp_{side}_{index}", (low, y + 0.7, start), (low + 0.15, y + 1.3, start + 0.7), lamp)

    for index, center in enumerate(((x - 0.85, y - 3.1, 0), (x + 0.85, y - 3.1, 0))):
        can = m.radial(center, "z", [(0.3, 0.6), (0.8, 1.0)], m.BLUE, grime=0.08, rim=m.painted(m.BLUE, chips=0.03))
        model.drum(f"capacitor_{index}", center, 0.8, 3.4, RECEIVER_FRONT + 0.4, can, sides=8)

    model.box("capacitor_clamp", (x - 1.8, y - 4.05, 5.2), (x + 1.8, y - 1.96, 6.1), FRAME)
    model.box("receiver_chin", (x - 1.3, y - 3.9, RECEIVER_FRONT + 0.4), (x + 1.3, y - 2.3, 12.0), FRAME)

    model.box("trigger", (x - 0.2, y - 3.6, 13.2), (x + 0.2, y - 2.3, 13.7), STEEL)
    model.box("trigger_guard", (x - 0.35, y - 4.1, 12.0), (x + 0.35, y - 3.7, 15.2), FRAME)
    model.box("grip", (x - 0.95, y - 7.2, 15.0), (x + 0.95, y - 2.0, 17.3), GRIP, ("x", -22.5, (x, y - 2.3, 16.0)))

    model.box("stock_tube", (x - 0.6, y - 0.9, 18.5), (x + 0.6, y + 0.9, 22.0), STEEL)
    model.box("stock_plate", (x - 0.9, y - 3.4, 22.0), (x + 0.9, y + 1.6, 23.4), GRIP)

    return model


def main():
    texture = Texture("block/coilgun", size=128, density=3)
    first_person = {"rotation": [0, 2, 0], "translation": [0.5, 2.2, 0.5], "scale": [0.62] * 3}
    third_person = {"rotation": [0, 0, 0], "translation": [0, 0.6, 1.0], "scale": [0.72] * 3}

    display = {
        **DISPLAY,
        "firstperson_righthand": first_person,
        "firstperson_lefthand": first_person,
        "thirdperson_righthand": third_person,
        "thirdperson_lefthand": third_person,
        "ground": {"translation": [0, 3, 0], "scale": [0.45] * 3},
        "gui": {"rotation": [20, 125, 0], "translation": [0, 0.4, 0], "scale": [0.6] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [0.7] * 3},
    }

    print(coilgun(texture).save("coilgun", display))
    item_model("coilgun", "coilgun")
    print(texture.save())


if __name__ == "__main__":
    main()
