"""Models of the parts that sit in the middle of a line: the heat valve and the circuit breaker.

python agent-tools/modelstudio/line_devices.py
"""

import materials as m
from machine_parts import BAKELITE, PORCELAIN
from studio import Model, Texture, item_model

FRAME = m.metal(m.DARK_IRON, grime=0.2)
COPPER = m.metal(m.COPPER, grime=0.2)
BRASS = m.metal(m.BRASS, grime=0.1)
CABLE = m.metal(m.RUBBER, edges=False, settle=0.0)


def heat_valve():
    """Two copper blocks with a gap, and a copper bridge that a coil lifts out of it."""
    texture = Texture("block/heat_valve/heat_valve")
    body = Model(texture)

    body.box("insulation", (4.4, 0, 4.5), (11.6, 0.8, 11.5), PORCELAIN)

    for name, outer, inner in (("back", (9.6, 16), (9.6, 12.4)), ("front", (0, 6.4), (3.6, 6.4))):
        body.box(f"{name}_bar", (6, 0.82, outer[0]), (10, 2.6, outer[1]), COPPER, share="bar")
        body.box(f"{name}_jaw", (5.2, 2.6, inner[0]), (10.8, 5.4, inner[1]), COPPER, share="jaw")

    for name, low, high in (("left", 3.4, 4.4), ("right", 11.6, 12.6)):
        body.box(f"{name}_post", (low, 0, 7), (high, 9.4, 9), FRAME, share="post")

    body.box("beam", (3.4, 9.4, 6.8), (12.6, 10.2, 9.2), FRAME)
    body.box("coil", (6.2, 7.6, 6.2), (9.8, 9.4, 9.8), m.fins(m.COPPER, 2))
    body.box("cap", (7, 10.2, 7), (9, 11, 9), m.metal(m.ORANGE, edges=False))
    body.box("cable_down", (12.6, 0.6, 7.6), (13.2, 9.8, 8.4), CABLE)
    body.box("cable_out", (12.6, 0, 7.6), (16, 0.6, 8.4), CABLE)

    bridge = Model(texture)
    bridge.box("wedge", (5.4, 1, 6.45), (10.6, 4.6, 9.55), COPPER)
    bridge.box("rod", (7.4, 4.6, 7.4), (8.6, 7.6, 8.6), BRASS)

    inventory = Model(texture).extend(body, bridge)

    print(body.save("heat_valve/body"))
    print(bridge.save("heat_valve/bridge"))
    print(inventory.save("heat_valve/inventory"))
    print(texture.save())


def circuit_breaker():
    """A bakelite case with a trip coil at its side, a lever and a red flag that comes up when it trips."""
    texture = Texture("block/circuit_breaker/circuit_breaker")
    body = Model(texture)

    body.box("base", (3.6, 0, 1.8), (12.4, 0.8, 14.2), FRAME)
    body.box("case", (4.2, 0.8, 2.4), (11.8, 5.4, 13.6), BAKELITE)
    body.box("cover", (5, 5.4, 5.4), (11, 6.2, 12.8), BAKELITE)
    body.box("arc_chute", (4.8, 5.4, 2.6), (11.2, 7.2, 5.2), m.fins((198, 190, 172), 2, horizontal=False))
    body.box("trip_coil", (11.8, 1.6, 6), (12.6, 4.6, 10), m.fins(m.COPPER, 2))
    body.box("dashpot", (3.4, 1.4, 6.8), (4.2, 4.8, 9.2), BRASS)

    for name, low, high in (("front", 0, 2.4), ("back", 13.6, 16)):
        body.box(f"{name}_lug", (6.6, 0.02, low), (9.4, 1.8, high), COPPER, share="lug")

    lever = Model(texture)
    lever.box("arm", (7.3, 5.6, 7.4), (8.7, 9, 8.6), m.metal(m.STEEL, settle=0.0))
    lever.box("handle", (6, 9, 7.1), (10, 10.2, 8.9), m.metal((36, 34, 36), settle=0.0))

    flag = Model(texture)
    flag.box("flag", (6.6, 6, 10.6), (9.4, 6.8, 11.8), m.metal((206, 44, 34), edges=False, grime=0.0, settle=0.0))

    inventory = Model(texture).extend(body, lever)

    print(body.save("circuit_breaker/body"))
    print(lever.save("circuit_breaker/lever"))
    print(flag.save("circuit_breaker/flag"))
    print(inventory.save("circuit_breaker/inventory"))
    print(texture.save())


if __name__ == "__main__":
    heat_valve()
    circuit_breaker()
    item_model("heat_valve", "heat_valve/inventory")
    item_model("circuit_breaker", "circuit_breaker/inventory")
