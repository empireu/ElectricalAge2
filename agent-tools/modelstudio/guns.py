"""Models of the coilgun, the railgun, the firearms and what can be mounted on them. The barrels point north, towards negative z.

Attachments are modelled around their mount at (8, 8, 8). Where the mounts of a gun are is defined in GunModels.kt.

python agent-tools/modelstudio/guns.py
"""

import json

import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

PAINT = (74, 78, 86)
WHITE = (188, 192, 196)
SLATE = (52, 55, 62)
CHARGE = (96, 196, 232)
VIOLET = (178, 120, 255)
GLASS = (62, 96, 128)

WALNUT = (92, 62, 42)
OLIVE = (84, 90, 62)
BLUED = (92, 96, 104)

FRAME = m.metal(m.DARK_IRON, grime=0.14)
VENT = m.metal((22, 22, 24), grime=0.0, edges=False, settle=0.0)
RIBS = m.fins(m.DARK_IRON, 3, horizontal=False)
STEEL = m.brushed(m.STEEL, "z")
GRIP = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)


def lamp(color):
    return m.metal(color, grime=0.0, edges=False, settle=0.0)


def coilgun(texture):
    axis = (8, 8.4, 0)
    x, y, _ = axis
    muzzle, front = -7.0, 9.0
    body = m.painted(PAINT, chips=0.05, grime=0.1)
    model = Model(texture)

    bore = m.radial(axis, "z", [(0.42, 0.18), (0.8, 1.0)], m.STEEL, grime=0.06)
    model.drum("barrel", axis, 0.8, muzzle, front, bore, sides=8)

    turns = m.fins(m.COPPER, 2)
    wire = m.by_face(m.fins(m.COPPER, 2, horizontal=False), up=turns, down=turns)
    winding = m.radial(axis, "z", [(1.1, 0.45), (1.7, 0.95)], m.COPPER, grime=0.12, rim=wire)
    flange = m.radial(axis, "z", [(0.9, 0.6), (1.95, 1.0)], m.DARK_IRON, grime=0.1)

    for index in range(5):
        start = muzzle + 1.2 + index * 3.0
        model.drum(f"coil_{index}", axis, 1.7, start, start + 1.7, winding, sides=8)
        model.drum(f"flange_{index}", axis, 1.95, start + 1.7, start + 2.15, flange, sides=8)

    model.box("top_rail", (x - 0.45, y + 1.95, muzzle + 1.4), (x + 0.45, y + 2.7, front), FRAME)

    model.box("receiver", (x - 1.7, y - 2.3, front), (x + 1.7, y + 2.1, 18.5), body)
    model.box("receiver_lid", (x - 1.2, y + 2.1, front + 0.5), (x + 1.2, y + 2.7, 17.5), FRAME)

    for side, low in (("left", x - 1.85), ("right", x + 1.7)):
        model.box(f"magazine_{side}", (low, y - 1.4, 13.6), (low + 0.15, y + 0.2, 17.2), FRAME)

    for index, center in enumerate(((x - 0.85, y - 3.1, 0), (x + 0.85, y - 3.1, 0))):
        can = m.radial(center, "z", [(0.3, 0.6), (0.8, 1.0)], m.BLUE, grime=0.08, rim=m.painted(m.BLUE, chips=0.03))
        model.drum(f"capacitor_{index}", center, 0.8, 3.4, front + 0.4, can, sides=8)

    model.box("capacitor_clamp", (x - 1.8, y - 4.05, 5.2), (x + 1.8, y - 1.96, 6.1), FRAME)
    model.box("receiver_chin", (x - 1.3, y - 3.9, front + 0.4), (x + 1.3, y - 2.3, 12.0), FRAME)

    model.box("trigger", (x - 0.2, y - 3.6, 13.2), (x + 0.2, y - 2.3, 13.7), STEEL)
    model.box("trigger_guard", (x - 0.35, y - 4.1, 12.0), (x + 0.35, y - 3.7, 15.2), FRAME)
    model.box("grip", (x - 0.95, y - 7.2, 15.0), (x + 0.95, y - 2.0, 17.3), GRIP, ("x", -22.5, (x, y - 2.3, 16.0)))

    model.box("stock_tube", (x - 0.6, y - 0.9, 18.5), (x + 0.6, y + 0.9, 22.0), STEEL)
    model.box("stock_plate", (x - 0.9, y - 3.4, 22.0), (x + 0.9, y + 1.6, 23.4), GRIP)

    return model


def coilgun_lamp(texture, index):
    x, y = 8, 8.4
    model = Model(texture)

    for side, low in (("left", x - 1.85), ("right", x + 1.7)):
        start = 12.2 - index * 1.1
        model.box(f"lamp_{side}", (low, y + 0.7, start), (low + 0.15, y + 1.3, start + 0.7), lamp(CHARGE), share="lamp")

    return model


def railgun(texture):
    x, y = 8, 8.4
    muzzle, breech, back = -15.0, 10.0, 22.0
    armor = m.painted(WHITE, chips=0.05, grime=0.1)
    dark = m.painted(SLATE, chips=0.05, grime=0.1)
    copper = m.brushed(m.COPPER, "z")
    model = Model(texture)

    for side, sign in (("left", -1), ("right", 1)):
        def box(name, inner, outer, low, high, start, end, material, rotate=None):
            near, far = sorted((x + sign * inner, x + sign * outer))
            model.box(f"{name}_{side}", (near, low, start), (far, high, end), material, rotate)

        box("rail", 1.0, 1.9, y - 1.1, y + 1.1, muzzle + 0.4, breech, copper)
        box("rail_backing", 1.9, 2.7, y - 1.5, y + 1.5, muzzle + 0.9, breech, dark)
        box("rail_armor", 2.7, 3.0, y - 1.0, y + 1.0, -9.0, breech - 0.6, armor)
        box("breech_cheek", 3.0, 3.35, y - 1.9, y + 1.3, breech + 0.8, back - 2.6, dark)
        box("bipod", 0.5, 1.2, y - 4.3, y - 3.6, -12.5, -1.0, STEEL)
        box("bipod_foot", 0.4, 1.4, y - 4.6, y - 3.4, -13.6, -12.5, GRIP)

    for index in range(6):
        start = muzzle + 2.6 + index * 3.9
        model.box(f"rib_top_{index}", (x - 3.0, y + 1.5, start), (x + 3.0, y + 2.25, start + 1.0), FRAME)
        model.box(f"rib_bottom_{index}", (x - 3.0, y - 2.3, start), (x + 3.0, y - 1.5, start + 1.0), FRAME)

    model.box("muzzle_top", (x - 3.2, y + 1.2, muzzle), (x + 3.2, y + 2.6, muzzle + 1.6), armor)
    model.box("muzzle_bottom", (x - 3.2, y - 2.6, muzzle), (x + 3.2, y - 1.2, muzzle + 1.6), armor)
    model.box("muzzle_left", (x - 3.2, y - 1.2, muzzle), (x - 1.85, y + 1.2, muzzle + 1.6), armor)
    model.box("muzzle_right", (x + 1.85, y - 1.2, muzzle), (x + 3.2, y + 1.2, muzzle + 1.6), armor)

    model.box("sight_post", (x - 0.6, y + 2.25, -4.0), (x + 0.6, y + 4.5, -2.3), FRAME)
    model.box("spine", (x - 0.8, y - 3.4, muzzle + 1.2), (x + 0.8, y - 2.3, breech), STEEL)

    model.box("breech", (x - 3.0, y - 2.6, breech), (x + 3.0, y + 2.6, back), armor)
    model.box("breech_collar", (x - 3.4, y - 3.0, breech - 0.6), (x + 3.4, y + 3.0, breech + 0.8), dark)
    model.box("breech_rail", (x - 0.8, y + 2.6, breech + 0.8), (x + 0.8, y + 4.5, back - 0.5), FRAME)
    model.box("breech_back", (x - 2.6, y - 2.2, back), (x + 2.6, y + 2.2, back + 1.0), dark)

    grille = m.by_face(FRAME, up=m.fins(m.DARK_IRON, 3))
    model.box("vent_left", (x - 2.6, y + 2.6, breech + 2.0), (x - 1.2, y + 3.1, back - 1.5), grille)
    model.box("vent_right", (x + 1.2, y + 2.6, breech + 2.0), (x + 2.6, y + 3.1, back - 1.5), grille)

    for index, offset in enumerate((-1.7, 0.0, 1.7)):
        center = (x + offset, y - 3.6, 0)
        rim = m.painted((86, 62, 128), chips=0.03)
        can = m.radial(center, "z", [(0.3, 0.55), (0.55, 0.9), (0.85, 1.0)], (120, 92, 168), grime=0.08, rim=rim)
        model.drum(f"capacitor_{index}", center, 0.85, breech - 4.0, breech + 2.6, can, sides=8)

    model.box("capacitor_strap", (x - 2.8, y - 4.7, breech - 2.0), (x + 2.8, y - 2.62, breech - 1.1), FRAME)
    model.box("magazine", (x - 1.3, y - 6.4, breech + 2.9), (x + 1.3, y - 2.6, breech + 5.6), dark)
    model.box("trigger", (x - 0.2, y - 4.0, 16.6), (x + 0.2, y - 2.6, 17.1), STEEL)
    model.box("trigger_guard", (x - 0.35, y - 4.5, 15.6), (x + 0.35, y - 4.1, 18.6), FRAME)
    model.box("grip", (x - 1.0, y - 7.6, 18.2), (x + 1.0, y - 2.2, 20.5), GRIP, ("x", -22.5, (x, y - 2.6, 19.2)))

    model.box("stock_top", (x - 0.9, y + 0.2, back + 1.0), (x + 0.9, y + 1.6, 28.0), STEEL)
    model.box("stock_bottom", (x - 0.7, y - 2.2, back + 1.0), (x + 0.7, y - 1.2, 28.0), STEEL)
    model.box("cheek_rest", (x - 1.2, y + 1.6, back + 1.6), (x + 1.2, y + 2.4, 27.0), GRIP)
    model.box("stock_plate", (x - 1.3, y - 4.4, 28.0), (x + 1.3, y + 2.0, 29.8), GRIP)

    return model


def railgun_lamp(texture, index):
    x, y = 8, 8.4
    model = Model(texture)
    start = 11.6 + index * 2.1

    for side, low in (("left", x - 3.12), ("right", x + 3.0)):
        model.box(f"lamp_{side}", (low, y + 1.6, start), (low + 0.12, y + 2.2, start + 1.6), lamp(VIOLET), share="lamp")

    return model


def automatic_rifle(texture):
    axis = (8, 8.4, 0)
    x, y, _ = axis
    muzzle = -10.0
    receiver = m.painted((62, 64, 68), chips=0.05, grime=0.1)
    walnut = m.wood(WALNUT)
    model = Model(texture)

    bore = m.radial(axis, "z", [(0.3, 0.15), (0.55, 1.0)], m.STEEL, grime=0.1)
    hider = m.radial(axis, "z", [(0.35, 0.15), (0.85, 1.0)], m.DARK_IRON, rim=m.fins(m.DARK_IRON, 3))
    model.drum("barrel", axis, 0.55, -8.4, 7.0, bore, sides=8)
    model.drum("flash_hider", axis, 0.85, muzzle, -8.0, hider, sides=8)
    model.drum("gas_tube", (x, y + 1.45, 0), 0.42, -4.4, 7.0, STEEL, sides=8)
    model.box("gas_block", (x - 0.7, y - 0.7, -5.9), (x + 0.7, y + 2.1, -4.2), FRAME)
    model.box("front_sight_base", (x - 0.6, y + 2.1, -5.7), (x + 0.6, y + 2.6, -4.4), FRAME)

    model.box("handguard", (x - 1.35, y - 1.5, -2.6), (x + 1.35, y + 0.9, 7.0), walnut)
    model.box("handguard_top", (x - 1.0, y + 0.9, -2.2), (x + 1.0, y + 2.0, 7.0), walnut)
    model.box("handguard_cap", (x - 1.45, y - 1.6, -3.1), (x + 1.45, y + 1.5, -2.6), FRAME)

    for side, low in (("left", x - 1.4), ("right", x + 1.3)):
        for index in range(3):
            start = -1.4 + index * 2.6
            model.box(
                f"vent_{side}_{index}", (low, y - 0.5, start), (low + 0.1, y + 0.2, start + 1.7), VENT, share="vent"
            )

    model.box("receiver", (x - 1.25, y - 1.9, 7.0), (x + 1.25, y + 1.9, 19.0), receiver)
    model.box("receiver_cover", (x - 0.95, y + 1.9, 7.4), (x + 0.95, y + 2.7, 18.4), FRAME)
    model.box("ejection_port", (x + 1.25, y + 0.2, 9.8), (x + 1.32, y + 1.5, 14.2), VENT)
    model.box("selector", (x - 1.45, y - 1.0, 15.2), (x - 1.25, y - 0.6, 16.6), STEEL)
    model.box("magazine_well", (x - 1.1, y - 2.7, 8.0), (x + 1.1, y - 1.9, 12.6), FRAME)

    model.box("trigger", (x - 0.2, y - 3.2, 14.0), (x + 0.2, y - 1.9, 14.5), STEEL)
    model.box("trigger_guard", (x - 0.35, y - 3.8, 12.6), (x + 0.35, y - 3.4, 16.0), FRAME)
    model.box("trigger_guard_front", (x - 0.35, y - 3.4, 12.6), (x + 0.35, y - 1.9, 13.0), FRAME)
    model.box("grip", (x - 0.9, y - 6.6, 15.8), (x + 0.9, y - 1.6, 17.9), walnut, ("x", -22.5, (x, y - 1.9, 16.8)))

    model.box("stock_collar", (x - 1.1, y - 1.7, 19.0), (x + 1.1, y + 1.0, 19.8), FRAME)
    model.box("stock", (x - 0.95, y - 1.5, 19.8), (x + 0.95, y + 0.8, 28.2), walnut)
    model.box("stock_toe", (x - 0.9, y - 3.5, 23.6), (x + 0.9, y - 1.5, 28.2), walnut)
    model.box("stock_belly", (x - 0.85, y - 2.6, 21.6), (x + 0.85, y - 1.5, 23.6), walnut)
    model.box("stock_plate", (x - 1.0, y - 3.7, 28.2), (x + 1.0, y + 1.0, 29.0), GRIP)

    return model


def automatic_rifle_bolt(texture):
    x, y = 8, 8.4
    model = Model(texture)
    model.box("bolt", (x + 1.26, y + 0.3, 10.0), (x + 1.42, y + 1.4, 11.6), STEEL)
    model.box("handle", (x + 1.42, y + 0.6, 10.2), (x + 2.6, y + 1.1, 10.8), STEEL)

    return model


def automatic_rifle_magazine(texture):
    x, y = 8, 8.4
    model = Model(texture)
    ribbed = m.by_face(m.metal(m.DARK_IRON, grime=0.1), east=RIBS, west=RIBS)
    model.box("box_top", (x - 0.75, y - 4.5, 8.5), (x + 0.75, y - 2.0, 12.1), ribbed)
    model.box("box_bottom", (x - 0.75, y - 6.8, 8.1), (x + 0.75, y - 4.5, 11.7), ribbed)
    model.box("floor", (x - 0.85, y - 7.2, 7.9), (x + 0.85, y - 6.8, 11.9), FRAME)

    return model


def sniper_rifle(texture):
    axis = (8, 8.4, 0)
    x, y, _ = axis
    muzzle = -15.5
    polymer = m.painted(OLIVE, chips=0.02, grime=0.12)
    model = Model(texture)

    blued = m.brushed(BLUED, "z")
    bore = m.radial(axis, "z", [(0.32, 0.15), (0.75, 1.0)], BLUED, grime=0.08, rim=blued)
    brake = m.radial(axis, "z", [(0.4, 0.15), (1.1, 1.0)], m.DARK_IRON, rim=m.fins(m.DARK_IRON, 3))
    action = m.radial(axis, "z", [(0.6, 0.5), (1.15, 1.0)], (70, 72, 76), rim=m.metal((70, 72, 76), grime=0.08))

    model.drum("barrel", axis, 0.75, -13.4, 7.0, bore, sides=8)
    model.drum("muzzle_brake", axis, 1.1, muzzle, -13.0, brake, sides=8)
    model.box("front_sight_base", (x - 0.6, y + 0.7, -7.7), (x + 0.6, y + 2.15, -6.3), FRAME)

    model.drum("action", axis, 1.15, 7.0, 18.0, action, sides=8)
    model.box("ejection_port", (x + 1.12, y - 0.1, 8.4), (x + 1.22, y + 0.85, 12.4), VENT)
    model.box("rail", (x - 0.7, y + 1.1, 7.2), (x + 0.7, y + 2.3, 17.0), m.by_face(FRAME, up=m.fins(m.DARK_IRON, 3)))

    model.box("forend", (x - 1.3, y - 2.2, -5.4), (x + 1.3, y - 0.6, 6.9), polymer)
    model.box("forend_tip", (x - 1.0, y - 1.9, -6.6), (x + 1.0, y - 0.8, -5.4), GRIP)
    model.box("chassis", (x - 1.3, y - 2.4, 6.9), (x + 1.3, y - 0.3, 18.4), polymer)
    model.box("magazine_well", (x - 1.15, y - 3.1, 8.4), (x + 1.15, y - 2.4, 13.2), polymer)

    for side, sign in (("left", -1), ("right", 1)):
        near, far = sorted((x + sign * 0.55, x + sign * 1.15))
        model.box(f"bipod_{side}", (near, y - 2.75, -12.8), (far, y - 2.2, -4.0), STEEL)
        near, far = sorted((x + sign * 0.45, x + sign * 1.25))
        model.box(f"bipod_foot_{side}", (near, y - 2.95, -13.8), (far, y - 2.05, -12.8), GRIP)

    model.box("bipod_mount", (x - 1.3, y - 2.9, -4.4), (x + 1.3, y - 2.2, -3.0), FRAME)

    model.box("trigger", (x - 0.2, y - 3.7, 15.0), (x + 0.2, y - 2.4, 15.5), STEEL)
    model.box("trigger_guard", (x - 0.35, y - 4.3, 13.6), (x + 0.35, y - 3.9, 17.0), FRAME)
    model.box("trigger_guard_front", (x - 0.35, y - 3.9, 13.6), (x + 0.35, y - 2.4, 14.0), FRAME)
    model.box("grip", (x - 0.95, y - 7.0, 16.8), (x + 0.95, y - 1.8, 19.0), GRIP, ("x", -22.5, (x, y - 2.3, 17.8)))

    model.box("stock_spine", (x - 0.8, y - 1.3, 18.4), (x + 0.8, y - 0.3, 29.4), polymer)
    model.box("stock_back", (x - 0.9, y - 4.0, 25.4), (x + 0.9, y - 1.3, 29.4), polymer)
    model.box("cheek_rest", (x - 1.0, y - 0.3, 20.6), (x + 1.0, y + 0.9, 27.2), GRIP)
    model.box("stock_plate", (x - 1.05, y - 4.3, 29.4), (x + 1.05, y + 0.4, 30.6), GRIP)

    return model


def sniper_rifle_bolt(texture):
    axis = (8, 8.4, 0)
    x, y, _ = axis
    model = Model(texture)
    cap = m.radial(axis, "z", [(0.25, 0.7), (0.62, 1.0)], m.STEEL, rim=STEEL)
    model.drum("bolt", axis, 0.62, 12.6, 19.4, cap, sides=8)
    model.box("handle", (x + 0.5, y - 0.25, 16.2), (x + 2.7, y + 0.25, 16.8), STEEL)
    model.box("knob", (x + 2.7, y - 0.55, 15.95), (x + 3.8, y + 0.55, 17.05), GRIP)

    return model


def sniper_rifle_magazine(texture):
    x, y = 8, 8.4
    model = Model(texture)
    ribbed = m.by_face(m.metal(m.DARK_IRON, grime=0.1), east=RIBS, west=RIBS)
    model.box("box", (x - 0.85, y - 4.9, 8.8), (x + 0.85, y - 2.5, 12.8), ribbed)
    model.box("floor", (x - 0.95, y - 5.3, 8.6), (x + 0.95, y - 4.9, 13.0), GRIP)

    return model


def suppressor(texture):
    center = (8, 8, 0)
    model = Model(texture)
    body = m.metal((48, 50, 54), grime=0.08, edges=False, settle=0.0)
    ring = m.radial(center, "z", [(0.4, 0.15), (0.9, 0.7), (1.4, 1.0)], (48, 50, 54), rim=m.fins((48, 50, 54), 2))

    model.drum("tube", center, 1.3, 0.8, 7.2, m.radial(center, "z", [(1.3, 0.8)], (48, 50, 54), rim=body), sides=8)
    model.drum("cap", center, 1.4, 0.0, 0.8, ring, sides=8)
    model.drum("mount", center, 1.4, 7.2, 8.6, ring, sides=8)

    return model


def iron_sights(texture, rear=11.0, front=-10.0):
    model = Model(texture)
    model.box("rear_base", (6.9, 8.0, rear - 0.6), (9.1, 8.35, rear + 0.6), FRAME)
    model.box("rear_left", (7.0, 8.35, rear - 0.4), (7.72, 9.35, rear + 0.4), FRAME)
    model.box("rear_right", (8.28, 8.35, rear - 0.4), (9.0, 9.35, rear + 0.4), FRAME)
    model.box("rear_bridge", (7.72, 8.35, rear - 0.3), (8.28, 8.75, rear + 0.3), FRAME)

    model.box("front_base", (7.4, 7.8, front - 0.6), (8.6, 8.3, front + 0.6), FRAME)
    model.box("front_post", (7.87, 8.3, front - 0.2), (8.13, 9.2, front + 0.1), lamp((236, 240, 242)))
    model.box("front_left", (7.05, 7.9, front - 0.5), (7.35, 9.5, front + 0.5), FRAME)
    model.box("front_right", (8.65, 7.9, front - 0.5), (8.95, 9.5, front + 0.5), FRAME)

    return model


def iron_sights_item(texture):
    """Both sights next to each other, because on the gun they are too far apart for an icon."""
    return iron_sights(texture, rear=9.5, front=6.5)


def scope(texture):
    center = (8, 10.6, 0)
    model = Model(texture)
    body = m.metal((46, 48, 52), grime=0.08, edges=False, settle=0.0)
    glass = m.radial(center, "z", [(0.45, 1.5), (0.9, 1.15), (1.15, 0.9), (1.7, 0.45)], GLASS, grime=0.02, rim=body)
    tube = m.radial(center, "z", [(1.0, 0.6)], (46, 48, 52), rim=body)

    model.drum("tube", center, 1.0, 3.6, 11.4, tube, sides=8)
    model.drum("objective", center, 1.65, 0.2, 3.6, m.by_face(glass, south=tube), sides=8)
    model.drum("eyepiece", center, 1.35, 11.4, 14.0, m.by_face(glass, north=tube), sides=8)
    model.drum("zoom_ring", center, 1.2, 10.2, 11.0, m.radial(center, "z", [(1.2, 0.8)], m.STEEL, rim=m.fins(m.STEEL, 2)), sides=8)
    model.box("turret", (7.3, 11.4, 6.6), (8.7, 12.5, 8.0), FRAME)
    model.box("turret_side", (8.8, 9.95, 6.7), (9.8, 11.25, 7.9), FRAME)

    for name, start in (("front", 4.4), ("back", 8.9)):
        model.box(f"ring_{name}", (6.75, 9.35, start), (9.25, 11.85, start + 0.9), FRAME)
        model.box(f"foot_{name}", (7.2, 7.9, start), (8.8, 9.35, start + 0.9), FRAME)

    return model


def flashlight(texture):
    center = (6.7, 8.0, 0)
    model = Model(texture)
    body = m.metal((50, 52, 56), grime=0.08, edges=False, settle=0.0)
    lens = m.radial(center, "z", [(0.5, 1.6), (0.95, 1.35), (1.3, 0.5)], (214, 208, 180), grime=0.0, rim=body)

    tube = m.radial(center, "z", [(0.9, 0.7)], (50, 52, 56), rim=body)

    model.drum("head", center, 1.25, 3.4, 5.4, m.by_face(lens, south=tube), sides=8)
    model.drum("body", center, 0.9, 5.4, 11.4, tube, sides=8)
    model.box("button", (6.4, 8.9, 9.6), (7.0, 9.1, 10.4), m.metal(m.ORANGE, edges=False))
    model.box("clamp", (6.9, 7.2, 6.8), (8.3, 8.8, 9.0), FRAME)
    model.box("ring", (5.7, 6.95, 7.2), (7.75, 9.05, 8.6), FRAME)

    return model


def laser_sight(texture):
    center = (6.9, 8.0, 0)
    model = Model(texture)
    lens = m.radial(center, "z", [(0.28, 1.4), (0.6, 0.6)], (220, 40, 34), grime=0.0, rim=FRAME)

    model.box("body", (6.1, 7.1, 5.4), (7.7, 8.9, 10.6), m.painted((66, 62, 52), chips=0.04))
    model.drum("emitter", center, 0.55, 4.7, 5.4, lens, sides=8)
    model.box("switch", (6.6, 8.9, 9.0), (7.2, 9.1, 10.0), m.metal(m.RED, edges=False))
    model.box("clamp", (7.7, 7.3, 6.8), (8.3, 8.7, 9.2), FRAME)

    return model


def rangefinder(texture):
    model = Model(texture)
    body = m.painted((66, 72, 58), chips=0.04)
    receiver = m.radial((6.6, 7.75, 0), "z", [(0.35, 1.5), (0.7, 1.1), (0.95, 0.5)], GLASS, grime=0.0, rim=FRAME)
    emitter = m.radial((6.6, 9.35, 0), "z", [(0.25, 1.3), (0.5, 0.6)], (150, 60, 170), grime=0.0, rim=FRAME)

    model.box("body", (5.5, 6.7, 5.2), (7.7, 9.9, 10.4), body)
    model.drum("receiver", (6.6, 7.75, 0), 0.95, 4.5, 5.2, receiver, sides=8)
    model.drum("emitter", (6.6, 9.35, 0), 0.45, 4.7, 5.2, emitter, sides=8)
    model.box("display", (5.9, 7.6, 10.4), (7.3, 9.1, 10.55), lamp((120, 236, 140)))
    model.box("button", (6.2, 9.9, 8.6), (7.0, 10.1, 9.6), m.metal(m.ORANGE, edges=False))
    model.box("clamp", (7.7, 7.3, 6.8), (8.3, 8.7, 9.2), FRAME)

    return model


def tungsten_sabot(texture):
    center = (8, 8, 0)
    model = Model(texture)
    tungsten = m.metal((108, 112, 122), grime=0.04, edges=False, settle=0.0)
    petal = m.painted((198, 158, 64), chips=0.03)

    model.drum("dart", center, 0.55, 1.6, 14.0, m.radial(center, "z", [(0.55, 0.9)], (108, 112, 122), rim=tungsten), sides=8)
    model.drum("shoulder", center, 0.38, 0.6, 1.6, tungsten, sides=8)
    model.box("tip", (7.8, 7.8, -0.2), (8.2, 8.2, 0.6), tungsten)

    model.box("sabot_left", (6.2, 6.5, 5.4), (7.9, 9.5, 9.4), petal)
    model.box("sabot_right", (8.1, 6.5, 5.4), (9.8, 9.5, 9.4), petal)
    model.box("collar_front", (6.6, 6.6, 4.8), (9.4, 9.4, 5.4), FRAME)
    model.box("armature", (6.4, 6.6, 9.4), (9.6, 9.4, 10.6), m.brushed(m.COPPER, "z"))

    model.box("fin_upright", (7.88, 6.3, 12.0), (8.12, 9.7, 14.4), STEEL)
    model.box("fin_flat", (6.3, 7.88, 12.05), (9.7, 8.12, 14.35), STEEL)

    return model


def drawn_by_code(name, texture, display):
    target = ASSETS / "eln2/models/item" / (name + ".json")

    data = {
        "parent": "builtin/entity",
        "textures": {"particle": f"eln2:block/{texture}"},
        "display": display,
    }

    target.write_text(json.dumps(data, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(target.name)


def held(third_person_scale, third_person_position, gui_scale, gui_position, ground_scale):
    first = {"scale": [0.62] * 3}
    third = {"translation": third_person_position, "scale": [third_person_scale] * 3}

    return {
        **DISPLAY,
        "firstperson_righthand": first,
        "firstperson_lefthand": first,
        "thirdperson_righthand": third,
        "thirdperson_lefthand": third,
        "ground": {"translation": [0, 3, 0], "scale": [ground_scale] * 3},
        "gui": {"rotation": [20, 125, 0], "translation": gui_position, "scale": [gui_scale] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [ground_scale * 1.5] * 3},
    }


def attachment_display(scale, offset=(0, 0, 0)):
    return {
        **DISPLAY,
        "gui": {"rotation": [25, 135, 0], "translation": list(offset), "scale": [scale] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [scale * 0.5] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [scale * 0.8] * 3},
    }


def main():
    texture = Texture("block/gun/coilgun", size=128, density=3)
    print(coilgun(texture).save("gun/coilgun"))

    for index in range(3):
        print(coilgun_lamp(texture, index).save(f"gun/coilgun_lamp_{index}"))

    print(texture.save())
    drawn_by_code("coilgun", "gun/coilgun", held(0.72, [0, 0.6, 1.0], 0.6, [0, 0.4, 0], 0.45))

    texture = Texture("block/gun/railgun", size=256, density=3)
    model = railgun(texture)
    texture.reserve(model)
    print(model.save("gun/railgun"))

    for index in range(4):
        print(railgun_lamp(texture, index).save(f"gun/railgun_lamp_{index}"))

    print(texture.save())
    drawn_by_code("railgun", "gun/railgun", held(0.72, [0, 0.4, 0.0], 0.46, [1.0, 0.6, 0], 0.4))

    for name, size, builders, display in (
        (
            "automatic_rifle", 128,
            (automatic_rifle, automatic_rifle_bolt, automatic_rifle_magazine),
            held(0.72, [0, 0.6, 1.0], 0.52, [0.6, 0.4, 0], 0.42)
        ),
        (
            "sniper_rifle", 256,
            (sniper_rifle, sniper_rifle_bolt, sniper_rifle_magazine),
            held(0.72, [0, 0.6, 1.0], 0.46, [0.6, 0.6, 0], 0.4)
        ),
    ):
        texture = Texture(f"block/gun/{name}", size=size, density=3)

        for build in builders:
            print(build(texture).save(f"gun/{build.__name__}"))

        print(texture.save())
        drawn_by_code(name, f"gun/{name}", display)

    texture = Texture("block/gun/attachments", size=128, density=4)

    for name, build, display in (
        ("iron_sights", iron_sights, attachment_display(0.62, (0.6, 0, 0))),
        ("scope", scope, attachment_display(1.05, (0, -2.4, 0))),
        ("flashlight", flashlight, attachment_display(1.3, (1.5, 0, 0))),
        ("laser_sight", laser_sight, attachment_display(1.6, (1.5, 0, 0))),
        ("iron_sights_item", iron_sights_item, attachment_display(2.9, (0, -1.7, 0))),
        ("suppressor", suppressor, attachment_display(1.5, (2.0, -0.6, 0))),
    ):
        print(build(texture).save(f"gun/{name}", display))

    print(texture.save())

    texture = Texture("block/gun/rangefinder", size=64, density=4)
    print(rangefinder(texture).save("gun/rangefinder", attachment_display(1.5, (1.4, -0.4, 0))))
    print(texture.save())

    texture = Texture("block/gun/tungsten_sabot", size=128, density=3)
    print(tungsten_sabot(texture).save("gun/tungsten_sabot", attachment_display(1.05)))
    print(texture.save())

    for item, parent in (
        ("iron_sights", "iron_sights_item"), ("scope", "scope"), ("gun_flashlight", "flashlight"),
        ("laser_sight", "laser_sight"), ("rangefinder", "rangefinder"), ("suppressor", "suppressor"), ("tungsten_sabot", "tungsten_sabot")
    ):
        item_model(item, "gun/" + parent)


if __name__ == "__main__":
    main()
