"""Models of the drill and the flashlight. Both point north, towards negative z.

python agent-tools/modelstudio/hand_tools.py
"""

import materials as m
from studio import DISPLAY, Model, Texture, item_model

X = 8.0
Y = 8.4

FRAME = m.metal(m.DARK_IRON, grime=0.12)
BODY = m.painted(m.YELLOW, chips=0.05, grime=0.1)
STEEL = m.brushed(m.STEEL, "z")
GRIP = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)
VENTS = m.fins((40, 40, 43), 2)
CASING = (62, 62, 74)
LENS = (255, 244, 196)

BIT = ((-7.0, 0.45), (-5.6, 0.95), (-4.2, 1.45), (-2.8, 1.95), (-1.4, 2.45), (0.0, 2.9))


def drill(texture):
    model = Model(texture)
    axis = (X, Y, 0)

    for index, (start, radius) in enumerate(BIT):
        face = m.radial(axis, "z", [(radius * 0.6, 0.7), (radius, 1.05)], m.STEEL, grime=0.06, rim=STEEL)
        groove = m.metal((92, 92, 98), grime=0.1, edges=False)
        model.drum(f"bit_{index}", axis, radius, start, start + 1.0, face, sides=8)
        model.drum(f"groove_{index}", axis, radius * 0.86, start + 1.0, start + 1.4, groove, sides=8)

    for index in range(4):
        start, radius = BIT[index + 1]
        side = 1 if index % 2 == 0 else -1
        edge = X + side * radius
        model.box(f"cutter_{index}", (min(edge, edge + side * 0.5), Y - 0.45, start), (max(edge, edge + side * 0.5), Y + 0.45, start + 0.9),
                  m.metal(m.PALE, grime=0.04, edges=False, settle=0.0))

    collar = m.radial(axis, "z", [(1.4, 0.5), (2.0, 0.9), (2.4, 0.65)], m.IRON, grime=0.1, rim=FRAME)
    model.drum("chuck", axis, 2.2, 1.4, 3.6, collar)
    model.drum("gearbox", axis, 2.75, 3.6, 6.4, m.radial(axis, "z", [(2.2, 0.7), (2.75, 1.0)], m.IRON, rim=m.metal(m.IRON, grime=0.1)))

    model.box("housing", (X - 2.4, Y - 2.4, 6.4), (X + 2.4, Y + 2.4, 16.4), BODY)
    model.box("housing_stripe", (X - 2.5, Y - 0.5, 7.4), (X + 2.5, Y + 0.5, 11.6), FRAME)
    model.box("vents", (X - 2.52, Y - 1.5, 12.6), (X + 2.52, Y + 1.5, 15.6), VENTS)
    model.box("motor_cap", (X - 1.9, Y - 1.9, 16.4), (X + 1.9, Y + 1.9, 17.6), FRAME)

    model.box("top_post_front", (X - 0.6, Y + 2.4, 7.4), (X + 0.6, Y + 4.4, 8.4), FRAME)
    model.box("top_post_back", (X - 0.6, Y + 2.4, 14.2), (X + 0.6, Y + 4.4, 15.2), FRAME)
    model.box("top_handle", (X - 0.75, Y + 4.4, 7.0), (X + 0.75, Y + 5.6, 15.6), GRIP)

    model.box("grip", (X - 1.05, Y - 7.0, 12.4), (X + 1.05, Y - 2.4, 15.0), GRIP)
    model.box("trigger", (X - 0.4, Y - 3.9, 11.7), (X + 0.4, Y - 2.4, 12.4), m.painted(m.RED, chips=0.02))
    model.box("battery", (X - 2.1, Y - 9.4, 10.4), (X + 2.1, Y - 7.0, 16.2), m.painted(m.BLUE))
    model.box("battery_strap", (X - 2.25, Y - 9.55, 12.6), (X + 2.25, Y - 6.85, 13.6), FRAME)
    model.box("lamp", (X - 0.7, Y - 3.2, 6.0), (X + 0.7, Y - 2.4, 7.4), m.metal(LENS, grime=0.0, edges=False, settle=0.0))

    return model


def flashlight(texture):
    model = Model(texture)
    axis = (X, Y, 0)
    casing = m.metal(CASING, grime=0.08)
    dark = m.metal((44, 44, 52), grime=0.08)

    def turned(radius, color=CASING):
        return m.radial(axis, "z", [(radius * 0.8, 0.8), (radius, 1.1)], color, grime=0.06, rim=m.metal(color, grime=0.08))

    bezel = m.radial(axis, "z", [(0.6, 1.0), (1.5, 1.0), (2.1, 0.9), (2.4, 0.4), (3.0, 0.75)], LENS, grime=0.0, rim=dark)
    model.drum("lens", axis, 2.55, 1.2, 1.8, bezel)
    model.drum("bezel", axis, 3.0, 1.6, 3.0, turned(3.0, (74, 74, 86)))
    model.drum("head", axis, 2.7, 3.0, 5.0, turned(2.7))
    model.drum("cone", axis, 2.2, 5.0, 6.6, turned(2.2))
    model.drum("neck", axis, 1.75, 6.6, 8.2, turned(1.75, (44, 44, 52)))
    model.drum("handle", axis, 1.45, 8.2, 18.0, turned(1.45), sides=8)

    for index in range(5):
        start = 10.8 + index * 1.4
        model.drum(f"grip_{index}", axis, 1.62, start, start + 0.8, m.metal(m.RUBBER, grime=0.05, edges=False, settle=0.0), sides=8)

    model.drum("tail", axis, 1.75, 18.0, 19.6, turned(1.75, (44, 44, 52)))
    model.box("switch_plate", (X - 0.7, Y + 1.3, 8.4), (X + 0.7, Y + 1.8, 10.6), casing)
    model.box("switch", (X - 0.45, Y + 1.8, 8.8), (X + 0.45, Y + 2.2, 10.0), m.painted(m.RED, chips=0.0))

    return model


def held(first_person, third_person, gui):
    return {
        **DISPLAY,
        "firstperson_righthand": first_person,
        "firstperson_lefthand": first_person,
        "thirdperson_righthand": third_person,
        "thirdperson_lefthand": third_person,
        "ground": {"translation": [0, 3, 0], "scale": [0.45] * 3},
        "gui": gui,
        "fixed": {"rotation": [0, 90, 0], "scale": [0.7] * 3},
    }


def main():
    drill_texture = Texture("block/drill", size=128, density=2)
    flashlight_texture = Texture("block/flashlight", size=128, density=3)

    drill_display = held(
        {"rotation": [0, 3, 0], "translation": [0.5, 2.4, 0.5], "scale": [0.6] * 3},
        {"rotation": [0, 0, 0], "translation": [0, 1.6, 0.6], "scale": [0.68] * 3},
        {"rotation": [20, 125, 0], "translation": [1.2, 0.4, 0], "scale": [0.7] * 3},
    )

    flashlight_display = held(
        {"rotation": [0, 3, 0], "translation": [0.5, 2.6, 0.5], "scale": [0.6] * 3},
        {"rotation": [0, 0, 0], "translation": [0, 0.6, -1.0], "scale": [0.6] * 3},
        {"rotation": [24, 125, 0], "translation": [-1.5, -0.3, 0], "scale": [0.86] * 3},
    )

    drill_model = drill(drill_texture)
    flashlight_model = flashlight(flashlight_texture)
    drill_texture.reserve(drill_model)
    flashlight_texture.reserve(flashlight_model)

    print(drill_model.save("drill", drill_display))
    print(flashlight_model.save("flashlight", flashlight_display))
    item_model("drill", "drill")
    item_model("flashlight", "flashlight")
    print(drill_texture.save())
    print(flashlight_texture.save())


if __name__ == "__main__":
    main()
