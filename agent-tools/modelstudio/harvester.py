"""Models of the harvester: a gearbox with a slewing head on top, and one piece of the boom, which the game repeats.

The boom pieces are modelled one block east of the hub, and lie along the x axis.

python agent-tools/modelstudio/harvester.py
"""

import math

import materials as m
from studio import Model, Texture, item_model

BODY_COLOR = (168, 52, 36)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BODY = m.painted(BODY_COLOR, grime=0.16)
TRIM = m.metal(m.STEEL, grime=0.18)
SHAFT_STEEL = m.brushed(m.STEEL, axis="z")
RAIL = m.painted(m.YELLOW, grime=0.18, chips=0.04)
BRACE = m.metal(m.STEEL, grime=0.2, edges=False)
BAT = m.wood((150, 112, 66))
TINE = m.metal(m.PALE, grime=0.1, edges=False, settle=0.0)
REEL_AXIS = (0, 17.5, 8)
CENTER = (8, 0, 8)
SHAFT_AXIS = (8, 8, 0)


def base(texture):
    model = Model(texture)
    model.box("plinth", (1, 0.1, 1), (15, 1.8, 15), FRAME)
    model.box("housing", (2.4, 1.8, 2.4), (13.6, 12, 13.6), BODY)
    model.box("lid", (2, 12, 2), (14, 13, 14), m.by_face(FRAME, up=m.metal(m.DARK_IRON, grime=0.2, rivets=5)))

    ring = m.radial(SHAFT_AXIS, "z", [(1.4, 0.4), (3.2, 1.0)], m.STEEL, rim=TRIM)
    model.drum("bearing_front", SHAFT_AXIS, 3.0, 13.6, 14.8, ring, axis="z", sides=8)
    model.drum("bearing_back", SHAFT_AXIS, 3.0, 1.2, 2.4, ring, axis="z", sides=8)

    model.box("chute", (13.6, 2.4, 4.4), (15.6, 9, 11.6), m.painted(BODY_COLOR, grime=0.22))
    model.box("chute_mouth", (15.4, 3.2, 5.2), (15.8, 8.2, 10.8), m.metal((30, 30, 32), edges=False, settle=0.0))
    model.box("inspection_plate", (2.1, 4, 5), (2.4, 10, 11), m.metal(m.STEEL, grime=0.22, rivets=5))
    return model


def shaft(texture):
    model = Model(texture)
    model.box("shaft", (7, 7, 0), (9, 9, 16), SHAFT_STEEL)
    return model


def head(texture):
    model = Model(texture)
    slew = m.radial(CENTER, "y", [(3.4, 0.7), (4.2, 1.0), (5.2, 0.8)], m.STEEL, rim=m.fins(m.STEEL, 2, horizontal=False))
    model.drum("slew_ring", CENTER, 5, 13, 14.6, slew, axis="y", sides=16)
    model.drum("turntable", CENTER, 4.2, 14.6, 16, m.radial(CENTER, "y", [(4.4, 1.0)], BODY_COLOR, rim=BODY), axis="y", sides=16)
    model.box("tower", (5.6, 16, 5.2), (10.4, 26, 10.8), BODY)
    model.box("mast", (7.2, 26, 7.2), (8.8, 31.2, 8.8), TRIM)
    model.box("mast_cap", (6.8, 30.6, 6.8), (9.2, 31.8, 9.2), m.metal(m.YELLOW, grime=0.1))

    for name, sign in (("east", 1), ("west", -1)):
        pivot = (8, 30.4, 8)
        low, high = (8.4, 30.0, 7.6), (23.4, 30.8, 8.4)

        if sign < 0:
            low, high = (-7.4, 30.0, 7.6), (7.6, 30.8, 8.4)

        model.box(f"stay_{name}", low, high, BRACE, ("z", -22.5 * sign, pivot), share="stay")

    return model


def truss(texture):
    model = Model(texture)

    for name, z in (("near", 5.4), ("far", 9.4)):
        model.box(f"rail_{name}", (16, 23.2, z), (32, 24.4, z + 1.2), RAIL, omit=("east", "west"), share="rail")

    for index in range(4):
        x = 17.6 + 4 * index
        model.box(f"tie_{index}", (x, 23.4, 6.6), (x + 0.8, 24.2, 9.4), BRACE, omit=("north", "south"), share="tie")

    model.box("hanger", (31.2, 16.7, 7.4), (31.9, 23.4, 8.6), TRIM)
    model.box("hanger_top", (31.1, 23.0, 6.6), (32, 23.6, 9.4), TRIM)
    return model


def reel(texture):
    model = Model(texture)
    model.box("axle", (16, 16.9, 7.4), (31.2, 18.1, 8.6), m.brushed(m.STEEL, axis="x"), omit=("east", "west"))
    model.box("axle_end", (31.9, 16.9, 7.4), (32, 18.1, 8.6), m.brushed(m.STEEL, axis="x"), omit=("west",))

    radius = 4.6

    for index in range(4):
        angle = math.pi / 2 * index
        y = REEL_AXIS[1] + radius * round(math.cos(angle))
        z = REEL_AXIS[2] + radius * round(math.sin(angle))
        upright = index % 2 == 0
        thickness = (0.35, 0.9) if upright else (0.9, 0.35)

        model.box(
            f"bat_{index}", (16.3, y - thickness[0], z - thickness[1]), (30.9, y + thickness[0], z + thickness[1]),
            BAT, share="bat"
        )

        for number in range(4):
            x = 17.8 + 3.6 * number
            direction = 1 if index in (0, 1) else -1
            low, high = [x, y, z], [x + 0.5, y, z]
            along, across = (1, 2) if upright else (2, 1)
            low[across] -= 0.25
            high[across] += 0.25
            low[along] += 0.35 if direction > 0 else -1.6
            high[along] += 1.6 if direction > 0 else -0.35
            model.box(f"tine_{index}_{number}", low, high, TINE, share="tine")

    for index, x in enumerate((17, 29.6)):
        model.box(f"arm_upright_{index}", (x, 13.2, 7.6), (x + 0.6, 21.8, 8.4), TRIM, share="arm")
        model.box(f"arm_level_{index}", (x + 0.05, 17.1, 3.7), (x + 0.55, 17.9, 12.3), TRIM, share="arm_level")

    return model


def main():
    texture = Texture("block/harvester/harvester", size=256, density=2)
    parts = {
        "base": base(texture),
        "shaft": shaft(texture),
        "head": head(texture),
        "truss": truss(texture),
        "reel": reel(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"harvester/{name}"))

    scale = 0.75
    offset = (8 * (1 - scale) - 4, 0, 8 * (1 - scale))
    inventory = Model(texture)
    inventory.extend(parts["base"], parts["shaft"], parts["head"], offset=offset, scale=scale)
    inventory.extend(parts["truss"], parts["reel"], offset=(offset[0] - 2.4, offset[1], offset[2]), scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.28] * 3},
        "gui": {"rotation": [28, 215, 0], "translation": [1.5, -1.4, 0], "scale": [0.58] * 3},
        "fixed": {"rotation": [0, 180, 0], "scale": [0.55] * 3},
    }

    print(inventory.save("harvester/inventory", display=display))
    print(texture.save())
    item_model("harvester", "harvester/inventory")


if __name__ == "__main__":
    main()
