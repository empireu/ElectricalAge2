"""Models of the hot press, 1 block wide and 3 tall: an inverter, a graphite mold inside an induction coil and a ram.

Everything is modelled around the middle block, the game moves it 1 block up. The game also moves the ram and colors the
glowing mold. The front faces south.

python agent-tools/modelstudio/hot_press.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
FRAME = parts.FRAME
COPPER = parts.COPPER
CASING_COLOR = (62, 104, 100)
CASING = m.metal(CASING_COLOR, grime=0.16, rivets=5)
CASTING = m.metal(CASING_COLOR, grime=0.18)
STEEL_COLOR = (132, 136, 140)
COLUMN = m.brushed(m.STEEL, axis="y")
PLATE = m.metal((96, 100, 104), grime=0.14)
GRAPHITE_COLOR = (54, 54, 58)
GRAPHITE = m.metal(GRAPHITE_COLOR, grime=0.12, rough=0.05, edges=False, settle=0.0)
CHAMOTTE_COLOR = (206, 184, 148)
CHAMOTTE = m.metal(CHAMOTTE_COLOR, grime=0.16, edges=False)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)

TUBES = [("a", 9.2), ("b", 12.0)]
TUBE_BASE = (-13.2, 11.6)
TUBE_HEIGHT = 7.2
MOLD_RADIUS = 3.2
MOLD = (1.6, 9.6)
COIL_RADIUS = 5.6

METER = [
    "kkkkkkk",
    "kwwwwwk",
    "kwbwbwk",
    "kwwwrwk",
    "kwwrwwk",
    "kkkkkkk",
]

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


def embers(surface):
    """White with darker steps, because the game colors it."""
    noise = m.smooth_noise(surface, 4)
    shares = m.steps((noise - noise.min()) / max(np.ptp(noise), 1e-6), 0.25)
    return m.tint((255, 255, 255), 0.84 + 0.16 * shares)


def body(texture):
    model = Model(texture)
    model.box("plinth", (0.6, -16, 0.6), (15.4, -14.6, 15.4), FRAME)
    model.box("cabinet", (1.6, -14.6, 1.6), (14.4, -4, 9.3), CASING)
    model.box("panel", (1.6, -14.6, 9.3), (7.2, -4, 14.2), m.decal(CASING, METER, DIAL_COLORS, ("south",), offset=(2, 4)))
    model.box("cheek", (13.4, -14.6, 9.3), (14.4, -4, 14.2), CASING)
    model.box("shelf", (7.2, -14.6, 9.3), (13.4, -13.2, 14.0), parts.BAKELITE)
    model.box("rail", (7.2, -5.0, 13.2), (13.4, -4, 14.2), FRAME)

    for name, x in TUBES:
        parts.thyratron(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)
        model.box(f"lead_{name}", (x - 0.2, -5.3, 11.4), (x + 0.2, -4, 11.8), COPPER, share="lead")

    parts.power_terminals(model, floor=-16)
    parts.signal_socket(model, floor=-16)

    model.box("table", (0.4, -4, 0.4), (15.6, -1.6, 15.6), PLATE)
    model.drum("hearth", CENTER, 4.6, -1.6, 1.6, disc(4.6, CHAMOTTE_COLOR, CHAMOTTE), axis="y")

    for name, x, z in (("a", 1.0, 1.0), ("b", 13.2, 1.0), ("c", 1.0, 13.2), ("d", 13.2, 13.2)):
        model.box(f"column_{name}", (x, -1.6, z), (x + 1.8, 17.6, z + 1.8), COLUMN, share="column")
        model.box(f"nut_{name}", (x - 0.4, -1.6, z - 0.4), (x + 2.2, -0.4, z + 2.2), BOLT, share="nut")
        model.box(f"cap_{name}", (x - 0.2, 25.6, z - 0.2), (x + 2.0, 26.8, z + 2.0), BOLT, share="cap")

    # The turns of the coil and the two leads that come out of the table:
    turn = m.radial(CENTER, "y", [(COIL_RADIUS - 1.0, 0.5), (COIL_RADIUS, 1.05)], m.COPPER, rim=COPPER)

    for index, y in enumerate((1.4, 3.6, 5.8, 8.0)):
        model.ring(f"coil_{index}", CENTER, COIL_RADIUS - 1.0, COIL_RADIUS, y, y + 1.2, turn, axis="y")

    for name, x, top in (("low", 5.4, 2.4), ("high", 9.6, 9.0)):
        model.box(f"coil_lead_{name}", (x, -1.6, 1.2), (x + 1.0, top, 2.2), COPPER)
        model.box(f"coil_foot_{name}", (x - 0.4, -1.6, 0.8), (x + 1.4, -0.6, 2.6), parts.PORCELAIN, share="coil_foot")
        model.box(f"coil_link_{name}", (x, top - 1.0, 2.2), (x + 1.0, top, 3.6), COPPER, share="coil_link")

    crown = m.decal(CASTING, GAUGE, DIAL_COLORS, ("south",), offset=(11, 4))
    model.box("crown", (0.4, 17.6, 0.4), (15.6, 25.6, 15.6), crown)
    model.box("crown_lip", (3.6, 16.6, 3.6), (12.4, 17.6, 12.4), PLATE)
    model.drum("cylinder", CENTER, 4.4, 25.6, 31.0, disc(4.4, STEEL_COLOR, m.metal(STEEL_COLOR, grime=0.14, edges=False)), axis="y")
    model.drum("cylinder_head", CENTER, 3.2, 31.0, 32.0, disc(3.2, (96, 100, 104), BOLT), axis="y")
    model.box("oil_line_top", (12.2, 28.6, 7.4), (14.8, 29.8, 8.6), COPPER)
    model.box("oil_line", (13.6, 25.6, 7.4), (14.8, 28.6, 8.6), COPPER)
    return model


def ram(texture):
    """At its lowest position, with the punch in the mold."""
    model = Model(texture)
    model.drum("punch", CENTER, 2.0, 8.6, 11.4, disc(2.0, GRAPHITE_COLOR, GRAPHITE), axis="y", sides=8)
    model.drum("plate", CENTER, 3.4, 11.4, 12.6, disc(3.4, STEEL_COLOR, PLATE), axis="y")
    model.drum("rod", CENTER, 2.2, 12.6, 23.0, disc(2.2, STEEL_COLOR, COLUMN), axis="y")
    return model


def mold(texture):
    model = Model(texture)
    rings = m.radial(CENTER, "y", [(1.9, 0.35), (2.2, 0.7), (MOLD_RADIUS, 1.05)], GRAPHITE_COLOR, rim=GRAPHITE)
    model.drum("mold", CENTER, MOLD_RADIUS, *MOLD, rings, axis="y")
    return model


def mold_glow(texture):
    model = Model(texture)
    model.drum("glow", CENTER, MOLD_RADIUS + 0.06, MOLD[0], MOLD[1] - 0.6, embers, axis="y", omit=("up", "down"))
    return model


def tube_glass(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glass(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def tube_glow(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glow(model, f"glow_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def main():
    texture = Texture("block/hot_press/hot_press", size=256)
    models = {
        "body": body(texture), "ram": ram(texture), "mold": mold(texture), "mold_glow": mold_glow(texture),
        "tube_glass": tube_glass(texture), "tube_glow": tube_glow(texture),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"hot_press/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], models["ram"], models["mold"], scale=0.36, offset=(5.12, 5.16, 5.12))
    print(inventory.save("hot_press/inventory"))
    print(texture.save())
    item_model("hot_press", "hot_press/inventory")


if __name__ == "__main__":
    main()
