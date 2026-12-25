"""Models of the diamond press. It is two blocks high, the shaft comes in at the back, and the gauge is at the front.

python agent-tools/modelstudio/diamond_press.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

SHAFT_AXIS = (8, 8, 0)
CENTER = (8, 0, 8)
GAUGE = (8, 27.6, 0)
GAUGE_RADIUS = 2.3
CAPSULE = (8.0, 9.3)

PAINT = (58, 92, 84)
CARBIDE = (54, 56, 62)
FACE = (222, 214, 190)
INK = (38, 36, 36)

FRAME = m.metal(m.DARK_IRON, grime=0.15)
BODY = m.painted(PAINT, chips=0.05, grime=0.12)
STEEL_Y = m.brushed(m.STEEL, "y")
STEEL_Z = m.brushed(m.STEEL, "z")
BOLTS = m.metal(m.STEEL, grime=0.1, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.14)


def column(center, brightness=1.0, color=m.STEEL, radius=8.0, rim=None):
    return m.radial(center, "y", [(radius * 0.55, 0.85 * brightness), (radius, brightness)], color, rim=rim)


def dial(surface):
    colors = FRAME(surface)

    if surface.face != "south":
        return colors

    dx = surface.position[..., 0] - GAUGE[0]
    dy = surface.position[..., 1] - GAUGE[1]
    distance = np.hypot(dx, dy) / GAUGE_RADIUS
    fraction = (np.degrees(np.arctan2(dx, dy)) + 135.0) / 270.0
    on_scale = (fraction >= -0.02) & (fraction <= 1.02)

    colors[distance <= 1.0] = np.array(m.BRASS) * 0.95
    colors[distance <= 0.86] = FACE
    colors[(distance <= 0.84) & (distance > 0.62) & on_scale & (fraction > 0.77) & (fraction < 0.93)] = (70, 150, 74)
    colors[(distance <= 0.84) & (distance > 0.62) & on_scale & (fraction >= 0.93)] = m.RED

    for tick in np.linspace(0.0, 1.0, 7):
        offset = np.abs(fraction - tick) * 270.0 * np.pi / 180.0 * distance * GAUGE_RADIUS
        colors[(distance <= 0.84) & (distance > 0.58) & (offset < 0.16)] = INK

    return colors


def body(texture):
    x, _, z = CENTER
    model = Model(texture)

    model.box("base", (0.6, 0, 0.6), (15.4, 3.4, 15.4), BODY)
    model.box("base_plate", (1.6, 3.4, 1.6), (14.4, 4.2, 14.4), FRAME)

    for index, (dx, dz) in enumerate(((3, 3.4), (13, 3.4), (3, 12.6), (13, 12.6))):
        center = (dx, 0, dz)
        model.drum(f"column_{index}", center, 1.15, 3.8, 23.0, column(center, radius=1.2, rim=STEEL_Y), axis="y", sides=8)
        model.drum(f"nut_{index}", center, 1.75, 4.2, 5.4, column(center, 0.9, m.IRON, 1.8), axis="y", sides=8,
                   omit=("down",))
        model.drum(f"cap_{index}", center, 1.6, 31.0, 31.9, column(center, 0.9, m.IRON, 1.7), axis="y", sides=8)

    lower = m.radial(CENTER, "y", [(1.9, 0.75), (4.3, 1.0)], CARBIDE, grime=0.08)
    model.drum("lower_seat", CENTER, 4.3, 4.2, 6.2, lower, axis="y", sides=16)
    model.drum("lower_anvil", CENTER, 2.9, 6.2, 7.2, lower, axis="y", sides=16)
    model.drum("lower_tip", CENTER, 1.9, 7.2, CAPSULE[0], lower, axis="y", sides=8)

    model.box("crown", (0.6, 23.0, 0.6), (15.4, 31.0, 15.4), BODY)
    model.box("crown_band", (0.35, 24.0, 0.35), (15.65, 24.8, 15.65), FRAME)
    cylinder = m.radial(CENTER, "y", [(3.0, 0.4), (4.9, 1.0)], m.IRON, rim=m.metal(m.IRON, grime=0.12, edges=False))
    model.drum("cylinder", CENTER, 4.8, 19.4, 23.0, cylinder, axis="y", sides=16)

    for side, low, high, outer in (("left", 1.7, 6.4, 0.7), ("right", 9.6, 14.3, 14.3)):
        model.box(f"lead_{side}", (low, 8.2, 7.4), (high, 9.1, 8.6), COPPER)
        model.box(f"riser_{side}", (outer, 3.4, 7.2), (outer + 1.0, 9.4, 8.8), COPPER)

    model.box("pump", (4.6, 4.2, 1.2), (11.4, 11.6, 4.4), BODY)
    model.box("pump_foot", (5.4, 4.2, 4.4), (10.6, 5.0, 4.9), FRAME)
    seal = m.radial(SHAFT_AXIS, "z", [(1.5, 0.4), (2.6, 1.0)], m.IRON)
    model.drum("seal", SHAFT_AXIS, 2.5, 0.5, 1.2, seal, axis="z", sides=8)

    pipe = (10.0, 0, 2.4)
    model.drum("pipe", pipe, 0.65, 11.2, 23.0, column(pipe, 1.0, m.BRASS, 0.7, m.metal(m.BRASS, edges=False)), axis="y",
               sides=8)
    model.drum("pipe_collar", pipe, 1.1, 11.6, 12.5, column(pipe, 0.9, m.IRON, 1.1), axis="y", sides=8, omit=("down",))

    model.drum("gauge", GAUGE, GAUGE_RADIUS + 0.35, 15.4, 15.85, dial, axis="z", sides=16)

    for index, (dx, dy) in enumerate(((1.7, 26.1), (14.3, 26.1), (1.7, 29.8), (14.3, 29.8))):
        model.box(f"bolt_{index}", (dx - 0.4, dy - 0.4, 15.4), (dx + 0.4, dy + 0.4, 15.8), BOLTS, share="bolt")

    model.box("plate", (4.4, 0.8, 15.4), (11.6, 2.6, 15.6), m.hazard())

    return model


def ram(texture):
    """The raised position. It moves down until its tip touches the capsule."""
    model = Model(texture)
    model.drum("ram", CENTER, 3.0, 13.2, 22.7, column(CENTER, radius=3.0, rim=STEEL_Y), axis="y", sides=16)
    upper = m.radial(CENTER, "y", [(1.9, 0.75), (4.3, 1.0)], CARBIDE, grime=0.08)
    model.drum("upper_seat", CENTER, 4.3, 12.4, 13.2, upper, axis="y", sides=16)
    model.drum("upper_anvil", CENTER, 2.9, 11.7, 12.4, upper, axis="y", sides=16)
    model.drum("upper_tip", CENTER, 1.9, 10.9, 11.7, upper, axis="y", sides=8)
    return model


def capsule(texture):
    model = Model(texture)
    low, high = CAPSULE
    white = m.metal((236, 236, 236), grime=0.0, rough=0.02, edges=False, settle=0.0)
    model.drum("capsule", CENTER, 1.6, low, high, white, axis="y", sides=8)
    return model


def rotor(texture):
    model = Model(texture)
    model.box("shaft", (7, 7, 0), (9, 9, 1.2), STEEL_Z)
    coupling = m.radial(SHAFT_AXIS, "z", [(1.4, 0.7), (2.0, 1.0)], m.STEEL)
    model.drum("coupling", SHAFT_AXIS, 1.9, 0.1, 0.5, coupling, axis="z", sides=8)
    return model


def needle(texture):
    """Points up, turns around the center of the gauge."""
    model = Model(texture)
    x, y, _ = GAUGE
    color = m.metal(m.RED, grime=0.0, edges=False, settle=0.0)
    model.box("needle", (x - 0.17, y - 0.5, 15.9), (x + 0.17, y + 1.75, 15.98), color)
    model.box("hub", (x - 0.4, y - 0.4, 15.86), (x + 0.4, y + 0.4, 16.08), m.metal(m.BRASS, edges=False, settle=0.0),
              omit=("north",))
    return model


def main():
    texture = Texture("block/diamond_press/diamond_press", size=256, density=3)

    parts = {
        "body": body(texture),
        "ram": ram(texture),
        "capsule": capsule(texture),
        "rotor": rotor(texture),
        "needle": needle(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"diamond_press/{name}"))

    inventory = Model(texture).extend(*parts.values(), offset=(4, 0, 4), scale=0.5)
    print(inventory.save("diamond_press/inventory"))
    print(texture.save())
    item_model("diamond_press", "diamond_press/inventory")


if __name__ == "__main__":
    main()
