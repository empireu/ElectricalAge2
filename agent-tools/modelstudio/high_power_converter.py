"""Models of the high-power converter, 2 blocks wide. Its front is in the south.

Power goes in at the terminals on the left and comes out at the ones on the right.
The tubes and the lamp light up in the game, so their shading is painted.

python agent-tools/modelstudio/high_power_converter.py
"""

import materials as m
from grid_converter import BRASS, COPPER, DARK, FRAME, PALE_CERAMIC, dial, glowing, vapor
from studio import Model, Texture, item_model

CABINET = m.painted((86, 98, 116), chips=0.05, grime=0.12)
PANEL = m.painted((178, 170, 148), chips=0.05, grime=0.12)
HEAT_SINK = m.brushed((150, 154, 160), "z")
ANODE = m.metal((70, 72, 76), grime=0.08, settle=0.0)

TUBES = (12.4, 16.0, 19.6)
TUBE_Z = 9.4
TERMINALS = ((4.5, m.BLUE), (11.5, m.RED))
TERMINAL_Y = 8.0

ARROW = [
    "..............k..",
    "kkkkkkkkkkkkkkkk.",
    "kkkkkkkkkkkkkkkkk",
    "kkkkkkkkkkkkkkkk.",
    "..............k..",
]


def housing(model):
    """The base, the two cabinets and the bay between them."""
    model.box("base", (0.4, 0, 0.8), (31.6, 2, 15.2), FRAME)
    model.box("cabinet_left", (3.0, 2, 2.0), (9.6, 12, 14.0), CABINET)
    model.box("cabinet_right", (22.4, 2, 2.0), (29.0, 12, 14.0), CABINET)
    model.box("bay_back", (9.6, 2, 2.4), (22.4, 11, 4.0), DARK)
    model.box("bay_floor", (9.6, 2, 4.0), (22.4, 4.8, 13.6), CABINET)
    model.box("bay_roof", (9.6, 11, 2.0), (22.4, 12, 14.0), CABINET)
    model.box("direction", (11.4, 2.2, 13.6), (20.6, 4.7, 13.9), m.decal(PANEL, ARROW, {"k": (30, 32, 34)}, ("south",)))
    model.box("heat_sink", (3.6, 12, 2.6), (28.4, 12.8, 13.4), HEAT_SINK)

    for index in range(12):
        x = 4.0 + index * 2.09
        model.box(f"fin_{index}", (x, 12.8, 2.8), (x + 1.0, 15.8, 13.2), HEAT_SINK, share="fin")

    model.box("plate", (3.8, 4.0, 14.0), (8.8, 11.0, 14.4), PANEL)
    model.box("dial", (4.1, 6.2, 14.4), (8.5, 10.6, 14.7), dial(6.3, 8.4))
    model.box("nameplate", (4.6, 4.5, 14.4), (8.0, 5.5, 14.6), BRASS)

    model.box("panel", (23.2, 4.0, 14.0), (28.2, 11.0, 14.4), PANEL)
    model.box("lamp_ring", (24.5, 7.4, 14.4), (26.9, 9.8, 14.65), BRASS)

    for index, x in enumerate((23.9, 26.3)):
        model.box(f"knob_{index}", (x, 4.8, 14.4), (x + 1.2, 6.0, 15.0), DARK, share="knob")

    model.box("signal", (7, 0.02, 15.2), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))


def terminals(model):
    for side, face, collar, stud in (
        ("left", (2.4, 3.0), (0.9, 2.4), (0.0, 0.9)),
        ("right", (29.0, 29.6), (29.6, 31.1), (31.1, 32.0))
    ):
        model.box(f"board_{side}", (face[0], 4.4, 2.4), (face[1], 11.6, 13.6), m.metal((74, 44, 30), grime=0.14))

        for index, (z, color) in enumerate(TERMINALS):
            rings = m.radial((0, TERMINAL_Y, z), "x", [(0.8, 0.7), (1.7, 1.05)], (210, 202, 186), rim=PALE_CERAMIC)
            band = m.metal(color, settle=0.0)
            low, high = TERMINAL_Y - 0.8, TERMINAL_Y + 0.8

            model.drum(f"insulator_{side}_{index}", (0, TERMINAL_Y, z), 1.7, *collar, rings, axis="x", sides=8)
            model.box(f"stud_{side}_{index}", (stud[0], low, z - 0.8), (stud[1], high, z + 0.8), COPPER)
            model.box(f"band_{side}_{index}", (collar[0] + 0.4, 10.0, z - 1.4), (collar[1] - 0.4, 10.8, z + 1.4), band)


def tube_electrodes(model):
    for index, x in enumerate(TUBES):
        center = (x, 0, TUBE_Z)
        model.drum(f"socket_{index}", center, 1.7, 4.8, 5.6, PALE_CERAMIC, axis="y", sides=8)
        model.drum(f"grid_{index}", center, 1.3, 7.5, 7.9, m.fins(m.PALE, 2, horizontal=False), axis="y", sides=8)
        model.drum(f"anode_{index}", center, 1.1, 9.9, 11.0, ANODE, axis="y", sides=8)


def body(texture):
    model = Model(texture)
    housing(model)
    terminals(model)
    tube_electrodes(model)
    return model


def glow(texture):
    model = Model(texture)

    for index, x in enumerate(TUBES):
        center = (x, 0, TUBE_Z)
        model.drum(f"vapor_low_{index}", center, 1.4, 5.6, 7.5, vapor, axis="y", sides=8)
        model.drum(f"vapor_high_{index}", center, 1.2, 7.9, 9.9, vapor, axis="y", sides=8)

    model.box("lamp", (24.8, 7.7, 14.65), (26.6, 9.5, 14.95), glowing((92, 214, 96), (152, 255, 156)))
    return model


def window(material, name):
    def build(texture):
        model = Model(texture)
        model.box(name, (9.6, 4.8, 13.2), (22.4, 11, 13.6), material)
        return model

    return build


def main():
    texture = Texture("block/high_power_converter/high_power_converter", size=256, density=2)
    parts = {
        "body": body(texture),
        "glow": glow(texture),
        "glass": window(m.glass, "window")(texture)
    }
    outline = window(m.glass_outline, "window_outline")(texture)
    texture.reserve(*parts.values(), outline)

    for name, model in parts.items():
        print(model.save(f"high_power_converter/{name}"))

    inventory = Model(texture)
    inventory.extend(parts["body"], parts["glow"], outline)
    print(inventory.save("high_power_converter/inventory"))
    print(texture.save())
    item_model("high_power_converter", "high_power_converter/inventory")


if __name__ == "__main__":
    main()
