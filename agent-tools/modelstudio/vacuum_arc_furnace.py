"""Models of the vacuum arc furnace, 1 block wide, 2 deep and 3 tall: a chamber with a window over a copper crucible.

Everything is modelled around the middle block of the front, the game moves it 1 block up. The inverter and the vacuum
pump stand behind the chamber, to the north. The game lowers the ram, shows the electrode and colors the arc and the pool.

python agent-tools/modelstudio/vacuum_arc_furnace.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
FRAME = parts.FRAME
COPPER = parts.COPPER
CABINET_COLOR = (58, 76, 110)
CABINET = m.metal(CABINET_COLOR, grime=0.16, rivets=5)
CHAMBER = m.metal((150, 154, 160), grime=0.14)
CHAMBER_COLOR = (150, 154, 160)
FLANGE = m.metal((112, 116, 122), grime=0.16)
INSIDE = m.metal((40, 40, 44), grime=0.1, edges=False, settle=0.0)
COLUMN = m.brushed(m.STEEL, axis="y")
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
SPONGE_COLORS = np.array([(122, 120, 122), (146, 144, 146), (96, 94, 98), (168, 166, 168)], dtype=float)

WINDOW_LEFT, WINDOW_RIGHT = 4.4, 11.6
WINDOW_LOW, WINDOW_HIGH = 1.4, 11.4
CHAMBER_LOW, CHAMBER_HIGH = -1.0, 15.0
POOL_LEVEL = 2.6

TUBES = [("a", 4.2), ("b", 8.0), ("c", 11.8)]
TUBE_BASE = (-2.0, -5.2)
TUBE_HEIGHT = 8.6

GAUGE = [
    " kkkk ",
    "kwbbwk",
    "kbwwbk",
    "kwrwwk",
    "kwwrwk",
    " kkkk ",
]

DIAL_COLORS = {"k": (30, 32, 36), "w": (230, 226, 210), "b": (60, 60, 64), "r": (186, 44, 34)}


def disc(radius, color, rim, brightness=0.85):
    return m.radial(CENTER, "y", [(radius * 0.8, brightness), (radius, 1.0)], color, rim=rim)


def sponge(surface):
    """Pressed titanium sponge, gray and full of pores."""
    noise = m.smooth_noise(surface, 1.4) + surface.random.uniform(-0.6, 0.6, (surface.height, surface.width))
    index = np.clip(((noise + 1.4) / 2.8 * len(SPONGE_COLORS)).astype(int), 0, len(SPONGE_COLORS) - 1)
    return SPONGE_COLORS[index] * (1.0 + m.grain(surface, 0.05))[..., None]


def body(texture):
    model = Model(texture)
    model.box("plinth", (0.6, -16, 0.6), (15.4, -14.6, 15.4), FRAME)

    # The crucible in its water jacket:
    model.drum("jacket", CENTER, 5.4, -14.6, -3.0, disc(5.4, CHAMBER_COLOR, m.metal((120, 126, 134), grime=0.2, edges=False)), axis="y")
    model.ring("jacket_band_low", CENTER, 5.4, 5.9, -12.8, -11.6, disc(5.9, m.COPPER, COPPER), axis="y")
    model.ring("jacket_band_high", CENTER, 5.4, 5.9, -5.6, -4.4, disc(5.9, m.COPPER, COPPER), axis="y")
    model.drum("jacket_flange", CENTER, 6.8, -3.0, -1.0, disc(6.8, (112, 116, 122), FLANGE), axis="y")

    for name, x in (("in", 2.0), ("out", 12.6)):
        model.box(f"water_{name}", (x, -14.6, 12.6), (x + 1.4, -4.0, 14.0), COPPER, share="water")
        model.box(f"water_{name}_link", (x, -5.4, 11.0), (x + 1.4, -4.0, 12.6), COPPER, share="water_link")

    # The chamber with its window:
    low, high = CHAMBER_LOW, CHAMBER_HIGH
    model.box("chamber_back", (1.4, low, 1.4), (14.6, high, 3.0), CHAMBER)
    model.box("chamber_left", (1.4, low, 3.0), (3.0, high, 14.6), CHAMBER, share="chamber_side")
    model.box("chamber_right", (13.0, low, 3.0), (14.6, high, 14.6), CHAMBER, share="chamber_side")
    model.box("chamber_bottom", (3.0, low, 3.0), (13.0, 0.2, 13.0), CHAMBER)
    model.box("chamber_top", (3.0, 13.4, 3.0), (13.0, high, 13.0), CHAMBER)
    model.box("front_left", (3.0, low, 13.0), (WINDOW_LEFT, high, 14.6), CHAMBER)
    model.box("front_right", (WINDOW_RIGHT, low, 13.0), (13.0, high, 14.6), CHAMBER)
    model.box("front_low", (WINDOW_LEFT, low, 13.0), (WINDOW_RIGHT, WINDOW_LOW, 14.6), CHAMBER)
    model.box("front_high", (WINDOW_LEFT, WINDOW_HIGH, 13.0), (WINDOW_RIGHT, high, 14.6), m.decal(CHAMBER, GAUGE, DIAL_COLORS, ("south",), offset=(4, 1)))
    model.box("lining_back", (3.0, 0.2, 3.0), (13.0, 13.4, 3.3), INSIDE)
    model.box("lining_left", (3.0, 0.2, 3.3), (3.3, 13.4, 13.0), INSIDE, share="lining_side")
    model.box("lining_right", (12.7, 0.2, 3.3), (13.0, 13.4, 13.0), INSIDE, share="lining_side")

    for name, start, end in (
        ("left", (WINDOW_LEFT - 0.9, WINDOW_LOW - 0.9), (WINDOW_LEFT, WINDOW_HIGH + 0.9)),
        ("right", (WINDOW_RIGHT, WINDOW_LOW - 0.9), (WINDOW_RIGHT + 0.9, WINDOW_HIGH + 0.9)),
        ("low", (WINDOW_LEFT, WINDOW_LOW - 0.9), (WINDOW_RIGHT, WINDOW_LOW)),
        ("high", (WINDOW_LEFT, WINDOW_HIGH), (WINDOW_RIGHT, WINDOW_HIGH + 0.9)),
    ):
        model.box(f"window_frame_{name}", (*start, 14.6), (*end, 15.5), parts.BRASS)

    for index, (x, y) in enumerate(((3.65, 0.65), (11.75, 0.65), (3.65, 11.55), (11.75, 11.55))):
        model.box(f"window_bolt_{index}", (x, y, 15.5), (x + 0.6, y + 0.6, 15.9), BOLT, share="window_bolt")

    # The crucible rim inside:
    model.ring("crucible_rim", CENTER, 3.4, 4.6, 0.2, POOL_LEVEL + 0.5, m.radial(CENTER, "y", [(3.4, 0.5), (4.6, 1.1)], m.COPPER, rim=COPPER), axis="y")

    # The housing of the ram:
    model.drum("lid", CENTER, 6.0, high, high + 1.4, disc(6.0, (112, 116, 122), FLANGE), axis="y")

    for index, (x, z) in enumerate(((3.2, 3.2), (11.8, 3.2), (3.2, 11.8), (11.8, 11.8))):
        model.box(f"lid_bolt_{index}", (x, high + 1.4, z), (x + 1.0, high + 2.0, z + 1.0), BOLT, share="lid_bolt")

    model.drum("seal", CENTER, 2.6, high + 1.4, high + 4.4, disc(2.6, m.BRASS, parts.BRASS), axis="y", sides=8)

    for name, x in (("left", 1.6), ("right", 12.8)):
        model.box(f"guide_{name}", (x, high, 7.2), (x + 1.6, 31.0, 8.8), COLUMN, share="guide")

    model.box("guide_beam", (1.2, 31.0, 6.6), (14.8, 32.0, 9.4), FRAME)

    # Behind the chamber:
    model.box("rear_plinth", (0.6, -16, -15.4), (15.4, -14.6, 0.6), FRAME)
    model.box("cabinet", (1.4, -14.6, -14.6), (14.6, -3.4, -0.6), CABINET)
    model.box("deck", (0.8, -3.4, -15.2), (15.2, -2.0, 0.6), FRAME)
    model.box("anode_bus", (2.6, 7.6, -5.8), (13.4, 8.4, -4.6), COPPER)

    for name, x in TUBES:
        parts.thyratron(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    for name, x in (("left", 1.0), ("right", 13.8)):
        model.box(f"cage_post_{name}", (x, -2.0, -2.0), (x + 1.2, 10.0, -0.8), FRAME, share="cage_post")
        model.box(f"cage_rear_post_{name}", (x, -2.0, -15.0), (x + 1.2, 10.0, -13.8), FRAME, share="cage_post")

    model.box("cage_roof", (0.8, 10.0, -15.2), (15.2, 11.4, 0.0), m.by_face(FRAME, up=m.fins(CABINET_COLOR, period=4)))

    # The oil diffusion pump and its duct into the chamber:
    pump = (8, 0, -9.4)
    fins = m.fins((118, 122, 128), period=2)
    model.drum("pump", pump, 3.8, 11.4, 19.4, m.radial(pump, "y", [(3.0, 0.8), (3.8, 1.0)], (118, 122, 128), rim=fins), axis="y")
    model.box("pump_head", (4.8, 19.4, -12.6), (11.2, 23.4, -6.2), FLANGE)
    model.box("duct", (5.4, 19.8, -6.2), (10.6, 23.0, -2.6), CHAMBER)
    model.box("duct_drop", (5.4, 11.9, -2.6), (10.6, 23.0, 0.4), CHAMBER)
    model.box("duct_flange", (4.6, 11.4, 0.4), (11.4, 14.6, 1.4), FLANGE)
    model.box("valve_wheel", (6.4, 23.4, -11.0), (9.6, 24.2, -7.8), m.metal(m.RED, settle=0.0))

    parts.power_terminals(model, floor=-16)
    parts.signal_socket(model, floor=-16)
    return model


def ram(texture):
    """At its highest position."""
    model = Model(texture)
    model.box("crosshead", (3.4, 28.0, 6.4), (12.6, 30.0, 9.6), FLANGE)
    model.box("clamp", (5.8, 25.6, 5.8), (10.2, 28.0, 10.2), COPPER)

    for name, x in (("left", 4.0), ("right", 10.6)):
        model.box(f"flex_{name}", (x, 24.6, 7.2), (x + 1.4, 28.0, 8.8), COPPER, share="flex")

    model.drum("rod", CENTER, 1.3, 9.4, 25.6, disc(1.3, m.STEEL, COLUMN), axis="y", sides=8)
    return model


def electrode(texture):
    model = Model(texture)
    model.drum("electrode", CENTER, 2.3, POOL_LEVEL + 1.4, 12.6, disc(2.3, (122, 120, 122), sponge), axis="y", sides=8)
    return model


def pool_glow(texture):
    model = Model(texture)
    model.drum("pool", CENTER, 3.4, POOL_LEVEL - 0.4, POOL_LEVEL, parts.white, axis="y", omit=("down",))
    return model


def arc(texture):
    """Between the electrode and the pool, white because the game colors it."""
    model = Model(texture)
    model.drum("arc_core", CENTER, 2.0, POOL_LEVEL, POOL_LEVEL + 1.5, parts.white, axis="y", sides=8)
    model.ring("arc_halo", CENTER, 2.4, 2.8, POOL_LEVEL + 0.5, POOL_LEVEL + 1.1, parts.white, axis="y")
    return model


def glass(texture):
    model = Model(texture)
    model.box("window", (WINDOW_LEFT, WINDOW_LOW, 14.0), (WINDOW_RIGHT, WINDOW_HIGH, 14.3), m.glass, omit=("up", "down", "west", "east"))

    for name, x in TUBES:
        parts.thyratron_glass(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def tube_glow(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glow(model, f"glow_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def main():
    texture = Texture("block/vacuum_arc_furnace/vacuum_arc_furnace", size=512)
    models = {
        "body": body(texture), "ram": ram(texture), "electrode": electrode(texture), "pool_glow": pool_glow(texture),
        "arc": arc(texture), "glass": glass(texture), "tube_glow": tube_glow(texture),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"vacuum_arc_furnace/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], models["ram"], models["electrode"], scale=0.33, offset=(5.36, 5.3, 7.9))
    print(inventory.save("vacuum_arc_furnace/inventory"))
    print(texture.save())
    item_model("vacuum_arc_furnace", "vacuum_arc_furnace/inventory")


if __name__ == "__main__":
    main()
