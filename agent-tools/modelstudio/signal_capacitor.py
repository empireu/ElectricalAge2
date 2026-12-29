"""Model of the signal capacitor, a box with three capacitors and a dial over three decades.

The game turns the dial clockwise by one radian per decade, starting from 1 uF, so the marks have the same angles.

python agent-tools/modelstudio/signal_capacitor.py
"""

from math import cos, radians, sin

import materials as m
from machine_parts import BAKELITE
from studio import Model, Texture, item_model

PLATE = m.painted((214, 204, 178), chips=0.03, grime=0.08)
PAPER = m.metal((196, 122, 52), grime=0.12)
BAND = m.metal((74, 44, 30), edges=False, settle=0.0)
METAL_CAP = m.metal(m.STEEL, grime=0.08)
MARK = m.metal((34, 32, 32), edges=False, grime=0.0, settle=0.0)
POINTER = m.metal((236, 232, 220), edges=False, grime=0.0, settle=0.0)
PIN = m.metal(m.BRASS, grime=0.05, settle=0.0)

DIAL = (8.0, 9.6)
POINTER_ANGLE = -22.5
MARK_DISTANCE = 1.75
TOP = 2.2


def body(texture):
    model = Model(texture)
    model.box("base", (4.4, 0, 4.4), (11.6, 0.6, 11.6), BAKELITE)
    model.box("case", (4.8, 0.6, 4.8), (11.2, 2, 11.2), BAKELITE)
    model.box("plate", (5, 2, 7.2), (11, TOP, 11), PLATE)

    for index, x in enumerate((5.9, 8.0, 10.1)):
        center = (x, 0, 6.0)
        model.drum(f"can_{index}", center, 0.95, 2, 4.6, PAPER, axis="y", sides=8)
        model.drum(f"band_{index}", center, 1.0, 3.6, 4.1, BAND, axis="y", sides=8)
        model.drum(f"lid_{index}", center, 0.7, 4.6, 4.85, METAL_CAP, axis="y", sides=8)

    for index, decade in enumerate((-1, 0, 1, 2)):
        angle = radians(POINTER_ANGLE) + decade
        x = DIAL[0] + MARK_DISTANCE * sin(angle)
        z = DIAL[1] - MARK_DISTANCE * cos(angle)
        half = 0.11 + 0.04 * index
        model.box(f"mark_{index}", (x - half, TOP, z - half), (x + half, TOP + 0.05, z + half), MARK)

    model.box("pin", (10.3, TOP, 7.5), (10.7, TOP + 1.0, 7.9), PIN)
    return model


def dial(texture):
    model = Model(texture)
    x, z = DIAL
    model.drum("skirt", (x, 0, z), 1.3, TOP, TOP + 0.3, MARK, axis="y", sides=8)
    model.drum("grip", (x, 0, z), 0.95, TOP + 0.3, TOP + 0.95, BAKELITE, axis="y", sides=8)
    model.box("pointer", (x - 0.14, TOP + 0.95, z - 0.9), (x + 0.14, TOP + 1.02, z), POINTER,
              rotate=("y", -POINTER_ANGLE, (x, TOP, z)))
    return model


def main():
    texture = Texture("block/signal_capacitor/signal_capacitor", density=4)
    parts = {"body": body(texture), "dial": dial(texture)}

    for name, model in parts.items():
        print(model.save(f"signal_capacitor/{name}"))

    print(Model(texture).extend(*parts.values()).save("signal_capacitor/inventory"))
    print(texture.save())
    item_model("signal_capacitor", "signal_capacitor/inventory")


if __name__ == "__main__":
    main()
