"""Models of the interface that opens the trunk of a parked car: a cabinet with a roller table and a fuel hose.

The side of the player is in the south, the car is in the north.

python agent-tools/modelstudio/vehicle_interface.py
"""

import materials as m
from jumper_pedestal import FRAME, SHELL, STEEL, attached_blockstate
from studio import DISPLAY, Model, Texture, item_model

DARK = m.metal((44, 46, 50), grime=0.14, edges=False)
RUBBER = m.metal((40, 41, 44), grime=0.1, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, grime=0.1, edges=False, settle=0.0)
LAMP_GREEN = m.metal((96, 226, 110), grime=0.0, edges=False, settle=0.0)
LAMP_RED = m.metal((120, 40, 34), grime=0.04, edges=False, settle=0.0)

CRATE = [
    "...XX...",
    "...XX...",
    ".XXXXXX.",
    "..XXXX..",
    "...XX...",
    "X......X",
    "X......X",
    "XXXXXXXX",
]


def interface(texture, is_attached):
    model = Model(texture)
    model.box("base", (1.2, 0, 2.0), (14.8, 1.4, 14.6), FRAME)
    model.box("cabinet", (2.0, 1.4, 5.0), (14.0, 12.4, 13.8), SHELL)
    model.box("lid", (1.4, 12.4, 4.4), (14.6, 13.4, 14.4), FRAME)
    model.box("stripe", (1.9, 3.0, 4.9), (14.1, 4.6, 13.9), m.hazard(width=3))

    sign = m.decal(DARK, CRATE, {"X": (236, 196, 60)}, ("south",))
    model.box("sign", (4.8, 5.6, 13.8), (11.2, 12.0, 14.2), sign)

    model.box("hatch_frame", (3.0, 5.6, 4.2), (13.0, 12.0, 5.0), DARK)
    model.box("table", (3.0, 4.6, 0.4), (13.0, 5.2, 4.9), FRAME)

    for name, x in (("left", 2.4), ("right", 13.0)):
        model.box(f"rail_{name}", (x, 4.6, 0.2), (x + 0.6, 6.0, 4.9), STEEL, share="rail")

    for index in range(3):
        center = (0, 5.4, 1.2 + 1.35 * index)
        model.drum(f"roller_{index}", center, 0.55, 3.0, 13.0, STEEL, axis="x", sides=8, omit=("west", "east"))

    if is_attached:
        model.box("shutter", (3.4, 10.6, 3.9), (12.6, 11.8, 4.2), m.fins((150, 154, 158), 2))
    else:
        model.box("shutter", (3.4, 5.9, 3.9), (12.6, 11.8, 4.2), m.fins((150, 154, 158), 2))

    model.box("lamp_foot", (10.2, 13.4, 8.2), (12.6, 14.0, 10.6), DARK)
    model.box("lamp", (10.6, 14.0, 8.6), (12.2, 15.6, 10.2), LAMP_GREEN if is_attached else LAMP_RED)

    model.ring("hose", (0, 8.4, 9.4), 1.7, 2.9, 14.0, 15.1, RUBBER, axis="x")
    model.box("hose_hook", (14.0, 8.0, 9.0), (14.8, 8.8, 9.8), STEEL)

    if not is_attached:
        model.box("nozzle", (14.1, 6.2, 6.2), (15.0, 9.4, 7.0), BRASS)
        model.box("nozzle_tip", (14.3, 9.4, 6.3), (14.8, 11.2, 6.8), STEEL)

    return model


def main():
    texture = Texture("block/vehicle_interface/vehicle_interface", size=256, density=2)
    models = {
        "vehicle_interface": interface(texture, False),
        "vehicle_interface_attached": interface(texture, True),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"vehicle_interface/{name}", DISPLAY))

    item_model("vehicle_interface", "vehicle_interface/vehicle_interface")
    attached_blockstate(
        "vehicle_interface", "vehicle_interface/vehicle_interface", "vehicle_interface/vehicle_interface_attached"
    )
    print(texture.save())


if __name__ == "__main__":
    main()
