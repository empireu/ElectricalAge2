"""Models of the air separator: a compressor with a flywheel, and an insulated column of 3 blocks behind it.

The game moves the column 1 block up and 1 block back and turns the wheel. The front faces south.
The colored bands show what leaves on each side: nitrogen at the top, oxygen on the right, argon on the left.

python agent-tools/modelstudio/air_separator.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

FRAME = parts.FRAME
COPPER = parts.COPPER
MACHINE_COLOR = (46, 92, 120)
MACHINE = m.metal(MACHINE_COLOR, grime=0.14)
COLUMN_COLOR = (206, 212, 216)
COLUMN = m.metal(COLUMN_COLOR, grime=0.08, rivets=6, settle=0.04)
COLUMN_PLAIN = m.metal(COLUMN_COLOR, grime=0.08, edges=False, settle=0.04)
BAND = m.metal((146, 152, 158), grime=0.1, edges=False)
NITROGEN_BAND = (40, 42, 46)
OXYGEN_BAND = (72, 148, 206)
ARGON_BAND = (142, 104, 186)

GAUGE = [
    ".kkk.",
    "kwwwk",
    "kwrwk",
    "kwwrk",
    ".kkk.",
]

GAUGE_COLORS = {"k": (32, 34, 38), "w": (232, 230, 218), "r": (184, 42, 34)}


def frosted(surface):
    """Ice that creeps up from the bottom of a cold part."""
    colors = COLUMN(surface)
    height = (surface.position[..., 1] + 16) / 14.0
    ice = height + m.smooth_noise(surface, 5) * 0.5 < 0.75
    colors[ice] = colors[ice] * 0.25 + np.array((226, 240, 250.0)) * 0.75
    return colors


def compressor(texture):
    model = Model(texture)
    model.box("foot", (0.6, 0, 0.6), (15.4, 1.6, 15.4), FRAME)
    model.box("crankcase", (4.2, 1.6, 2.4), (11.8, 9.6, 12.2), MACHINE)

    # Two cooled cylinders, standing on the crankcase:
    for name, z in (("back", 4.8), ("front", 9.6)):
        center = (8, 0, z)
        model.drum(f"cylinder_{name}", center, 2.2, 9.6, 13.6, m.radial(center, "y", [(2.2, 0.9)], MACHINE_COLOR, rim=m.fins((92, 128, 148), 2)), axis="y", sides=8)
        model.box(f"head_{name}", (5.6, 13.6, z - 1.9), (10.4, 15.2, z + 1.9), FRAME, share="head")

    model.box("manifold", (10.4, 13.9, 4.0), (11.4, 14.9, 10.4), COPPER)
    model.box("riser", (11.4, 13.9, 1.0), (12.4, 14.9, 5.0), COPPER)
    model.box("delivery", (11.4, 13.9, 0), (12.4, 14.9, 1.0), COPPER)

    # The motor cabinet on the left and the intake filter on the right:
    cabinet = m.decal(m.metal((188, 190, 182), grime=0.1), GAUGE, GAUGE_COLORS, ("south",), offset=(1, 2))
    model.box("cabinet", (1.2, 1.6, 9.6), (4.2, 9.4, 13.6), cabinet)
    model.box("cabinet_back", (1.4, 1.6, 2.2), (4.2, 7.4, 6.4), m.metal((188, 190, 182), grime=0.12))
    center = (13.4, 0, 4.4)
    model.drum("filter", center, 1.9, 2.8, 8.4, m.radial(center, "y", [(1.9, 0.8)], (150, 136, 100), rim=m.fins((176, 160, 118), 2, horizontal=False)), axis="y", sides=8)
    model.drum("filter_cap", center, 2.2, 8.4, 9.2, m.radial(center, "y", [(2.2, 1.0)], m.IRON), axis="y", sides=8)
    model.box("filter_pipe", (11.6, 3.2, 3.6), (12.4, 4.8, 5.2), FRAME)

    center = (8, 8, 0)
    model.drum("bearing", center, 1.8, 12.2, 13.0, m.radial(center, "z", [(1.8, 1.0)], m.BRASS), axis="z", sides=8, omit=("north",))
    parts.power_terminals(model)
    parts.signal_socket(model)
    return model


def wheel(texture):
    """Turns around the middle of the block."""
    model = Model(texture)
    center = (8, 8, 0)
    red = m.metal((156, 48, 36), grime=0.12, edges=False)
    model.ring("rim", center, 4.4, 5.9, 13.2, 14.8, m.radial(center, "z", [(4.8, 0.8), (5.6, 1.05), (6.2, 0.9)], (156, 48, 36), rim=red))
    model.drum("hub", center, 1.4, 13.0, 15.2, m.radial(center, "z", [(0.6, 0.6), (1.4, 1.1)], m.STEEL), axis="z", sides=8)

    for angle in (0, 45, -45):
        rotation = ("z", angle, center) if angle else None
        model.box(f"spoke_{angle}", (7.4, 3.4, 13.7), (8.6, 12.6, 14.3), red, rotate=rotation, share="spoke")

    model.box("spoke_across", (3.4, 7.4, 13.72), (12.6, 8.6, 14.28), red, share="spoke_across")
    return model


def column(texture):
    model = Model(texture)
    center = (8, 0, 8)
    model.box("plinth", (0.8, -16, 0.8), (15.2, -14.4, 15.2), FRAME)
    model.box("cold_box", (1.4, -14.4, 1.4), (14.6, 4, 14.6), frosted)

    for name, y in (("low", -9.4), ("high", 1.2)):
        model.box(f"strap_{name}", (1.0, y, 1.0), (15.0, y + 1.2, 15.0), BAND, share="strap")

    model.box("collar", (2.0, 4, 2.0), (14.0, 5.2, 14.0), FRAME)
    shell = m.radial(center, "y", [(4.6, 0.8), (5.4, 1.0)], COLUMN_COLOR, rim=COLUMN_PLAIN)
    model.drum("tower", center, 5.4, 5.2, 27, shell, axis="y")

    for index, y in enumerate((9.0, 14.4, 19.8, 25.2)):
        model.drum(f"tray_{index}", center, 5.8, y, y + 0.9, m.radial(center, "y", [(5.8, 1.0)], (146, 152, 158), rim=BAND), axis="y")

    model.drum("shoulder", center, 4.0, 27, 29, m.radial(center, "y", [(4.0, 1.0)], COLUMN_COLOR, rim=COLUMN_PLAIN), axis="y")
    parts.nozzle(model, "nitrogen", center, "y", 29, 32, radius=2.5, band=NITROGEN_BAND)
    parts.nozzle(model, "oxygen", (0, -6, 8), "x", 14.6, 16, radius=2.6, band=OXYGEN_BAND)
    parts.nozzle(model, "argon", (0, -6, 8), "x", 0, 1.4, radius=2.6, band=ARGON_BAND)

    # The pipe that brings in the compressed air, and a ladder on the back:
    model.box("feed_low", (11.4, -2.1, 14.6), (12.4, -1.1, 16), COPPER)
    model.box("feed_riser", (12.8, 5.2, 11.6), (13.8, 18, 12.6), COPPER)
    model.box("feed_high", (11.2, 17, 10.4), (12.8, 18, 12.6), COPPER)

    for name, x in (("left", 5.8), ("right", 9.6)):
        model.box(f"rail_{name}", (x, 5.2, 1.6), (x + 0.6, 28, 2.2), FRAME, share="ladder_rail")

    for index in range(7):
        y = 7.0 + 3.0 * index
        model.box(f"rung_{index}", (6.4, y, 1.7), (9.6, y + 0.5, 2.1), FRAME, share="rung")

    return model


def main():
    texture = Texture("block/air_separator/air_separator", size=256)
    models = {"compressor": compressor(texture), "wheel": wheel(texture), "column": column(texture)}
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"air_separator/{name}"))

    inventory = Model(texture)
    inventory.extend(models["compressor"], models["wheel"], scale=0.36, offset=(5.12, 0, 7.8))
    inventory.extend(models["column"], scale=0.36, offset=(5.12, 5.76, 2.04))
    print(inventory.save("air_separator/inventory"))
    print(texture.save())
    item_model("air_separator", "air_separator/inventory")


if __name__ == "__main__":
    main()
