"""Model of the alternator, one block with the shaft at z = 0.

python agent-tools/modelstudio/alternator.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 8, 8)
SHAFT = 0.7

PAINT = (46, 92, 98)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
PAINTED = m.painted(PAINT, grime=0.16)
SHAFT_STEEL = m.brushed(m.STEEL, "z")

GAUGE = [
    ".yyyyyy.",
    "y......y",
    "y.k....y",
    "y..k...y",
    "y...r..y",
    "y......y",
    ".yyyyyy.",
]


def end_bell(color, vents):
    rings = [(1.6, 0.4), (2.6, 0.9), (3.0, 0.6), (5.2, 0.35 if vents else 1.0), (5.6, 0.7), (6.6, 1.1)]
    return m.radial(AXIS, "z", rings, color, spokes=8 if vents else 0, spoke_color=color, spoke_range=(2.8, 5.4),
                    rim=m.painted(PAINT, grime=0.16))


def body(texture):
    model = Model(texture)

    model.box("base", (1.6, 0, 2.5), (14.4, 1, 14), FRAME)
    model.box("foot_left", (2.5, 1, 4), (5, 3.6, 12.5), CASTING, share="foot")
    model.box("foot_right", (11, 1, 4), (13.5, 3.6, 12.5), CASTING, share="foot")

    stator = m.radial(AXIS, "z", [(5.8, 0.6), (6.8, 1.0)], PAINT, rim=m.fins(PAINT, 3, horizontal=False))
    model.drum("stator", AXIS, 6.2, 4.6, 11.4, stator)
    model.drum("front_bell", AXIS, 5.8, 3.4, 4.6, end_bell(PAINT, True))
    model.drum("back_bell", AXIS, 5.8, 11.4, 12.8, end_bell(PAINT, False))

    cover = m.radial(AXIS, "z", [(0.8, 0.5), (1.4, 1.1), (2.4, 0.85), (3.2, 1.05)], m.BRASS, rim=m.fins(m.BRASS, 2, horizontal=False))
    model.drum("exciter", AXIS, 3.0, 12.8, 14.8, cover, sides=8)

    model.box("terminal_box", (4, 13.6, 5), (12, 15.6, 11), m.metal(m.IRON, grime=0.14, rivets=6))
    model.box("terminal_lid", (3.6, 15.6, 4.6), (12.4, 16, 11.4), FRAME)

    for name, low, high, color in (("positive", 0, 1.6, m.RED), ("negative", 14.4, 16, m.BLUE)):
        inner = (1.6, 4) if name == "positive" else (12, 14.4)
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), m.metal(m.COPPER, edges=False), share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))
        model.box(f"{name}_bar", (low + 0.5, 4, 7.4), (high - 0.5, 15, 8.6), m.metal(m.COPPER, grime=0.2), share="bar")
        model.box(f"{name}_bend", (inner[0] - 0.5, 14, 7.4) if name == "positive" else (inner[0], 14, 7.4),
                  (inner[1], 15, 8.6) if name == "positive" else (inner[1] + 0.5, 15, 8.6),
                  m.metal(m.COPPER, grime=0.2), share="bend")

    panel = m.decal(m.metal(m.DARK_IRON, grime=0.1), GAUGE, {"y": m.BRASS, ".": (206, 200, 182), "k": (36, 36, 38), "r": m.RED}, ("south",))
    model.box("regulator", (5, 1, 13), (11, 4.8, 15), panel)
    model.box("signal_terminal", (7, 0, 15), (9, 1.6, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def rotor(texture):
    model = Model(texture)
    fan = m.radial(AXIS, "z", [(1.4, 1.1), (1.8, 0.6), (4.4, 0.45), (4.9, 1.1)], m.STEEL,
                   spokes=9, spoke_color=m.STEEL, spoke_range=(1.6, 4.6),
                   rim=m.metal(m.STEEL, grime=0.12, edges=False, settle=0.0))
    model.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 3.4), SHAFT_STEEL)
    model.drum("fan", AXIS, 4.8, 2.0, 3.0, fan)
    return model


def main():
    texture = Texture("block/alternator/alternator")
    parts = {"body": body(texture), "rotor": rotor(texture)}

    for name, model in parts.items():
        print(model.save(f"alternator/{name}"))

    print(Model(texture).extend(*parts.values()).save("alternator/inventory"))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("alternator", "alternator/inventory")
