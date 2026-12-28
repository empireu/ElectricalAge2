"""Models of the catalytic reactor, 1 block wide and 3 tall: a cabinet with the inverter and a vessel with three beds.

Everything is modelled around the middle block, the game moves it 1 block up. The beds are white, the game gives them
their color. The front faces south.

python agent-tools/modelstudio/catalytic_reactor.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
FRAME = parts.FRAME
COPPER = parts.COPPER
SHELL_COLOR = (138, 62, 48)
SHELL = m.metal(SHELL_COLOR, grime=0.18, edges=False)
CABINET = m.metal(SHELL_COLOR, grime=0.16, rivets=5)
FLANGE_COLOR = (112, 116, 120)
FLANGE = m.metal(FLANGE_COLOR, grime=0.14, edges=False)
LAGGING_COLOR = (206, 200, 186)
LAGGING = m.metal(LAGGING_COLOR, grime=0.14, edges=False)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
DARK = m.metal((38, 36, 38), grime=0.2, edges=False)

TUBES = [("a", 4.2), ("b", 7.0)]
TUBE_BASE = (-13.2, 11.6)
TUBE_HEIGHT = 7.0
BED_BOTTOMS = (0.0, 8.6, 17.2)
BED_HEIGHT = 5.0

METER = [
    "kkkkkkk",
    "kwwwwwk",
    "kwbwbwk",
    "kwwwrwk",
    "kwwrwwk",
    "kkkkkkk",
]

METER_COLORS = {"k": (30, 32, 36), "w": (230, 226, 210), "b": (60, 60, 64), "r": (186, 44, 34)}


def ring_face(radius, color, rim):
    return m.radial(CENTER, "y", [(radius * 0.8, 0.8), (radius, 1.0)], color, rim=rim)


def pellets(surface):
    """Loose pellets in gray steps, because the game colors them."""
    noise = m.smooth_noise(surface, 2)
    shares = m.steps((noise - noise.min()) / max(np.ptp(noise), 1e-6), 0.2)
    colors = m.tint((255, 255, 255), 0.62 + 0.38 * shares)
    colors[surface.random.random(noise.shape) < 0.14] = (120, 120, 120)
    return colors


def body(texture):
    model = Model(texture)
    model.box("plinth", (0.6, -16, 0.6), (15.4, -14.6, 15.4), FRAME)
    model.box("cabinet", (1.6, -14.6, 1.6), (14.4, -4, 9.3), CABINET)
    model.box("panel", (8.8, -14.6, 9.3), (14.4, -4, 14.2), m.decal(CABINET, METER, METER_COLORS, ("south",), offset=(3, 4)))
    model.box("cheek", (1.6, -14.6, 9.3), (2.6, -4, 14.2), CABINET)
    model.box("shelf", (2.6, -14.6, 9.3), (8.8, -13.2, 14.0), parts.BAKELITE)
    model.box("rail", (2.6, -5.0, 13.2), (8.8, -4, 14.2), FRAME)

    for name, x in TUBES:
        parts.thyratron(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)
        model.box(f"lead_{name}", (x - 0.2, -5.5, 11.4), (x + 0.2, -4, 11.8), COPPER, share="lead")

    parts.power_terminals(model, floor=-16)
    parts.signal_socket(model, floor=-16)

    model.box("deck", (0.8, -4, 0.8), (15.2, -2.6, 15.2), FRAME)
    model.drum("shell", CENTER, 6.0, -2.0, 25.0, ring_face(6.0, SHELL_COLOR, SHELL), axis="y")

    for index, (low, high) in enumerate(((-2.6, -1.4), (6.3, 7.3), (14.9, 15.9), (24.0, 25.6))):
        model.drum(f"flange_{index}", CENTER, 6.7, low, high, ring_face(6.7, FLANGE_COLOR, FLANGE), axis="y")

    for name, x, z in (("a", 3.1, 3.1), ("b", 12.1, 3.1), ("c", 3.1, 12.1), ("d", 12.1, 12.1), ("e", 7.6, 1.6), ("f", 1.6, 7.6), ("g", 13.6, 7.6)):
        model.box(f"bolt_{name}", (x, 23.6, z), (x + 0.8, 26.2, z + 0.8), BOLT, share="bolt")

    model.drum("dome", CENTER, 5.0, 25.6, 27.6, ring_face(5.0, SHELL_COLOR, SHELL), axis="y")
    model.drum("dome_top", CENTER, 3.6, 27.6, 29.0, ring_face(3.6, SHELL_COLOR, SHELL), axis="y")
    parts.nozzle(model, "inlet", CENTER, "y", 29.0, 32, radius=2.4)

    # One window for each bed:
    for index, bottom in enumerate(BED_BOTTOMS):
        top = bottom + BED_HEIGHT
        model.box(f"frame_left_{index}", (4.4, bottom - 0.8, 13.0), (5.2, top + 0.8, 15.2), FLANGE, share="frame_side")
        model.box(f"frame_right_{index}", (10.8, bottom - 0.8, 13.0), (11.6, top + 0.8, 15.2), FLANGE, share="frame_side")
        model.box(f"frame_low_{index}", (5.2, bottom - 0.8, 13.0), (10.8, bottom, 15.2), FLANGE, share="frame_end")
        model.box(f"frame_high_{index}", (5.2, top, 13.0), (10.8, top + 0.8, 15.2), FLANGE, share="frame_end")
        model.box(f"recess_{index}", (5.2, bottom, 13.2), (10.8, top, 14.05), DARK, omit=("north", "up", "down", "west", "east"), share="recess")

    # The lagged pipe that brings the gas from the heat exchanger to the bottom:
    exchanger = (2.3, 0, 2.5)
    model.drum("exchanger", exchanger, 1.8, -2.6, 21.0, m.radial(exchanger, "y", [(1.8, 0.9)], LAGGING_COLOR, rim=LAGGING), axis="y", sides=8)

    for index, y in enumerate((0.6, 9.0, 17.6)):
        model.drum(f"exchanger_band_{index}", exchanger, 2.1, y, y + 0.9, m.radial(exchanger, "y", [(2.1, 0.9)], FLANGE_COLOR, rim=FLANGE), axis="y", sides=8)

    model.box("pipe_top", (1.7, 21.0, 1.9), (2.9, 26.8, 3.1), LAGGING)
    model.box("pipe_over", (2.9, 25.8, 1.9), (6.4, 26.8, 3.1), LAGGING)
    model.box("riser", (13.6, -2.6, 2.4), (15.0, 21.6, 3.8), LAGGING)
    model.box("riser_elbow", (12.2, 20.2, 2.4), (13.6, 21.6, 5.0), LAGGING)

    for name, axis, start, end, center in (
        ("west", "x", 0, 2.4, (0, 8, 8)), ("east", "x", 13.6, 16, (0, 8, 8)), ("north", "z", 0, 2.4, (8, 8, 0))
    ):
        parts.nozzle(model, f"nozzle_{name}", center, axis, start, end, radius=2.0)

    return model


def beds(texture):
    model = Model(texture)

    for index, bottom in enumerate(BED_BOTTOMS):
        model.box(f"bed_{index}", (5.2, bottom, 13.6), (10.8, bottom + BED_HEIGHT - 1.2, 14.4), pellets, omit=("north", "down", "west", "east"))

    return model


def glass(texture):
    model = Model(texture)

    for index, bottom in enumerate(BED_BOTTOMS):
        model.box(f"glass_{index}", (5.2, bottom, 14.8), (10.8, bottom + BED_HEIGHT, 14.95), m.glass, omit=("north", "up", "down", "west", "east"), share="glass")

    for name, x in TUBES:
        parts.thyratron_glass(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def tube_glow(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glow(model, f"glow_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def main():
    texture = Texture("block/catalytic_reactor/catalytic_reactor", size=256)
    models = {"body": body(texture), "beds": beds(texture), "glass": glass(texture), "tube_glow": tube_glow(texture)}
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"catalytic_reactor/{name}"))

    print(Model(texture).extend(models["body"], scale=0.36, offset=(5.12, 5.16, 5.12)).save("catalytic_reactor/inventory"))
    print(texture.save())
    item_model("catalytic_reactor", "catalytic_reactor/inventory")


if __name__ == "__main__":
    main()
