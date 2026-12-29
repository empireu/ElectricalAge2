"""Model of the signal relay, a coil that pulls a brass arm from the blue contact to the red one.

The arm points straight ahead, the game turns it around PIVOT to one of the contacts.

python agent-tools/modelstudio/signal_relay.py
"""

import materials as m
from machine_parts import BAKELITE
from studio import Model, Texture, item_model

BASE = m.metal((66, 62, 58), grime=0.12, rough=0.03)
WINDING = m.metal((176, 84, 44), edges=False, grime=0.12)
CORE = m.metal(m.IRON, grime=0.1, settle=0.0)
BRASS = m.metal(m.BRASS, grime=0.05, settle=0.0)
SILVER = m.metal(m.PALE, grime=0.04, settle=0.0)
REST = m.painted((62, 104, 150), chips=0.02, grime=0.05)
ACTIVE = m.painted((178, 52, 42), chips=0.02, grime=0.05)
MARK = m.metal((236, 232, 220), edges=False, grime=0.0, settle=0.0)

PIVOT = (8.0, 5.9)
KNOB = (10.3, 5.7)
FLOOR = 0.6
COIL_HEIGHT = 1.75
COIL_Z = 10.1


def body(texture):
    model = Model(texture)
    model.box("base", (4.4, 0, 4.4), (11.6, FLOOR, 11.6), BASE)

    for side, x in (("left", 4.9), ("right", 10.7)):
        model.box(f"pin_{side}", (x, FLOOR, 7.8), (x + 0.4, FLOOR + 0.9, 8.2), BRASS)

    model.box("pin_output", (7.8, FLOOR, 4.7), (8.2, FLOOR + 0.9, 5.1), BRASS)
    model.box("pin_control", (5.0, FLOOR, 10.9), (5.4, FLOOR + 0.9, 11.3), BRASS)

    coil = (0, COIL_HEIGHT, COIL_Z)
    model.drum("winding", coil, 0.95, 6.6, 9.4, WINDING, axis="x", sides=8)

    for index, x in enumerate((6.3, 9.4)):
        model.drum(f"flange_{index}", coil, 1.15, x, x + 0.3, BAKELITE, axis="x", sides=8)

    model.drum("core", coil, 0.35, 6.0, 10.0, CORE, axis="x", sides=8)

    for index, (material, outside, inside) in enumerate(((REST, 5.7, 6.2), (ACTIVE, 9.8, 10.3))):
        model.box(f"contact_foot_{index}", (outside, FLOOR, 7.5), (inside, FLOOR + 0.8, 8.6), material)
        model.box(f"contact_blade_{index}", (outside + 0.12, FLOOR + 0.8, 7.7), (inside - 0.12, 2.1, 8.4), BRASS)

    model.box("contact_tip_0", (6.08, 1.45, 7.85), (6.3, 1.85, 8.25), SILVER)
    model.box("contact_tip_1", (9.7, 1.45, 7.85), (9.92, 1.85, 8.25), SILVER)

    x, z = PIVOT
    model.drum("bearing", (x, 0, z), 0.6, FLOOR, FLOOR + 0.6, BAKELITE, axis="y", sides=8)
    model.drum("axle", (x, 0, z), 0.2, FLOOR + 0.6, 2.2, CORE, axis="y", sides=8)
    return model


def arm(texture):
    model = Model(texture)
    x, z = PIVOT
    model.drum("hub", (x, 0, z), 0.45, 1.3, 1.95, BRASS, axis="y", sides=8)
    model.box("arm", (x - 0.16, 1.4, z), (x + 0.16, 1.9, z + 3.0), BRASS)
    model.box("tip", (x - 0.26, 1.35, z + 2.3), (x + 0.26, 1.95, z + 2.8), SILVER)
    return model


def knob(texture):
    model = Model(texture)
    x, z = KNOB
    model.drum("grip", (x, 0, z), 0.62, FLOOR, FLOOR + 0.75, BAKELITE, axis="y", sides=8)
    model.box("pointer", (x - 0.1, FLOOR + 0.75, z - 0.6), (x + 0.1, FLOOR + 0.82, z + 0.05), MARK)
    return model


def main():
    texture = Texture("block/signal_relay/signal_relay", density=4)
    parts = {"body": body(texture), "arm": arm(texture), "knob": knob(texture)}

    for name, model in parts.items():
        print(model.save(f"signal_relay/{name}"))

    print(Model(texture).extend(*parts.values()).save("signal_relay/inventory"))
    print(texture.save())
    item_model("signal_relay", "signal_relay/inventory")


if __name__ == "__main__":
    main()
