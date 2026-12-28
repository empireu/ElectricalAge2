"""Models of the rotary kiln, 1 block wide, 2 tall and 3 long: a firing hood, a turning drum and a feed housing.

Everything is modelled around the block in the middle. The hood with the shaft faces the player, to the south. The game
turns the drum, the drive shaft and the rollers, and gives the glowing mouth of the drum its color.

python agent-tools/modelstudio/rotary_kiln.py
"""

import math

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

FRAME = parts.FRAME
COPPER = parts.COPPER
AXIS = (8, 18, 0)
SHAFT = (8, 8, 0)
DRUM_COLOR = (150, 112, 88)
DRUM = m.metal(DRUM_COLOR, grime=0.3, edges=False, rivets=5)
STEEL_COLOR = (120, 124, 128)
STEEL = m.metal(STEEL_COLOR, grime=0.14, edges=False)
HOOD_COLOR = (86, 100, 92)
HOOD = m.metal(HOOD_COLOR, grime=0.18, rivets=6)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
SHAFT_STEEL = m.brushed(m.STEEL, axis="z")
DARK = m.metal((38, 36, 38), grime=0.2, edges=False)

DRUM_RADIUS = 6.2
TIRE_RADIUS = 7.2
GEAR_RADIUS = 7.9
PINION_RADIUS = 2.1
ROLLER_RADIUS = 1.7
TIRES = (0.4, 7.0)
WINDOW = ((4.4, 13.4), (11.6, 22.0))


def disc(center, radius, color, rim, axis="z", brightness=0.85):
    return m.radial(center, axis, [(radius * 0.8, brightness), (radius, 1.0)], color, rim=rim)


def stripes(surface):
    """The gear, whose teeth are painted as stripes along its rim."""
    colors = m.metal((92, 94, 96), grime=0.12, edges=False)(surface)
    across = surface.position[..., 0] * 1.0 + surface.position[..., 1] * 1.0
    colors[(across % 1.6) < 0.7] *= 0.55
    return colors


def body(texture):
    model = Model(texture)

    for name, x in (("left", 1.2), ("right", 12.8)):
        model.box(f"rail_{name}", (x, 0, -15.4), (x + 2.0, 1.8, 31.4), FRAME, share="rail")

    for index, z in enumerate((-14.0, 3.0, 28.0)):
        model.box(f"tie_{index}", (3.2, 0.2, z), (12.8, 1.4, z + 1.8), FRAME, share="tie")

    # The firebox with the heat ports at its sides and the shaft going through it:
    model.box("firebox", (1.6, 1.8, 18.6), (14.4, 10.4, 30.4), m.bricks)
    model.box("bearing", (5.4, 5.4, 30.4), (10.6, 10.6, 31.2), FRAME)

    for name, start, end in (("left", 0, 1.6), ("right", 14.4, 16)):
        center = (0, 8, 24)
        rings = m.radial(center, "x", [(1.6, 1.1), (2.4, 0.7), (3.2, 1.0)], m.COPPER, rim=COPPER)
        model.drum(f"heat_port_{name}", center, 3.2, start, end, rings, axis="x", sides=8)

    # The hood, open to the drum:
    (left, low), (right, high) = WINDOW
    model.box("hood_floor", (1.6, 10.4, 18.6), (14.4, 11.6, 30.4), HOOD)
    model.box("hood_left", (1.6, 11.6, 18.6), (2.8, 25.4, 30.4), HOOD, share="hood_side")
    model.box("hood_right", (13.2, 11.6, 18.6), (14.4, 25.4, 30.4), HOOD, share="hood_side")
    model.box("hood_top", (1.6, 25.4, 18.6), (14.4, 27.0, 30.4), HOOD)
    model.box("hood_back", (2.8, 23.6, 18.6), (13.2, 25.4, 19.6), HOOD)
    model.box("front_left", (2.8, 11.6, 29.2), (left, 25.4, 30.4), HOOD, share="front_side")
    model.box("front_right", (right, 11.6, 29.2), (13.2, 25.4, 30.4), HOOD, share="front_side")
    model.box("front_low", (left, 11.6, 29.2), (right, low, 30.4), HOOD)
    model.box("front_high", (left, high, 29.2), (right, 25.4, 30.4), HOOD)

    for name, x0, y0, x1, y1 in (
        ("left", left - 0.6, low - 0.6, left + 0.2, high + 0.6), ("right", right - 0.2, low - 0.6, right + 0.6, high + 0.6),
        ("low", left + 0.2, low - 0.6, right - 0.2, low + 0.2), ("high", left + 0.2, high - 0.2, right - 0.2, high + 0.6)
    ):
        model.box(f"window_{name}", (x0, y0, 29.6), (x1, y1, 31.0), FRAME, share=f"window_{'side' if name in ('left', 'right') else 'end'}")

    for index, z in enumerate((20.4, 26.8)):
        for side, x in (("left", 1.0), ("right", 14.4)):
            model.box(f"rib_{side}_{index}", (x, 10.4, z), (x + 0.6, 27.0, z + 1.4), FRAME, share="rib")

    # The rollers stand on two pedestals:
    for index, z in enumerate(TIRES):
        for side, x in (("left", 1.8), ("right", 12.2)):
            model.box(f"pedestal_{side}_{index}", (x, 1.8, z - 0.3), (x + 2.0, 8.6, z + 2.3), FRAME, share="pedestal")

    model.box("gear_guard", (5.2, 1.4, 12.4), (10.8, 5.2, 16.6), HOOD)

    # The feed housing with a hopper and a chimney:
    model.box("feed_base", (2.4, 1.8, -14.0), (13.6, 5.0, -2.6), FRAME)
    model.box("feed", (1.6, 5.0, -14.6), (14.4, 26.4, -2.4), HOOD)
    model.box("feed_lid", (1.0, 26.4, -15.2), (15.0, 27.4, -1.8), FRAME)
    chimney = (11.0, 0, -8.4)
    model.drum("chimney", chimney, 2.4, 27.4, 32, disc(chimney, 2.4, STEEL_COLOR, STEEL, "y", 0.3), axis="y", sides=8)
    model.box("hopper_neck", (2.8, 27.4, -11.0), (6.8, 28.6, -6.0), STEEL)

    for name, low_corner, high_corner in (
        ("north", (1.8, 28.6, -12.2), (7.8, 31.6, -11.2)), ("south", (1.8, 28.6, -5.8), (7.8, 31.6, -4.8)),
        ("west", (1.8, 28.6, -11.2), (2.8, 31.6, -5.8)), ("east", (6.8, 28.6, -11.2), (7.8, 31.6, -5.8))
    ):
        model.box(f"hopper_{name}", low_corner, high_corner, STEEL, share="hopper_long" if name in ("north", "south") else "hopper_short")

    model.box("hopper_floor", (2.8, 28.6, -11.2), (6.8, 28.9, -5.8), DARK, omit=("down", "west", "east", "north", "south"))
    parts.nozzle(model, "west", (0, 8, -8), "x", 0, 1.6, radius=2.1)
    parts.nozzle(model, "east", (0, 8, -8), "x", 14.4, 16, radius=2.1)
    parts.nozzle(model, "north", (8, 8, 0), "z", -16, -14.6, radius=2.1)
    return model


def drum(texture):
    model = Model(texture)
    model.drum("shell", AXIS, DRUM_RADIUS, -2.4, 18.6, disc(AXIS, DRUM_RADIUS, DRUM_COLOR, DRUM), omit=("north", "south"))

    for index, z in enumerate(TIRES):
        model.drum(f"tire_{index}", AXIS, TIRE_RADIUS, z, z + 2.0, disc(AXIS, TIRE_RADIUS, STEEL_COLOR, STEEL))

    model.drum("gear", AXIS, GEAR_RADIUS, 13.4, 15.6, disc(AXIS, GEAR_RADIUS, (92, 94, 96), stripes))
    model.drum("lip", AXIS, 6.6, 17.4, 18.6, disc(AXIS, 6.6, STEEL_COLOR, STEEL), omit=("south",))
    return model


def mouth(texture):
    """The end of the drum that shows in the window: a ring of brick around the hot charge."""
    model = Model(texture)

    def paint(surface):
        across = surface.position[..., 0] - AXIS[0]
        height = surface.position[..., 1] - AXIS[1]
        distance = np.hypot(across, height)
        angle = np.arctan2(height, across)
        brightness = np.where(distance > 5.0, 0.72, 0.9)
        brightness = np.where((distance > 5.0) & (np.abs((angle * 8 / math.pi) % 1.0) < 0.14), 0.45, brightness)
        brightness = np.where((distance <= 5.0) & (height < -1.6 + 0.5 * np.sin(across * 1.7)), 1.0, brightness)
        noise = surface.random.uniform(0.94, 1.0, brightness.shape)
        return np.clip((brightness * noise)[..., None] * 255.0, 0, 255) * np.ones(3)

    model.drum("mouth", AXIS, 6.3, 18.0, 18.62, paint, omit=("north",))
    return model


def window(texture):
    (left, low), (right, high) = WINDOW
    model = Model(texture)
    model.box("window", (left + 0.2, low + 0.2, 30.1), (right - 0.2, high - 0.2, 30.3), m.glass, omit=("up", "down", "west", "east", "north"))
    return model


def drive(texture):
    model = Model(texture)
    model.drum("shaft", SHAFT, 1.5, 11.6, 32, disc(SHAFT, 1.5, m.STEEL, SHAFT_STEEL), sides=8)
    model.drum("pinion", SHAFT, PINION_RADIUS, 13.2, 15.8, disc(SHAFT, PINION_RADIUS, (92, 94, 96), stripes), sides=8)
    return model


def roller(texture):
    """Turns around the middle of its block."""
    model = Model(texture)
    center = (8, 8, 0)
    rings = m.radial(center, "z", [(0.5, 0.5), (1.0, 1.1), (1.7, 0.85)], STEEL_COLOR, rim=STEEL)
    model.drum("roller", center, ROLLER_RADIUS, 6.8, 9.2, rings, sides=8)
    return model


def main():
    texture = Texture("block/rotary_kiln/rotary_kiln", size=512)
    models = {
        "body": body(texture), "drum": drum(texture), "mouth": mouth(texture), "window": window(texture),
        "drive": drive(texture), "roller": roller(texture),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"rotary_kiln/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], models["drum"], models["drive"], scale=0.34, offset=(5.28, 3.0, 5.28))
    print(inventory.save("rotary_kiln/inventory"))
    print(texture.save())
    item_model("rotary_kiln", "rotary_kiln/inventory")


if __name__ == "__main__":
    main()
