"""Models of the tesla coil, 1 block wide and 3 tall, and of the segment that electric arcs are drawn with.

Coordinates here start at the ground. Models may only span from -16 to 32, so the coil is saved LIFT lower,
and the game moves it back up.

python agent-tools/modelstudio/tesla_coil.py
"""

import numpy as np

import materials as m
from studio import LoweredModel, Model, Texture, item_model

LIFT = 16
CENTER = (8, 0, 8)

FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
CERAMIC = m.metal((214, 206, 190), grime=0.1, settle=0.0)

PANEL = [
    "..................",
    ".kkkkkk....yy.....",
    ".k....k...yyyy....",
    ".k.b..k...ykky....",
    ".k..b.k..yykkyy...",
    ".k....k..yykkyy...",
    ".kkkkkk.yyyyyyyy..",
    "........yyykkyyy..",
    ".r..g...yyyyyyyy..",
    "..................",
]


def plain(color):
    def paint(surface):
        return np.ones((surface.height, surface.width, 1)) * np.array(color, dtype=float)

    return paint


def coil(texture):
    model = LoweredModel(texture, LIFT)

    model.box("foot", (0.6, 0.1, 0.6), (15.4, 1.6, 15.4), FRAME)

    legend = {"k": (32, 32, 34), "y": m.YELLOW, "b": (188, 196, 204), "r": (196, 52, 40), "g": (70, 150, 74), ".": (66, 72, 80)}
    cabinet = m.metal((66, 72, 80), grime=0.16)
    front = m.decal(cabinet, PANEL, legend, ("south",))
    model.box("cabinet", (1.6, 1.6, 1.6), (14.4, 10, 14.4), front)

    for name, x, z in (("a", 1, 1), ("b", 13, 1), ("c", 1, 13), ("d", 13, 13)):
        model.box(f"post_{name}", (x, 1.6, z), (x + 2, 10, z + 2), FRAME, share="post")

    model.box("vents_left", (1.4, 3, 4.4), (1.6, 8.8, 11.6), m.fins(m.DARK_IRON, 3), omit=("east",), share="vents")
    model.box("vents_right", (14.4, 3, 4.4), (14.6, 8.8, 11.6), m.fins(m.DARK_IRON, 3), omit=("west",), share="vents")
    model.box("table", (0.8, 10, 0.8), (15.2, 11.4, 15.2), CASTING)

    # The primary winding, a flat spiral on ceramic blocks:
    for name, low, high in (
        ("north", (7, 11.4, 1.6), (9, 12.6, 5)), ("south", (7, 11.4, 11), (9, 12.6, 14.4)),
        ("west", (1.6, 11.4, 7), (5, 12.6, 9)), ("east", (11, 11.4, 7), (14.4, 12.6, 9)),
    ):
        model.box(f"block_{name}", low, high, CERAMIC, share=f"block_{'z' if name in ('north', 'south') else 'x'}")

    turns = m.radial(
        CENTER, "y",
        [(3.4, 0.3), (3.8, 1.1), (4.2, 0.4), (4.8, 1.15), (5.2, 0.4), (5.8, 1.1), (6.2, 0.4), (6.8, 1.15)],
        m.COPPER, rim=COPPER
    )
    model.drum("primary", CENTER, 6.8, 12.6, 13.5, turns, axis="y", sides=8)

    # The secondary winding between two flanges:
    flange = m.radial(CENTER, "y", [(2.6, 0.5), (3.6, 1.05)], (120, 60, 34))
    model.drum("flange_low", CENTER, 3.6, 13.5, 14.8, flange, axis="y", sides=8)
    winding = m.radial(CENTER, "y", [(2.6, 0.9)], m.COPPER, rim=m.fins(m.COPPER, 2, gap=0.66))
    model.drum("winding", CENTER, 2.6, 14.8, 36.4, winding, axis="y", sides=8)
    model.drum("flange_high", CENTER, 3.4, 36.4, 37.4, flange, axis="y", sides=8)
    neck = m.radial(CENTER, "y", [(1.4, 0.9)], m.BRASS, rim=m.metal(m.BRASS, edges=False, settle=0.0))
    model.drum("neck", CENTER, 1.4, 37.4, 39.4, neck, axis="y", sides=8)

    # The toroid is a stack of discs:
    polished = m.brushed(m.PALE, "x")
    for index, (radius, low, high) in enumerate(((5.4, 39.4, 40.4), (6.9, 40.4, 41.2), (7.6, 41.2, 43.4), (6.9, 43.4, 44.2), (5.4, 44.2, 45.2))):
        face = m.radial(CENTER, "y", [(2.2, 0.62), (3.2, 0.8), (4.6, 0.98), (5.4, 1.08), (7.6, 0.96)], m.PALE, rim=polished)
        model.drum(f"toroid_{index}", CENTER, radius, low, high, face, axis="y", sides=8)

    cap = m.radial(CENTER, "y", [(0.7, 1.2), (1.6, 0.9)], m.BRASS, rim=m.metal(m.BRASS, edges=False, settle=0.0))
    model.drum("cap", CENTER, 1.6, 45.2, 46.2, cap, axis="y", sides=8)

    # Terminals, positive on the left and negative on the right:
    for name, low, high, color in (("positive", 0, 1.4, m.RED), ("negative", 14.6, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0, 15.4), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def main():
    texture = Texture("block/tesla_coil/tesla_coil", size=256, density=2)
    body = coil(texture)
    texture.reserve(body)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.18] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.18] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.2] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.2] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.15] * 3},
        "gui": {"rotation": [25, 145, 0], "translation": [0, 0.1, 0], "scale": [0.31] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.3] * 3},
    }
    print(body.save("tesla_coil/tesla_coil", display=display))
    print(texture.save())

    glow = Texture("block/electric_arc/electric_arc", size=128, density=1)
    segment = Model(glow)
    segment.box("segment", (0, 0, 0), (16, 16, 16), plain((255, 255, 255)))
    print(segment.save("electric_arc/segment"))
    print(glow.save())


if __name__ == "__main__":
    main()
    item_model("tesla_coil", "tesla_coil/tesla_coil")
