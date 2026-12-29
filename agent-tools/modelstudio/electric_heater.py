"""Models of the rheostat, the resistance heater and the electric heater. The side of the player is in the south.

python agent-tools/modelstudio/electric_heater.py
"""

import machine_parts as parts
import materials as m
from studio import DISPLAY, Model, Texture, facing_blockstate, item_model

WINDING_CENTER = (8, 8.4, 8)
DIAL = (12.2, 11.2, 14)

COLD_COIL = (104, 98, 92)
HOT_COIL = (255, 138, 46)
CREAM = (206, 198, 178)

FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=5)
FIN = m.metal((150, 156, 162), grime=0.14, edges=False)
COPPER = m.metal(m.COPPER, grime=0.2)
SOCKET = m.metal(m.COPPER, grime=0.3, rivets=4)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)
CERAMIC = m.metal((214, 206, 192), grime=0.1, edges=False, settle=0.0)
FIN_COUNT = 7


def rheostat(texture, is_lit):
    model = Model(texture)
    model.box("base", (2, 0, 1.6), (14, 1.4, 14.4), FRAME)
    model.box("socket_back", (5.6, 0, 0), (10.4, 2.6, 1.6), SOCKET, share="socket")
    model.box("socket_front", (5.6, 0, 14.4), (10.4, 2.6, 16), SOCKET, share="socket")
    parts.power_terminals(model)

    for index in range(FIN_COUNT):
        x = 8 + (index - (FIN_COUNT - 1) / 2) * 1.4
        model.box(f"fin_{index}", (x - 0.3, 1.4, 2.2), (x + 0.3, 5, 13.8), FIN, share=f"fin_{index % 2}")

    for name, x in (("left", 2), ("right", 12.8)):
        model.box(f"bracket_{name}", (x, 1.4, 5.4), (x + 1.2, 12.6, 10.6), FRAME, share="bracket")

    wire = m.fins(HOT_COIL if is_lit else COLD_COIL, 2, horizontal=False)
    winding = m.radial(WINDING_CENTER, "x", [(1.2, 0.5), (3.2, 1.0)], CREAM, rim=wire)
    model.drum("winding_hot" if is_lit else "winding", WINDING_CENTER, 2.7, 3.2, 12.8, winding, axis="x", sides=8)

    model.box("rail", (3.2, 12, 7.5), (12.8, 12.8, 8.5), BRASS)
    model.box("slider", (6.6, 11.2, 6.8), (9.2, 13.4, 9.2), parts.BAKELITE)
    model.box("slider_handle", (7.4, 13.4, 7.4), (8.4, 15, 8.6), parts.BAKELITE)
    return model


def heater(texture, is_lit, has_thermostat):
    model = Model(texture)
    shell = m.painted((146, 62, 44), grime=0.18, rivets=6) if has_thermostat else m.bricks
    coil = m.fins(HOT_COIL if is_lit else COLD_COIL, 1, horizontal=False)
    recess = m.metal((90, 40, 22) if is_lit else (40, 38, 38), grime=0.1, edges=False, settle=0.0)

    model.box("base", (2, 0, 1.6), (14, 1.6, 14), FRAME)
    model.box("body", (2.6, 1.6, 1.4), (13.4, 13, 12.6), shell)
    model.box("hot_plate", (3, 2.6, 0), (13, 12.4, 1.4), COPPER)
    model.box("socket_back", (5.6, 0, 0), (10.4, 2.6, 1.6), SOCKET)
    parts.power_terminals(model)

    for name, x in (("left", 2), ("right", 12.8)):
        model.box(f"post_{name}", (x, 1.6, 12.2), (x + 1.2, 13.4, 13.4), FRAME, share="post")

    model.box("lid", (2.2, 13, 1.2), (13.8, 14.2, 13.2), CASTING)
    model.box("recess_hot" if is_lit else "recess", (3.2, 2.6, 12.6), (12.8, 8.8, 12.9), recess)

    for index in range(3):
        y = 3.2 + index * 1.9
        model.box(f"coil_{index}_hot" if is_lit else f"coil_{index}", (3.6, y, 12.9), (12.4, y + 1.1, 13.8), coil, share="coil_hot" if is_lit else "coil")

    for name, x in (("left", 5.4), ("right", 9.8)):
        model.box(f"coil_holder_{name}", (x, 2.8, 13.3), (x + 0.8, 8.6, 14.1), CERAMIC, share="coil_holder")

    if has_thermostat:
        face = m.radial(DIAL, "z", [(0.4, 0.3), (1.1, 1.0), (1.4, 0.5)], m.PALE, rim=BRASS)
        model.box("control_box", (9.4, 9.4, 12.6), (12.8, 13, 14), m.metal(m.STEEL, grime=0.14, rivets=4))
        model.drum("dial", (11.1, 11.2, 14), 1.3, 14, 14.5, face, sides=8)
        parts.signal_socket(model)
        model.box("signal_cable", (7.6, 1.5, 14.2), (8.4, 10.6, 15), m.metal((38, 40, 44), edges=False, settle=0.0))
        model.box("signal_cable_end", (8.4, 9.8, 13.2), (9.4, 10.6, 14), m.metal((38, 40, 44), edges=False, settle=0.0))

    return model


def save_machine(machine, build):
    texture = Texture(f"block/{machine}/{machine}", size=128, density=2)
    models = {machine: build(texture, False), f"{machine}_lit": build(texture, True)}

    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"{machine}/{name}", DISPLAY))

    item_model(machine, f"{machine}/{machine}")
    facing_blockstate(machine, f"{machine}/{machine}", f"{machine}/{machine}_lit", faces_player=False)
    print(texture.save())


def main():
    save_machine("rheostat", rheostat)
    save_machine("resistance_heater", lambda texture, is_lit: heater(texture, is_lit, False))
    save_machine("electric_heater", lambda texture, is_lit: heater(texture, is_lit, True))


if __name__ == "__main__":
    main()
