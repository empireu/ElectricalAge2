"""Models of the RF exporter. A redstone crystal floats between two magnet poles, the output is at the back.

The crystal and the ring are centered on the middle of the block, and the game turns them.
The crystal is a cube, the game stands it on a corner and stretches it.
The crystal, the conduits and the gauge glow, so their shading is painted.

python agent-tools/modelstudio/rf_exporter.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 8, 8)
CASING = (74, 34, 36)
REDSTONE = (226, 28, 14)

FRAME = m.metal(m.DARK_IRON, grime=0.18)
PLATE = m.metal(m.IRON, grime=0.18, rivets=9)
DARK = m.metal((26, 24, 26), grime=0.05, edges=False, settle=0.0)
LAMINATE = m.fins(m.IRON, 2, horizontal=False, gap=0.7)
WINDING = m.fins(m.COPPER, 3, gap=0.5)
FLANGE = m.metal((120, 60, 34), grime=0.12)
BRASS = m.metal(m.BRASS, grime=0.1, settle=0.0)
CERAMIC = m.metal((214, 206, 190), grime=0.1, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
HOUSING = m.painted(CASING, chips=0.05, grime=0.14)

LETTERS = [
    "rrr..rrrr",
    "r..r.r...",
    "r..r.r...",
    "rrr..rrr.",
    "r.r..r...",
    "r..r.r...",
    "r..r.r...",
]

# The faces around the upper corner are lighter than the ones around the lower corner:
FACE_LIGHT = {"up": 1.15, "north": 0.98, "east": 0.84, "west": 0.7, "south": 0.6, "down": 0.5}


def crystal_material(surface):
    """A facet with a bright edge and veins."""
    veins = np.abs(m.smooth_noise(surface, 3)) < 0.1
    light = FACE_LIGHT[surface.face]
    colors = m.tint(REDSTONE, m.steps(light + m.grain(surface, 0.07), 0.07))
    colors[veins] = np.array((255, 104, 70), dtype=float) * light
    colors[surface.edge_distance() == 0] = np.array((255, 82, 48), dtype=float) * light
    return colors


def conduit_material(surface):
    """A bright core between darker edges."""
    distance = np.minimum(surface.row, surface.height - 1 - surface.row)

    if surface.height > surface.width:
        distance = np.minimum(surface.column, surface.width - 1 - surface.column)

    brightness = np.where(distance == 0, 0.72, 1.0) + m.grain(surface, 0.05)
    colors = m.tint(REDSTONE, m.steps(brightness, 0.08))
    colors[distance >= 2] = (255, 112, 76)
    return colors


def body(texture):
    model = Model(texture)
    model.box("base", (0.6, 0, 0.6), (15.4, 1.6, 15.4), FRAME)
    model.box("deck", (1.4, 1.6, 1.4), (14.6, 2.6, 14.6), PLATE)

    for name, low, flange_low, winding_low in (("left", 1.4, 0.9, 1.1), ("right", 12.2, 11.7, 11.9)):
        model.box(f"core_{name}", (low, 2.6, 6.2), (low + 2.4, 13.4, 9.8), LAMINATE, share="core")
        model.box(f"flange_low_{name}", (flange_low, 3.2, 5.6), (flange_low + 3.4, 3.9, 10.4), FLANGE, share="flange")
        model.box(f"winding_{name}", (winding_low, 3.9, 5.8), (winding_low + 3.0, 12.1, 10.2), WINDING, share="winding")
        model.box(f"flange_high_{name}", (flange_low, 12.1, 5.6), (flange_low + 3.4, 12.8, 10.4), FLANGE, share="flange")

    model.box("yoke", (1.0, 13.4, 5.8), (15.0, 15.0, 10.2), m.fins(m.IRON, 2, gap=0.7))

    for name, x in (("left", 2.2), ("right", 11.8)):
        model.box(f"clamp_{name}", (x, 13.2, 5.4), (x + 2.0, 15.3, 10.6), FRAME, share="clamp")

    # The poles, which narrow towards the crystal:
    for index, (radius, low, high) in enumerate(((2.4, 2.6, 3.5), (1.7, 3.5, 4.1), (0.9, 4.1, 4.7))):
        face = m.radial((8, 0, 8), "y", [(0.5, 1.2), (radius, 1.0)], m.PALE if index == 2 else m.IRON)
        model.drum(f"pole_low_{index}", (8, 0, 8), radius, low, high, face, axis="y", sides=8)
        model.drum(f"pole_high_{index}", (8, 0, 8), radius, 16 - high, min(16 - low, 13.4), face, axis="y", sides=8)

    # Insulators and the bus bar on the top:
    for name, x in (("left", 5.4), ("right", 10.6)):
        rings = m.radial((x, 0, 8), "y", [(0.5, 0.7), (1.0, 1.05)], (214, 206, 190), rim=CERAMIC)
        model.drum(f"insulator_{name}", (x, 0, 8), 1.0, 15.0, 15.7, rings, axis="y", sides=8)

    model.box("bus_bar", (4.6, 15.7, 7.5), (11.4, 16.0, 8.5), COPPER)

    # The output at the back:
    model.box("housing", (3.4, 2.6, 0.9), (12.6, 11.4, 3.6), HOUSING)
    model.box("housing_top", (3.0, 11.4, 0.7), (13.0, 12.1, 3.9), FRAME)
    socket = m.radial((8, 7, 0), "z", [(1.9, 0.3), (2.3, 0.75), (3.4, 1.1)], m.BRASS, rim=BRASS)
    model.drum("socket", (8, 7, 0), 3.4, 0.2, 0.9, socket, axis="z", sides=16)

    for index, (x, y) in enumerate(((7.0, 6.0), (8.4, 6.0), (7.0, 7.4), (8.4, 7.4))):
        model.box(f"contact_{index}", (x, y, 0.02), (x + 0.6, y + 0.6, 0.3), COPPER, share="contact_pin")

    # The panel at the front:
    legend = {"r": (232, 60, 40)}
    panel = m.decal(HOUSING, LETTERS, legend, ("south",), (2, 1))
    model.box("panel", (3.0, 2.6, 12.6), (13.0, 5.5, 14.4), panel)
    model.box("panel_top", (2.8, 5.5, 12.4), (13.2, 5.9, 14.6), FRAME)
    model.box("gauge_bed", (7.1, 3.3, 14.4), (12.5, 4.8, 14.46), DARK)

    for index in range(6):
        x = 7.3 + index
        low, high = x - 0.12, x + 0.12
        model.box(f"gauge_mark_{index}", (low, 3.2, 14.4), (high, 4.9, 14.62), BRASS, share="gauge_mark")

    for name, x, z in (("a", 1.7, 1.7), ("b", 13.1, 1.7), ("c", 1.7, 13.1), ("d", 13.1, 13.1)):
        model.box(f"bolt_{name}", (x, 2.6, z), (x + 1.2, 3.1, z + 1.2), BRASS, share="bolt")

    # Terminals, positive on the left and negative on the right:
    for name, low, high, color in (("positive", 0, 1.3, m.RED), ("negative", 14.7, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0.02, 7), (high, 2.0, 9), COPPER, share="post")
        model.box(f"{name}_insulator", (low + 0.1, 2.0, 6.6), (high - 0.1, 3.0, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0.02, 15.2), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def crystal(texture):
    half = 1.15
    model = Model(texture)
    model.box("crystal", [8 - half] * 3, [8 + half] * 3, crystal_material)
    return model


def crystal_icon(texture):
    """A gem for the item, where the game doesn't turn the crystal."""
    half = 1.5
    model = Model(texture)

    for axis, name in (("x", "lengthwise"), ("z", "across")):
        model.box(name, [8 - half] * 3, [8 + half] * 3, crystal_material, (axis, 45.0, CENTER))

    return model


def ring(texture):
    """Eight bars around the crystal, short enough to turn between the windings."""
    model = Model(texture)
    radius, half, thickness, height = 2.85, 1.24, 0.36, 0.3

    for turn in (0.0, 45.0):
        rotation = ("y", turn, CENTER) if turn else None
        # The bars of the second square are a bit lower, so that the corners don't flicker:
        lift = height - (0.03 if turn else 0.0)
        name = "turned" if turn else "straight"

        for side in (-1, 1):
            low, high = sorted((8 + side * radius, 8 + side * (radius - thickness)))
            model.box(f"{name}_x{side}", (low, 8 - lift, 8 - half), (high, 8 + lift, 8 + half), BRASS, rotation, share="bar_x")
            model.box(f"{name}_z{side}", (8 - half, 8 - lift, low), (8 + half, 8 + lift, high), BRASS, rotation, share="bar_z")

    return model


def conduits(texture):
    model = Model(texture)
    # From both cores to the output:
    model.box("deck_middle", (7.3, 2.6, 3.6), (8.7, 2.85, 5.7), conduit_material)
    model.box("deck_left", (4.4, 2.6, 4.3), (7.3, 2.85, 5.1), conduit_material)
    model.box("deck_right", (8.7, 2.6, 4.3), (11.6, 2.85, 5.1), conduit_material)

    for name, x in (("left", 4.2), ("right", 11.0)):
        model.box(f"riser_{name}", (x, 3.4, 0.7), (x + 0.8, 10.6, 0.9), conduit_material, share="riser")
        model.box(f"riser_inside_{name}", (x, 3.4, 3.6), (x + 0.8, 10.6, 3.8), conduit_material, share="riser_inside")

    for name, x in (("left", 2.2), ("right", 13.0)):
        model.box(f"core_light_{name}", (x, 4.6, 10.2), (x + 0.8, 11.4, 10.4), conduit_material, share="core_light")

    model.box("deck_front", (7.3, 2.6, 10.4), (8.7, 2.85, 12.6), conduit_material)
    return model


def gauge(texture):
    model = Model(texture)
    model.box("bar", (7.3, 3.5, 14.46), (12.3, 4.6, 14.54), conduit_material)
    return model


def main():
    texture = Texture("block/rf_exporter/rf_exporter", size=256, density=3)
    parts = {
        "body": body(texture), "crystal": crystal(texture), "ring": ring(texture),
        "conduits": conduits(texture), "gauge": gauge(texture),
    }
    icon = crystal_icon(texture)
    texture.reserve(*parts.values(), icon)

    for name, model in parts.items():
        print(model.save(f"rf_exporter/{name}"))

    shown = [model for name, model in parts.items() if name != "crystal"]
    print(Model(texture).extend(*shown, icon).save("rf_exporter/inventory"))
    print(texture.save())
    item_model("rf_exporter", "rf_exporter/inventory")


if __name__ == "__main__":
    main()
