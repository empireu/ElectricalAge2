"""Models of the grid converter, 2 blocks wide, 2 deep and 3 tall. Its front is in the south.

The low voltage terminals are on the left and the high voltage terminals on the insulators at the back.
The lamps, the filaments and the vapor in the thyratrons light up in the game, so their shading is painted.
Coordinates here start at the ground. Models may only span from -16 to 32, so all of them are saved LIFT lower,
and the game moves them back up.

python agent-tools/modelstudio/grid_converter.py
"""

import numpy as np

import materials as m
from studio import LoweredModel, Texture, item_model

LIFT = 16

CONCRETE = m.metal((128, 126, 122), grime=0.1, rough=0.07)
FRAME = m.metal(m.DARK_IRON, grime=0.18)
DARK = m.metal((24, 26, 28), grime=0.05, edges=False, settle=0.0)
CABINET = m.painted((74, 92, 88), chips=0.05, grime=0.12)
PANEL = m.painted((178, 170, 148), chips=0.05, grime=0.12)
TANK = m.painted((92, 104, 108), chips=0.05, grime=0.14)
COOLING = m.fins((84, 96, 100), 3, horizontal=False, gap=0.5)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BRASS = m.metal(m.BRASS, grime=0.1, settle=0.0)
CERAMIC = m.metal((126, 62, 44), grime=0.05, settle=0.04)
PALE_CERAMIC = m.metal((214, 206, 190), grime=0.1, settle=0.0)
ANODE = m.metal((70, 72, 76), grime=0.08, settle=0.0)
POLISHED = m.brushed(m.PALE, "x")

TUBES = (5.6, 16.0, 26.4)
TUBE_Z = 8.0
BUSHINGS = ((8.0, m.BLUE), (24.0, m.RED))
BUSHING_Z = -8.0
LOW_TERMINALS = ((4.5, m.BLUE), (11.5, m.RED))
DIALS = (4.6, 10.2)
LAMPS = {"step_up_lamp": (15.2, (250, 178, 56)), "step_down_lamp": (18.6, (92, 214, 96))}

ARROWS = [
    "..k......k..",
    ".kkk.....k..",
    "kkkkk....k..",
    "..k....kkkkk",
    "..k.....kkk.",
    "..k......k..",
]

WARNING = [
    ".......kk.......",
    "......kyyk......",
    ".....kyyyyk.....",
    ".....kyykyk.....",
    "....kyykyyyk....",
    "...kyykkyyyyk...",
    "...kyyykkkyyk...",
    "..kyyyyykyyyyk..",
    ".kyyyyykyyyyyyk.",
    ".kyyyyykyyyyyyk.",
    "kkkkkkkkkkkkkkkk",
]


def glowing(color, bright):
    """A bright core between darker edges."""

    def paint(surface):
        distance = surface.edge_distance()
        colors = m.tint(color, m.steps(np.where(distance == 0, 0.74, 1.0) + m.grain(surface, 0.05), 0.08))
        colors[distance >= 2] = bright
        return colors

    return paint


def vapor(surface):
    """Glowing mercury vapor, brightest near the cathode at the bottom."""
    height = surface.row / max(1, surface.height - 1)
    brightness = 0.55 + 0.5 * height + 0.12 * m.smooth_noise(surface, 5) + m.grain(surface, 0.03)
    colors = m.tint((138, 118, 255), m.steps(brightness, 0.06))
    colors[..., 0] += 60.0 * height ** 3
    colors[..., 1] += 70.0 * height ** 3
    return colors


def dial(center_x, center_y):
    """An instrument with a white face and a needle."""

    def paint(surface):
        dx = surface.position[..., 0] - center_x
        dy = surface.position[..., 1] - center_y
        distance = np.hypot(dx, dy)
        colors = m.tint((232, 228, 214), 1.0 + m.grain(surface, 0.03))
        colors[distance > 1.9] = (52, 52, 54)
        ticks = (distance > 1.4) & (distance < 1.9) & (dy > -0.4) & (surface.column % 2 == 0)
        colors[ticks] = (90, 88, 82)
        needle = (np.abs(dx - dy * 0.55) < 0.25) & (dy > -0.3) & (distance < 1.6)
        colors[needle] = (168, 36, 28)
        return colors

    return paint


def cabinet(model):
    """The low voltage part in the lowest block."""
    model.box("plinth", (0.2, 0, -15.8), (31.8, 2, 15.8), CONCRETE)
    model.box("cabinet", (2.4, 2, -15), (31, 14.4, 14.6), CABINET)
    model.box("deck", (0.6, 14.4, -15.6), (31.4, 16, 15.4), FRAME)

    for index, x in enumerate((2.0, 30.0)):
        model.box(f"corner_{index}", (x, 2, 13.8), (x + 1.4, 14.4, 15.2), FRAME, share="corner")

    model.box("panel", (4.0, 3.6, 14.6), (22.0, 13.2, 15.2), m.decal(PANEL, ARROWS, {"k": (30, 32, 34)}, ("south",), (22, 3)))
    model.box("panel_rail", (3.8, 13.2, 14.6), (22.2, 13.8, 15.5), FRAME)

    for index, x in enumerate(DIALS):
        model.box(f"dial_{index}", (x - 2.2, 7.4, 15.2), (x + 2.2, 11.8, 15.5), dial(x, 9.6 - LIFT))

    for name, (x, _) in LAMPS.items():
        model.box(f"{name}_ring", (x - 0.3, 5.0, 15.2), (x + 2.1, 7.4, 15.45), BRASS, share="lamp_ring")

    model.box("knob_plate", (4.0 + 1.0, 4.4, 15.2), (4.0 + 9.4, 6.6, 15.4), DARK)

    for index, x in enumerate((6.0, 9.0, 12.0)):
        model.box(f"knob_{index}", (x - 0.6, 4.9, 15.4), (x + 0.6, 6.1, 16.0), BRASS, share="knob")

    legend = {"k": (32, 32, 34), "y": m.YELLOW}
    model.box("warning", (23.2, 5.4, 14.6), (29.4, 11.6, 14.9), m.decal(CABINET, WARNING, legend, ("south",)))

    for index, z in enumerate((-13.4, -5.6)):
        model.box(f"grille_{index}", (31, 4, z), (31.3, 12.4, z + 6.4), m.fins(m.DARK_IRON, 3), omit=("west",), share="grille")

    # The low voltage terminals on the left:
    model.box("terminal_board", (1.4, 5.4, 1.4), (2.4, 13.0, 14.6), m.metal((74, 44, 30), grime=0.14))

    for index, (z, color) in enumerate(LOW_TERMINALS):
        rings = m.radial((0, 9.4 - LIFT, z), "x", [(0.8, 0.7), (1.7, 1.05)], (210, 202, 186), rim=PALE_CERAMIC)
        model.drum(f"low_insulator_{index}", (0, 9.4, z), 1.7, 0.9, 1.4, rings, axis="x", sides=8)
        model.box(f"low_stud_{index}", (0, 8.6, z - 0.8), (0.9, 10.2, z + 0.8), COPPER, share="low_stud")
        model.box(f"low_collar_{index}", (0.4, 11.4, z - 1.4), (1.4, 12.4, z + 1.4), m.metal(color, settle=0.0))

    model.box("signal", (7, 0.02, 15.2), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))


def thyratrons(model):
    """The sockets, electrodes and caps of the three tubes."""
    model.box("tube_bench", (1.6, 16, 3.0), (30.4, 18, 13.0), m.metal(m.IRON, grime=0.18, rivets=9))

    for index, x in enumerate(TUBES):
        center = (x, 0, TUBE_Z)
        model.drum(f"socket_{index}", center, 4.2, 18, 19.4, PALE_CERAMIC, axis="y", sides=8)
        model.drum(f"base_{index}", center, 3.6, 19.4, 20.6, BRASS, axis="y", sides=8)
        model.drum(f"cathode_{index}", center, 1.8, 20.6, 21.6, ANODE, axis="y", sides=8)
        model.drum(f"grid_{index}", center, 2.5, 26.4, 27.2, m.fins(m.PALE, 2, horizontal=False), axis="y", sides=8)
        model.drum(f"anode_{index}", center, 2.1, 31.4, 33.6, ANODE, axis="y", sides=8)
        model.drum(f"cap_{index}", center, 1.7, 36.2, 37.4, BRASS, axis="y", sides=8)
        model.box(f"cap_lead_{index}", (x - 0.4, 37.4, TUBE_Z - 0.4), (x + 0.4, 39.4, TUBE_Z + 0.4), COPPER, share="cap_lead")

    # The anodes lead to the positive insulator. The negative one is connected to the lid of the tank:
    model.box("anode_bar", (4.4, 39.4, TUBE_Z - 0.6), (27.6, 40.4, TUBE_Z + 0.6), COPPER)
    model.box("anode_link", (23.5, 39.4, -6.0), (24.5, 40.4, TUBE_Z - 0.6), COPPER)
    model.box("negative_link", (3.6, 33.4, -8.5), (4.4, 40.4, -7.5), COPPER)
    model.box("negative_bend", (4.4, 39.6, -8.5), (6.2, 40.4, -7.5), COPPER)

    # The guard rail in front of the tubes:
    for index, x in enumerate((1.0, 15.5, 30.0)):
        model.box(f"rail_post_{index}", (x, 16, 14.0), (x + 1.0, 24, 15.0), m.painted(m.YELLOW, chips=0.05), share="rail_post")

    for index, y in enumerate((19.4, 23.0)):
        model.box(f"rail_{index}", (1.2, y, 14.2), (30.8, y + 0.8, 14.8), m.painted(m.YELLOW, chips=0.05), share="rail")


def transformer(model):
    """The oil tank at the back with the high voltage insulators."""
    model.box("tank", (3.0, 16, -14.0), (29.0, 32, -2.0), TANK)
    model.box("tank_lid", (2.2, 32, -14.8), (29.8, 33.4, -1.2), m.metal((82, 92, 96), grime=0.12, rivets=8))

    for index in range(8):
        x = 4.2 + index * 3.1
        model.box(f"fin_back_{index}", (x, 17.4, -15.8), (x + 1.6, 30.6, -14.0), COOLING, share="fin_back")

    for name, low, high in (("left", 1.2, 3.0), ("right", 29.0, 30.8)):
        for index in range(4):
            z = -12.8 + index * 2.8
            model.box(f"fin_{name}_{index}", (low, 17.4, z), (high, 30.6, z + 1.4), COOLING, share="fin_side")

    # The expansion vessel for the oil, between the insulators:
    ends = m.radial((0, 37.4 - LIFT, -11.2), "x", [(1.6, 0.8), (2.4, 1.05)], (92, 104, 108), rim=TANK)
    model.drum("vessel", (0, 37.4, -11.2), 2.4, 12.2, 19.8, ends, axis="x", sides=8)
    model.box("vessel_foot", (15.0, 33.4, -12.0), (17.0, 35.2, -10.4), FRAME)

    for index, (x, color) in enumerate(BUSHINGS):
        center = (x, 0, BUSHING_Z)
        model.drum(f"flange_{index}", center, 3.4, 33.4, 34.4, FRAME, axis="y", sides=8)

        for disc in range(5):
            low = 34.4 + disc * 1.9
            radius = 3.2 - disc * 0.2
            model.drum(f"disc_{index}_{disc}", center, radius, low, low + 0.8, CERAMIC, axis="y", sides=8)
            model.drum(f"core_{index}_{disc}", center, radius - 0.9, low + 0.8, low + 1.9, CERAMIC, axis="y", sides=8)

        model.drum(f"band_{index}", center, 2.0, 43.9, 44.6, m.metal(color, settle=0.0), axis="y", sides=8)
        model.drum(f"corona_{index}", center, 2.6, 44.6, 45.6, POLISHED, axis="y", sides=8)
        model.box(f"high_stud_{index}", (x - 0.8, 45.6, BUSHING_Z - 0.8), (x + 0.8, 47.6, BUSHING_Z + 0.8), COPPER, share="high_stud")


def body(texture):
    model = LoweredModel(texture, LIFT)
    cabinet(model)
    thyratrons(model)
    transformer(model)
    return model


def tubes(material, name):
    def build(texture):
        model = LoweredModel(texture, LIFT)

        for index, x in enumerate(TUBES):
            for part, half, low, high in (("bulb", 3.2, 20.6, 34.0), ("neck", 1.9, 34.0, 36.2)):
                model.box(
                    f"{name}_{part}_{index}", (x - half, low, TUBE_Z - half), (x + half, high, TUBE_Z + half),
                    material, share=f"{name}_{part}"
                )

        return model

    return build


def glow(texture):
    """The vapor between the cathode and the anode."""
    model = LoweredModel(texture, LIFT)

    for index, x in enumerate(TUBES):
        model.drum(f"vapor_low_{index}", (x, 0, TUBE_Z), 2.7, 21.8, 26.2, vapor, axis="y", sides=8)
        model.drum(f"vapor_high_{index}", (x, 0, TUBE_Z), 2.3, 27.4, 31.2, vapor, axis="y", sides=8)

    return model


def lamp(name):
    x, color = LAMPS[name]

    def build(texture):
        model = LoweredModel(texture, LIFT)
        bright = tuple(min(255, value + 60) for value in color)
        model.box(name, (x, 5.3, 15.45), (x + 1.8, 7.1, 15.75), glowing(color, bright))
        return model

    return build


def main():
    texture = Texture("block/grid_converter/grid_converter", size=512, density=2)
    parts = {"glow": glow(texture)}
    parts.update({name: lamp(name)(texture) for name in LAMPS})
    parts.update({"body": body(texture), "glass": tubes(m.glass, "tube")(texture)})
    outline = tubes(m.glass_outline, "tube_outline")(texture)
    texture.reserve(*parts.values(), outline)

    for name, model in parts.items():
        print(model.save(f"grid_converter/{name}"))

    inventory = LoweredModel(texture, 0)
    inventory.extend(parts["body"], parts["glow"], outline, parts["step_up_lamp"], parts["step_down_lamp"])
    print(inventory.save("grid_converter/inventory"))
    print(texture.save())
    item_model("grid_converter", "grid_converter/inventory")


if __name__ == "__main__":
    main()
