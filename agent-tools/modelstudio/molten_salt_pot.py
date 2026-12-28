"""Models of the pot for molten salt, 1 block wide, 3 deep and 2 tall: a lined steel shell under a beam with anodes.

Everything is modelled around the middle block. Plus comes in on the left and climbs to the anodes, minus leaves the
bottom of the shell and ends on the right, so the pots of a line join up. The game shows the crust and the anodes, moves
the anodes down as they wear, and colors the bath.

python agent-tools/modelstudio/molten_salt_pot.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from menu import Menu
from studio import Model, Texture, item_model

SHELL_COLOR = (84, 92, 88)
SHELL = m.metal(SHELL_COLOR, grime=0.24, rough=0.05)
RIB = m.metal((66, 72, 70), grime=0.2)
RIM = m.metal((104, 108, 104), grime=0.2)
CONCRETE = m.metal((128, 126, 120), grime=0.22, rough=0.06)
LINING = m.metal((44, 43, 46), grime=0.1, rough=0.06, edges=False, settle=0.0)
BEAM = m.painted((196, 148, 40), chips=0.05, grime=0.18)
COPPER = parts.COPPER
BRIGHT_COPPER = m.metal((206, 120, 74), grime=0.12, settle=0.0)
ROD = m.metal((186, 188, 190), grime=0.12, edges=False, settle=0.0)
CARBON = m.metal((50, 49, 52), grime=0.14, rough=0.07)
YOKE = m.metal((82, 80, 80), grime=0.16)

POOL_LEFT, POOL_RIGHT = 4.0, 12.0
POOL_BACK, POOL_FRONT = -12.0, 28.0
SHELL_TOP = 11.0
BATH_LEVEL = 10.9
CRUST_LEVEL = 11.5
ANODE_ROWS = [-8.0, 0.0, 8.0, 16.0, 24.0]
ANODE_COLUMNS = [5.8, 10.2]
ANODE_WIDTH, ANODE_DEPTH = 2.6, 5.8
BUS_HEIGHT = 20.4

GAUGE = [
    "kkkkkkkkk",
    "kwwwwwwwk",
    "kwbwbwbwk",
    "kwwwwrwwk",
    "kwwwrwwwk",
    "kwwwrwwwk",
    "kkkkkkkkk",
]

GAUGE_COLORS = {"k": (30, 32, 36), "w": (230, 226, 210), "b": (60, 60, 64), "r": (186, 44, 34)}


def crust(surface):
    """Frozen salt with powder on it."""
    noise = m.smooth_noise(surface, 3) + 0.5 * m.smooth_noise(surface, 1.5)
    shade = 0.94 + 0.1 * noise / max(np.abs(noise).max(), 1e-6) + m.grain(surface, 0.05)
    colors = m.tint((214, 210, 202), m.steps(shade))
    patches = noise < -0.75
    colors[patches] = colors[patches] * np.array((0.8, 0.77, 0.74))
    return colors


def melt(surface):
    """White with darker flakes, because the game colors it."""
    noise = m.smooth_noise(surface, 4, stretch=(1.0, 0.5))
    shares = m.steps((noise - noise.min()) / max(np.ptp(noise), 1e-6), 0.2)
    return m.tint((255, 255, 255), 0.72 + 0.28 * shares)


def shell(model):
    for index, z in enumerate((-12.0, 0.0, 12.0, 24.0)):
        model.box(f"pier_{index}", (1.6, 0, z), (14.4, 1.8, z + 4.0), CONCRETE, share="pier")

    model.box("floor", (2.0, 1.8, -14.0), (14.0, 9.0, 30.0), SHELL)

    for side, low, high in (("west", 2.0, POOL_LEFT), ("east", POOL_RIGHT, 14.0)):
        model.box(f"wall_{side}", (low, 9.0, -14.0), (high, SHELL_TOP, 30.0), SHELL)
        inner = sorted((low if side == "east" else high - 0.9, high - 1.1 if side == "east" else high))
        model.box(f"lining_{side}", (inner[0], SHELL_TOP, POOL_BACK), (inner[1], SHELL_TOP + 0.4, POOL_FRONT), LINING, share="lining")

    for side, low, high in (("north", -14.0, POOL_BACK), ("south", POOL_FRONT, 30.0)):
        model.box(f"wall_{side}", (POOL_LEFT, 9.0, low), (POOL_RIGHT, SHELL_TOP, high), SHELL)

    for side, low, high in (("west", 1.6, 3.1), ("east", 12.9, 14.4)):
        model.box(f"rim_{side}", (low, SHELL_TOP, -14.4), (high, SHELL_TOP + 0.9, 30.4), RIM, share="rim_long")

    for side, low, high in (("north", -14.4, -12.6), ("south", 28.6, 30.4)):
        model.box(f"rim_{side}", (3.1, SHELL_TOP, low), (12.9, SHELL_TOP + 0.9, high), RIM, share="rim_short")

    for index, z in enumerate((-13.0, -7.0, -1.0, 15.0, 21.0, 27.8)):
        for side, low, high in (("west", 1.2, 2.0), ("east", 14.0, 14.8)):
            model.box(f"rib_{side}_{index}", (low, 1.8, z), (high, SHELL_TOP, z + 1.2), RIB, share="rib")

    front = m.decal(SHELL, GAUGE, GAUGE_COLORS, ("south",), offset=(1, 2))
    model.box("gauge_box", (5.2, 3.2, 30.0), (10.8, 8.6, 31.0), front)
    model.box("tap_hole", (6.9, 9.3, 30.0), (9.1, 10.7, 30.8), LINING)
    model.box("tap_lip", (6.5, 8.7, 30.0), (9.5, 9.3, 31.6), YOKE)


def superstructure(model):
    for side, low, high in (("north", -15.0, -13.2), ("south", 29.2, 31.0)):
        for name, x in (("left", 2.2), ("right", 12.0)):
            model.box(f"post_{side}_{name}", (x, SHELL_TOP + 0.9, low), (x + 1.8, 23.0, high), BEAM, share="post")

        model.box(f"portal_{side}", (2.2, 23.0, low - 0.2), (13.8, 25.4, high + 0.2), BEAM, share="portal")

    model.box("girder", (6.2, 22.4, -13.0), (9.8, 26.0, 29.0), BEAM)
    model.box("girder_flange", (5.4, 26.0, -13.0), (10.6, 26.8, 29.0), BEAM)

    for index, z in enumerate((-9.0, 7.0, 23.0)):
        model.box(f"hopper_{index}", (6.6, 19.4, z + 3.0), (9.4, 22.4, z + 5.0), RIB, share="hopper")
        model.box(f"spout_{index}", (7.4, 16.8, z + 3.5), (8.6, 19.4, z + 4.5), ROD, share="spout")

    for name, x in (("left", 4.3), ("right", 10.3)):
        model.box(f"anode_bus_{name}", (x, BUS_HEIGHT, -12.6), (x + 1.4, BUS_HEIGHT + 2.6, 28.6), BRIGHT_COPPER, share="anode_bus")

        for index, z in enumerate((-10.6, 5.4, 11.4, 25.4)):
            model.box(f"hanger_{name}_{index}", (x + 0.3, BUS_HEIGHT + 2.6, z), (x + 1.1, 23.6, z + 1.2), parts.PORCELAIN, share="hanger")
            low, high = (x + 0.3, 6.2) if name == "left" else (9.8, x + 1.1)
            model.box(f"arm_{name}_{index}", (low, 23.6, z), (high, 24.6, z + 1.2), RIB, share="arm")


def conductors(model):
    # Plus, from the edge of the block to the bus bar of the anodes:
    model.box("riser", (0.2, 2.0, 6.4), (1.0, BUS_HEIGHT + 1.2, 9.6), COPPER)
    model.box("riser_foot", (0.2, 1.0, 5.8), (1.3, 2.0, 10.2), COPPER)
    model.box("riser_bridge", (0.2, BUS_HEIGHT + 1.2, 6.4), (4.3, BUS_HEIGHT + 2.4, 9.6), COPPER)
    model.box("bus_link", (5.7, BUS_HEIGHT + 0.6, 6.9), (10.3, BUS_HEIGHT + 1.8, 9.1), COPPER)
    model.box("plus_clamp", (0.0, 9.0, 6.0), (1.4, 11.8, 10.0), m.metal(m.RED, settle=0.0))

    # Minus, from the carbon at the bottom to the other edge of the block:
    for index, z in enumerate((-9.6, -3.6, 5.4, 9.4, 18.2, 24.2)):
        model.box(f"collector_{index}", (14.0, 3.6, z), (14.9, 4.8, z + 1.2), YOKE, share="collector")

    model.box("cathode_bus", (14.9, 3.0, -10.6), (15.7, 5.4, 26.4), BRIGHT_COPPER)
    model.box("cathode_riser", (14.9, 5.4, 6.4), (15.8, 12.4, 9.6), COPPER)
    model.box("cathode_foot", (15.0, 1.0, 6.4), (15.8, 3.0, 9.6), COPPER)
    model.box("minus_clamp", (14.6, 9.0, 6.0), (16.0, 11.8, 10.0), m.metal(m.BLUE, settle=0.0))


def exhaust(model):
    """The gas is drawn off under the girder and leaves at the back."""
    model.box("duct", (6.8, 15.6, -14.9), (9.2, 18.6, -12.8), RIB)
    parts.nozzle(model, "exhaust", (8, 17.1, 0), "z", -16.0, -14.9, radius=2.6, band=m.YELLOW)


def body(texture):
    model = Model(texture)
    shell(model)
    superstructure(model)
    conductors(model)
    exhaust(model)
    return model


def anodes(texture):
    """Carbon blocks on rods that are clamped to the bus bars."""
    model = Model(texture)

    for row, z in enumerate(ANODE_ROWS):
        for column, x in enumerate(ANODE_COLUMNS):
            name = f"{row}_{column}"
            half, depth = ANODE_WIDTH / 2, ANODE_DEPTH / 2
            model.box(f"block_{name}", (x - half, 9.6, z - depth), (x + half, 14.2, z + depth), CARBON, share="block")
            model.box(f"yoke_{name}", (x - 0.6, 14.2, z - 2.2), (x + 0.6, 15.2, z + 2.2), YOKE, share="yoke")
            rod = 3.45 if column == 0 else 12.0
            model.box(f"arm_{name}", (min(x - 0.6, rod), 15.2, z - 0.55), (max(x + 0.6, rod + 0.8), 16.2, z + 0.55), YOKE, share="yoke_arm")
            model.box(f"rod_{name}", (rod, 16.2, z - 0.5), (rod + 0.8, 24.2, z + 0.5), ROD, share="rod")

    return model


def solid_crust(texture):
    model = Model(texture)
    model.box("crust", (POOL_LEFT, 9.0, POOL_BACK), (POOL_RIGHT, CRUST_LEVEL, POOL_FRONT), crust, omit=("down",))
    return model


def open_crust(texture):
    """What stays frozen along the walls and between the anodes."""
    model = Model(texture)

    for side, low, high in (("west", POOL_LEFT, 4.7), ("east", 11.3, POOL_RIGHT)):
        model.box(f"edge_{side}", (low, 9.0, POOL_BACK), (high, CRUST_LEVEL, POOL_FRONT), crust, omit=("down",))

    model.box("end_north", (4.7, 9.0, POOL_BACK), (11.3, CRUST_LEVEL, -11.0), crust, omit=("down",))
    model.box("end_south", (4.7, 9.0, 27.2), (11.3, CRUST_LEVEL, POOL_FRONT), crust, omit=("down",))
    random = np.random.default_rng(7)

    for index, (side, z) in enumerate((("west", -4.0), ("east", 4.0), ("west", 12.0), ("east", 20.0), ("west", 20.0))):
        low, high = (4.7, 7.3) if side == "west" else (8.7, 11.3)
        shift = random.uniform(-0.6, 0.9)
        end = (low, high - shift - 0.3) if side == "west" else (low + shift + 0.3, high)
        model.box(f"bridge_{side}_{index}", (end[0], 9.0, z - 0.7), (end[1], CRUST_LEVEL - 0.2, z + 0.7), crust, omit=("down",))

    return model


def bath(texture):
    model = Model(texture)
    model.box("bath", (POOL_LEFT, BATH_LEVEL - 0.4, POOL_BACK), (POOL_RIGHT, BATH_LEVEL, POOL_FRONT), melt, omit=("down", "north", "south", "east", "west"))
    return model


def draw_menu():
    menu = Menu()
    menu.recess(9, 16, 10, 42)
    menu.slots(26, 18, 1, 1)
    menu.slots(26, 38, 1, 1)
    menu.recess(44, 37, 4, 18)
    menu.slots(62, 28, 1, 1)
    menu.arrow(84, 28, (139, 139, 139, 255), length=28)
    menu.recess(83, 44, 30, 5)
    menu.recess(83, 51, 30, 5)
    menu.slots(122, 28, 1, 1)
    menu.recess(150, 16, 14, 42)
    menu.player_slots()

    # The filled thermometer and the filled arrow:
    for row in range(40):
        share = row / 39
        color = tuple(int(high * (1 - share) + low * share) for high, low in zip((255, 176, 64), (130, 20, 20)))
        menu.draw.line((176, row, 183, row), fill=(*color, 255))

    menu.arrow(176, 42, (255, 150, 50, 255), length=28)
    menu.save("molten_salt_pot")


def main():
    draw_menu()
    texture = Texture("block/molten_salt_pot/molten_salt_pot", size=512)
    models = {
        "body": body(texture), "anodes": anodes(texture), "solid_crust": solid_crust(texture),
        "open_crust": open_crust(texture), "bath": bath(texture),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"molten_salt_pot/{name}"))

    inventory = Model(texture)
    inventory.extend(*(models[name] for name in ("body", "anodes", "solid_crust")), scale=0.32, offset=(5.4, 3.0, 5.4))
    print(inventory.save("molten_salt_pot/inventory"))
    print(texture.save())
    item_model("molten_salt_pot", "molten_salt_pot/inventory")


if __name__ == "__main__":
    main()
