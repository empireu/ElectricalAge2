"""Model of the controlled atmosphere furnace: a quartz tube across a cabinet, which glows with the temperature.

The front faces south. Gas flows from the flow meters on the left end through the tube to the burner on the right end.

python agent-tools/modelstudio/controlled_atmosphere_furnace.py
"""

import materials as m
from studio import Model, Texture, item_model

TUBE_AXIS = (8, 9.4, 8.2)
CABINET = (206, 208, 200)
SHELL_COLOR = (74, 88, 96)

FRAME = m.metal(m.DARK_IRON, grime=0.2)
PANEL = m.metal(CABINET, grime=0.08, settle=0.05)
SHELL = m.metal(SHELL_COLOR, grime=0.14, settle=0.05)
BRICK = m.metal((222, 214, 196), grime=0.12, rough=0.05, edges=False, settle=0.0)
FLANGE = m.metal(m.STEEL, grime=0.1, edges=False, settle=0.0)
PIPE = m.metal(m.STEEL, grime=0.08, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
CONTACT = m.metal(m.COPPER, grime=0.2, edges=False)
DARK = m.metal((30, 34, 38), grime=0.05, edges=False, settle=0.0)
SCALE = m.metal((232, 234, 228), grime=0.02, edges=False, settle=0.0)
WAFER = m.metal((96, 104, 128), grime=0.04, rough=0.02, edges=False, settle=0.0)
QUARTZ = m.metal((206, 216, 218), grime=0.02, rough=0.02, edges=False, settle=0.0)
HOT = m.metal((255, 255, 255), grime=0.05, rough=0.04, edges=False, settle=0.0)

SCREEN = [
    "kkkkkkkkkk",
    "k..o..oo.k",
    "k.oo.o..ok",
    "k..o.o..ok",
    "k..o..oo.k",
    "kkkkkkkkkk",
]

SCREEN_COLORS = {"k": (24, 26, 28), ".": (44, 20, 12), "o": (255, 134, 40)}


def body(texture):
    model = Model(texture)
    model.box("plinth", (1, 0, 1.4), (15, 1, 14.8), FRAME)
    screen = m.decal(PANEL, SCREEN, SCREEN_COLORS, ("south",), offset=(3, 2))
    model.box("cabinet", (1.4, 1, 1.8), (14.6, 5.4, 14.4), m.by_face(PANEL, south=screen))
    model.box("vents", (9.6, 1.8, 14.4), (13.6, 4.6, 14.6), m.fins(m.DARK_IRON, 2), omit=("north",))

    for index, x in enumerate((7.7, 8.7)):
        model.box(f"button_{index}", (x, 2, 14.4), (x + 0.6, 2.6, 14.7), m.metal((m.GREEN, m.RED)[index], edges=False, settle=0.0),
                  omit=("north",))

    model.box("shell_bottom", (2.8, 5.4, 3.2), (13.2, 6.4, 13.4), SHELL)
    model.box("shell_back", (2.8, 6.4, 3.2), (13.2, 12.4, 5.2), SHELL)
    model.box("shell_top", (2.8, 12.4, 3.2), (13.2, 13.4, 13.4), SHELL)
    model.box("lining_back", (3.6, 6.4, 5.2), (12.4, 12.4, 5.6), BRICK, omit=("north",))
    model.box("lining_bottom", (3.6, 6.4, 5.6), (12.4, 6.8, 13), BRICK, omit=("down",))
    model.box("lining_top", (3.6, 12, 5.6), (12.4, 12.4, 13), BRICK, omit=("up",))

    for name, x in (("left", 2.8), ("right", 12.4)):
        model.box(f"shell_{name}_low", (x, 6.4, 5.2), (x + 0.8, 7, 13.4), SHELL, share="shell_side")
        model.box(f"shell_{name}_high", (x, 11.8, 5.2), (x + 0.8, 12.4, 13.4), SHELL, share="shell_side")
        model.box(f"shell_{name}_back", (x, 7, 5.2), (x + 0.8, 11.8, 5.8), SHELL, share="shell_edge")
        model.box(f"shell_{name}_front", (x, 7, 10.8), (x + 0.8, 11.8, 13.4), SHELL, share="shell_front")

    end = m.radial(TUBE_AXIS, "x", [(1.0, 0.7), (2.4, 1.0), (2.8, 0.8)], m.STEEL, rim=FLANGE)
    model.drum("flange_left", TUBE_AXIS, 2.7, 1.4, 2.4, end, axis="x", sides=8)
    model.drum("flange_right", TUBE_AXIS, 2.7, 13.6, 14.6, end, axis="x", sides=8)
    model.drum("neck_left", TUBE_AXIS, 2.1, 2.3, 3.0, end, axis="x", sides=8)
    model.drum("neck_right", TUBE_AXIS, 2.1, 13.0, 13.7, end, axis="x", sides=8)

    model.box("inlet", (0.8, 9, 7.8), (1.5, 9.8, 8.6), PIPE)
    model.box("inlet_drop", (0.8, 6.2, 7.8), (1.4, 9, 8.6), PIPE)
    model.box("manifold", (0.7, 5.6, 7.6), (1.5, 6.2, 14.4), BRASS)
    model.box("outlet", (14.5, 9, 7.8), (15.2, 9.8, 8.6), PIPE)
    model.box("stack", (14.6, 9.8, 7.8), (15.2, 14.6, 8.6), PIPE)
    model.box("burner", (14.4, 14.6, 7.6), (15.4, 15.4, 8.8), BRASS)

    for index, z in enumerate((9.8, 12.2)):
        model.box(f"meter_back_{index}", (0.9, 6.2, z), (1.3, 11.4, z + 1.6), DARK, share="meter_back")
        model.box(f"meter_scale_{index}", (0.7, 6.8, z + 0.3), (0.9, 10.8, z + 1.3), SCALE, omit=("east",), share="meter_scale")
        model.box(f"meter_low_{index}", (0.4, 6.2, z + 0.1), (0.9, 6.8, z + 1.5), BRASS, omit=("east",), share="meter_end")
        model.box(f"meter_high_{index}", (0.4, 10.8, z + 0.1), (0.9, 11.4, z + 1.5), BRASS, omit=("east",), share="meter_end")

    for name, x in (("left", 0), ("right", 14.6)):
        model.box(f"contact_{name}", (x, 0, 7), (x + 1.4, 1.6, 9), CONTACT, omit=("down",), share="contact")

    model.box("signal_terminal", (7, 0, 0), (9, 1.6, 1), m.metal(m.ORANGE, edges=False, settle=0.0))
    model.box("signal_conduit", (7.4, 0.4, 0.9), (8.6, 1.2, 1.9), FRAME)
    return model


def tube(texture):
    """The hot part, the game tints it with the color of its temperature."""
    model = Model(texture)
    glow = m.radial(TUBE_AXIS, "x", [(2.4, 1.0)], (255, 255, 255), grime=0.0, rim=HOT)

    for index in range(9):
        x = 3.75 + index * 0.95
        model.drum(f"coil_{index}", TUBE_AXIS, 2.2, x, x + 0.4, glow, axis="x", sides=8)

    model.drum("quartz", TUBE_AXIS, 1.9, 3, 13, m.radial(TUBE_AXIS, "x", [(2.4, 0.8)], (232, 232, 232), rim=QUARTZ), axis="x", sides=8)
    return model


def charge(texture):
    """The wafers stand upright in a boat in front of the tube, where they can be seen."""
    model = Model(texture)
    model.box("boat", (4.6, 6.8, 11), (11.4, 7.3, 12.5), QUARTZ)

    for index in range(9):
        x = 4.95 + index * 0.73
        model.box(f"wafer_{index}", (x, 7.1, 10.9), (x + 0.26, 8.7, 12.6), WAFER, share="wafer")

    return model


def ball(texture):
    model = Model(texture)
    model.box("float", (0.35, 6.9, 10.2), (0.7, 7.5, 11), m.metal(m.RED, edges=False, settle=0.0))
    return model


def main():
    texture = Texture("block/controlled_atmosphere_furnace/controlled_atmosphere_furnace", size=256)
    parts = {"body": body(texture), "tube": tube(texture), "charge": charge(texture), "float": ball(texture)}

    for name, model in parts.items():
        print(model.save(f"controlled_atmosphere_furnace/{name}"))

    print(Model(texture).extend(*parts.values()).save("controlled_atmosphere_furnace/inventory"))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("controlled_atmosphere_furnace", "controlled_atmosphere_furnace/inventory")
