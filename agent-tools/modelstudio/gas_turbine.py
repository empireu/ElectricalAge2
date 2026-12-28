"""Models of the gas turbine, 1 block wide, 2 tall and 3 long.

The front block, with the shaft and the ports, is at z = 16 to 32. The game moves the model one block back.
Air enters at the far end. The rotor is drawn around the middle of the block, the game lifts it to the core.

python agent-tools/modelstudio/gas_turbine.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CORE = (8, 18, 0)
OUTPUT = (8, 8, 0)
FUEL = (8, 8, -8)

PAINT = (54, 80, 112)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
PAINTED = m.painted(PAINT, grime=0.16, rivets=8)
PAINTED_PLAIN = m.painted(PAINT, grime=0.16)
CASTING = m.metal(m.IRON, grime=0.18, rivets=7)
TITANIUM = (172, 176, 184)
CASING = m.metal(TITANIUM, grime=0.12, edges=False, settle=0.05)
BRASS_PIPE = m.metal(m.BRASS, edges=False, settle=0.0)
LAGGING = m.metal((196, 198, 200), grime=0.18, edges=False, rough=0.07)
STRAP = m.metal((120, 122, 126), grime=0.1, edges=False)
SHAFT_STEEL = m.brushed(m.STEEL, "z")

TEMPER_COLORS = np.array([(176, 172, 164), (188, 158, 96), (142, 98, 92), (92, 92, 128), (92, 84, 80)], dtype=float)
TEMPER_START = -3.5
TEMPER_LENGTH = 13.0


def tempered(surface):
    """Steel that has turned yellow, purple and blue, the closer it is to the exhaust."""
    grain = m.metal((160, 160, 160), grime=0.2, edges=False)(surface)
    noise = (m.smooth_noise(surface, 4) - 0.5) * 0.12
    place = np.clip((surface.position[..., 2] - TEMPER_START) / TEMPER_LENGTH + noise, 0.0, 0.999) * (len(TEMPER_COLORS) - 1)
    index = place.astype(int)
    blend = (place - index)[..., None]
    colors = TEMPER_COLORS[index] * (1.0 - blend) + TEMPER_COLORS[index + 1] * blend
    return colors * grain / 160.0


TACHOMETER = [
    "...kkkkk...",
    "..kwwwwwk..",
    ".kwwkwkwwk.",
    "kwkwwwwwrwk",
    "kwwwwwwwrwk",
    "kwkwwkrrwwk",
    "kwwwwwkwwwk",
    "kwwwwwwwwwk",
    ".kwwkkkwwk.",
    "..kwwwwwk..",
    "...kkkkk...",
]

GAUGE_COLORS = {"k": (30, 32, 36), "w": (232, 230, 218), "r": (184, 42, 34)}


def core_drum(model, name, radius, start, end, material=CASING, color=TITANIUM):
    model.drum(name, CORE, radius, start, end, m.radial(CORE, "z", [(radius, 1.0)], color, rim=material))


def core_flange(model, index, radius, z):
    material = m.metal(m.STEEL, grime=0.12, edges=False, rivets=2)
    model.drum(f"flange_{index}", CORE, radius, z - 0.4, z + 0.4, m.radial(CORE, "z", [(radius, 0.95)], m.STEEL, rim=material))


def body(texture):
    model = Model(texture)

    model.box("rail_left", (1.5, 0, -15.5), (3.5, 1.6, 31.5), FRAME, share="rail")
    model.box("rail_right", (12.5, 0, -15.5), (14.5, 1.6, 31.5), FRAME, share="rail")

    for index, z in enumerate((-14.5, 0.5, 14, 29)):
        model.box(f"tie_{index}", (3.5, 0.2, z), (12.5, 1.2, z + 2), FRAME, share="tie")

    # The gearbox takes the shaft from the core down to the output:
    model.box("gearbox", (3.8, 1.6, 19), (13.2, 23.4, 28.6), PAINTED)
    model.box("gearbox_cap", (4.6, 23.4, 20), (12.4, 24.6, 27.6), CASTING)
    model.box("gearbox_cover", (4.8, 13.4, 28.6), (12.2, 21.6, 29.2), m.decal(CASTING, TACHOMETER, GAUGE_COLORS, ("south",), offset=(2, 3)))
    model.box("warning", (5.5, 1.9, 28.6), (10.5, 4.1, 28.7), m.hazard(), omit=("north",))
    bearing = m.radial(OUTPUT, "z", [(1.5, 0.3), (2.4, 0.8), (2.7, 0.5), (3.3, 1.05)], m.PALE)
    model.drum("bearing", OUTPUT, 3.1, 28.6, 29.8, bearing, sides=8)
    model.drum("shaft_tunnel", CORE, 2.8, 15.8, 19, m.radial(CORE, "z", [(2.8, 1.0)], m.IRON, rim=CASTING), sides=8)

    model.box("terminal_box", (13.2, 2, 21.8), (15, 6.6, 26.2), m.metal(m.IRON, grime=0.12, rivets=5))
    model.box("terminal", (15, 2.6, 23.25), (16, 4.1, 24.75), m.metal(m.BLUE, edges=False, settle=0.0))
    model.box("terminal_cable", (15.2, 0, 23.6), (16, 2.6, 24.4), m.metal(m.RUBBER, edges=False, settle=0.0))

    # The exhaust, with a lagged duct that brings its heat to the port on the left:
    model.box("collector", (2, 10.8, 6.6), (14, 25, 15.8), tempered)
    model.box("collector_band", (1.7, 17.4, 6.4), (14.3, 18.6, 16), STRAP)
    model.box("stack", (3, 25, 7.4), (13, 30.4, 15), tempered)
    model.box("stack_floor", (4, 30.4, 8.4), (12, 30.5, 14), m.metal((30, 26, 26), edges=False))
    model.box("lip_left", (2.4, 30.4, 6.8), (4, 32, 15.6), CASTING, share="lip_side")
    model.box("lip_right", (12, 30.4, 6.8), (13.6, 32, 15.6), CASTING, share="lip_side")
    model.box("lip_far", (4, 30.4, 6.8), (12, 32, 8.4), CASTING, share="lip_end")
    model.box("lip_near", (4, 30.4, 14), (12, 32, 15.6), CASTING, share="lip_end")

    model.box("duct_riser", (0.6, 6, 9), (3.6, 13, 13.8), LAGGING)
    model.box("duct", (0.6, 1.8, 9), (3.6, 6, 26.2), LAGGING)

    for index, z in enumerate((15.4, 20.2)):
        model.box(f"duct_strap_{index}", (0.4, 1.7, z), (3.8, 6.2, z + 0.7), STRAP, share="duct_strap")

    parts.nozzle(model, "heat", (0, 3.9, 24), "x", 0, 0.6, radius=2.1)

    # The core, from the turbine to the compressor:
    core_drum(model, "turbine", 5.6, 4, 6.6, tempered)
    core_drum(model, "combustor", 6.5, -3.5, 4, tempered)
    core_drum(model, "compressor_high", 5.4, -6.4, -3.5)
    core_drum(model, "compressor_low", 6.1, -11, -6.4)
    model.ring("inlet_casing", CORE, 5.8, 6.7, -14.2, -11, m.radial(CORE, "z", [(6.7, 0.9)], TITANIUM, rim=CASING))
    lip = m.metal(m.STEEL, grime=0.08, edges=False, settle=0.0)
    model.ring("bell", CORE, 6.0, 7.5, -16, -14.2, m.radial(CORE, "z", [(6.5, 0.75), (7.1, 1.15), (7.5, 1.0)], m.STEEL, rim=lip))
    model.drum("inlet_floor", CORE, 5.8, -11.3, -11, m.radial(CORE, "z", [(5.8, 0.35)], m.DARK_IRON))

    for index, (radius, z) in enumerate(((6.9, 4), (6.9, -3.5), (6.4, -6.4), (7.0, -11))):
        core_flange(model, index, radius, z)

    # Fuel comes in from three sides, and a ring brings it to the injectors:
    model.box("fuel_pump", (5.4, 5.4, -10.6), (10.6, 11, -5.4), m.painted((150, 48, 36), grime=0.16, rivets=5))
    model.box("fuel_foot", (4.8, 1.6, -11), (11.2, 5.4, -5), CASTING)
    model.box("fuel_left", (2, 7, -9), (5.4, 9, -7), BRASS_PIPE, share="fuel_side")
    model.box("fuel_right", (10.6, 7, -9), (14, 9, -7), BRASS_PIPE, share="fuel_side")
    model.box("fuel_far", (7, 7, -14), (9, 9, -10.6), BRASS_PIPE)
    parts.nozzle(model, "fuel_flange_left", FUEL, "x", 0, 2)
    parts.nozzle(model, "fuel_flange_right", FUEL, "x", 14, 16)
    parts.nozzle(model, "fuel_flange_far", FUEL, "z", -16, -14)
    model.box("fuel_line", (12, 9, -8.4), (12.8, 14, -7.6), BRASS_PIPE)
    model.box("fuel_bend", (12, 13.2, -7.6), (12.8, 14, -1.4), BRASS_PIPE)
    model.ring("fuel_ring", CORE, 6.5, 7.2, -1.9, -1.2, m.radial(CORE, "z", [(7.2, 1.0)], m.BRASS, rim=BRASS_PIPE))

    # Windows into the flame, on both sides and on top:
    frame_metal = m.metal(m.STEEL, grime=0.08, edges=False, settle=0.0)
    left, top = (0, 18, 1.4), (8, 0, 1.4)
    model.ring("window_left", left, 0.9, 1.6, 1.0, 1.9, m.radial(left, "x", [(1.6, 1.0)], m.STEEL, rim=frame_metal), axis="x")
    model.ring("window_right", left, 0.9, 1.6, 14.1, 15.0, m.radial(left, "x", [(1.6, 1.0)], m.STEEL, rim=frame_metal), axis="x")
    model.ring("window_top", top, 0.9, 1.6, 24.1, 25.0, m.radial(top, "y", [(1.6, 1.0)], m.STEEL, rim=frame_metal), axis="y")

    # The oil unit below the combustor, and the feet of the core:
    model.box("oil_tank", (4, 1.6, -3), (12, 9.4, 6), PAINTED_PLAIN)
    model.box("oil_cooler", (3.7, 2.6, -2), (12.3, 8.2, 5), m.fins((88, 92, 98), 2))
    model.box("foot_hot", (5, 9.4, 0.4), (11, 12.4, 2.6), CASTING)
    model.box("foot_cold", (5, 11, -10), (11, 12.8, -8), CASTING)
    return model


def rotor(texture):
    """The first row of compressor blades with its nose cone."""
    model = Model(texture)
    center = (8, 8, 0)
    blade = m.brushed(TITANIUM, "z")

    for index, angle in enumerate((0, 22.5, 45, -22.5)):
        rotation = ("z", angle, center) if angle else None
        depth = 0.04 * index
        across = depth + 0.02
        model.box(f"blade_{index}", (7.55, 2.5, -13.4 + depth), (8.45, 13.5, -12 - depth), blade, rotate=rotation, share="blade")
        model.box(f"blade_across_{index}", (2.5, 7.55, -13.4 + across), (13.5, 8.45, -12 - across), blade, rotate=rotation, share="blade_across")

    for index, (radius, start, end) in enumerate(((1.9, -13.9, -11.6), (1.4, -14.6, -13.9), (0.8, -15.2, -14.6))):
        spiral = m.radial(center, "z", [(0.5, 1.2), (radius, 0.95)], m.DARK_IRON, spokes=1, spoke_color=m.PALE, spoke_range=(0.3, 1.8))
        model.drum(f"nose_{index}", center, radius, start, end, spiral, sides=8)

    return model


def shaft(texture):
    model = Model(texture)
    model.box("shaft", (6.6, 6.6, 29.8), (9.4, 9.4, 32), SHAFT_STEEL)
    return model


def flame(texture):
    """White, because the game colors it."""
    model = Model(texture)
    left, top = (0, 18, 1.4), (8, 0, 1.4)
    model.drum("flame_left", left, 0.95, 1.35, 1.6, parts.white, axis="x", sides=8)
    model.drum("flame_right", left, 0.95, 14.4, 14.65, parts.white, axis="x", sides=8)
    model.drum("flame_top", top, 0.95, 24.4, 24.65, parts.white, axis="y", sides=8)
    return model


def exhaust_glow(texture):
    model = Model(texture)
    model.box("glow", (4, 30.5, 8.4), (12, 30.7, 14), parts.white, omit=("down", "north", "south", "east", "west"))
    return model


def main():
    texture = Texture("block/gas_turbine/gas_turbine", size=512, density=2)
    models = {
        "body": body(texture),
        "rotor": rotor(texture),
        "shaft": shaft(texture),
        "flame": flame(texture),
        "exhaust_glow": exhaust_glow(texture),
    }

    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"gas_turbine/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], models["shaft"])
    inventory.extend(models["rotor"], offset=(0, 10, 0))

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.22] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.22] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.15] * 3},
        "gui": {"rotation": [25, 145, 0], "translation": [0, -1.5, 0], "scale": [0.38] * 3},
        "fixed": {"scale": [0.35] * 3},
    }

    print(inventory.save("gas_turbine/inventory", display))
    print(texture.save())
    item_model("gas_turbine", "gas_turbine/inventory")


if __name__ == "__main__":
    main()
