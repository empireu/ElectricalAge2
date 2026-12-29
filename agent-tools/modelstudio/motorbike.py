"""Models of the motorbike, which looks toward positive z: the body, the fork with its sliders, the swingarm, both wheels and the kickstand.

python agent-tools/modelstudio/motorbike.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

PAINT = (178, 40, 30)
CREAM = (226, 220, 202)
RUBBER = (40, 40, 43)
GOLD = (208, 160, 68)
LAMP = (244, 236, 200)
PLASTIC = m.metal(PAINT, grime=0.1, rough=0.02, settle=0.08)
PALE_PLASTIC = m.metal(CREAM, grime=0.08, rough=0.02, settle=0.08)
FRAME = m.metal((74, 77, 82), grime=0.14, edges=False)
STEEL = m.metal(m.STEEL, grime=0.18)
BRIGHT = m.metal(m.PALE, grime=0.08, edges=False, settle=0.0)
FORK = m.metal(GOLD, grime=0.1, edges=False)
ENGINE = m.metal((112, 114, 116), grime=0.24)
ENGINE_DARK = m.metal((66, 68, 71), grime=0.2)
BLACK = m.metal((30, 30, 32), edges=False, settle=0.0)
SEAT = m.metal((42, 41, 43), grime=0.14, rough=0.05)
EXHAUST = m.metal((150, 142, 134), grime=0.34, edges=False)
TAIL_LAMP = m.metal((206, 44, 34), grime=0.06, edges=False, settle=0.0)
TIRE = m.metal(RUBBER, grime=0.12, rough=0.05, edges=False, settle=0.0)
KNOB = m.metal((54, 53, 54), grime=0.14, rough=0.06, edges=False, settle=0.0)
SIDES = (("right", -1), ("left", 1))
CENTER = (8, 8, 8)

FRONT_AXLE = (5.6, 19.5)
REAR_AXLE = (5.4, -4.5)
FRONT_RADIUS = 5.6
REAR_RADIUS = 5.4

# The swingarm is horizontal in its model. The game turns it around the pivot until its end is at the rear axle:
SWINGARM_PIVOT = (6.9, 5.0)
SWINGARM_LENGTH = 9.62

# The fork leans back by this angle around the front axle and steers around a line behind its legs:
RAKE = ("x", -22.5, (8, *FRONT_AXLE))
STEERING_OFFSET = -1.1

KICKSTAND_PIVOT = (5.5, 4.4)

NUMBER = (
    ".###.",
    "#...#",
    "....#",
    "..##.",
    ".#...",
    "#....",
    "#####",
)


def mirrored(side, near, far):
    """The span between two distances from the middle, on one side."""
    return tuple(sorted((8 + side * near, 8 + side * far)))


def striped(surface):
    """Paint with a slanted pale stripe that continues from one panel to the next."""
    colors = PLASTIC(surface)
    slant = surface.position[..., 2] - 0.62 * surface.position[..., 1]
    pale = (slant > 1.5) & (slant < 3.3)
    dark = (slant >= 3.3) & (slant < 3.9)
    colors[pale] = PALE_PLASTIC(surface)[pale]
    colors[dark] = BLACK(surface)[dark]
    return colors


def coil(surface):
    """A spring that is wound around a dark damper."""
    turn = surface.row % 3
    colors = m.tint(m.YELLOW, np.where(turn == 0, 1.2, 0.85))
    colors[turn == 2] = (34, 34, 36)
    return colors


def chain_links(surface):
    along = surface.column if surface.width >= surface.height else surface.row
    return m.tint((104, 98, 88), np.where(along % 2 == 0, 1.1, 0.55))


def upright(model, name, x, foot, length, depth, angle, material, share=None):
    """A post on a foot given as y and z. A positive angle leans its top to the front."""
    y, z = foot
    model.box(name, (x[0], y, z - depth / 2), (x[1], y + length, z + depth / 2), material, ("x", angle, (8, y, z)), share=share)


def pipe(model, name, center, start, end, radius, material, rotate=None, omit=()):
    """A pipe along z made of two crossed boxes, which unlike a drum can be tilted. center is x and y."""
    x, y = center
    narrow = radius * 0.62
    model.box(f"{name}_wide", (x - radius, y - narrow, start), (x + radius, y + narrow, end), material, rotate, omit)
    model.box(f"{name}_tall", (x - narrow, y - radius, start + 0.02), (x + narrow, y + radius, end - 0.02), material, rotate, omit)


def body(texture):
    model = Model(texture)
    add_frame(model)
    add_engine(model)
    add_exhaust(model)
    add_bodywork(model)
    return model


def add_frame(model):
    y, z = FRONT_AXLE
    model.box("head_tube", (7.05, y + 9.9, z - 2.0), (8.95, y + 12.1, z - 0.7), FRAME, RAKE)
    upright(model, "down_tube", (7.4, 8.6), (5.0, 10.4), 9.6, 1.1, 22.5, FRAME)
    model.box("skid_plate", (5.7, 4.1, 3.8), (10.3, 4.5, 11.0), STEEL)
    model.box("skid_plate_front", (5.75, 4.1, 11.0), (10.25, 4.5, 13.2), STEEL, ("x", -45, (8, 4.3, 11.0)))

    for name, side in SIDES:
        low, high = mirrored(side, 1.9, 2.6)
        upright(model, f"beam_{name}", (low, high), (7.2, 5.6), 10.4, 1.3, 45, FRAME, share="beam")
        low, high = mirrored(side, 1.85, 2.65)
        model.box(f"pivot_plate_{name}", (low, 5.1, 3.9), (high, 9.4, 6.1), FRAME, share="pivot_plate")
        low, high = mirrored(side, 1.2, 1.9)
        model.box(f"cradle_{name}", (low, 4.5, 4.2), (high, 5.2, 11.0), FRAME, share="cradle")
        low, high = mirrored(side, 1.3, 1.8)
        model.box(f"seat_rail_{name}", (low, 12.9, -5.6), (high, 13.5, 11.0), FRAME, share="seat_rail")
        low, high = mirrored(side, 1.36, 1.86)
        upright(model, f"seat_stay_{name}", (low, high), (8.6, 4.4), 6.4, 0.6, -45, FRAME, share="seat_stay")

        low, high = mirrored(side, 2.65, 5.0)
        model.box(f"peg_{name}", (low, 6.4, 5.0), (high, 7.0, 6.1), m.by_face(STEEL, up=m.fins(m.STEEL, 2, horizontal=False)), share="peg")
        low, high = mirrored(side, 2.65, 3.0)
        model.drum(f"pivot_{name}", (0, *SWINGARM_PIVOT), 0.55, low, high, BRIGHT, axis="x", sides=8)

    model.box("shock", (7.2, 6.6, 2.0), (8.8, 11.6, 3.6), coil, ("x", 22.5, (8, 6.6, 2.8)))


def add_engine(model):
    model.box("crankcase", (5.45, 5.2, 5.7), (10.55, 8.4, 10.6), ENGINE)
    model.box("crankcase_top", (5.9, 8.4, 6.1), (10.1, 9.3, 10.2), ENGINE_DARK)
    model.box("sprocket_cover", (10.55, 5.7, 5.8), (11.05, 8.7, 7.4), ENGINE_DARK)

    clutch = (0, 6.9, 7.9)
    rings = [(0.5, 1.2), (1.1, 0.8), (1.5, 1.08), (1.75, 0.7), (2.0, 1.0)]
    model.drum("clutch_cover", clutch, 1.7, 4.8, 5.45, m.radial(clutch, "x", rings, m.STEEL, rim=STEEL), axis="x", sides=16, joined=("east",))
    ignition = (0, 6.9, 9.0)
    rings = [(0.4, 0.7), (1.0, 1.05), (1.25, 0.75), (1.6, 1.0)]
    model.drum("ignition_cover", ignition, 1.45, 10.55, 11.15, m.radial(ignition, "x", rings, m.STEEL, rim=STEEL), axis="x", sides=16, joined=("west",))

    model.box("cylinder", (6.3, 9.3, 6.4), (9.7, 9.6, 10.0), ENGINE_DARK)

    for index in range(4):
        y = 9.6 + index * 0.66
        model.box(f"fin_{index}", (6.2, y, 6.2), (9.8, y + 0.36, 10.3), ENGINE, share="fin")
        model.box(f"fin_gap_{index}", (6.5, y + 0.36, 6.5), (9.5, y + 0.66, 10.0), BLACK, share="fin_gap")

    model.box("cylinder_head", (6.25, 12.24, 6.4), (9.75, 13.4, 10.1), ENGINE)
    model.box("carburetor", (7.1, 10.0, 4.7), (8.9, 11.8, 6.2), STEEL)
    model.box("air_box", (6.6, 11.2, -1.6), (9.4, 12.9, 4.7), BLACK)

    model.box("shift_lever", (11.15, 6.3, 5.8), (11.45, 6.7, 9.6), STEEL)
    model.box("shift_toe", (11.15, 6.2, 9.6), (12.5, 6.8, 10.2), BLACK)
    model.box("brake_pedal", (4.1, 5.5, 5.8), (4.45, 5.9, 10.4), STEEL)
    model.box("brake_toe", (3.5, 5.4, 10.4), (4.75, 6.0, 11.1), STEEL)
    upright(model, "kick_starter", (4.5, 4.8), (7.2, 6.1), 4.0, 0.5, -22.5, STEEL)
    model.box("kick_starter_pedal", (3.2, 11.2, 5.7), (4.8, 11.7, 6.3), BLACK, ("x", -22.5, (8, 7.2, 6.1)))


def add_exhaust(model):
    """The pipe leaves the head in the front, passes the engine on the right and rises to the silencer."""
    model.box("exhaust_port", (6.3, 11.9, 10.1), (7.3, 12.9, 11.7), EXHAUST)
    model.box("exhaust_front", (6.28, 9.3, 11.0), (7.28, 11.9, 12.0), EXHAUST)
    model.box("exhaust_corner", (4.0, 9.28, 10.98), (6.28, 10.3, 11.98), EXHAUST)
    model.box("exhaust_side", (3.98, 9.3, 3.8), (5.02, 10.32, 10.98), EXHAUST)

    rise = ("x", 22.5, (8, 9.8, 4.2))
    pipe(model, "exhaust_rise", (4.5, 9.8), -0.7, 4.3, 0.62, EXHAUST, rise)
    pipe(model, "silencer", (4.45, 9.7), -7.6, -0.6, 1.1, BRIGHT, rise)
    pipe(model, "silencer_band", (4.45, 9.7), -1.4, -0.9, 1.17, ENGINE_DARK, rise)
    pipe(model, "silencer_end", (4.45, 9.7), -8.3, -7.4, 1.17, m.by_face(ENGINE_DARK, north=m.radial((4.45, 14.5, 0), "z", [(0.65, 0.2), (1.4, 1.0)], (74, 76, 80))), rise)


def add_bodywork(model):
    model.box("tank", (5.45, 13.4, 7.9), (10.55, 15.7, 12.7), PLASTIC)
    model.box("tank_top", (6.1, 15.7, 8.6), (9.9, 16.8, 12.3), PLASTIC)
    model.box("tank_nose", (6.4, 15.0, 11.7), (9.6, 16.5, 12.9), PLASTIC, ("x", -22.5, (8, 15.0, 12.9)))
    model.drum("fuel_cap", (8, 0, 10.9), 0.85, 16.8, 17.3, m.radial((8, 0, 10.9), "y", [(0.45, 1.3), (0.9, 0.9)], (52, 52, 55), rim=BLACK), axis="y", sides=8, joined=("down",))

    ribs = m.fins((42, 41, 43), 4, horizontal=True, gap=0.7)
    model.box("seat", (6.3, 14.0, -6.6), (9.7, 15.3, 7.9), m.by_face(SEAT, up=ribs))
    model.box("seat_front", (6.6, 14.1, 6.4), (9.4, 15.32, 9.6), m.by_face(SEAT, up=ribs), ("x", -22.5, (8, 15.32, 6.4)))

    for name, side in SIDES:
        edge = 8 + side * 1.72
        model.box(f"tank_shoulder_{name}", (edge - 0.6, 15.15, 8.3), (edge + 0.6, 16.35, 12.45), PLASTIC, ("z", 45, (edge, 15.75, 0)), share="tank_shoulder")

        low, high = mirrored(side, 2.7, 3.15)
        model.box(f"shroud_{name}", (low, 13.0, 8.2), (high, 15.9, 13.8), striped)
        low, high = mirrored(side, 2.75, 3.1)
        model.box(f"shroud_low_{name}", (low, 10.0, 10.4), (high, 14.2, 13.4), striped, ("x", 22.5, (8, 10.0, 11.9)))

        low, high = mirrored(side, 1.86, 2.2)
        plate = m.decal(PALE_PLASTIC, NUMBER, {"#": (34, 34, 38)}, ("east", "west"))
        model.box(f"number_plate_{name}", (low, 10.9, -0.9), (high, 14.9, 4.0), plate)
        low, high = mirrored(side, 1.84, 2.12)
        model.box(f"side_panel_{name}", (low, 12.4, 4.0), (high, 14.4, 7.9), PLASTIC, share="side_panel")
        model.box(f"tail_panel_{name}", (low, 12.8, -6.7), (high, 14.4, -0.9), PLASTIC, share="tail_panel")

    kick = ("x", 22.5, (8, 13.4, -8.6))
    model.box("rear_fender", (6.0, 13.4, -8.6), (10.0, 13.9, -1.6), PLASTIC)
    model.box("rear_fender_ridge", (7.2, 13.9, -8.6), (8.8, 14.15, -6.6), PLASTIC)
    model.box("rear_fender_kick", (6.02, 13.4, -12.2), (9.98, 13.88, -8.5), PLASTIC, kick)
    model.box("rear_fender_tip", (6.6, 13.44, -13.6), (9.4, 13.84, -12.2), PLASTIC, kick)
    model.box("tail_lamp_bracket", (7.3, 12.9, -10.2), (8.7, 13.4, -9.2), BLACK, kick)
    model.box("tail_lamp", (6.9, 12.2, -10.7), (9.1, 13.2, -10.0), m.by_face(BLACK, north=TAIL_LAMP), kick)


def fork(texture):
    """The parts that steer but don't move with the front wheel."""
    model = Model(texture)
    y, z = FRONT_AXLE

    for name, side in SIDES:
        low, high = mirrored(side, 1.5, 2.7)
        model.box(f"tube_{name}", (low, y + 5.4, z - 0.6), (high, y + 13.2, z + 0.6), FORK, RAKE, share="tube")
        low, high = mirrored(side, 1.6, 2.6)
        model.box(f"tube_cap_{name}", (low, y + 13.2, z - 0.5), (high, y + 13.5, z + 0.5), BLACK, RAKE, share="tube_cap")
        low, high = mirrored(side, 0.6, 1.3)
        model.box(f"riser_{name}", (low, y + 12.9, z - 1.5), (high, y + 14.0, z - 0.6), STEEL, RAKE, share="riser")

    model.box("clamp_low", (4.9, y + 9.0, z - 2.1), (11.1, y + 9.8, z + 0.8), ENGINE_DARK, RAKE)
    model.box("clamp_high", (4.9, y + 12.2, z - 2.1), (11.1, y + 12.9, z + 0.8), ENGINE_DARK, RAKE)

    model.box("fender_rear", (6.2, y + 8.5, z - 1.9), (9.8, y + 8.95, z + 3.0), PLASTIC, RAKE)
    model.box("fender", (6.0, 14.3, 18.8), (10.0, 14.8, 25.2), PLASTIC)
    model.box("fender_ridge", (7.2, 14.8, 18.9), (8.8, 15.05, 24.8), PLASTIC)
    model.box("fender_tip", (6.5, 14.32, 25.0), (9.5, 14.74, 28.0), PLASTIC, ("x", 22.5, (8, 14.74, 25.0)))

    model.box("mask", (5.5, y + 9.9, z + 0.9), (10.5, y + 14.2, z + 1.5), PALE_PLASTIC, RAKE)
    model.box("mask_top", (6.3, y + 14.2, z + 0.92), (9.7, y + 15.1, z + 1.48), PLASTIC, RAKE)
    lens = (8, 16.6, 0)
    model.drum("headlight", lens, 1.6, 15.8, 17.2, m.radial(lens, "z", [(0.5, 1.06), (1.25, 0.98), (2.0, 0.32)], LAMP, grime=0.02, rim=BLACK), axis="z", sides=16)
    model.box("gauge", (7.1, 18.2, 14.1), (8.9, 18.75, 15.3), m.by_face(BLACK, up=m.metal((214, 206, 176), grime=0.1)))

    add_handlebar(model)
    return model


def add_handlebar(model):
    model.box("bar_middle", (6.3, 18.2, 12.5), (9.7, 18.8, 13.1), BRIGHT)
    model.box("bar_brace", (5.2, 19.7, 12.6), (10.8, 20.1, 13.0), BRIGHT)
    model.box("bar_pad", (6.4, 19.4, 12.3), (9.6, 20.5, 13.3), m.by_face(PLASTIC, up=BLACK, down=BLACK))

    for name, side in SIDES:
        knee = 8 + side * 1.6
        low, high = sorted((knee, knee + side * 2.75))
        model.box(f"bar_rise_{name}", (low, 18.21, 12.51), (high, 18.79, 13.09), BRIGHT, ("z", side * 45, (knee, 18.5, 12.8)), share="bar_rise")

        elbow = 8 + side * 3.4
        sweep = ("y", side * 22.5, (elbow, 20.3, 12.8))

        def along(start, end):
            return sorted((elbow + side * start, elbow + side * end))

        low, high = along(-0.2, 1.6)
        model.box(f"bar_{name}", (low, 20.0, 12.5), (high, 20.6, 13.1), BRIGHT, sweep, share="bar")
        low, high = along(1.6, 4.4)
        model.box(f"grip_{name}", (low, 19.9, 12.4), (high, 20.7, 13.2), BLACK, sweep, share="grip")
        low, high = along(0.9, 1.5)
        model.box(f"lever_mount_{name}", (low, 19.85, 12.35), (high, 20.75, 14.35), ENGINE_DARK, sweep, share="lever_mount")
        low, high = along(1.5, 4.1)
        model.box(f"lever_{name}", (low, 20.1, 13.6), (high, 20.4, 13.88), BRIGHT, sweep, share="lever")
        low, high = along(1.0, 4.7)
        model.box(f"hand_guard_{name}", (low, 19.5, 14.3), (high, 21.1, 14.65), PLASTIC, sweep, share="hand_guard")
        low, high = along(4.4, 4.75)
        model.box(f"hand_guard_end_{name}", (low, 20.05, 12.6), (high, 20.55, 14.3), BLACK, sweep, share="hand_guard_end")


def sliders(texture):
    """The lower ends of the fork, which slide into its tubes together with the front wheel."""
    model = Model(texture)
    y, z = FRONT_AXLE

    for name, side in SIDES:
        low, high = mirrored(side, 1.75, 2.45)
        model.box(f"slider_{name}", (low, y + 0.9, z - 0.35), (high, y + 8.6, z + 0.35), BRIGHT, RAKE, share="slider")
        low, high = mirrored(side, 1.55, 2.65)
        model.box(f"lug_{name}", (low, y - 0.7, z - 0.65), (high, y + 0.9, z + 0.65), ENGINE_DARK, RAKE, share="lug")
        low, high = mirrored(side, 1.45, 2.75)
        model.box(f"slider_guard_{name}", (low, y + 0.7, z + 0.65), (high, y + 5.0, z + 0.95), PALE_PLASTIC, RAKE, share="slider_guard")

    model.box("axle", (5.05, y - 0.35, z - 0.35), (10.95, y + 0.35, z + 0.35), BRIGHT, RAKE)
    model.box("caliper", (8.95, y + 0.9, z - 2.0), (9.7, y + 2.5, z - 0.67), ENGINE_DARK, RAKE)
    return model


def swingarm(texture):
    model = Model(texture)
    y, z = SWINGARM_PIVOT
    end = z - SWINGARM_LENGTH

    for name, side in SIDES:
        low, high = mirrored(side, 1.8, 2.5)
        model.box(f"arm_{name}", (low, y - 0.6, end - 0.4), (high, y + 0.6, z - 1.3), STEEL, share="arm")
        low, high = mirrored(side, 1.75, 2.6)
        model.box(f"arm_end_{name}", (low, y - 0.75, end - 1.3), (high, y + 0.75, end + 0.9), ENGINE_DARK, share="arm_end")

    model.box("arm_bridge", (6.2, y - 0.7, z - 3.3), (9.8, y + 0.7, z - 1.3), STEEL)
    model.box("arm_pivot", (6.3, y - 0.5, z - 1.3), (9.7, y + 0.5, z + 0.5), STEEL)
    model.box("rear_axle", (5.05, y - 0.35, end - 0.35), (10.95, y + 0.35, end + 0.35), BRIGHT)
    model.box("chain_top", (9.4, y + 1.2, end), (9.7, y + 1.65, z + 0.8), chain_links)
    model.box("chain_bottom", (9.4, y - 1.65, end), (9.7, y - 1.2, z + 0.8), chain_links)
    model.box("chain_guard", (9.3, y + 1.8, end + 1.0), (9.95, y + 2.05, z - 1.6), BLACK)
    model.box("rear_caliper", (5.9, y + 0.8, end + 0.2), (6.75, y + 1.9, end + 2.2), ENGINE_DARK)
    return model


def around(model, name, angle, quarter, reach, along, across, material, share):
    """A box on the rim of a wheel. reach is its span from the axle outwards, along the one in the direction of the tread."""
    (near, far), (start, end) = reach, along

    if quarter == 0:
        low, high, hidden = (8 + near, 8 + start), (8 + far, 8 + end), "down"
    elif quarter == 1:
        low, high, hidden = (8 - end, 8 + near), (8 - start, 8 + far), "north"
    elif quarter == 2:
        low, high, hidden = (8 - far, 8 - end), (8 - near, 8 - start), "up"
    else:
        low, high, hidden = (8 + start, 8 - far), (8 + end, 8 - near), "south"

    rotation = ("x", angle, CENTER) if angle else None
    model.box(name, (8 + across[0], *low), (8 + across[1], *high), material, rotation, (hidden,), share)


def wheel(texture, name, radius, rim, half_width):
    """A wire wheel with a knobbly tire. The disc brake and the sprocket are added by the caller."""
    model = Model(texture)
    tread = radius - 0.5
    shoulder = half_width + 0.15
    model.ring(f"{name}_tire", CENTER, rim, tread, 8 - half_width, 8 + half_width, TIRE, axis="x", share=f"{name}_tire")
    model.ring(f"{name}_rim", CENTER, rim - 0.45, rim + 0.05, 8 - half_width * 0.72, 8 + half_width * 0.72, BRIGHT, axis="x", share=f"{name}_rim")

    for turn, angle in enumerate((0.0, 22.5, 45.0, -22.5)):
        for quarter in range(4):
            key = f"{turn}_{quarter}"
            middle = half_width * 0.42
            around(model, f"{name}_knob_{key}", angle, quarter, (tread - 0.1, radius), (-0.9, -0.2), (-middle, middle), KNOB, f"{name}_knob")

            for side_name, side in SIDES:
                across = sorted((side * half_width * 0.5, side * shoulder))
                around(model, f"{name}_knob_{side_name}_{key}", angle, quarter, (tread - 0.5, radius - 0.1), (0.15, 0.85), across, KNOB, f"{name}_side_knob")

        rotation = ("x", angle, CENTER) if angle else None
        reach = rim - 0.3
        model.box(f"{name}_spoke_a{turn}", (7.45, 8 - reach, 7.88), (7.67, 8 + reach, 8.12), BRIGHT, rotation, ("up", "down"), share="spoke_upright")
        model.box(f"{name}_spoke_b{turn}", (8.33, 7.88, 8 - reach), (8.55, 8.12, 8 + reach), BRIGHT, rotation, ("north", "south"), share="spoke_level")

    model.drum(f"{name}_hub", CENTER, 0.85, 6.65, 9.35, m.radial(CENTER, "x", [(0.4, 0.6), (0.9, 1.0)], m.IRON, rim=ENGINE_DARK), axis="x", sides=8)
    return model


def add_disc(model, name, radius, start, end, color, rings):
    model.drum(name, CENTER, radius, start, end, m.radial(CENTER, "x", rings, color), axis="x", sides=16)


def front_wheel(texture):
    model = wheel(texture, "front", FRONT_RADIUS, 4.1, 0.8)
    add_disc(model, "front_disc", 1.9, 9.08, 9.28, m.STEEL, [(1.0, 0.55), (1.35, 1.05), (1.5, 0.7), (2.0, 1.05)])
    return model


def rear_wheel(texture):
    model = wheel(texture, "rear", REAR_RADIUS, 3.6, 1.05)
    add_disc(model, "rear_disc", 1.6, 6.5, 6.7, m.STEEL, [(0.95, 0.55), (1.15, 1.05), (1.3, 0.7), (1.7, 1.05)])
    add_disc(model, "sprocket", 1.45, 9.42, 9.68, GOLD, [(0.85, 0.5), (1.05, 1.0), (1.2, 0.65), (1.5, 1.05)])
    return model


def kickstand(texture):
    """Folded up, on the left."""
    model = Model(texture)
    y, z = KICKSTAND_PIVOT
    model.box("stand_joint", (10.66, y - 0.45, z - 0.45), (11.4, y + 0.45, z + 0.45), ENGINE_DARK)
    model.box("stand_leg", (10.8, y - 0.28, z - 4.7), (11.3, y + 0.28, z - 0.45), STEEL)
    model.box("stand_foot", (10.6, y - 0.6, z - 5.1), (11.9, y + 0.6, z - 4.7), ENGINE_DARK)
    return model


def main():
    texture = Texture("block/motorbike/motorbike", size=256, density=2)

    parts = {
        "body": body(texture),
        "fork": fork(texture),
        "sliders": sliders(texture),
        "swingarm": swingarm(texture),
        "front_wheel": front_wheel(texture),
        "rear_wheel": rear_wheel(texture),
        "kickstand": kickstand(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"motorbike/{name}"))

    scale = 0.62
    offset = 8 * (1 - scale)
    inventory = Model(texture)

    def place(name, shift=(0, 0)):
        inventory.extend(parts[name], offset=(offset, shift[0] * scale, offset + shift[1] * scale), scale=scale)

    for name in ("body", "fork", "sliders", "kickstand"):
        place(name)

    place("swingarm", (-0.9, 0))
    place("front_wheel", (FRONT_AXLE[0] - 8, FRONT_AXLE[1] - 8))
    place("rear_wheel", (REAR_AXLE[0] - 8, REAR_AXLE[1] - 8))

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.45] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.4] * 3},
        "gui": {"rotation": [22, 60, 0], "translation": [0, 0.6, 0], "scale": [0.64] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [0.6] * 3},
    }

    print(inventory.save("motorbike/inventory", display=display))
    print(texture.save())
    item_model("motorbike", "motorbike/inventory")


if __name__ == "__main__":
    main()
