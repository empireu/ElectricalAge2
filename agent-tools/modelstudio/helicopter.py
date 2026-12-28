"""Models of the helicopter: the cabin, which looks toward positive z, its glass, the tail and both rotors.

python agent-tools/modelstudio/helicopter.py
"""

import materials as m
from armored_car import pane_material
from studio import Model, Texture, item_model

PAINT = (74, 86, 62)
BODY = m.painted(PAINT, grime=0.14, chips=0.01)
RIVETED = m.metal(PAINT, grime=0.14, rivets=4)
FRAME = m.metal((52, 56, 54), grime=0.16)
FLOOR = m.metal(m.STEEL, grime=0.26, rivets=5)
STEEL = m.metal(m.STEEL, grime=0.18)
SEAT = m.metal((44, 42, 38), grime=0.2, rough=0.05)
BLACK = m.metal((28, 29, 31), edges=False, settle=0.0)
TIP = m.metal((206, 168, 48), grime=0.12, edges=False)
LAMP = (244, 236, 200)
SIDES = (("right", -1), ("left", 1))

# The tail and the rotors are models of their own, these are the places of their origins in the pixels of the cabin:
TAIL_SHIFT = (0, 0, -35)
MAST = (8, 30, 8)
TAIL_ROTOR = (11.2, 19.4, -49)


def mirrored(side, near, far):
    """The span between two distances from the middle, on one side."""
    return tuple(sorted((8 + side * near, 8 + side * far)))


def cabin(texture):
    model = Model(texture)

    for name, side in SIDES:
        low, high = mirrored(side, 9.2, 10.4)
        model.box(f"skid_{name}", (low, 0, -3), (high, 1.2, 25), STEEL, share="skid")
        model.box(
            f"skid_tip_{name}", (low, 0, 25), (high, 1.2, 28.6), STEEL, ("x", -22.5, (8, 0.6, 25)), share="skid_tip"
        )

        for place, z in (("front", 19), ("rear", 1)):
            low, high = mirrored(side, 5.6, 6.8)
            model.box(
                f"strut_{place}_{name}", (low, 0.4, z), (high, 6.4, z + 1.4), FRAME,
                ("z", 45 * side, (8 + side * 6.2, 5, 8)), share="strut"
            )

    model.box("belly", (1.4, 3.6, -1), (14.6, 5, 24), BODY)
    model.box("floor", (-0.4, 5, -3), (16.4, 6, 25), FLOOR)
    model.box("nose_low", (0.6, 5, 25), (15.4, 9.4, 28.4), BODY)
    model.box("nose_tip", (3, 5, 28.4), (13, 8, 30.4), BODY)
    model.box("nose_pan", (3, 4, 24), (13, 5, 28.4), BODY)
    model.drum(
        "lamp", (8, 6.5, 0), 1.1, 30.4, 30.8, m.radial((8, 6.5, 0), "z", [(0.9, 1.0)], LAMP, rim=STEEL), axis="z", sides=8
    )

    model.box("dashboard", (1.4, 9.4, 23.4), (14.6, 12.4, 26), m.by_face(BLACK, up=FRAME))
    model.box("gauge_panel", (4.6, 10, 23.1), (11.4, 12, 23.4), m.metal((214, 206, 176), grime=0.1))

    for name, x in (("right", 1.2), ("left", 9.0)):
        model.box(f"seat_{name}", (x, 6, 13), (x + 5.8, 8.2, 19), SEAT, share="seat")
        model.box(f"seat_back_{name}", (x, 8.2, 12), (x + 5.8, 17, 13.2), SEAT, share="seat_back")
        model.box(f"stick_{name}", (x + 2.6, 6, 20.4), (x + 3.2, 11, 21), BLACK, share="stick")
        model.box(f"bench_{name}", (x, 6, 0), (x + 5.8, 8.2, 5.6), SEAT, share="bench")

    for name, side in SIDES:
        low, high = mirrored(side, 7.8, 8.6)
        model.box(f"door_{name}", (low, 6, 12.6), (high, 12.4, 25), RIVETED, share="door")
        model.box(f"door_post_{name}", (low, 12.4, 12.6), (high, 21.6, 13.8), FRAME, share="door_post")
        model.box(f"door_top_{name}", (low, 20.4, 13.8), (high, 21.6, 20.4), FRAME, share="door_top")
        model.box(f"rear_post_{name}", (low, 6, -3), (high, 21.6, -1.4), FRAME, share="rear_post")
        model.box(f"rail_{name}", (low, 20.4, -1.4), (high, 21.6, 12.6), FRAME, share="rail")
        model.box(
            f"screen_post_{name}", (low, 9.2, 26.2), (high, 21.8, 27.2), FRAME, ("x", -22.5, (8, 9.4, 27)),
            share="screen_post"
        )
        low, high = mirrored(side, 8.6, 8.9)
        model.box(f"door_handle_{name}", (low, 10.6, 13.8), (high, 11.2, 16), STEEL, share="door_handle")

    model.box("screen_middle", (7.6, 9.2, 26.4), (8.4, 21.8, 27.1), FRAME, ("x", -22.5, (8, 9.4, 27)))
    model.box("roof", (-0.6, 21.6, -3), (16.6, 22.8, 21.8), BODY)
    model.box("bulkhead", (0.2, 6, -3), (15.8, 21.6, -2), RIVETED)

    model.box("engine", (3.4, 22.8, -8), (12.6, 27.4, 11), RIVETED)
    model.box("intake", (4.4, 23.2, 11), (11.6, 26.6, 13), m.by_face(BODY, south=m.fins(m.DARK_IRON, 3)))
    model.box("engine_grille", (3.1, 23.8, -5), (12.9, 26, 3), m.fins(m.DARK_IRON, 4, horizontal=False))
    model.box("fairing", (4.8, 27.4, 2), (11.2, 28.6, 12), BODY)
    model.drum("mast", (8, 0, 8), 0.9, 28.6, 32, STEEL, axis="y", sides=8)

    for name, side in SIDES:
        low, high = mirrored(side, 1.2, 3.6)
        model.box(
            f"exhaust_{name}", (low, 23.8, -11), (high, 26.2, -8), m.by_face(m.metal(m.STEEL, grime=0.4), north=BLACK),
            share="exhaust"
        )

    model.box("fuel_tank", (2.6, 9, -7), (13.4, 20, -3), RIVETED)
    model.box("tail_root", (4, 12.6, -12), (12, 20.8, -7), RIVETED)
    model.box("tail_root_top", (5, 20.8, -11), (11, 22.4, -3), BODY)
    model.box("fuel_cap", (13.4, 16, -5.8), (13.9, 17.4, -4.4), m.metal(m.BRASS, grime=0.1))
    return model


def glass(texture, is_broken):
    pane = pane_material((110, 142, 156, 64), is_broken)
    model = Model(texture)
    tilt = ("x", -22.5, (8, 9.4, 27))
    model.box("windshield_right", (0.2, 9.4, 26.55), (7.6, 21.6, 26.95), pane, tilt, share="windshield")
    model.box("windshield_left", (8.4, 9.4, 26.55), (15.8, 21.6, 26.95), pane, tilt, share="windshield")

    for name, side in SIDES:
        low, high = mirrored(side, 8.0, 8.4)
        model.box(f"window_{name}", (low, 12.4, 13.8), (high, 20.4, 22.8), pane, share="window")

    if is_broken:
        for element in model.elements:
            element.name = f"broken_{element.name}"

    return model


def tail(texture):
    """The boom, which ends at the tail rotor. Its origin is behind the cabin."""
    model = Model(texture)
    model.box("boom_front", (5, 14, 9), (11, 20.4, 23), RIVETED)
    model.box("boom", (5.8, 15.4, -11), (10.2, 19.8, 9), BODY)
    model.box("stripe", (5.7, 15.3, -5), (10.3, 19.9, -2), TIP)
    model.box("fin", (7.4, 19, -13), (8.6, 30, -7), BODY, ("x", -22.5, (8, 19, -10)))
    model.box("fin_low", (7.4, 9.4, -12), (8.6, 16, -7.6), BODY, ("x", 22.5, (8, 16, -10)))
    model.box("stabilizer", (-0.6, 17.2, -1), (16.6, 18, 4), BODY)

    for name, side in SIDES:
        low, high = mirrored(side, 8.2, 8.9)
        model.box(f"stabilizer_tip_{name}", (low, 15.6, -1.4), (high, 20.4, 4.2), BODY, share="stabilizer_tip")

    model.box("tail_gearbox", (6.4, 17.8, -15.4), (9.8, 20.8, -11), STEEL)
    model.drum("tail_shaft", (0, 19.4, -14), 0.5, 9.8, 11.4, STEEL, axis="x", sides=8)
    model.box("tail_lamp", (7.4, 18.6, -15.9), (8.6, 19.8, -15.4), m.metal((176, 34, 31), grime=0.06, edges=False))
    return model


def main_rotor(texture):
    """Four blades around the middle of the block."""
    model = Model(texture)
    model.drum("hub", (8, 0, 8), 1.7, 7.4, 8.9, STEEL, axis="y", sides=8)
    model.drum("hub_cap", (8, 0, 8), 0.9, 8.9, 9.6, FRAME, axis="y", sides=8)

    for name, low, high in (("north", -13.4, 6.4), ("south", 9.6, 29.4)):
        tip = (low - 2.6, low) if name == "north" else (high, high + 2.6)
        model.box(f"blade_{name}", (6.9, 8, low), (9.1, 8.4, high), BLACK, share="blade_along")
        model.box(f"blade_tip_{name}", (6.9, 8, tip[0]), (9.1, 8.4, tip[1]), TIP, share="blade_tip_along")

    for name, low, high in (("west", -13.4, 6.4), ("east", 9.6, 29.4)):
        tip = (low - 2.6, low) if name == "west" else (high, high + 2.6)
        model.box(f"blade_{name}", (low, 8, 6.9), (high, 8.4, 9.1), BLACK, share="blade_across")
        model.box(f"blade_tip_{name}", (tip[0], 8, 6.9), (tip[1], 8.4, 9.1), TIP, share="blade_tip_across")

    return model


def tail_rotor(texture):
    """Two blades that turn about the x axis."""
    model = Model(texture)
    model.drum("tail_hub", (0, 8, 8), 0.8, 7.6, 8.6, STEEL, axis="x", sides=8)
    model.box("tail_blade_up", (7.9, 8.6, 7.3), (8.2, 14, 8.7), BLACK, share="tail_blade")
    model.box("tail_blade_down", (7.9, 2, 7.3), (8.2, 7.4, 8.7), BLACK, share="tail_blade")
    model.box("tail_tip_up", (7.9, 14, 7.3), (8.2, 15.2, 8.7), TIP, share="tail_tip")
    model.box("tail_tip_down", (7.9, 0.8, 7.3), (8.2, 2, 8.7), TIP, share="tail_tip")
    return model


def main():
    texture = Texture("block/helicopter/helicopter", size=512, density=2)

    parts = {
        "cabin": cabin(texture),
        "glass": glass(texture, False),
        "broken_glass": glass(texture, True),
        "tail": tail(texture),
        "main_rotor": main_rotor(texture),
        "tail_rotor": tail_rotor(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"helicopter/{name}"))

    scale = 0.36
    offset = 8 * (1 - scale)
    forward = 4.5
    inventory = Model(texture)

    def place(name, shift, size=1.0):
        inventory.extend(
            parts[name],
            offset=(
                offset + shift[0] * scale + 8 * scale * (1 - size),
                shift[1] * scale + 8 * scale * (1 - size),
                offset + forward + shift[2] * scale + 8 * scale * (1 - size),
            ),
            scale=scale * size
        )

    place("cabin", (0, 0, 0))
    place("tail", TAIL_SHIFT)
    place("main_rotor", (0, MAST[1] - 8 + 1.6, 0), 1.4)
    place("tail_rotor", tuple(position - 8 for position in TAIL_ROTOR))

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.4] * 3},
        "gui": {"rotation": [28, 45, 0], "translation": [0, 0.6, 0], "scale": [0.78] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [0.6] * 3},
    }

    print(inventory.save("helicopter/inventory", display=display))
    print(texture.save())
    item_model("helicopter", "helicopter/inventory")


if __name__ == "__main__":
    main()
