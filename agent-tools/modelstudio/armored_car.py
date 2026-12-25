"""Models of the armored car: the hull, which looks toward positive z, its glass, a wheel and the steering knuckles.

python agent-tools/modelstudio/armored_car.py
"""

import numpy as np

import materials as m
from steering import knuckle, tie_rod
from studio import Model, Texture, item_model

HULL_COLOR = (98, 102, 108)
HULL = m.painted(HULL_COLOR, grime=0.16, chips=0.012, rivets=6)
PLAIN = m.painted(HULL_COLOR, grime=0.14, chips=0.012)
DARK = m.painted((62, 66, 72), grime=0.14, chips=0.015)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
STEEL = m.metal(m.STEEL, grime=0.18)
SEAT = m.metal((52, 54, 48), grime=0.2, rough=0.05)
BLACK = m.metal((30, 30, 32), edges=False, settle=0.0)
LAMP = (244, 236, 200)
TAIL_LAMP = m.metal((176, 34, 28), grime=0.06, edges=False, settle=0.0)
CANVAS = m.metal((104, 100, 78), grime=0.2, rough=0.06, edges=False)
INNER = m.metal((72, 74, 76), grime=0.18, edges=False)
WHEEL_CENTER = (8, 8, 8)
WHEEL_HEIGHT = 5.4
LIFT = 1.2
AXLES = (("front", 21.2), ("middle", 4.2), ("rear", -7.6))
PIVOT = 5.8
WHEEL_OFFSET = 3.4
SIDES = (("right", -1), ("left", 1))


def mirrored(side, inner, outer):
    low, high = sorted((8 + side * inner, 8 + side * outer))
    return low, high


def hull(texture):
    model = Model(texture)
    model.box("floor", (2.6, 4.6, -12), (13.4, 5.4, 25), FRAME)

    for name, z in AXLES:
        reach = PIVOT if name == "front" else PIVOT + 1.4
        model.box(f"axle_{name}", (8 - reach, 4.9, z - 0.5), (8 + reach, 5.9, z + 0.5), STEEL)
        model.box(f"differential_{name}", (6.6, 4.2, z - 1.4), (9.4, 6.7, z + 1.4), FRAME)

    model.box("belly_front", (4.05, 5.45, 24.2), (11.95, 9.4, 24.9), PLAIN)
    model.box("belly_rear", (3.2, 5.4, -12.6), (12.8, 9.4, -12), PLAIN)

    for name, side in SIDES:
        low, high = mirrored(side, 4.8, 5.4)
        model.box(f"belly_side_{name}", (low, 5.4, -12), (high, 9.6, 15), PLAIN)

        low, high = mirrored(side, 3.4, 4.0)
        model.box(f"belly_front_{name}", (low, 5.4, 15), (high, 9.6, 25), PLAIN)

        low, high = mirrored(side, 5.4, 10.4)
        model.box(f"sponson_{name}", (low, 9.6, -12.8), (high, 10.2, 27), DARK)

        low, high = mirrored(side, 9.8, 10.4)
        model.box(f"side_low_{name}", (low, 10.2, -12.8), (high, 15.4, 19), HULL)
        model.box(f"fender_{name}", (low, 10.2, 19), (high, 12.6, 27), HULL)

        tilt = ("z", side * 22.5, (8 + side * 10.1, 15.4, 0))
        model.box(f"side_high_front_{name}", (low, 15.4, 13.4), (high, 22.4, 17.2), HULL, tilt)
        model.box(f"side_high_middle_{name}", (low, 17.8, 5.6), (high, 21.2, 8.6), HULL, tilt)
        model.box(f"side_high_rear_{name}", (low, 15.4, -12.8), (high, 22.4, 0.8), HULL, tilt)
        model.box(f"window_sill_{name}", (low, 15.4, 0.8), (high, 17.8, 13.4), PLAIN, tilt)
        model.box(f"window_top_{name}", (low, 21.2, 0.8), (high, 22.4, 13.4), PLAIN, tilt)

        low, high = mirrored(side, 10.4, 11.0)
        model.box(f"step_{name}", (low, 9.0, 9.0), (high, 9.8, 14.6), FRAME)

        low, high = mirrored(side, 10.4, 10.65)
        model.box(f"door_{name}", (low, 10.6, 8.9), (high, 15.2, 14.9), PLAIN)
        model.box(f"door_handle_{name}", mirrored_point(side, 10.6, 11.2, 13.2, 13.0, 0), mirrored_point(side, 10.6, 11.2, 13.8, 14.4, 1), STEEL)
        model.box(f"stowage_{name}", mirrored_point(side, 10.4, 12.0, 10.6, -8.6, 0), mirrored_point(side, 10.4, 12.0, 14.2, -0.6, 1), CANVAS)
        model.box(f"stowage_strap_{name}", mirrored_point(side, 10.4, 12.1, 10.5, -3.2, 0), mirrored_point(side, 10.4, 12.1, 14.3, -2.2, 1), FRAME)
        model.box(f"mirror_arm_{name}", mirrored_point(side, 9.6, 11.8, 16.4, 17.6, 0), mirrored_point(side, 9.6, 11.8, 16.9, 18.1, 1), FRAME)
        model.box(f"mirror_{name}", mirrored_point(side, 11.0, 12.4, 16.2, 17.4, 0), mirrored_point(side, 11.0, 12.4, 18.6, 17.9, 1), m.by_face(FRAME, north=m.metal((150, 170, 186), edges=False)))

    model.box("roof", (0.6, 21.6, -12.2), (15.4, 22.2, 12.6), m.by_face(INNER, up=HULL))
    model.box("roof_front", (0.8, 21.6, 12.6), (15.2, 22.2, 16.5), PLAIN)
    model.box("hatch_ring", (4.4, 22.2, -4.6), (11.6, 22.8, 2.6), FRAME)
    model.box("hatch", (5.0, 22.8, -4.0), (11.0, 23.5, 2.0), PLAIN)
    model.box("hatch_handle", (7.0, 23.5, 0.2), (9.0, 24.0, 0.8), STEEL)
    model.box("periscope", (10.8, 22.2, 7.6), (13.0, 23.9, 9.6), m.by_face(DARK, south=m.metal((60, 84, 100), edges=False)))
    model.box("vent", (3.0, 22.2, -11.0), (13.0, 22.9, -6.4), m.fins(m.DARK_IRON, 2))
    model.box("antenna_foot", (1.6, 22.2, -10.4), (2.8, 23.2, -9.2), BLACK)
    model.box("antenna", (2.05, 23.2, -9.95), (2.35, 30.8, -9.65), BLACK)

    screen = ("x", -22.5, (8, 15.6, 18.6))
    model.box("screen_sill", (-1.0, 14.8, 18.3), (17.0, 15.9, 18.9), PLAIN)
    model.box("screen_top", (0.6, 21.0, 18.3), (15.4, 22.0, 18.9), PLAIN, screen)
    model.box("screen_post", (7.3, 15.9, 18.25), (8.7, 21.0, 18.95), PLAIN, screen)
    model.box("screen_side_right", (-1.0, 15.9, 18.3), (0.6, 21.6, 18.9), PLAIN, screen)
    model.box("screen_side_left", (15.4, 15.9, 18.3), (17.0, 21.6, 18.9), PLAIN, screen)

    glacis = ("x", 22.5, (8, 14.8, 18.8))
    model.box("glacis", (-1.4, 14.2, 18.8), (17.4, 14.8, 28.2), m.by_face(PLAIN, up=HULL), glacis)
    model.box("engine_grille", (4.6, 14.8, 20.8), (11.4, 15.1, 25.6), m.fins(m.DARK_IRON, 2), glacis)
    model.box("nose", (-1.35, 6.8, 26.6), (17.35, 11.4, 27.2), HULL)
    model.box("bumper", (-2.0, 5.6, 27.2), (18.0, 7.6, 28.6), STEEL)

    for name, x in (("right", 1.2), ("left", 13.0)):
        lens = m.radial((x + 0.9, 9.6, 0), "z", [(1.0, 1.0)], LAMP, grime=0.02, rim=STEEL)
        model.drum(f"lamp_{name}", (x + 0.9, 9.6, 0), 1.4, 27.2, 28.2, lens, sides=8)
        model.box(f"lamp_guard_{name}", (x - 0.8, 10.95, 27.2), (x + 2.6, 11.35, 28.7), FRAME)
        model.box(f"tow_hook_{name}", (x + 0.3, 5.9, 28.6), (x + 1.5, 6.9, 29.8), m.metal(m.YELLOW, grime=0.2))

    model.box("winch", (5.6, 7.7, 27.2), (10.4, 9.5, 28.3), FRAME)

    model.box("rear_low", (-1.8, 9.6, -13.4), (17.8, 15.4, -12.8), HULL)
    model.box("rear_middle_right", (-1.5, 15.4, -13.4), (3.4, 18.6, -12.8), PLAIN)
    model.box("rear_middle_left", (12.6, 15.4, -13.4), (17.5, 18.6, -12.8), PLAIN)
    model.box("rear_high_right", (-0.1, 18.6, -13.4), (3.4, 21.6, -12.8), PLAIN)
    model.box("rear_high_left", (12.6, 18.6, -13.4), (16.1, 21.6, -12.8), PLAIN)
    model.box("rear_door_top", (3.4, 19.8, -13.4), (12.6, 21.6, -12.8), PLAIN)
    model.box("rear_door_post", (7.4, 15.4, -13.5), (8.6, 19.8, -12.8), PLAIN)
    model.box("rear_door_hinge_right", (3.0, 11.0, -13.8), (3.8, 12.6, -13.4), STEEL)
    model.box("rear_door_hinge_left", (12.2, 11.0, -13.8), (13.0, 12.6, -13.4), STEEL)
    model.box("rear_door_handle", (6.0, 13.4, -13.9), (10.0, 14.0, -13.4), STEEL)
    model.box("rear_step", (3.4, 5.6, -14.6), (12.6, 6.4, -12.6), FRAME)

    for name, x in (("right", -1.2), ("left", 15.6)):
        model.box(f"tail_lamp_{name}", (x, 10.4, -13.8), (x + 1.6, 12.0, -13.4), TAIL_LAMP)

    model.box("can", (13.0, 15.4, -15.6), (16.4, 20.0, -13.5), m.painted((74, 82, 62), grime=0.16))
    model.box("can_strap", (12.8, 17.2, -15.7), (16.6, 17.9, -13.45), FRAME)
    model.box("exhaust", (-2.8, 11.0, -12.4), (-1.9, 12.2, -6.0), m.metal(m.STEEL, grime=0.4))
    model.box("exhaust_tip", (-2.8, 11.0, -14.8), (-1.9, 12.2, -12.8), m.by_face(m.metal(m.STEEL, grime=0.4), north=BLACK))

    model.box("engine", (4.6, 6.4, 19.0), (11.4, 11.4, 25.4), m.metal(m.IRON, grime=0.3))
    model.box("fuel_tank", (3.4, 5.6, -11.8), (12.6, 9.4, -9.0), m.painted((120, 60, 44), grime=0.2))
    model.box("firewall", (-1.4, 10.2, 17.2), (17.4, 14.8, 17.8), INNER)
    model.box("cabin_floor", (3.2, 7.2, -8.8), (12.8, 7.7, 17.2), INNER)

    for name, side in SIDES:
        low, high = mirrored(side, 4.7, 9.8)
        model.box(f"cabin_shelf_{name}", (low, 9.65, -12.8), (high, 10.1, 17.2), INNER)

    model.box("dashboard", (0.4, 13.4, 15.4), (15.6, 15.4, 17.2), m.by_face(BLACK, up=FRAME))
    model.box("gauge_panel", (9.8, 13.8, 15.2), (14.0, 15.1, 15.4), m.metal((214, 206, 176), grime=0.1))
    wheel_tilt = ("x", 22.5, (11.6, 15.0, 13.6))
    model.box("steering_column", (11.3, 14.6, 13.6), (11.9, 15.2, 16.0), FRAME, wheel_tilt)
    model.box("steering_top", (9.8, 16.5, 13.2), (13.4, 17.0, 13.7), BLACK, wheel_tilt)
    model.box("steering_bottom", (9.8, 12.9, 13.2), (13.4, 13.4, 13.7), BLACK, wheel_tilt)
    model.box("steering_right", (9.7, 13.4, 13.2), (10.2, 16.5, 13.7), BLACK, wheel_tilt)
    model.box("steering_left", (13.0, 13.4, 13.2), (13.5, 16.5, 13.7), BLACK, wheel_tilt)

    for row, z in (("front", 5.6), ("rear", -7.4)):
        for name, x in (("right", 2.9), ("left", 8.5)):
            model.box(f"seat_{row}_{name}", (x, 7.7, z), (x + 4.6, 9.1, z + 5.6), SEAT)
            model.box(f"seat_back_{row}_{name}", (x, 9.1, z - 0.9), (x + 4.6, 16.4, z + 0.3), SEAT)

    lift(model, ("axle", "differential"))
    return model


def lift(model, fixed=()):
    model.elements = [
        element if element.name.startswith(fixed or ("none",)) else element.moved((0, LIFT, 0)) for element in model.elements
    ]


def mirrored_point(side, inner, outer, y, z, index):
    return mirrored(side, inner, outer)[index], y, z


def glass(texture, is_broken):
    model = Model(texture)
    color = (64, 84, 96, 168)
    pane = pane_material(color, is_broken)
    screen = ("x", -22.5, (8, 15.6, 18.6))
    model.box("windshield_right", (0.6, 15.9, 18.45), (7.3, 21.0, 18.75), pane, screen)
    model.box("windshield_left", (8.7, 15.9, 18.45), (15.4, 21.0, 18.75), pane, screen)

    for name, side in SIDES:
        low, high = mirrored(side, 9.95, 10.25)
        tilt = ("z", side * 22.5, (8 + side * 10.1, 15.4, 0))
        model.box(f"window_front_{name}", (low, 17.8, 8.6), (high, 21.2, 13.4), pane, tilt)
        model.box(f"window_rear_{name}", (low, 17.8, 0.8), (high, 21.2, 5.6), pane, tilt)

    model.box("rear_window_right", (3.4, 15.4, -13.25), (7.4, 19.8, -12.95), pane)
    model.box("rear_window_left", (8.6, 15.4, -13.25), (12.6, 19.8, -12.95), pane)

    if is_broken:
        for element in model.elements:
            element.name = f"broken_{element.name}"

    lift(model)
    return model


def pane_material(color, is_broken):
    def paint(surface):
        shape = (surface.height, surface.width)
        pixels = np.zeros(shape + (4,), dtype=float)
        pixels[..., :3] = np.array(color[:3], dtype=float)
        shine = ((surface.column + surface.row) % 13 < 3)
        pixels[shine, :3] *= 1.35
        pixels[..., 3] = color[3]

        if is_broken:
            random = np.random.default_rng(surface.seed)
            middle_x, middle_y = surface.width * 0.45, surface.height * 0.5
            angle = np.arctan2(surface.row - middle_y, surface.column - middle_x)
            distance = np.hypot(surface.row - middle_y, surface.column - middle_x)
            reach = min(surface.width, surface.height) * (0.42 + 0.16 * np.sin(angle * 5 + random.uniform(0, 6)))
            pixels[distance < reach, 3] = 0
            crack = (np.abs(np.sin(angle * 4.5)) < 0.16) & (distance >= reach)
            pixels[crack] = (214, 226, 232, 220)

        return pixels

    return paint


def wheel(texture):
    model = Model(texture)
    tire = m.radial(
        WHEEL_CENTER, "x", [(1.0, 0.9), (3.0, 0.85), (3.3, 0.5), (5.5, 0.3)], m.STEEL, spokes=8, spoke_color=m.DARK_IRON,
        spoke_range=(1.4, 2.8), rim=m.fins(m.RUBBER, 3, horizontal=False)
    )
    model.drum("tire", WHEEL_CENTER, 5.4, 6.0, 10.0, tire, axis="x", sides=16)
    hub = m.radial(WHEEL_CENTER, "x", [(1.2, 1.0)], HULL_COLOR, rim=PLAIN)
    model.drum("hub", WHEEL_CENTER, 1.2, 5.6, 10.4, hub, axis="x", sides=8)
    return model


def main():
    texture = Texture("block/armored_car/armored_car", size=512, density=2)

    parts = {
        "hull": hull(texture),
        "glass": glass(texture, False),
        "broken_glass": glass(texture, True),
        "wheel": wheel(texture),
        "knuckle_left": knuckle(texture, 1, WHEEL_OFFSET),
        "knuckle_right": knuckle(texture, -1, WHEEL_OFFSET),
        "tie_rod": tie_rod(texture, WHEEL_HEIGHT, AXLES[0][1], PIVOT),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"armored_car/{name}"))

    scale = 0.46
    offset = 8 * (1 - scale)
    inventory = Model(texture)
    inventory.extend(parts["hull"], offset=(offset, 0, offset), scale=scale)

    for _, z in AXLES:
        for _, side in SIDES:
            x = 8 + side * (PIVOT + WHEEL_OFFSET)
            shift = (offset + (x - 8) * scale, (WHEEL_HEIGHT - 8) * scale, offset + (z - 8) * scale)
            inventory.extend(parts["wheel"], offset=shift, scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.4] * 3},
        "gui": {"rotation": [28, 45, 0], "translation": [0, 1.0, 0], "scale": [0.74] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [0.6] * 3},
    }

    print(inventory.save("armored_car/inventory", display=display))
    print(texture.save())
    item_model("armored_car", "armored_car/inventory")


if __name__ == "__main__":
    main()
