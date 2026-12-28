"""Models of the two Birkeland-Eyde furnaces.

The primitive one is 1 block wide and 3 tall: a cabinet with the inverter and a glass chamber with two horns.
The big one is a cabinet with a chamber of 3x3x2 blocks behind it, whose magnet spreads the arc into a disc.
The chambers are modelled around their own block, the game moves them 1 block up, the big one also 1 block back.
The glowing parts are white, the game gives them their color. The front faces south.

python agent-tools/modelstudio/birkeland_eyde_furnace.py
"""

import math

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

FRAME = parts.FRAME
COPPER = parts.COPPER
BRASS = parts.BRASS
CASING_COLOR = (58, 92, 74)
CASING = m.metal(CASING_COLOR, grime=0.14, rivets=5)
SHELL_COLOR = (84, 104, 122)
SHELL = m.metal(SHELL_COLOR, grime=0.18, rivets=6)
SHELL_PLAIN = m.metal(SHELL_COLOR, grime=0.16, edges=False)
RIM_COLOR = (150, 154, 158)
RIM = m.metal(RIM_COLOR, grime=0.12, edges=False)
LAMINATE = m.fins((104, 106, 112), 2, gap=0.12)
VARNISH = m.metal((112, 34, 30), grime=0.14, edges=False)
YELLOW = m.metal(m.YELLOW, grime=0.14)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
SOOT = m.metal((40, 38, 40), grime=0.2, edges=False)
CHAMOTTE = (186, 158, 122)

# The horns, the arcs of the game follow the same shape:
HORN_BOTTOM, HORN_HEIGHT, HORN_GAP, HORN_SPREAD, HORN_EXPONENT = 2.4, 20.0, 0.7, 4.3, 2.2
HORN_STEPS = 14

SMALL_TUBES = [("a", 4.1), ("b", 6.7), ("c", 9.3), ("d", 11.9)]
SMALL_TUBE_BASE = (2.6, 11.4)
BIG_TUBES = [("a", 3.6), ("b", 6.5), ("c", 9.5), ("d", 12.4)]
BIG_TUBE_BASE = (1.6, 12.4)

# Where the chamber of the big furnace stands in the frame of its cabinet:
CHAMBER_OFFSET = (0, 16, -16)
AXIS = (8, 8, 0)
OPENING = 14.8

METER = [
    "kkkkkkkkk",
    "kwwwwwwwk",
    "kwbwbwbwk",
    "kwwwwwrwk",
    "kwwwwrwwk",
    "kwwwrwwwk",
    "kkkkkkkkk",
]

METER_COLORS = {"k": (30, 32, 36), "w": (230, 226, 210), "b": (60, 60, 64), "r": (186, 44, 34)}


def horn_gap(climb):
    return HORN_GAP + HORN_SPREAD * climb ** HORN_EXPONENT


def tube_glass(model, tubes, base, height, offset=(0, 0, 0), material=m.glass, share="tube_glass"):
    for name, x in tubes:
        parts.thyratron_glass(
            model, f"tube_{name}", x + offset[0], base[0] + offset[1], base[1] + offset[2], height, material, share
        )


def tube_glow(texture, tubes, base, height):
    model = Model(texture)

    for name, x in tubes:
        parts.thyratron_glow(model, f"glow_{name}", x, base[0], base[1], height)

    return model


# The primitive furnace:

def primitive_base(texture):
    model = Model(texture)
    model.box("foot", (0.6, 0, 0.6), (15.4, 1.4, 15.4), FRAME)
    front = m.decal(CASING, METER, METER_COLORS, ("south",), offset=(9, 3))
    model.box("cabinet", (1.6, 1.4, 3.2), (14.4, 13.4, 8.2), front)

    for name, low, high in (("left", 1.6, 2.6), ("right", 13.4, 14.4)):
        model.box(f"cheek_{name}", (low, 1.4, 8.2), (high, 13.4, 14.2), CASING, share="cheek")

    model.box("shelf", (2.6, 1.4, 8.2), (13.4, 2.6, 14.0), parts.BAKELITE)
    model.box("rail_low", (2.6, 2.6, 13.5), (13.4, 3.3, 14.0), BRASS, share="rail")
    model.box("rail_high", (2.6, 12.4, 13.4), (13.4, 13.4, 14.2), FRAME)
    model.box("bus", (3.4, 11.6, 10.9), (12.6, 12.2, 11.9), COPPER)

    for name, x in SMALL_TUBES:
        parts.thyratron(model, f"tube_{name}", x, *SMALL_TUBE_BASE, height=7.6)
        model.box(f"lead_{name}", (x - 0.2, 10.9, 11.2), (x + 0.2, 11.6, 11.6), COPPER, share="lead")

    # The blower that pushes air through the chamber:
    center = (8, 7.4, 0)
    model.drum("blower", center, 4.9, 0.5, 3.2, m.radial(center, "z", [(1.0, 1.1), (3.6, 0.45), (4.9, 1.0)], CASING_COLOR,
                                                          spokes=8, spoke_color=(120, 124, 128), spoke_range=(1.0, 3.6)), axis="z")
    model.box("blower_duct", (5.6, 10.2, 1.0), (10.4, 13.4, 3.2), FRAME)

    model.box("deck", (0.8, 13.4, 0.8), (15.2, 16, 15.2), FRAME, omit=("up",))
    parts.power_terminals(model)
    parts.signal_socket(model)
    return model


def primitive_chamber(texture):
    model = Model(texture)
    model.box("floor", (0.8, 0, 0.8), (15.2, 1.6, 15.2), m.metal(CASING_COLOR, grime=0.2))
    model.box("bed", (3.0, 1.6, 5.4), (13.0, 2.0, 10.6), m.metal(CHAMOTTE, grime=0.24, edges=False))

    for name, x, z in (("a", 0.8, 0.8), ("b", 13.8, 0.8), ("c", 0.8, 13.8), ("d", 13.8, 13.8)):
        model.box(f"post_{name}", (x, 1.6, z), (x + 1.4, 28, z + 1.4), BRASS, share="post")
        model.box(f"nut_{name}", (x + 0.2, 30, z + 0.2), (x + 1.2, 30.7, z + 1.2), BOLT, share="nut")

    model.box("lid", (0.8, 28, 0.8), (15.2, 30, 15.2), m.metal(CASING_COLOR, grime=0.2))
    center = (8, 0, 8)
    model.drum("dome", center, 4.8, 30, 31, m.radial(center, "y", [(4.8, 0.9)], CASING_COLOR), axis="y")
    parts.nozzle(model, "outlet", center, "y", 31, 32, radius=2.6, omit=("down",))
    model.box("soot", (2.4, 27.6, 2.4), (13.6, 28, 13.6), SOOT, omit=("up",))

    for name, sign in (("left", -1), ("right", 1)):
        foot = (8 + 3.6 * sign, 0, 8)

        for step, (radius, low, high) in enumerate(((1.3, 1.9, 2.5), (0.9, 2.5, 3.1), (1.3, 3.1, 3.7))):
            ring = m.radial(foot, "y", [(radius, 1.0)], parts.PORCELAIN_COLOR, rim=parts.PORCELAIN)
            model.drum(f"insulator_{name}_{step}", foot, radius, low, high, ring, axis="y", sides=8)

        near, far = sorted((8 + HORN_GAP * sign, 8 + 4.6 * sign))
        model.box(f"lead_{name}", (near, 3.7, 7.5), (far, 4.4, 8.5), COPPER, share="horn_lead")
        near, far = sorted((8 + HORN_GAP * sign, 8 + (HORN_GAP + 0.9) * sign))
        model.box(f"horn_{name}_root", (near, HORN_BOTTOM, 7.55), (far, 3.7, 8.45), COPPER, share="horn_root")

        for step in range(1, HORN_STEPS):
            low, high = step / HORN_STEPS, (step + 1) / HORN_STEPS
            inner, outer = horn_gap(low), horn_gap(high) + 0.8
            near, far = sorted((8 + inner * sign, 8 + outer * sign))
            bottom = max(4.4, HORN_BOTTOM + HORN_HEIGHT * low)
            top = HORN_BOTTOM + HORN_HEIGHT * high

            if top > bottom:
                model.box(f"horn_{name}_{step}", (near, bottom, 7.55), (far, top, 8.45), COPPER, share=f"horn_{step}")

        tip = 8 + (HORN_GAP + HORN_SPREAD + 0.3) * sign
        model.box(f"tip_{name}", (tip - 0.7, HORN_BOTTOM + HORN_HEIGHT, 7.3), (tip + 0.7, HORN_BOTTOM + HORN_HEIGHT + 1.2, 8.7), SOOT, share="tip")

    return model


def primitive_glass(texture, material=m.glass, share="glass"):
    """The panes, and the envelopes of the thyratrons in the block below."""
    model = Model(texture)
    sides = {
        "south": ((2.2, 1.6, 14.3), (13.8, 28, 14.5)), "north": ((2.2, 1.6, 1.5), (13.8, 28, 1.7)),
        "west": ((1.5, 1.6, 2.2), (1.7, 28, 13.8)), "east": ((14.3, 1.6, 2.2), (14.5, 28, 13.8)),
    }
    opposite = {"south": "north", "north": "south", "west": "east", "east": "west"}

    for side, (low, high) in sides.items():
        hidden = [face for face in ("north", "south", "west", "east", "up", "down") if face not in (side, opposite[side])]
        model.box(f"pane_{side}", low, high, material, omit=hidden, share=f"{share}_pane")

    tube_glass(model, SMALL_TUBES, SMALL_TUBE_BASE, 7.6, offset=(0, -16, 0), material=material, share=f"{share}_tube")
    return model


# The big furnace:

def base(texture):
    model = Model(texture)
    model.box("foot", (0.6, 0, 0.1), (15.4, 1.4, 15.4), FRAME)
    model.box("cabinet", (1.2, 1.4, 0.1), (14.8, 10.4, 9.2), m.decal(SHELL, METER, METER_COLORS, ("east",), offset=(4, 4)))

    for name, low, high in (("left", 1.2, 2.0), ("right", 14.0, 14.8)):
        model.box(f"cheek_{name}", (low, 1.4, 9.2), (high, 10.4, 14.6), SHELL, share="big_cheek")

    model.box("shelf", (2.0, 1.4, 9.2), (14.0, 1.6, 14.4), parts.BAKELITE)
    model.box("top_rail", (2.0, 9.8, 13.8), (14.0, 10.4, 14.6), YELLOW)

    for name, x in BIG_TUBES:
        parts.thyratron(model, f"tube_{name}", x, *BIG_TUBE_BASE, height=7.0)

    model.box("bus", (2.8, 9.3, 11.9), (13.2, 9.8, 12.9), COPPER)

    # The coolers of the inverter:
    for name, x in (("left", 2.4), ("right", 8.6)):
        model.box(f"cooler_{name}", (x, 10.4, 1.6), (x + 5.0, 11.8, 8.0), m.fins((150, 154, 158), 2, horizontal=False), share="cooler")

    parts.power_terminals(model)
    parts.signal_socket(model)
    return model


def firebrick(surface):
    """Chamotte that is scorched around the middle, seen through the window."""
    distance = np.hypot(surface.position[..., 0] - 8, surface.position[..., 1] - 8)
    angle = np.arctan2(surface.position[..., 1] - 8, surface.position[..., 0] - 8)
    joint = (np.abs(distance % 4.2) < 0.45) | (np.abs((angle * 8 / math.pi + (distance // 4.2) * 0.5) % 1.0) < 0.06)
    scorch = 0.55 + 0.45 * np.clip(np.abs(distance - 7.0) / 8.0, 0, 1)
    colors = m.tint(CHAMOTTE, m.steps(scorch * (1.0 + np.sin(distance * 5.3 + angle * 4.0) * 0.05)))
    colors[joint] *= 0.72
    return colors


def chamber(texture):
    model = Model(texture)

    for name, x in (("left", -12), ("right", 24)):
        model.box(f"skid_{name}", (x, -16, -14), (x + 4, -13.6, 15), FRAME, share="skid")
        model.box(f"stand_{name}", (x + 0.6, -13.6, 3.4), (x + 3.4, 2, 13), FRAME, share="stand")
        model.box(f"stand_back_{name}", (x + 0.8, -13.6, -9), (x + 3.2, -1, -3), FRAME, share="stand_back")

    model.box("cross_front", (-8, -15.6, 11), (24, -13.8, 14.6), FRAME)

    # The shell with its lining and the frame of the window:
    model.drum("lining", AXIS, 16.4, 2.2, 3.4, firebrick, axis="z")
    model.drum("back", AXIS, 19.0, 0.6, 2.2, m.radial(AXIS, "z", [(16, 0.8), (19, 1.0)], SHELL_COLOR, rim=SHELL_PLAIN), axis="z")
    model.ring("lining_side", AXIS, 16.4, 17.2, 2.2, 13.4, m.metal(CHAMOTTE, grime=0.24, edges=False), share="lining_side")
    model.ring("shell", AXIS, 17.2, 19.6, 2.2, 13.4, m.by_face(SHELL, north=SHELL_PLAIN, south=SHELL_PLAIN), share="shell")
    model.ring("bezel", AXIS, OPENING, 19.0, 13.4, 14.8, m.radial(AXIS, "z", [(15.4, 0.8), (18.2, 1.05), (19, 0.9)], RIM_COLOR, rim=RIM))

    for index in range(8):
        angle = math.pi * (index + 0.5) / 4
        x, y = 8 + 17.0 * math.cos(angle), 8 + 17.0 * math.sin(angle)
        model.box(f"bolt_{index}", (x - 0.7, y - 0.7, 14.8), (x + 0.7, y + 0.7, 15.6), BOLT, omit=("north",), share="bolt")

    # The electrodes, which come in from both sides and nearly touch in the middle:
    for name, sign in (("left", -1), ("right", 1)):
        near, far = sorted((8 + 0.7 * sign, 8 + 15.8 * sign))
        model.box(f"electrode_{name}", (near, 7.4, 7.4), (far, 8.6, 8.6), COPPER, share="electrode")
        near, far = sorted((8 + 19.0 * sign, 8 + 22.4 * sign))
        center = (0, 8, 8)
        ring = m.radial(center, "x", [(1.0, 0.7), (2.4, 1.0)], parts.PORCELAIN_COLOR, rim=parts.PORCELAIN)
        model.drum(f"bushing_{name}", center, 2.4, near, far, ring, axis="x", sides=8)
        near, far = sorted((8 + 22.4 * sign, 8 + 23.6 * sign))
        model.box(f"clamp_{name}", (near, 6.8, 6.8), (far, 9.2, 9.2), COPPER, share="clamp")

        # The busbars, which come out of the cabinet and run below the shell:
        near, far = sorted((8 + 22.6 * sign, 8 + 23.4 * sign))
        model.box(f"busbar_riser_{name}", (near, -12.8, 7.4), (far, 6.8, 8.6), COPPER, share="busbar_riser")
        near, far = sorted((8 + 5.4 * sign, 8 + 22.6 * sign))
        model.box(f"busbar_{name}", (near, -12.8, 7.4), (far, -11.9, 8.6), COPPER, share="busbar")
        near, far = sorted((8 + 5.4 * sign, 8 + 6.4 * sign))
        model.box(f"busbar_feed_{name}", (near, -12.8, 8.6), (far, -11.9, 16), COPPER, share="busbar_feed")

    # The electromagnet: a coil behind the chamber and a yoke that closes over the top:
    windings = m.radial(AXIS, "z", [(9, 0.6), (14.4, 1.0)], m.COPPER, rim=m.fins(m.COPPER, 2, horizontal=False, gap=0.3))
    flange = m.radial(AXIS, "z", [(9, 0.7), (15.4, 1.0)], (112, 34, 30), rim=VARNISH)
    model.drum("coil_flange_front", AXIS, 15.4, -0.6, 0.6, flange, axis="z")
    model.drum("coil", AXIS, 14.4, -8.4, -0.6, windings, axis="z")
    model.drum("coil_flange_back", AXIS, 15.4, -9.6, -8.4, flange, axis="z")
    model.box("yoke_back", (3, 0.4, -14), (13, 31.6, -9.6), LAMINATE)
    model.box("yoke_top", (3.4, 28, -9.6), (12.6, 31.4, 13), LAMINATE)
    model.box("yoke_band", (2.6, 27.8, 3), (13.4, 31.8, 5), YELLOW)
    model.box("yoke_band_back", (2.6, 18, -14.4), (13.4, 20, -9.8), YELLOW)

    # The duct that leads the hot gas to a boiler:
    model.box("duct", (1.6, -15.6, -16), (14.4, -1.4, -9), m.by_face(m.metal((92, 78, 70), grime=0.2, rivets=5), north=hot_grate))
    model.box("duct_neck", (3, -13, -9), (13, -9.6, 4), m.metal((92, 78, 70), grime=0.24))

    # The blower on one side and the gas outlet on the other:
    center = (0, -6, -5)
    face = m.radial(center, "x", [(1.2, 1.1), (4.0, 0.45), (5.4, 1.0)], SHELL_COLOR, spokes=8, spoke_color=RIM_COLOR, spoke_range=(1.2, 4.0))
    model.drum("blower", center, 5.4, -15.4, -11.4, face, axis="x")
    model.box("blower_duct", (-15, -1.6, -7), (-11.8, 6, -3), SHELL_PLAIN)
    model.box("blower_elbow", (-15, 6, -7), (-8.4, 10, -3), SHELL)

    center = (26.4, 0, -5)
    pipe = m.metal(m.STEEL, grime=0.14, edges=False)
    model.box("outlet_elbow", (21, 4, -7), (28.6, 8, -3), SHELL)
    model.drum("outlet_pipe", center, 2.0, 8, 30, m.radial(center, "y", [(2, 1.0)], m.STEEL, rim=pipe), axis="y", sides=8)
    parts.nozzle(model, "outlet", center, "y", 30, 32, radius=3.0)
    return model


def hot_grate(surface):
    """The opening for a boiler, with bars in front of the dark flue."""
    colors = np.full((surface.height, surface.width, 3), (30, 24, 24), dtype=float)
    edge = surface.edge_distance()
    colors[surface.column % 4 < 2] = (74, 58, 50)
    colors[edge < 3] = (108, 94, 84)
    colors[edge == 0] = (74, 64, 58)
    return colors


def round_glass(surface):
    """A big flat pane with slanted reflections."""
    colors = np.zeros((surface.height, surface.width, 4))
    colors[...] = (206, 218, 230, 34)
    slant = (surface.position[..., 0] + surface.position[..., 1]) % 22.0
    colors[slant < 2.6] = (244, 248, 252, 74)
    colors[(slant > 4.0) & (slant < 4.8)] = (244, 248, 252, 60)
    return colors


round_glass.transparent = True


def glass(texture):
    model = Model(texture)
    hidden = ("up", "down", "west", "east", "north")
    rows = [(low, min(low + 4.0, OPENING)) for low in (0.0, 4.0, 8.0, 12.0)]

    for index, (low, high) in enumerate(rows):
        half = math.sqrt(OPENING ** 2 - low ** 2) + 0.2
        model.box(f"window_{index}_top", (8 - half, 8 + low, 13.8), (8 + half, 8 + high, 14.2), round_glass, omit=hidden)
        model.box(f"window_{index}_bottom", (8 - half, 8 - high, 13.8), (8 + half, 8 - low, 14.2), round_glass, omit=hidden)

    offset = tuple(-value for value in CHAMBER_OFFSET)
    tube_glass(model, BIG_TUBES, BIG_TUBE_BASE, 7.0, offset=offset)
    return model


def disc_paint(surface):
    """Light that is added to the picture: white in the middle, violet rays and a warm rim."""
    dx, dy = surface.position[..., 0] - 8, surface.position[..., 1] - 8
    distance = np.hypot(dx, dy) / 15.5
    angle = np.arctan2(dy, dx)
    rays = 0.5 + 0.5 * np.sin(angle * 11 + np.sin(distance * 9) * 1.4) * np.sin(angle * 5 + distance * 7)
    middle, violet, warm = np.array((255, 250, 255.0)), np.array((186, 128, 255.0)), np.array((255, 136, 70.0))
    first = np.clip(distance / 0.55, 0, 1)[..., None]
    second = np.clip((distance - 0.55) / 0.4, 0, 1)[..., None]
    colors = (middle * (1 - first) + violet * first) * (1 - second) + warm * second
    strength = np.clip(1.0 - distance, 0, 1) ** 0.55 * (0.62 + 0.38 * rays)
    alpha = np.where(distance < 1.0, 235.0 * strength, 0.0)
    return np.concatenate([colors, alpha[..., None]], axis=2)


disc_paint.transparent = True


def disc(texture):
    """Lies in the middle of its block, the game turns and moves it."""
    model = Model(texture)
    model.box("disc", (-7.5, -7.5, 7.98), (23.5, 23.5, 8.02), disc_paint, omit=("up", "down", "west", "east", "north"))
    return model


def main():
    texture = Texture("block/birkeland_eyde_furnace/birkeland_eyde_furnace", size=512)
    small = {
        "primitive_base": primitive_base(texture), "primitive_chamber": primitive_chamber(texture),
        "primitive_glass": primitive_glass(texture),
        "primitive_tubes": tube_glow(texture, SMALL_TUBES, SMALL_TUBE_BASE, 7.6),
    }
    big = {
        "base": base(texture), "chamber": chamber(texture), "glass": glass(texture), "disc": disc(texture),
        "tubes": tube_glow(texture, BIG_TUBES, BIG_TUBE_BASE, 7.0),
    }
    outline = primitive_glass(texture, m.glass_outline, "outline")
    texture.reserve(*small.values(), *big.values(), outline)

    for name, model in {**small, **big}.items():
        print(model.save(f"birkeland_eyde_furnace/{name}"))

    inventory = Model(texture)
    inventory.extend(small["primitive_base"], small["primitive_tubes"], scale=0.36, offset=(5.1, -0.6, 5.1))
    inventory.extend(small["primitive_chamber"], outline, scale=0.36, offset=(5.1, 5.16, 5.1))
    print(inventory.save("birkeland_eyde_furnace/primitive_inventory"))

    inventory = Model(texture)
    inventory.extend(big["base"], big["tubes"], scale=0.34, offset=(5.28, 0, 8.6))
    inventory.extend(big["chamber"], scale=0.34, offset=(5.28, 5.44, 3.16))
    print(inventory.save("birkeland_eyde_furnace/inventory"))
    print(texture.save())
    item_model("primitive_birkeland_eyde_furnace", "birkeland_eyde_furnace/primitive_inventory")
    item_model("birkeland_eyde_furnace", "birkeland_eyde_furnace/inventory")


if __name__ == "__main__":
    main()
