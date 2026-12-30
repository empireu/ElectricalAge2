"""Models of the hydrogen and the methanol fuel cell and of the pressure electrolyzer, each one block large.

The front is in the south. Plus is on the left and minus on the right. The game turns the fan of the fuel cells.

python agent-tools/modelstudio/hydrogen.py
"""

import math

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 8, 8)
FAN_AXIS = (8, 7.4, 0)
VESSEL_AXIS = (0, 8.6, 8)

FRAME = parts.FRAME
STEEL = m.metal((142, 146, 152), grime=0.14, rivets=5)
ROD = m.metal(m.PALE, grime=0.1, edges=False, settle=0.0)
GRAPHITE = m.metal((38, 39, 43), grime=0.12, rough=0.05, settle=0.0)
TITANIUM = m.metal((158, 154, 148), grime=0.1, edges=False, settle=0.0)
FAN = m.metal((66, 68, 74), grime=0.08, edges=False, settle=0.0)
FLANGE_COLOR = (128, 132, 138)
FLANGE = m.metal(FLANGE_COLOR, grime=0.14, edges=False, settle=0.0)
MEMBRANE = m.metal((222, 178, 96), grime=0.05, edges=False, settle=0.0)

HYDROGEN_COLOR = (178, 60, 52)
METHANOL_COLOR = (62, 132, 84)
OXYGEN_COLOR = (108, 168, 206)
WATER_COLOR = (52, 92, 168)

CELLS = 8
CELL_START, CELL_WIDTH = 3.8, 1.05

METER = [
    "kkkkkkkk",
    "kwwwwwwk",
    "kwbwbwbk",
    "kwwwwrwk",
    "kwwwrwwk",
    "kwwrwwwk",
    "kkkkkkkk",
]

METER_COLORS = {"k": (30, 32, 36), "w": (230, 226, 210), "b": (60, 60, 64), "r": (186, 44, 34)}


def heat_terminal(model):
    model.box("heat_terminal", (6.8, 0.02, 15), (9.2, 1.8, 16), parts.COPPER)


def fuel_cell(texture, color):
    accent = m.painted(color, chips=0.03, grime=0.1)
    membrane = m.metal(tuple(min(255, int(c * 0.6 + 100)) for c in color), grime=0.05, edges=False, settle=0.0)

    model = Model(texture)
    model.box("base", (0.6, 0, 0.8), (15.4, 1.4, 15.2), FRAME)
    parts.power_terminals(model)
    heat_terminal(model)

    for name, low, high in (("left", 2.0, 3.3), ("right", 12.7, 14.0)):
        model.box(f"end_{name}", (low, 1.4, 3.0), (high, 13.2, 13.0), STEEL)

    model.box("collector_left", (3.3, 1.8, 3.6), (3.8, 13.6, 12.4), parts.COPPER, share="collector")
    model.box("collector_right", (12.2, 1.8, 3.6), (12.7, 13.6, 12.4), parts.COPPER, share="collector")

    for index in range(CELLS):
        x = CELL_START + index * CELL_WIDTH
        model.box(f"plate_{index}", (x, 2.2, 4.0), (x + 0.75, 12.6, 12.0), GRAPHITE, share="plate")
        model.box(f"membrane_{index}", (x + 0.75, 2.0, 3.8), (x + CELL_WIDTH, 12.8, 12.2), membrane, share="membrane")

    for index, (y, z) in enumerate(((2.6, 3.2), (2.6, 12.3), (11.6, 3.2), (11.6, 12.3))):
        model.box(f"rod_{index}", (1.5, y, z), (14.5, y + 0.6, z + 0.5), ROD, share="rod")

    model.box("manifold", (4.4, 12.8, 5.8), (11.6, 14.0, 10.2), accent)
    parts.nozzle(model, "fuel_inlet", CENTER, "y", 14.0, 16.0, radius=2.4, band=color, omit=("down",))

    model.box("water_box", (4.4, 4.6, 2.2), (11.6, 11.4, 3.8), accent)
    parts.nozzle(model, "water_outlet", CENTER, "z", 0.0, 2.2, radius=2.4, band=WATER_COLOR, omit=("south",))

    model.ring("fan_ring", FAN_AXIS, 4.3, 5.1, 12.4, 14.6, accent)
    model.box("grille_vertical", (7.75, 3.0, 14.25), (8.25, 11.8, 14.5), ROD)
    model.box("grille_horizontal", (3.6, 7.15, 14.3), (12.4, 7.65, 14.55), ROD)
    return model


def fuel_cell_fan(texture):
    model = Model(texture)
    model.drum("hub", FAN_AXIS, 1.2, 12.9, 14.1, FAN, sides=8)

    for index, (x, y) in enumerate(((1, 0), (0, 1), (-1, 0), (0, -1))):
        middle = FAN_AXIS[0] + 2.5 * x, FAN_AXIS[1] + 2.5 * y
        half = (1.5, 0.9) if x else (0.9, 1.5)
        low = (middle[0] - half[0], middle[1] - half[1], 13.3)
        model.box(f"blade_{index}", low, (middle[0] + half[0], middle[1] + half[1], 13.7), FAN)

    return model


def electrolyzer(texture):
    model = Model(texture)
    model.box("base", (0.6, 0.4, 0.8), (15.4, 1.6, 15.2), FRAME)
    parts.power_terminals(model)
    parts.signal_socket(model)

    face = m.radial(VESSEL_AXIS, "x", [(1.6, 0.6), (2.2, 1.1), (4.6, 0.96), (5.0, 0.7), (6.4, 1.04)], FLANGE_COLOR, rim=FLANGE)

    for name, low, high in (("left", 2.2, 4.4), ("right", 11.6, 13.8)):
        model.drum(f"flange_{name}", VESSEL_AXIS, 6.3, low, high, face, axis="x", sides=16)
        model.box(f"foot_{name}", (low + 0.4, 1.6, 4.4), (high - 0.4, 3.4, 11.6), FRAME, share="foot")

    x = 4.4

    for index in range(6):
        model.drum(f"plate_{index}", VESSEL_AXIS, 5.0, x, x + 0.8, TITANIUM, axis="x", sides=16, omit=("west", "east"))
        model.drum(f"membrane_{index}", VESSEL_AXIS, 5.3, x + 0.8, x + 1.2, MEMBRANE, axis="x", sides=16)
        x += 1.2

    for index in range(8):
        angle = 2.0 * math.pi * (index + 0.5) / 8
        y, z = VESSEL_AXIS[1] + 5.7 * math.sin(angle), VESSEL_AXIS[2] + 5.7 * math.cos(angle)
        model.box(f"bolt_{index}", (1.6, y - 0.35, z - 0.35), (14.4, y + 0.35, z + 0.35), ROD, share="bolt")

    model.drum("hydrogen_pipe", CENTER, 1.3, 1.4, 3.4, FLANGE, sides=8)
    parts.nozzle(model, "hydrogen_outlet", CENTER, "z", 0.0, 1.4, radius=2.6, band=HYDROGEN_COLOR)
    model.drum("oxygen_pipe", CENTER, 1.2, 13.4, 14.8, FLANGE, axis="y", sides=8)
    parts.nozzle(model, "oxygen_outlet", CENTER, "y", 14.8, 16.0, radius=2.4, band=OXYGEN_COLOR)
    model.drum("water_pipe", CENTER, 1.3, 12.45, 14.6, FLANGE, sides=8)
    parts.nozzle(model, "water_inlet", CENTER, "z", 14.6, 16.0, radius=2.4, band=WATER_COLOR)
    parts.nozzle(model, "water_inlet_below", CENTER, "y", 0.0, 0.4, radius=2.4, band=WATER_COLOR, omit=("up",))

    meter = m.decal(FRAME, METER, METER_COLORS, ("south",))
    model.box("meter_post", (12.4, 1.6, 13.2), (13.4, 10.2, 14.0), FRAME)
    model.box("meter", (10.8, 10.2, 13.0), (15.0, 14.0, 14.2), meter)
    return model


def main():
    for name, color in (("hydrogen_fuel_cell", HYDROGEN_COLOR), ("methanol_fuel_cell", METHANOL_COLOR)):
        texture = Texture(f"block/{name}/{name}", size=256, density=2)
        models = {"body": fuel_cell(texture, color), "fan": fuel_cell_fan(texture)}
        texture.reserve(*models.values())

        for part, model in models.items():
            print(model.save(f"{name}/{part}"))

        print(Model(texture).extend(*models.values()).save(f"{name}/inventory"))
        print(texture.save())
        item_model(name, f"{name}/inventory")

    name = "pressure_electrolyzer"
    texture = Texture(f"block/{name}/{name}", size=256, density=2)
    body = electrolyzer(texture)
    texture.reserve(body)
    print(body.save(f"{name}/body"))
    print(texture.save())
    item_model(name, f"{name}/body")


if __name__ == "__main__":
    main()
