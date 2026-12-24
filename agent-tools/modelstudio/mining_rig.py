"""Model of the mining rig, 1 block wide and 3 tall.

The head slides down one block while it drills, together with the string, which also turns around the y axis.
Coordinates here start at the ground. Models may only span from -16 to 32, so the parts are saved LIFT lower,
the string STRING_LIFT lower, and the game moves them back up.

python agent-tools/modelstudio/mining_rig.py
"""

import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
PAINT = (196, 150, 34)
TOP = 46
LIFT = 16
STRING_LIFT = 2

FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
PAINTED = m.painted(PAINT, grime=0.14)
PLATE = m.painted(PAINT, grime=0.16, rivets=8)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
ROPE = m.metal(m.DARK_IRON, edges=False, settle=0.0)

PANEL = [
    "................",
    ".yyyyyy..rr..gg.",
    ".y....y..rr..gg.",
    ".y.k..y.........",
    ".y..k.y..oooooo.",
    ".y....y..o.o.oo.",
    ".yyyyyy..oooooo.",
    "................",
]


class LoweredModel(Model):
    """Subtracts lift from every height."""

    def __init__(self, texture, lift):
        super().__init__(texture)
        self.lift = lift

    def lowered(self, point):
        return point[0], point[1] - self.lift, point[2]

    def box(self, name, low, high, material, rotate=None, omit=(), share=None):
        if rotate is not None:
            rotate = (rotate[0], rotate[1], self.lowered(rotate[2]))

        return super().box(name, self.lowered(low), self.lowered(high), material, rotate, omit, share)


def tower(texture):
    model = LoweredModel(texture, LIFT)

    model.box("rail_left", (1.7, 0, 0.6), (3.4, 2, 15), FRAME, share="rail")
    model.box("rail_right", (12.6, 0, 0.6), (14.3, 2, 15), FRAME, share="rail")
    model.box("tie_front", (3.4, 0.3, 1), (12.6, 1.7, 2.6), FRAME, share="tie")
    model.box("tie_back", (3.4, 0.3, 13), (12.6, 1.7, 14.6), FRAME, share="tie")

    for name, x, z in (("a", 1.2, 1.2), ("b", 13.2, 1.2), ("c", 1.2, 13.2), ("d", 13.2, 13.2)):
        model.box(f"leg_{name}", (x, 2, z), (x + 1.6, TOP, z + 1.6), PAINTED, share="leg")

    for index, y in enumerate((16, 30.5)):
        model.box(f"ring_front_{index}", (2.8, y, 1.5), (13.2, y + 1.2, 2.5), PAINTED, share="ring_x")
        model.box(f"ring_back_{index}", (2.8, y, 13.5), (13.2, y + 1.2, 14.5), PAINTED, share="ring_x")
        model.box(f"ring_left_{index}", (1.5, y, 2.8), (2.5, y + 1.2, 13.2), PAINTED, share="ring_z")
        model.box(f"ring_right_{index}", (13.5, y, 2.8), (14.5, y + 1.2, 13.2), PAINTED, share="ring_z")

    for index, y in enumerate((23.9, 38.8)):
        for side, x in (("left", 1.75), ("right", 13.75)):
            for name, angle in (("up", 45), ("down", -45)):
                shift = 0.0 if name == "up" else 0.03
                model.box(
                    f"brace_{side}_{name}_{index}",
                    (x + shift, y - 0.4, 0.6), (x + 0.45 + shift, y + 0.4, 15.4),
                    FRAME, rotate=("x", angle, (x, y, 8)), share="brace"
                )

    # Crown with the pulley:
    model.box("crown", (0.9, TOP, 0.9), (15.1, TOP + 1.2, 15.1), CASTING)
    pulley = m.radial((8, TOP - 0.4 - LIFT, 8), "x", [(0.7, 0.4), (1.6, 0.9), (2.2, 1.1)], m.PALE)
    model.drum("pulley", (8, TOP - 0.4, 8), 2.0, 6.6, 9.4, pulley, axis="x", sides=8)
    model.box("beacon_base", (12.6, TOP + 1.2, 12.6), (14.4, TOP + 1.5, 14.4), FRAME)
    model.box("beacon", (12.9, TOP + 1.5, 12.9), (14.1, TOP + 2, 14.1), m.metal((220, 60, 40), edges=False, settle=0.0))

    # Rotary table:
    model.box("table", (4.2, 2, 4), (11.8, 4.6, 11), CASTING)
    model.box("table_plate", (4.6, 3, 3.9), (11.4, 4.2, 4), m.hazard(), omit=("south",))
    flange = m.radial(CENTER, "y", [(1.5, 0.3), (2.2, 0.9), (2.8, 0.6), (3.4, 1.1)], m.STEEL)
    model.drum("bushing", CENTER, 3.0, 4.6, 5.6, flange, axis="y", sides=8)

    # Ore chute on the far side:
    model.box("chute", (5, 0.3, 0), (11, 2, 1), m.metal(m.IRON, grime=0.1))
    model.box("chute_mouth", (5.6, 2, 0.2), (10.4, 5.4, 4), m.by_face(PLATE, north=m.metal((26, 24, 24), edges=True, settle=0.0)))

    # Cabinet facing the player:
    legend = {"y": m.BRASS, ".": (72, 76, 78), "k": (30, 30, 32), "r": (196, 52, 40), "g": (70, 150, 74), "o": (34, 36, 38)}
    front = m.decal(m.metal((72, 76, 78), grime=0.1), PANEL, legend, ("south",))
    model.box("cabinet", (3.6, 2, 11), (12.4, 11, 15), front)
    model.box("cabinet_roof", (3.2, 11, 10.7), (12.8, 11.6, 15.4), FRAME)
    model.box("signal_terminal", (7, 0, 15), (9, 1.6, 16), m.metal(m.ORANGE, edges=False, settle=0.0))

    for name, low, high, color in (("positive", 0, 1.6, m.RED), ("negative", 14.4, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("positive_lead", (0.5, 4, 7.6), (1.1, 6, 8.4), COPPER, share="lead")
    model.box("negative_lead", (14.9, 4, 7.6), (15.5, 6, 8.4), COPPER, share="lead")
    model.box("positive_run", (0.5, 6, 7.6), (1.1, 6.6, 12.8), COPPER, share="run")
    model.box("negative_run", (14.9, 6, 7.6), (15.5, 6.6, 12.8), COPPER, share="run")
    model.box("positive_entry", (0.5, 6, 12.8), (3.6, 6.6, 13.2), COPPER, share="entry")
    model.box("negative_entry", (12.4, 6, 12.8), (15.5, 6.6, 13.2), COPPER, share="entry")
    return model


def head(texture):
    model = LoweredModel(texture, LIFT)
    center = (8, 38, 8)
    model.box("carriage", (4.4, 35.5, 4.6), (11.6, 40.5, 11.4), PLATE)
    model.box("carriage_cap", (4, 40.5, 4.2), (12, 41.3, 11.8), FRAME)
    model.box("shoe_left", (2.9, 36.5, 6.8), (4.4, 39.5, 9.2), CASTING, share="shoe")
    model.box("shoe_right", (11.6, 36.5, 6.8), (13.1, 39.5, 9.2), CASTING, share="shoe")
    motor = m.radial(center, "y", [(0.8, 0.5), (2.2, 0.95), (2.9, 1.1)], m.IRON, rim=m.fins(m.IRON, 2, horizontal=False))
    model.drum("motor", center, 2.7, 41.3, 43.6, motor, axis="y", sides=8)
    chuck = m.radial(center, "y", [(1.3, 0.4), (2.4, 1.0)], m.STEEL)
    model.drum("chuck", center, 2.2, 33.6, 35.5, chuck, axis="y", sides=8)
    return model


def string(texture, lift, bottom):
    model = LoweredModel(texture, lift)
    pipe = m.radial(CENTER, "y", [(0.6, 0.4), (1.5, 1.0)], m.STEEL, rim=m.brushed(m.STEEL, "y"))
    model.drum("pipe", CENTER, 1.3, bottom, 33.6, pipe, axis="y", sides=8)
    collar = m.metal(m.PALE, edges=True, settle=0.0)
    model.box("collar_low", (6.3, 9, 6.3), (9.7, 11.5, 9.7), collar, share="collar")
    model.box("collar_high", (6.3, 25, 6.3), (9.7, 27.5, 9.7), collar, share="collar")
    return model


def cable(texture):
    model = Model(texture)
    model.box("rope_left", (7.1, 0, 7.8), (7.5, 16, 8.2), ROPE, share="rope")
    model.box("rope_right", (8.5, 0, 7.8), (8.9, 16, 8.2), ROPE, share="rope")
    return model


def main():
    texture = Texture("block/mining_rig/mining_rig", size=256, density=2)
    parts = {
        "tower": tower(texture),
        "head": head(texture),
        "string": string(texture, STRING_LIFT, -14),
        "cable": cable(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"mining_rig/{name}"))

    inventory = Model(texture).extend(parts["tower"], parts["head"], string(texture, LIFT, 0.5))

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.18] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.18] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.2] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.2] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.15] * 3},
        "gui": {"rotation": [25, 145, 0], "translation": [0, 0.1, 0], "scale": [0.31] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.3] * 3},
    }
    print(inventory.save("mining_rig/inventory", display=display))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("mining_rig", "mining_rig/inventory")
