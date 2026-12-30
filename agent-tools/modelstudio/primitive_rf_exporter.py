"""Models of the primitive RF exporter. A rotary commutator dynamo feeds a rear RF socket.

The rotor is centered at (8, 8, 8) and spins around the X axis.
The glow strips and gauge glow, so their shading is painted.

python agent-tools/modelstudio/primitive_rf_exporter.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

CASING = (74, 34, 36)
REDSTONE = (226, 28, 14)

FRAME = m.metal(m.DARK_IRON, grime=0.2)
PLATE = m.metal(m.IRON, grime=0.2, rivets=9)
DARK = m.metal((26, 24, 26), grime=0.05, edges=False, settle=0.0)
LAMINATE = m.fins(m.IRON, 2, horizontal=False, gap=0.7)
WINDING = m.fins(m.COPPER, 3, gap=0.5)
COMMUTATOR = m.fins(m.COPPER, 2, horizontal=False, gap=0.45)
CARBON = m.metal((36, 36, 40), grime=0.12, edges=False)
BRASS = m.metal(m.BRASS, grime=0.12, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
HOUSING = m.painted(CASING, chips=0.06, grime=0.16)

LETTERS = [
    "rrr..rrrr",
    "r..r.r...",
    "r..r.r...",
    "rrr..rrr.",
    "r.r..r...",
    "r..r.r...",
    "r..r.r...",
]


def conduit_material(surface):
    distance = np.minimum(surface.row, surface.height - 1 - surface.row)

    if surface.height > surface.width:
        distance = np.minimum(surface.column, surface.width - 1 - surface.column)

    brightness = np.where(distance == 0, 0.72, 1.0) + m.grain(surface, 0.05)
    colors = m.tint(REDSTONE, m.steps(brightness, 0.08))
    colors[distance >= 2] = (255, 112, 76)
    return colors


def body(texture):
    model = Model(texture)
    model.box("base", (0.6, 0.0, 0.6), (15.4, 1.6, 15.4), FRAME)
    model.box("deck", (1.4, 1.6, 1.4), (14.6, 2.6, 14.6), PLATE)

    for name, low in (("left", 1.8), ("right", 12.8)):
        model.box(f"pedestal_{name}", (low, 2.6, 6.6), (low + 1.4, 9.0, 9.4), FRAME, share="pedestal")
        model.box(f"bearing_{name}", (low - 0.15, 6.8, 6.8), (low + 1.55, 9.2, 9.2), BRASS, share="bearing")

    model.box("yoke_arch_left", (4.0, 2.6, 6.6), (4.8, 11.4, 9.4), FRAME, share="yoke_arch")
    model.box("yoke_arch_right", (9.6, 2.6, 6.6), (10.4, 11.4, 9.4), FRAME, share="yoke_arch")
    model.box("yoke_top", (4.0, 11.4, 6.2), (10.4, 12.4, 9.8), FRAME)

    model.box("field_top_core", (5.2, 10.4, 6.6), (9.2, 11.4, 9.4), LAMINATE)
    model.box("field_top_coil", (4.9, 10.6, 6.3), (9.5, 11.3, 9.7), WINDING)
    model.box("field_bottom_core", (5.2, 2.6, 6.6), (9.2, 4.6, 9.4), LAMINATE)
    model.box("field_bottom_coil", (4.9, 2.9, 6.3), (9.5, 4.3, 9.7), WINDING)

    model.box("brush_post_front", (10.8, 2.6, 9.2), (11.8, 8.6, 10.2), FRAME)
    model.box("brush_post_back", (10.8, 2.6, 5.8), (11.8, 8.6, 6.8), FRAME)
    model.box("brush_holder_front", (10.6, 7.2, 8.9), (12.0, 8.8, 9.7), BRASS)
    model.box("brush_front", (10.8, 7.4, 8.3), (11.8, 8.6, 8.9), CARBON)
    model.box("brush_holder_back", (10.6, 7.2, 6.3), (12.0, 8.8, 7.1), BRASS)
    model.box("brush_back", (10.8, 7.4, 7.1), (11.8, 8.6, 7.7), CARBON)

    model.box("housing", (3.4, 2.6, 0.9), (12.6, 10.8, 3.6), HOUSING)
    model.box("housing_top", (3.0, 10.8, 0.7), (13.0, 11.5, 3.9), FRAME)
    socket = m.radial((8, 6.8, 0), "z", [(1.7, 0.3), (2.1, 0.75), (3.1, 1.1)], m.BRASS, rim=BRASS)
    model.drum("socket", (8, 6.8, 0), 3.1, 0.2, 0.9, socket, axis="z", sides=16)

    for index, (x, y) in enumerate(((7.1, 5.9), (8.3, 5.9), (7.1, 7.1), (8.3, 7.1))):
        model.box(f"contact_{index}", (x, y, 0.02), (x + 0.6, y + 0.6, 0.3), COPPER, share="contact_pin")

    legend = {"r": (232, 60, 40)}
    panel = m.decal(HOUSING, LETTERS, legend, ("south",), (2, 1))
    model.box("panel", (3.0, 2.6, 12.6), (13.0, 5.5, 14.4), panel)
    model.box("panel_top", (2.8, 5.5, 12.4), (13.2, 5.9, 14.6), FRAME)
    model.box("gauge_bed", (7.1, 3.3, 14.4), (12.5, 4.8, 14.46), DARK)

    for index in range(6):
        x = 7.3 + index
        model.box(f"gauge_mark_{index}", (x - 0.12, 3.2, 14.4), (x + 0.12, 4.9, 14.62), BRASS, share="gauge_mark")

    for name, x, z in (("a", 1.7, 1.7), ("b", 13.1, 1.7), ("c", 1.7, 13.1), ("d", 13.1, 13.1)):
        model.box(f"bolt_{name}", (x, 2.6, z), (x + 1.2, 3.1, z + 1.2), BRASS, share="bolt")

    for name, low, high, color in (("positive", 0.0, 1.3, m.RED), ("negative", 14.7, 16.0, m.BLUE)):
        model.box(f"{name}_post", (low, 0.02, 7.0), (high, 2.0, 9.0), COPPER, share="post")
        model.box(f"{name}_insulator", (low + 0.1, 2.0, 6.6), (high - 0.1, 3.0, 9.4), m.metal(color, settle=0.0))

    return model


def rotor(texture):
    model = Model(texture)
    model.drum("shaft", (0, 8, 8), 0.55, 2.2, 13.8, PLATE, axis="x", sides=8)
    model.drum("armature", (0, 8, 8), 2.1, 5.0, 9.4, LAMINATE, axis="x", sides=8)
    model.box("coil_a", (5.3, 5.7, 7.2), (9.1, 10.3, 8.8), WINDING)
    model.box("coil_b", (5.36, 7.2, 5.7), (9.04, 8.8, 10.3), WINDING)
    model.drum("commutator", (0, 8, 8), 1.35, 10.5, 12.1, COMMUTATOR, axis="x", sides=8)
    return model


def glow(texture):
    model = Model(texture)
    model.box("deck_feed", (7.4, 2.6, 3.6), (8.6, 2.85, 5.6), conduit_material)
    model.box("deck_brush", (8.6, 2.6, 4.3), (10.7, 2.85, 5.0), conduit_material)
    model.box("riser_brush", (10.0, 2.85, 4.3), (10.7, 4.6, 5.0), conduit_material)

    for name, x in (("left", 4.2), ("right", 11.0)):
        model.box(f"riser_{name}", (x, 3.4, 0.7), (x + 0.8, 10.0, 0.9), conduit_material, share="riser")

    return model


def gauge(texture):
    model = Model(texture)
    model.box("bar", (7.3, 3.5, 14.46), (12.3, 4.6, 14.54), conduit_material)
    return model


def main():
    texture = Texture("block/primitive_rf_exporter/primitive_rf_exporter", size=256, density=3)
    parts = {
        "body": body(texture),
        "rotor": rotor(texture),
        "glow": glow(texture),
        "gauge": gauge(texture),
    }
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"primitive_rf_exporter/{name}"))

    print(Model(texture).extend(*parts.values()).save("primitive_rf_exporter/inventory"))
    print(texture.save())
    item_model("primitive_rf_exporter", "primitive_rf_exporter/inventory")


if __name__ == "__main__":
    main()
