"""Models of the buggy: the body, which looks toward positive z, a wheel and the steering.

python agent-tools/modelstudio/buggy.py
"""

import materials as m
from steering import knuckle, tie_rod
from studio import Model, Texture, item_model

BODY_COLOR = (196, 92, 24)
BODY = m.painted(BODY_COLOR, grime=0.16, chips=0.015)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CAGE = m.metal((70, 72, 76), grime=0.14, edges=False)
STEEL = m.metal(m.STEEL, grime=0.18)
SEAT = m.metal((58, 40, 32), grime=0.2, rough=0.05)
ENGINE = m.metal(m.IRON, grime=0.3)
BLACK = m.metal((30, 30, 32), edges=False, settle=0.0)
LAMP = m.metal((244, 236, 200), grime=0.04, edges=False, settle=0.0)
TAIL_LAMP = m.metal((176, 34, 28), grime=0.06, edges=False, settle=0.0)
WHEEL_CENTER = (8, 8, 8)
WHEEL_HEIGHT = 5.5
WHEEL_POSITIONS = [(-5, 22), (21, 22), (-5, -5), (21, -5)]
PIVOT = 9.6
WHEEL_OFFSET = 3.4


def body(texture):
    model = Model(texture)
    model.box("pan", (-1, 4, -10), (17, 5.6, 15.55), FRAME)
    model.box("pan_front", (1, 4.5, 15.55), (15, 5.6, 24), FRAME)
    model.box("axle_front", (8 - PIVOT, 4.9, 21.4), (8 + PIVOT, 6.1, 22.6), STEEL)
    model.box("axle_rear", (-3.2, 4.9, -5.6), (19.2, 6.1, -4.4), STEEL)

    model.box("hood", (0.4, 5.6, 14.6), (15.6, 9.6, 25), BODY)
    model.box("hood_top", (2, 9.6, 15.4), (14, 10.6, 23.4), m.painted(BODY_COLOR, grime=0.12, chips=0.015))
    model.box("scoop", (5.6, 10.6, 17), (10.4, 11.8, 21.4), m.by_face(FRAME, south=BLACK))
    model.box("grille", (4.8, 6, 24.9), (11.2, 9, 25.3), m.fins(m.DARK_IRON, 2))
    model.box("bumper", (-1.4, 4.4, 26.4), (17.4, 6.4, 27.8), STEEL)

    for name, x in (("right", 1.2), ("left", 13)):
        model.box(f"bumper_arm_{name}", (x, 4.8, 24), (x + 1.8, 6, 26.4), FRAME, share="bumper_arm")
        model.drum(
            f"lamp_{name}", (x + 0.9, 7.8, 0), 1.6, 24.8, 26, m.radial((x + 0.9, 7.8, 0), "z", [(1.1, 1.0)], (244, 236, 200), rim=STEEL),
            axis="z", sides=8
        )

    model.box("dashboard", (0.2, 9.6, 12.8), (15.8, 12.2, 14.6), m.by_face(BLACK, up=FRAME))
    model.box("gauge_panel", (9.4, 10.2, 12.6), (14, 11.8, 12.9), m.metal((214, 206, 176), grime=0.1))

    wheel_tilt = ("x", 22.5, (11.8, 12.6, 11.4))
    model.box("steering_column", (11.3, 12.1, 11.4), (12.3, 13.1, 14.4), FRAME, wheel_tilt)
    model.box("steering_top", (9.6, 14.6, 10.9), (14, 15.2, 11.5), BLACK, wheel_tilt, share="steering_level")
    model.box("steering_bottom", (9.6, 10, 10.9), (14, 10.6, 11.5), BLACK, wheel_tilt, share="steering_level")
    model.box("steering_right", (9.4, 10.6, 10.95), (10, 14.6, 11.45), BLACK, wheel_tilt, share="steering_upright")
    model.box("steering_left", (13.6, 10.6, 10.95), (14.2, 14.6, 11.45), BLACK, wheel_tilt, share="steering_upright")
    model.box("steering_spoke", (10, 12.3, 11), (13.6, 12.9, 11.4), STEEL, wheel_tilt)

    for name, x in (("right", 0.8), ("left", 8.8)):
        model.box(f"seat_{name}", (x, 5.6, 1), (x + 6.4, 7.4, 9.4), SEAT, share="seat")
        model.box(f"seat_back_{name}", (x + 0.1, 7, -0.4), (x + 6.3, 17, 1.3), SEAT, ("x", -22.5, (8, 7, 0)), share="seat_back")

    for name, x in (("right", -1.8), ("left", 16.2)):
        model.box(f"side_{name}", (x, 5, -3), (x + 1.6, 8.6, 15.6), BODY, share="side")
        model.box(f"step_{name}", (x - 0.6, 3.7, 0), (x + 2.2, 4.9, 12), FRAME, share="step")

    for name, x in (("right", -0.9), ("left", 15.7)):
        model.box(f"post_rear_{name}", (x, 5.6, -3.4), (x + 1.2, 29.6, -2.2), CAGE, share="post_rear")
        model.box(
            f"post_front_{name}", (x + 0.3, 9.4, 14.6), (x + 0.9, 31, 15.3), CAGE, ("x", -22.5, (8, 9.4, 15)),
            share="post_front"
        )
        model.box(f"rail_{name}", (x, 28.4, -2.2), (x + 1.2, 29.6, 7.4), CAGE, share="rail")

    model.box("bar_rear", (0.3, 28.4, -3.3), (15.7, 29.5, -2.3), CAGE, share="bar")
    model.box("bar_middle", (0.3, 17.4, -3.3), (15.7, 18.5, -2.3), CAGE, share="bar")
    model.box("roof", (-1.2, 29.6, -3.8), (17.2, 30.4, 8), m.painted(BODY_COLOR, grime=0.14, chips=0.01))

    model.box("engine", (3, 5.6, -10.4), (13, 10.6, -3.6), ENGINE)
    model.box("engine_heads", (4, 10.6, -9.4), (12, 12, -4.4), m.fins(m.IRON, 2))
    model.box("fuel_tank", (0.6, 6.0, -2.6), (15.4, 10.6, -0.9), m.painted((150, 44, 36), grime=0.18))
    model.box("fuel_cap", (13.2, 10.6, -2.3), (14.6, 11.3, -1.2), m.metal(m.BRASS, grime=0.1))
    model.box("trunk", (0, 12, -11.4), (16, 17, -3.5), m.metal(m.STEEL, grime=0.24, rivets=5))
    model.box("trunk_lid", (-0.3, 17, -11.7), (16.3, 17.8, -3.45), FRAME)
    model.box("trunk_latch", (7, 15.4, -12), (9, 17.2, -11.4), m.metal(m.BRASS, grime=0.1))

    for name, x in (("right", 0.4), ("left", 14)):
        model.box(f"trunk_leg_{name}", (x, 5.6, -10), (x + 1.6, 12, -8.4), FRAME, share="trunk_leg")
        model.box(f"tail_lamp_{name}", (x, 6.4, -10.5), (x + 1.6, 8, -10), TAIL_LAMP, share="tail_lamp")

    model.box("exhaust", (13.2, 6.4, -9.4), (14.6, 7.8, -4), m.metal(m.STEEL, grime=0.4))
    model.box("exhaust_tip", (13.2, 6.4, -13), (14.6, 7.8, -10.6), m.by_face(m.metal(m.STEEL, grime=0.4), north=BLACK))
    return model


def wheel(texture):
    model = Model(texture)
    tire = m.radial(
        WHEEL_CENTER, "x", [(1.2, 0.9), (3.1, 1.0), (5.6, 0.32)], m.STEEL, spokes=5, spoke_color=m.DARK_IRON,
        spoke_range=(1.2, 3.1), rim=m.fins(m.RUBBER, 3, horizontal=False)
    )
    model.drum("tire", WHEEL_CENTER, 5.5, 5.8, 10.2, tire, axis="x", sides=16)
    model.drum("hub", WHEEL_CENTER, 1.3, 5.4, 10.6, m.radial(WHEEL_CENTER, "x", [(1.4, 1.0)], m.STEEL, rim=STEEL), axis="x", sides=8)
    return model


def main():
    texture = Texture("block/buggy/buggy", size=256, density=2)
    parts = {
        "body": body(texture),
        "wheel": wheel(texture),
        "knuckle_left": knuckle(texture, 1, WHEEL_OFFSET),
        "knuckle_right": knuckle(texture, -1, WHEEL_OFFSET),
        "tie_rod": tie_rod(texture, WHEEL_HEIGHT, WHEEL_POSITIONS[0][1], PIVOT),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"buggy/{name}"))

    scale = 0.5
    offset = 8 * (1 - scale)
    inventory = Model(texture)
    inventory.extend(parts["body"], offset=(offset, 0, offset), scale=scale)

    for x, z in WHEEL_POSITIONS:
        shift = (offset + (x - 8) * scale, (WHEEL_HEIGHT - 8) * scale, offset + (z - 8) * scale)
        inventory.extend(parts["wheel"], offset=shift, scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.4] * 3},
        "gui": {"rotation": [28, 45, 0], "translation": [0, 0.4, 0], "scale": [0.72] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [0.6] * 3},
    }

    print(inventory.save("buggy/inventory", display=display))
    print(texture.save())
    item_model("buggy", "buggy/inventory")


if __name__ == "__main__":
    main()
