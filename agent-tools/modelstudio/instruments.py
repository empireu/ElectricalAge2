"""Models of the instruments: pyrometer, tachometer, redstone receiver and redstone emitter.

python agent-tools/modelstudio/instruments.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

SHAFT = 0.7
SHAFT_AXIS = (8, 8, 8)
KNOB_SIZE = 1.5
KNOB_HEIGHT = 0.75

PAINT = (74, 78, 86)
REDSTONE = (168, 24, 16)
FACE = (222, 214, 190)
INK = (38, 36, 36)

FRAME = m.metal(m.DARK_IRON, grime=0.16)
HOUSING = m.painted(PAINT, grime=0.12)
CONTACT = m.metal(REDSTONE, grime=0.22, edges=False, settle=0.0)
SHAFT_STEEL = m.brushed(m.STEEL, "z")


def dial(base, center, radius, accent):
    """A gauge on the top face. The scale starts at the lower left and turns clockwise to the lower right."""

    def paint(surface):
        colors = base(surface)

        if surface.face != "up":
            return colors

        dx = surface.position[..., 0] - center[0]
        dz = surface.position[..., 2] - center[1]
        distance = np.hypot(dx, dz) / radius
        angle = np.degrees(np.arctan2(dx, -dz))
        fraction = (angle + 135.0) / 270.0
        on_scale = (fraction >= -0.02) & (fraction <= 1.02)

        colors[distance <= 1.0] = np.array(m.BRASS) * 0.9
        colors[distance <= 0.88] = FACE
        colors[(distance <= 0.86) & (distance > 0.66) & on_scale & (fraction > 0.8)] = accent

        for tick in np.linspace(0.0, 1.0, 6):
            offset = np.abs(fraction - tick) * 270.0 * np.pi / 180.0 * distance * radius
            colors[(distance <= 0.86) & (distance > 0.6) & (offset < 0.16)] = INK

        return colors

    return paint


def needle(texture, name, center, height, length, color):
    model = Model(texture)
    x, z = center
    model.box(f"{name}_pointer", (x - 0.16, height + 0.12, z - length), (x + 0.16, height + 0.3, z + 0.5),
              m.metal(color, grime=0.0, edges=False, settle=0.0))
    model.box(f"{name}_hub", (x - 0.4, height, z - 0.4), (x + 0.4, height + 0.42, z + 0.4),
              m.metal(m.BRASS, grime=0.05, edges=False, settle=0.0))
    return model


def knob(texture, name, low, color):
    model = Model(texture)
    x, y, z = low
    center = (x + KNOB_SIZE / 2, y, z + KNOB_SIZE / 2)
    cap = m.radial(center, "y", [(0.5, 1.1), (0.8, 0.8)], color, grime=0.05)
    model.drum(name, center, KNOB_SIZE / 2, y, y + KNOB_HEIGHT - 0.15, cap, axis="y", sides=8)
    model.box(f"{name}_slot", (center[0] - 0.14, y + KNOB_HEIGHT - 0.15, z + 0.1),
              (center[0] + 0.14, y + KNOB_HEIGHT, z + KNOB_SIZE - 0.1), m.metal(INK, grime=0.0, edges=False, settle=0.0))
    return model


def terminal(model, low, color):
    x, y, z = low
    kind = "input" if color == m.BLUE else "output"
    model.box(f"{kind}_terminal", (x, y, z), (x + 1, y + 1, z + 1), m.metal(color, edges=False, settle=0.0))


def pyrometer(texture):
    top = 4
    center = (8, 8.6)
    body = Model(texture)
    body.box("pyrometer_base", (3.5, 0, 5), (12.75, 1, 13.5), FRAME)
    body.box("pyrometer_housing", (4.5, 1, 6), (11.5, top, 13), dial(HOUSING, center, 2.3, m.RED))
    body.box("pyrometer_saddle", (6.6, 0, 1.8), (9.4, 1.6, 5), FRAME)

    tube = (8, 3, 8)
    glass = m.radial(tube, "z", [(0.5, 1.9), (1.0, 1.3), (1.3, 0.8), (2.0, 2.2)], (74, 40, 58), rim=m.metal(m.BRASS, grime=0.1))
    body.drum("pyrometer_tube", tube, 1.5, 1.6, 6, m.radial(tube, "z", [(1.5, 0.7)], m.DARK_IRON), sides=8)
    body.drum("pyrometer_lens", tube, 1.9, 1.0, 2.2, glass)
    terminal(body, (11.75, 1, 7.5), m.GREEN)

    return {
        "body": body,
        "needle": needle(texture, "pyrometer_needle", center, top, 1.7, m.RED),
        "knob_low": knob(texture, "pyrometer_knob_low", (5.1, top, 11.2), m.BLUE),
        "knob_high": knob(texture, "pyrometer_knob_high", (9.4, top, 11.2), m.RED),
    }


def tachometer(texture):
    top = 12.5
    center = (8, 7.0)
    body = Model(texture)
    body.box("tachometer_base", (3, 0, 4), (13, 1, 12), FRAME)
    body.box("tachometer_left", (3.5, 1, 4.6), (4.7, 11.5, 11.4), HOUSING, share="tachometer_wall")
    body.box("tachometer_right", (11.3, 1, 4.6), (12.5, 11.5, 11.4), HOUSING, share="tachometer_wall")
    body.box("tachometer_roof", (3.2, 11.5, 4), (12.8, top, 12), dial(HOUSING, center, 2.5, m.RED))

    for name, low, high in (("front", 4.6, 5.8), ("back", 10.2, 11.4)):
        bearing = m.radial(SHAFT_AXIS, "z", [(0.8, 0.35), (1.3, 0.8), (1.7, 1.1), (2.2, 0.75)], m.PALE)
        body.box(f"tachometer_web_{name}", (4.7, 5.6, low + 0.2), (11.3, 7, high - 0.2), FRAME, share="tachometer_web")
        body.drum(f"tachometer_bearing_{name}", SHAFT_AXIS, 2.1, low, high, bearing, sides=8)

    body.box("tachometer_pickup", (10.2, 7.2, 7.1), (11.3, 8.8, 8.9), m.metal(m.COPPER, grime=0.12))
    terminal(body, (12, 1, 9.5), m.GREEN)

    shaft = Model(texture)
    teeth = m.radial(SHAFT_AXIS, "z", [(1.0, 0.6), (1.6, 1.0), (2.1, 0.5)], m.STEEL, spokes=8, spoke_color=m.PALE,
                     spoke_range=(1.2, 2.1), rim=m.fins(m.STEEL, 1, horizontal=False))
    shaft.box("tachometer_shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 16), SHAFT_STEEL)
    shaft.drum("tachometer_wheel", SHAFT_AXIS, 2.0, 7.4, 8.6, teeth)

    return {
        "body": body,
        "shaft": shaft,
        "needle": needle(texture, "tachometer_needle", center, top, 1.9, m.RED),
        "knob_low": knob(texture, "tachometer_knob_low", (4.6, top, 10), m.BLUE),
        "knob_high": knob(texture, "tachometer_knob_high", (9.9, top, 10), m.RED),
    }


def redstone(texture, name, contact, color):
    top = 3.5
    center = (8, 8)
    body = Model(texture)
    low, high = contact
    body.box(f"{name}_base", (3.25, 0, 4), (12.75, 1, 12), FRAME)
    body.box(f"{name}_housing", (4.5, 1, 4.5), (11.5, top, 11.5), dial(HOUSING, center, 2.9, REDSTONE))
    body.box(f"{name}_contact", (6.75, 0, low), (9.25, 0.6, high), CONTACT)
    body.box(f"{name}_clamp", (6.25, 0.1, low + 1.4), (9.75, 1.3, high - 1.4), FRAME)
    terminal(body, (11.75, 1, 7.5), color)

    return {
        "body": body,
        "needle": needle(texture, f"{name}_needle", center, top, 2.2, REDSTONE),
    }


def main():
    texture = Texture("block/instrument/instruments", size=256, density=4)

    instruments = {
        "pyrometer": pyrometer(texture),
        "tachometer": tachometer(texture),
        "redstone_receiver": redstone(texture, "redstone_receiver", (12, 16), m.GREEN),
        "redstone_emitter": redstone(texture, "redstone_emitter", (0, 4), m.BLUE),
    }

    for name, parts in instruments.items():
        for part, model in parts.items():
            print(model.save(f"instrument/{name}/{part}"))

        print(Model(texture).extend(*parts.values()).save(f"instrument/{name}/inventory"))
        item_model(name, f"instrument/{name}/inventory")

    print(texture.save())


if __name__ == "__main__":
    main()
