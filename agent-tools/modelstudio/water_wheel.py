"""Model of the water wheel, drawn at half size and centered on the hub. It turns around the z axis.

The game scales it back to full size, because a model may only span three blocks.

python agent-tools/modelstudio/water_wheel.py
"""

import math

import materials as m
from studio import Model, Texture, item_model

HUB = (8, 8, 8)
OAK = (134, 104, 64)
DARK_OAK = (92, 68, 42)
WET_OAK = (104, 82, 54)

BEAM = m.wood(DARK_OAK)
PLANKS = m.wood(OAK)
PADDLE = m.wood(WET_OAK)
BAND = m.metal(m.DARK_IRON, grime=0.25)
STRAP = m.metal(m.IRON, grime=0.25)
SHAFT_STEEL = m.brushed(m.STEEL, "z")

FRONT, BACK = 4.7, 11.3
RIM_OUTER = 14.4
RIM_INNER = 12.4
PADDLE_TIP = 18.0
DIRECTIONS = 16


def radial_box(model, name, index, inner, outer, half_width, start, end, material, omit=()):
    """A box that points away from the hub, in one of sixteen directions."""
    quarter, remainder = divmod(index + 1, 4)
    angle = (remainder - 1) * 22.5
    across = {0: (1, 0), 1: (0, 1), 2: (-1, 0), 3: (0, -1)}[quarter % 4]
    side = (abs(across[1]), abs(across[0]))

    low, high = [0, 0, start], [0, 0, end]

    for axis in range(2):
        first = HUB[axis] + across[axis] * inner
        second = HUB[axis] + across[axis] * outer
        low[axis] = min(first, second) - side[axis] * half_width
        high[axis] = max(first, second) + side[axis] * half_width

    model.box(f"{name}_{index}", low, high, material, ("z", angle, HUB) if angle else None, omit, share=name)


def wheel(texture):
    model = Model(texture)

    model.box("shaft", (7.5, 7.5, 4), (8.5, 8.5, 12), SHAFT_STEEL)
    hub = m.radial(HUB, "z", [(1.1, 0.6), (3.2, 1.0), (3.9, 0.8)], DARK_OAK, rim=BEAM)
    model.drum("hub", HUB, 3.2, FRONT - 0.5, BACK + 0.5, hub, axis="z", sides=8)

    for name, start in (("band_front", FRONT - 0.3), ("band_back", BACK - 0.3)):
        model.drum(name, HUB, 3.5, start, start + 0.6, BAND, axis="z", sides=8)

    segment = RIM_OUTER * math.tan(math.pi / DIRECTIONS)

    for index in range(DIRECTIONS):
        stagger = 0.03 * (index % 2)

        for name, start, end in (("rim_front", FRONT, FRONT + 1), ("rim_back", BACK - 1, BACK)):
            radial_box(model, name, index, RIM_INNER, RIM_OUTER, segment, start + stagger, end - stagger, PLANKS)

        radial_box(
            model, "sole", index, RIM_INNER + 0.1, RIM_INNER + 0.6, segment - 0.3, FRONT + 1, BACK - 1, PLANKS,
            omit=("north", "south")
        )

        radial_box(model, "paddle", index, RIM_INNER + 0.6, PADDLE_TIP, 0.35, FRONT + 0.2, BACK - 0.2, PADDLE)
        radial_box(model, "strap", index, RIM_OUTER - 0.4, PADDLE_TIP - 0.6, 0.45, FRONT + 1.4, FRONT + 2.0, STRAP)

        if index % 2 == 0:
            radial_box(model, "spoke_front", index, 3.2, RIM_INNER + 0.4, 0.6, FRONT + 0.1, FRONT + 1.3, BEAM)
            radial_box(model, "spoke_back", index, 3.2, RIM_INNER + 0.4, 0.6, BACK - 1.3, BACK - 0.1, BEAM)

    return model


def main():
    texture = Texture("block/water_wheel/water_wheel", size=256, density=4)
    model = wheel(texture)

    texture.reserve(model)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.3] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.3] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3},
        "gui": {"rotation": [20, 205, 0], "scale": [0.42] * 3},
        "fixed": {"scale": [0.42] * 3},
    }

    print(model.save("water_wheel/wheel", display))
    print(texture.save())
    item_model("water_wheel", "water_wheel/wheel")


if __name__ == "__main__":
    main()
