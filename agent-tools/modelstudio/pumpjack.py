"""Model of the pumpjack. It is drawn at half size, 8 units per block, and the game scales it up.

The wellhead is at z = 4 and the crank at z = 28. The moving parts are separate models, posed by PumpjackLinkage.

python agent-tools/modelstudio/pumpjack.py
"""

import math

import materials as m
from studio import Model, Texture, item_model

MIDDLE = 4
WELL_Z = 4
CRANK = (MIDDLE, 10, 28)
CRANK_RADIUS = 3.6
PIVOT = (MIDDLE, 22, 16)
ARM = 12
INPUT = (MIDDLE, 4, 28)
CARRIER = 13
CABLES = (("left", 2.9), ("right", 4.8))
ROPE = m.metal(m.DARK_IRON, edges=False, settle=0.0)

PAINT = (188, 104, 36)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
PAINTED = m.painted(PAINT, grime=0.14)
PLATE = m.painted(PAINT, grime=0.14, rivets=10)
HEAD = m.metal(PAINT, grime=0.1, edges=False, settle=0.0)
ROD = m.brushed(m.STEEL, "y")
SHAFT_STEEL = m.brushed(m.STEEL, "x")


def base(texture):
    model = Model(texture)

    model.box("rail_left", (0.5, 0, 1), (2, 1, 31.5), FRAME, share="rail")
    model.box("rail_right", (6, 0, 1), (7.5, 1, 31.5), FRAME, share="rail")

    for index, z in enumerate((1.5, 9, 16, 22)):
        model.box(f"tie_{index}", (2, 0.1, z), (6, 0.8, z + 1.2), FRAME, share="tie")

    model.box("deck", (0.75, 1, 23.5), (7.25, 1.5, 31.25), CASTING)

    # Gearbox:
    model.box("housing", (2.25, 1.5, 25), (5.75, 12, 31), CASTING)
    model.box("housing_cap", (2, 12, 24.75), (6, 12.6, 31.25), FRAME)
    model.box("housing_seam", (2, 6.75, 24.75), (6, 7.25, 31.25), FRAME)
    model.box("grille", (2.75, 8, 24.9), (5.25, 11, 25), m.fins(m.DARK_IRON, 3), omit=("south",))
    model.box("plate", (2.75, 3, 31), (5.25, 5.5, 31.1), m.hazard(), omit=("north",))

    bearing = m.radial(CRANK, "x", [(0.8, 0.4), (1.2, 0.8), (1.5, 1.05), (2, 0.8)], m.PALE)
    model.drum("crank_bearing", CRANK, 1.5, 2, 6, bearing, axis="x", sides=8)
    input_bearing = m.radial(INPUT, "x", [(0.8, 0.4), (1.1, 0.8), (1.4, 1.05)], m.PALE)
    model.drum("input_bearing", INPUT, 1.3, 1.6, 6.4, input_bearing, axis="x", sides=8)

    # Samson post:
    length = (PIVOT[1] - 1) / math.cos(math.radians(22.5))

    for side, x in (("left", 1.2), ("right", 6.05)):
        for name, angle, shift in (("front", 22.5, 0.0), ("back", -22.5, 0.04)):
            model.box(
                f"leg_{side}_{name}",
                (x + shift, PIVOT[1] - length, PIVOT[2] - 0.6), (x + 0.75 + shift, PIVOT[1], PIVOT[2] + 0.6),
                PAINTED, rotate=("x", angle, PIVOT), share="leg"
            )

        for name, y in (("low", 7.5), ("high", 14.5)):
            spread = (PIVOT[1] - y) * math.tan(math.radians(22.5))
            model.box(
                f"brace_{side}_{name}",
                (x + 0.1, y - 0.4, PIVOT[2] - spread), (x + 0.65, y + 0.4, PIVOT[2] + spread), FRAME
            )

    for name, y in (("low", 7.5), ("high", 14.5)):
        spread = (PIVOT[1] - y) * math.tan(math.radians(22.5))

        for side, z in (("front", PIVOT[2] - spread), ("back", PIVOT[2] + spread)):
            model.box(f"rung_{name}_{side}", (1.95, y - 0.3, z - 0.3), (6.05, y + 0.3, z + 0.3), FRAME, share="rung")

    model.box("saddle_left", (1, 20.75, 14.75), (2.2, 23.25, 17.25), CASTING, share="saddle")
    model.box("saddle_right", (5.8, 20.75, 14.75), (7, 23.25, 17.25), CASTING, share="saddle")

    # Wellhead:
    well = (MIDDLE, 0, WELL_Z)
    flange = m.radial(well, "y", [(0.6, 0.5), (1.4, 0.9), (2.2, 1.1)], m.IRON)
    pipe = m.radial(well, "y", [(0.5, 0.35), (1.2, 1.0)], m.STEEL)
    model.box("cellar_plate", (0.2, 0.02, 0.2), (7.8, 0.15, 7.8), CASTING, omit=("down",))
    model.drum("casing_flange", well, 2.2, 0.15, 1, flange, axis="y", sides=8)
    model.drum("casing_head", well, 1.4, 1, 3.4, m.radial(well, "y", [(1.4, 1.0)], PAINT), axis="y", sides=8)
    model.drum("tubing_flange", well, 1.8, 3.4, 4, flange, axis="y", sides=8)
    model.drum("stuffing_box", well, 0.9, 4, 6.6, pipe, axis="y", sides=8)
    model.drum("gland", well, 1.15, 6.6, 7.1, m.radial(well, "y", [(0.4, 0.3), (1.2, 1.1)], m.BRASS), axis="y", sides=8)
    model.box("outlet", (3.5, 4.6, 0.5), (4.5, 5.6, 3.2), m.brushed(m.STEEL, "z"))
    model.box("outlet_flange", (3, 4.1, 0), (5, 6.1, 0.5), FRAME)
    model.box("valve", (3.25, 4.35, 1), (4.75, 5.85, 2.2), PAINTED)
    model.box("valve_stem", (3.85, 5.85, 1.45), (4.15, 6.8, 1.75), ROD)
    model.box("valve_wheel", (3.1, 6.8, 0.7), (4.9, 7.05, 2.5), m.metal(m.RED, edges=True))

    # Gas outlet of the casing, with a flare stack at the corner:
    gas = m.painted(m.YELLOW, grime=0.16)
    model.box("gas_line", (5.2, 1.7, 3.5), (7.6, 2.7, 4.5), gas)
    model.box("gas_flange", (7.5, 1.2, 3), (8, 3.2, 5), FRAME)
    model.box("flare_feed", (6.65, 1.8, 1.35), (7.35, 2.5, 3.5), gas)
    model.box("flare_stack", (6.7, 1.75, 0.7), (7.3, 13, 1.3), gas)
    model.box("flare_tip", (6.5, 13, 0.5), (7.5, 14.4, 1.5), m.fins(m.DARK_IRON, 2))

    return model


def crank(texture):
    model = Model(texture)
    x, y, z = CRANK
    model.box("shaft", (0.9, y - 0.5, z - 0.5), (7.1, y + 0.5, z + 0.5), SHAFT_STEEL)

    for side, x0, x1 in (("left", 0.95, 1.75), ("right", 6.25, 7.05)):
        model.box(f"arm_{side}", (x0 + 0.1, y - 1, z - 0.9), (x1 - 0.1, y + CRANK_RADIUS + 0.7, z + 0.9), FRAME, share="arm")
        model.box(f"weight_{side}", (x0, y - 4.3, z - 2.3), (x1, y - 1, z + 2.3), PLATE, share="weight")

    model.box("pin_left", (0.15, y + CRANK_RADIUS - 0.3, z - 0.3), (1.05, y + CRANK_RADIUS + 0.3, z + 0.3), SHAFT_STEEL, share="pin")
    model.box("pin_right", (6.95, y + CRANK_RADIUS - 0.3, z - 0.3), (7.85, y + CRANK_RADIUS + 0.3, z + 0.3), SHAFT_STEEL, share="pin")
    return model


def pitman(texture):
    model = Model(texture)
    x, y, z = CRANK

    for side, x0 in (("left", 0.3), ("right", 7.15)):
        model.box(f"rod_{side}", (x0, y - 0.7, z - 0.4), (x0 + 0.55, y + ARM + 0.7, z + 0.4), FRAME, share="rod")
        model.box(f"end_{side}", (x0 - 0.05, y - 0.8, z - 0.7), (x0 + 0.6, y + 0.8, z + 0.7), m.metal(m.BRASS), share="end")

    return model


def beam(texture):
    model = Model(texture)
    x, y, z = PIVOT
    tail = z + ARM

    model.box("web", (3.5, y - 0.7, 6.2), (4.5, y + 0.9, tail + 0.4), PAINTED)
    model.box("flange_top", (2.75, y + 0.9, 6.2), (5.25, y + 1.35, tail + 0.6), PAINTED)
    model.box("flange_bottom", (2.75, y - 1.2, 6.2), (5.25, y - 0.7, tail + 0.6), PAINTED)

    for index, stiffener in enumerate((9.5, 13, 19, 22.5)):
        model.box(f"stiffener_{index}", (2.9, y - 0.7, stiffener), (5.1, y + 0.9, stiffener + 0.4), PAINTED, share="stiffener")

    model.box("pivot_block", (2.4, y - 1.5, z - 1.2), (5.6, y - 0.4, z + 1.2), CASTING)
    model.box("pivot_pin", (0.8, y - 0.5, z - 0.5), (7.2, y + 0.5, z + 0.5), SHAFT_STEEL)
    model.box("equalizer", (0.4, y - 0.45, tail - 0.45), (7.6, y + 0.45, tail + 0.45), FRAME)

    edges = (-4.8, -4.0, -3.2, -2.4, -1.4, 1.4, 2.4, 3.2, 4.0, 4.8)

    for index, (low, high) in enumerate(zip(edges, edges[1:])):
        middle = max(abs(low), abs(high))
        face = z - math.sqrt(ARM ** 2 - middle ** 2) + 0.15
        depth = 4.4 - 0.5 * abs((low + high) / 2)
        model.box(f"head_{index}", (2.6, y + low, face), (5.4, y + high, face + depth), HEAD)

        for side, x0 in CABLES:
            model.box(f"wrap_{side}_{index}", (x0, y + low, face - 0.2), (x0 + 0.3, y + high, face), ROPE, share="wrap")

    return model


def cable(texture, bottom, top):
    model = Model(texture)

    for side, x0 in CABLES:
        model.box(f"cable_{side}", (x0 + 0.04, bottom, WELL_Z - 0.15), (x0 + 0.26, top, WELL_Z + 0.15), ROPE, share="cable")

    return model


def rod(texture):
    model = Model(texture)
    model.box("carrier", (2.5, CARRIER - 0.9, WELL_Z - 0.5), (5.5, CARRIER, WELL_Z + 0.5), FRAME)
    model.box("clamp", (3.5, CARRIER, WELL_Z - 0.5), (4.5, CARRIER + 0.8, WELL_Z + 0.5), m.metal(m.BRASS))
    model.box("polished_rod", (3.75, CARRIER - 10, WELL_Z - 0.25), (4.25, CARRIER - 0.9, WELL_Z + 0.25), ROD)
    return model


def main():
    texture = Texture("block/pumpjack/pumpjack", size=256, density=3)
    parts = {
        "base": base(texture),
        "crank": crank(texture),
        "pitman": pitman(texture),
        "beam": beam(texture),
        "rod": rod(texture),
        "cable": cable(texture, 0, 8),
    }

    x, y, z = INPUT
    parts["input_shaft"] = Model(texture).box(
        "shaft", (0, y - 0.7, z - 0.7), (8, y + 0.7, z + 0.7), SHAFT_STEEL
    )

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"pumpjack/{name}"))

    inventory = Model(texture)
    offset = (4, -8, -8)

    parts["cable"] = cable(texture, CARRIER, PIVOT[1])

    for name, model in parts.items():
        inventory.extend(model, offset=offset)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.22] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.22] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.15] * 3},
        "gui": {"rotation": [20, 235, 0], "scale": [0.42] * 3},
        "fixed": {"scale": [0.35] * 3},
    }

    print(inventory.save("pumpjack/inventory", display))
    print(texture.save())
    item_model("pumpjack", "pumpjack/inventory")
    well_casing()


def well_casing():
    texture = Texture("block/pumpjack/well_casing", size=128)
    middle = (8, 0, 8)
    pipe = m.metal(m.STEEL, grime=0.22, edges=False, settle=0.0)
    ends = m.radial(middle, "y", [(1.9, 0.25), (3, 1.0), (4.2, 0.8)], m.STEEL, rim=pipe)
    collar = m.radial(middle, "y", [(4.2, 0.9)], m.IRON, rim=m.metal(m.IRON, edges=False, settle=0.0))
    model = Model(texture)
    model.drum("pipe", middle, 3, 0, 16, ends, axis="y", sides=8)
    model.drum("collar_low", middle, 3.7, 0.5, 3, collar, axis="y", sides=8)
    model.drum("collar_high", middle, 3.7, 13, 15.5, collar, axis="y", sides=8)
    texture.reserve(model)
    print(model.save("pumpjack/well_casing"))
    print(texture.save())
    item_model("well_casing", "pumpjack/well_casing")


if __name__ == "__main__":
    main()
