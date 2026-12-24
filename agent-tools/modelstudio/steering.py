"""The steering of the vehicles: a knuckle at each end of the front axle, and the rod that connects them.

The knuckles are centered on their block and turn with the wheel. CarRenderer moves the tie rod sideways with their arms.
"""

import materials as m
from studio import Model

CENTER = (8, 8, 8)
ARM_LENGTH = 3.1
ARM_DROP = 1.6
STEEL = m.metal(m.STEEL, grime=0.18)
FRAME = m.metal(m.DARK_IRON, grime=0.2)


def knuckle(texture, side, reach):
    """side is 1 for the left wheel and -1 for the right one, reach is the distance from the pin to the wheel."""
    model = Model(texture)
    joint = m.radial(CENTER, "x", [(0.95, 0.8)], m.IRON, rim=FRAME)
    low, high = sorted((8 + side * 0.9, 8 + side * reach))
    model.box("fork_top", (7.0, 9.3, 7.0), (9.0, 10.0, 9.0), STEEL)
    model.box("fork_bottom", (7.0, 6.0, 7.0), (9.0, 6.7, 9.0), STEEL)
    model.box("pin", (7.6, 5.7, 7.6), (8.4, 10.3, 8.4), m.metal(m.PALE, edges=False))
    model.drum("joint", CENTER, 0.95, 7.05, 8.95, joint, axis="x", sides=8)
    model.box("half_shaft", (low, 7.45, 7.45), (high, 8.55, 8.55), STEEL)
    model.box("arm", (7.65, 6.1, 8 - ARM_LENGTH - 0.3), (8.35, 6.65, 7.1), FRAME)
    return model


def tie_rod(texture, height, depth, reach):
    """height and depth are the position of the axle, reach is the distance from its middle to the pins."""
    model = Model(texture)
    y, z = height - ARM_DROP, depth - ARM_LENGTH
    model.box("rod", (8 - reach, y - 0.3, z - 0.3), (8 + reach, y + 0.3, z + 0.3), m.brushed(m.STEEL, "x"))

    for name, x in (("right", 8 - reach), ("left", 8 + reach)):
        model.box(f"rod_end_{name}", (x - 0.55, y - 0.55, z - 0.55), (x + 0.55, y + 0.55, z + 0.55), FRAME, share="rod_end")

    return model
