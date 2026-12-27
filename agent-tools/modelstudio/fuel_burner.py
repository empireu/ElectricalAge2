"""Models of the basic and the advanced burner for liquid and gaseous fuels. The viewing port faces south, towards the player.

python agent-tools/modelstudio/fuel_burner.py
"""

import json

import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

CENTER = (8, 8, 8)
PORT = (8, 9.5, 14)
FLUE = (8, 14, 5)
HUB = (5, 4.8, 15)

PAINT = (134, 58, 40)
BASIC_PAINT = (84, 98, 88)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=5)
SHELL = m.painted(PAINT, grime=0.18, rivets=6)
PIPE = m.metal(m.BRASS, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.2)
SOCKET = m.metal(m.COPPER, grime=0.3, rivets=4)
GLASS = (44, 48, 56)
FLAME = (255, 176, 58)
VALVE = (176, 44, 34)


def burner(texture, is_lit, is_basic):
    model = Model(texture)
    shell = m.painted(BASIC_PAINT, grime=0.3, rivets=6) if is_basic else SHELL

    model.box("rail_left", (2.5, 0, 0.5), (4.5, 1.6, 15.5), FRAME, share="rail")
    model.box("rail_right", (11.5, 0, 0.5), (13.5, 1.6, 15.5), FRAME, share="rail")
    model.box("saddle_back", (3.5, 1.6, 2.2), (12.5, 3.6, 4.2), FRAME, share="saddle")
    model.box("saddle_front", (3.5, 1.6, 9.2), (12.5, 3.6, 11.2), FRAME, share="saddle")

    end = m.radial(CENTER, "z", [(4.6, 1.0), (5.0, 0.7), (6.0, 1.1)], m.IRON, rim=shell)
    model.drum("shell", CENTER, 5.6, 1.4, 12, end, sides=8)
    model.drum("band_back", CENTER, 5.9, 2.6, 3.8, m.radial(CENTER, "z", [(6.4, 0.8)], m.DARK_IRON, rim=FRAME), sides=8)
    model.drum("front_plate", CENTER, 6.2, 12, 13, m.radial(CENTER, "z", [(5.2, 1.0), (6.6, 0.75)], m.IRON, rim=CASTING), sides=8)

    # Heat outlets, which lead down to the conduits on the floor:
    model.box("outlet_back", (6, 2.6, 0.4), (10, 10.5, 1.8), COPPER)
    model.box("outlet_left", (0.4, 2.6, 6), (2.6, 10.5, 10), COPPER, share="outlet_side")
    model.box("outlet_right", (13.4, 2.6, 6), (15.6, 10.5, 10), COPPER, share="outlet_side")
    model.box("socket_back", (5.6, 0, 0), (10.4, 2.6, 2), SOCKET)
    model.box("socket_left", (0, 0, 5.6), (2.4, 2.6, 10.4), SOCKET, share="socket_side")
    model.box("socket_right", (13.6, 0, 5.6), (16, 2.6, 10.4), SOCKET, share="socket_side")

    for name, y in (("low", 4.4), ("high", 8.4)):
        model.box(f"strap_back_{name}", (5.7, y, 0.2), (10.3, y + 0.8, 1.9), FRAME, share="strap_back")
        model.box(f"strap_left_{name}", (0.2, y, 5.7), (2.5, y + 0.8, 10.3), FRAME, share="strap_side")
        model.box(f"strap_right_{name}", (13.5, y, 5.7), (15.8, y + 0.8, 10.3), FRAME, share="strap_side")

    if is_lit:
        glass = m.radial(PORT, "z", [(0.7, 1.0), (1.4, 0.86), (2.0, 0.62)], FLAME, grime=0.02)
    else:
        glass = m.radial(PORT, "z", [(0.7, 0.8), (1.4, 1.0), (2.0, 0.7)], GLASS, grime=0.05)

    ring = m.radial(PORT, "z", [(2.7, 1.1)], m.BRASS, rim=PIPE)
    model.drum("port_ring", PORT, 2.5, 13, 13.8, ring, sides=8)
    model.drum("port_flame" if is_lit else "port_glass", PORT, 1.7, 13.8, 14.2, glass, sides=8)

    if not is_basic:
        model.box("blower", (9.6, 2, 13), (14, 6.2, 16), m.by_face(m.metal(m.STEEL, grime=0.16, rivets=4), south=m.fins(m.DARK_IRON, 2)))

    model.box("gun", (3.4, 3.4, 13), (6.6, 6.2, 15), CASTING)

    if is_basic:
        wheel = m.radial(HUB, "z", [(0.6, 1.1), (1.2, 0.5), (2.2, 1.0)], VALVE)

        model.box("valve_stem", (4.6, 4.4, 15), (5.4, 5.2, 15.3), PIPE)
        model.drum("valve_wheel", HUB, 1.9, 15.3, 15.9, wheel, sides=8)
        model.box("air_shutter", (9.2, 3, 13), (13, 6, 13.8), m.by_face(FRAME, south=m.fins(m.DARK_IRON, 3)))
    else:
        model.box("valve", (4.2, 3.9, 15), (5.8, 5.7, 15.8), m.metal(VALVE, edges=False, settle=0.0))

    model.box("fuel_line", (4.6, 6.2, 13.4), (5.4, 13.8, 14.2), PIPE)
    model.box("fuel_line_top", (4.6, 13, 6), (5.4, 13.8, 13.4), PIPE)

    if not is_basic:
        model.box("terminal", (7.1, 0, 13.6), (8.9, 2.2, 16), m.metal(m.BLUE, edges=False, settle=0.0))
        model.box("terminal_cable", (7.6, 2.2, 14), (8.4, 5.6, 14.8), m.metal((38, 40, 44), edges=False, settle=0.0))
        model.box("terminal_cable_end", (7.6, 4.8, 13), (8.4, 5.6, 14), m.metal((38, 40, 44), edges=False, settle=0.0))

    model.box("flue_base", (5.8, 13, 2.8), (10.2, 14, 7.2), FRAME)
    soot = m.radial(FLUE, "y", [(1.1, 0.12), (1.9, 0.9)], m.DARK_IRON, rim=m.metal((86, 66, 56), grime=0.3, edges=False, settle=0.3))
    model.drum("flue", FLUE, 1.7, 14, 16, soot, axis="y", sides=8)
    return model


def save_burner(machine, is_basic):
    texture = Texture(f"block/{machine}/{machine}", size=128, density=2)
    parts = {"burner": burner(texture, False, is_basic), "burner_lit": burner(texture, True, is_basic)}

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"{machine}/{name}", DISPLAY))

    item_model(machine, f"{machine}/burner")
    print(texture.save())

    variants = {}

    for facing, angle in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for lit in (False, True):
            variant = {"model": f"eln2:block/{machine}/{'burner_lit' if lit else 'burner'}"}

            if angle:
                variant["y"] = angle

            variants[f"facing={facing},lit={str(lit).lower()}"] = variant

    path = ASSETS / f"eln2/blockstates/{machine}.json"
    path.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


def main():
    save_burner("fuel_burner", False)
    save_burner("basic_fuel_burner", True)


if __name__ == "__main__":
    main()
