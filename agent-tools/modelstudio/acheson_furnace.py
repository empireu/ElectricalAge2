"""Models of the Acheson furnace, 3 blocks wide, 3 deep and 2 tall: a brick trough between two electrodes and a cabinet.

Everything is modelled around the middle of the trough, the cabinet stands in front of it, to the south. The game shows
the charge, colors everything that glows and moves the flames.

python agent-tools/modelstudio/acheson_furnace.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

FRAME = parts.FRAME
COPPER = parts.COPPER
CABINET_COLOR = (74, 88, 104)
CABINET = m.metal(CABINET_COLOR, grime=0.16, rivets=5)
SHELL = m.metal(CABINET_COLOR, grime=0.18, edges=False)
CONCRETE = m.metal((128, 126, 120), grime=0.22, rough=0.06)
GRAPHITE = m.metal((58, 58, 62), grime=0.12, rough=0.05, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
CHARGE_COLORS = np.array([(74, 70, 66), (92, 86, 78), (58, 56, 54), (112, 104, 92)], dtype=float)

TUBES = [("a", 4.0), ("b", 8.0), ("c", 12.0)]
TUBE_BASE = (15.2, 25.0)
TUBE_HEIGHT = 10.4
CAGE_ROOF = 28.6

WALL_LEFT, WALL_RIGHT = -10.0, 26.0
SLOT_LOW, SLOT_HIGH = 4.4, 9.6
PILLARS = 8
PILLAR_WIDTH = 1.8
PILLAR_PITCH = (WALL_RIGHT - WALL_LEFT - PILLAR_WIDTH) / (PILLARS - 1)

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


def grit(surface):
    """Sand and coke, mixed."""
    noise = m.smooth_noise(surface, 2) + surface.random.uniform(-0.7, 0.7, (surface.height, surface.width))
    index = np.clip(((noise + 1.4) / 2.8 * len(CHARGE_COLORS)).astype(int), 0, len(CHARGE_COLORS) - 1)
    return CHARGE_COLORS[index] * (1.0 + m.grain(surface, 0.05))[..., None]


def embers(surface):
    """White with darker steps, because the game colors it."""
    noise = m.smooth_noise(surface, 3)
    shares = m.steps((noise - noise.min()) / max(np.ptp(noise), 1e-6), 0.25)
    return m.tint((255, 255, 255), 0.66 + 0.34 * shares)


def trough(model):
    model.box("slab", (-15.8, 0, -15.8), (31.8, 1.6, 15.8), CONCRETE)

    for side, low, high in (("north", -14.0, -11.2), ("south", 11.2, 14.0)):
        model.box(f"wall_low_{side}", (WALL_LEFT, 1.6, low), (WALL_RIGHT, SLOT_LOW, high), m.bricks)
        model.box(f"wall_high_{side}", (WALL_LEFT, SLOT_HIGH, low), (WALL_RIGHT, 12.4, high), m.bricks)

        for index in range(PILLARS):
            left = WALL_LEFT + index * PILLAR_PITCH
            model.box(f"pillar_{side}_{index}", (left, SLOT_LOW, low), (left + PILLAR_WIDTH, SLOT_HIGH, high), m.bricks)

    for side, low, high in (("west", -13.6, WALL_LEFT), ("east", WALL_RIGHT, 29.6)):
        model.box(f"head_{side}", (low, 1.6, -14.0), (high, 15.2, 14.0), m.bricks)
        model.box(f"cap_{side}", (low - 0.3, 15.2, -14.3), (high + 0.3, 16, 14.3), CONCRETE)

    model.box("core", (WALL_LEFT, 5.6, -1.6), (WALL_RIGHT, 8.8, 1.6), GRAPHITE)

    for side, inner, face, outer in (("west", WALL_LEFT + 2.2, -13.6, -15.6), ("east", WALL_RIGHT - 2.2, 29.6, 31.6)):
        near = WALL_LEFT if side == "west" else WALL_RIGHT
        low, high = sorted((near, inner))
        model.box(f"electrode_{side}", (low, 4.2, -3.0), (high, 10.2, 3.0), GRAPHITE)
        low, high = sorted((face, outer))
        model.box(f"clamp_{side}", (low, 3.4, -5.0), (high, 11.0, 5.0), COPPER)
        low, high = sorted((outer, outer + 0.4 * np.sign(outer - face)))

        for index, (y, z) in enumerate(((4.2, -4.2), (4.2, 3.2), (9.2, -4.2), (9.2, 3.2))):
            model.box(f"clamp_bolt_{side}_{index}", (low, y, z), (high, y + 1, z + 1), BOLT, share="clamp_bolt")


def bus_bars(model):
    """From the cabinet around the corners of the trough to the clamps."""
    for side, start, end in (("west", -15.4, 1.6), ("east", 14.4, 31.4)):
        model.box(f"bus_{side}", (start, 2.4, 14.6), (end, 4.0, 15.6), COPPER)
        near, far = (start, start + 1.0) if side == "west" else (end - 1.0, end)
        model.box(f"bus_side_{side}", (near, 2.4, 4.0), (far, 4.0, 14.6), COPPER)

        for index, x in enumerate((-12.0, -4.0) if side == "west" else (19.0, 27.0)):
            model.box(f"stand_{side}_{index}", (x, 1.6, 14.4), (x + 1.4, 2.4, 15.8), parts.PORCELAIN, share="stand")


def cabinet(model):
    model.box("plinth", (0.6, 0, 16.4), (15.4, 1.4, 31.0), FRAME)
    front = m.decal(CABINET, METER, METER_COLORS, ("south",), offset=(5, 3))
    model.box("cabinet", (1.4, 1.4, 16.8), (14.6, 13.6, 30.4), front)
    model.box("deck", (0.8, 13.6, 16.4), (15.2, 15.2, 30.8), FRAME)
    model.box("back", (1.4, 15.2, 16.8), (14.6, CAGE_ROOF, 18.0), SHELL)

    for name, x in (("left", 1.0), ("right", 13.8)):
        model.box(f"post_{name}", (x, 15.2, 29.2), (x + 1.2, CAGE_ROOF, 30.4), FRAME, share="post")
        model.box(f"rear_post_{name}", (x, 15.2, 16.6), (x + 1.2, CAGE_ROOF, 17.8), FRAME, share="post")

    model.box("roof", (0.8, CAGE_ROOF, 16.4), (15.2, 30.2, 30.8), m.by_face(FRAME, up=m.fins(CABINET_COLOR, period=4)))
    model.box("anode_bus", (2.8, 27.4, 24.3), (13.2, 28.1, 25.7), COPPER)

    for name, x in TUBES:
        parts.thyratron(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)
        model.box(f"lead_{name}", (x - 0.25, 26.3, 24.75), (x + 0.25, 27.4, 25.25), COPPER, share="lead")
        center = (x, 0, 20.6)
        coil = m.radial(center, "y", [(0.9, 0.5), (1.6, 1.0)], m.COPPER, rim=m.fins(m.COPPER, period=2))
        model.drum(f"choke_{name}", center, 1.6, 15.2, 22.4, coil, axis="y", sides=8)

    for index, x in enumerate((2.6, 5.6, 8.6, 11.6)):
        model.box(f"louver_{index}", (x, 2.4, 30.4), (x + 1.8, 3.2, 30.7), parts.BAKELITE, share="louver")


def body(texture):
    model = Model(texture)
    trough(model)
    bus_bars(model)
    cabinet(model)
    terminals = Model(texture)
    parts.power_terminals(terminals)
    parts.signal_socket(terminals)
    model.extend(terminals, offset=(0, 0, 16))
    return model


def charge(texture):
    model = Model(texture)
    model.box("fill", (WALL_LEFT, 1.6, -11.2), (WALL_RIGHT, 12.0, 11.2), grit, omit=("down",))
    model.box("heap_low", (WALL_LEFT, 12.0, -9.4), (WALL_RIGHT, 13.4, 9.4), grit, omit=("down",))
    model.box("heap_middle", (WALL_LEFT, 13.4, -6.6), (WALL_RIGHT, 14.8, 6.6), grit, omit=("down",))
    model.box("heap_top", (-7.4, 14.8, -3.4), (23.4, 15.8, 3.4), grit, omit=("down",))
    return model


def charge_glow(texture):
    """What shines through the slots of the walls and through the cracks of the heap."""
    model = Model(texture)

    for index in range(PILLARS - 1):
        left = WALL_LEFT + index * PILLAR_PITCH + PILLAR_WIDTH
        right = left + PILLAR_PITCH - PILLAR_WIDTH

        for side, low, high in (("north", -12.9, -12.6), ("south", 12.6, 12.9)):
            others = tuple(face for face in ("north", "south", "up", "down", "west", "east") if face != side)
            model.box(f"slot_{side}_{index}", (left, SLOT_LOW, low), (right, SLOT_HIGH, high), embers, omit=others, share=f"slot_{side}")

    cracks = (
        (-5.0, -0.6, 4.6, 0.3), (4.0, -1.8, 4.7, -0.6), (4.7, -1.9, 12.6, -1.2), (11.6, -1.2, 12.4, 1.6),
        (12.4, 0.9, 19.6, 1.6), (-1.6, 0.3, -0.8, 2.4), (18.8, -1.4, 19.6, 0.9), (6.6, -1.2, 7.4, 1.9)
    )

    for index, (left, low, right, high) in enumerate(cracks):
        model.box(f"crack_{index}", (left, 15.8, low), (right, 15.86 + 0.01 * (index % 3), high), embers, omit=("down", "north", "south", "east", "west"))

    return model


def core_glow(texture):
    model = Model(texture)
    model.box("core", (WALL_LEFT + 2.2, 5.5, -1.7), (WALL_RIGHT - 2.2, 8.9, 1.7), embers, omit=("west", "east"))
    return model


def tube_glass(texture):
    model = Model(texture)
    model.box("pane_front", (2.2, 15.2, 29.7), (13.8, CAGE_ROOF, 29.9), m.glass, omit=("up", "down", "west", "east"))

    for name, x in (("left", 1.5), ("right", 14.3)):
        model.box(f"pane_{name}", (x, 15.2, 17.8), (x + 0.2, CAGE_ROOF, 29.2), m.glass, omit=("up", "down", "north", "south"), share="pane")

    for name, x in TUBES:
        parts.thyratron_glass(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def tube_glow(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glow(model, f"glow_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def flame_paint(low, high):
    def paint(surface):
        shares = np.round(np.linspace(1.0, 0.0, surface.height) * 4) / 4
        rows = np.array(low, dtype=float) * (1 - shares[:, None]) + np.array(high, dtype=float) * shares[:, None]
        noise = surface.random.uniform(0.95, 1.04, (surface.height, surface.width, 1))
        return np.clip(rows[:, None, :] * noise, 0, 255)

    return paint


def flame(texture):
    """One flame of carbon monoxide, 8 units tall, on the middle of the bottom of the block."""
    model = Model(texture)
    layers = (
        (1.0, 1.0, (70, 92, 232), (96, 124, 250)), (1.6, 1.8, (112, 138, 250), (236, 176, 128)),
        (1.3, 1.8, (250, 180, 92), (255, 206, 112)), (0.9, 1.7, (255, 200, 104), (255, 224, 150)),
        (0.5, 1.5, (255, 220, 142), (255, 238, 184))
    )
    bottom = 0.0

    for index, (width, height, low, high) in enumerate(layers):
        half = width / 2
        model.box(f"flame_{index}", (8 - half, bottom, 8 - half), (8 + half, bottom + height, 8 + half), flame_paint(low, high))
        bottom += height

    return model


def main():
    texture = Texture("block/acheson_furnace/acheson_furnace", size=512)
    models = {
        "body": body(texture), "charge": charge(texture), "charge_glow": charge_glow(texture),
        "core_glow": core_glow(texture), "tube_glass": tube_glass(texture), "tube_glow": tube_glow(texture),
        "flame": flame(texture),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"acheson_furnace/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], models["charge"], scale=0.3, offset=(5.6, 3.6, 5.6))
    print(inventory.save("acheson_furnace/inventory"))
    print(texture.save())
    item_model("acheson_furnace", "acheson_furnace/inventory")


if __name__ == "__main__":
    main()
