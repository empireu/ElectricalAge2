"""Model of the variable-speed motor, one block with the shaft at z = 0. The box on top holds the electronics.

python agent-tools/modelstudio/variable_speed_motor.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 7.4, 8)
SHAFT_AXIS = (8, 8, 8)
SHAFT = 0.7

PAINT = (44, 74, 128)
DRIVE = (212, 214, 210)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
SHELL = m.metal(PAINT, grime=0.14, settle=0.06)
HOUSING = m.metal(DRIVE, grime=0.08, settle=0.05)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
SHAFT_STEEL = m.brushed(m.STEEL, "z")

DISPLAY = [
    "kkkkkkkkkkkkkkk",
    "k.............k",
    "k..g..ggg.ggg.k",
    "k.gg..g.....g.k",
    "k..g..ggg..g..k",
    "k..g..g.g..g..k",
    "k.ggg.ggg..g..k",
    "k.............k",
    "kkkkkkkkkkkkkkk",
]

DISPLAY_COLORS = {"k": (30, 34, 36), "g": (120, 226, 132), ".": (26, 52, 40)}


def body(texture):
    model = Model(texture)
    model.box("base", (1.6, 0, 1.6), (14.4, 1, 14.4), FRAME)
    model.box("foot_left", (2.6, 1, 3.6), (5, 3.4, 12.4), CASTING, share="foot")
    model.box("foot_right", (11, 1, 3.6), (13.4, 3.4, 12.4), CASTING, share="foot")

    shell = m.radial(AXIS, "z", [(5.2, 0.7), (6, 1.0)], PAINT, rim=SHELL)
    model.drum("shell", AXIS, 4.9, 3.4, 12.4, shell)

    # Cooling fins run along the shell on both sides:
    for index, y in enumerate((3.6, 5.2, 6.8, 8.4, 10)):
        reach = (5.5, 6.1, 6.2, 5.9, 5.2)[index]
        model.box(f"fin_{index}", (8 - reach, y, 3.8), (8 + reach, y + 0.6, 12), SHELL)

    bell = [(1.6, 0.4), (2.4, 1.05), (2.8, 0.7), (4.4, 0.95), (4.8, 0.65), (5.4, 1.05)]
    model.drum("front_bell", AXIS, 5.3, 2.4, 3.4, m.radial(AXIS, "z", bell, PAINT, rim=SHELL))
    cowl = m.radial(AXIS, "z", [(1.0, 1.0), (4.6, 0.42), (5.4, 1.05)], (62, 66, 72), spokes=12,
                    spoke_color=(92, 96, 102), spoke_range=(1.0, 4.6), rim=m.metal((62, 66, 72), edges=False))
    model.drum("cowl", AXIS, 5.3, 12.4, 14.2, cowl)

    screen = m.decal(HOUSING, DISPLAY, DISPLAY_COLORS, ("up",))
    model.box("drive", (3.4, 11.4, 4), (12.6, 14.6, 12), HOUSING)
    model.box("drive_lid", (3, 14.6, 3.6), (13, 15.6, 12.4), m.by_face(HOUSING, up=screen))
    model.box("drive_vents_left", (3.2, 12, 5), (3.4, 14.2, 11), m.fins(m.DARK_IRON, 2, horizontal=False), omit=("east",), share="vents")
    model.box("drive_vents_right", (12.6, 12, 5), (12.8, 14.2, 11), m.fins(m.DARK_IRON, 2, horizontal=False), omit=("west",), share="vents")

    for name, low, high, color in (("positive", 0, 1.6, m.RED), ("negative", 14.4, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))
        model.box(f"{name}_bar", (low + 0.5, 4, 7.4), (high - 0.5, 13.6, 8.6), COPPER, share="bar")
        first, second = (0.4, 3.2) if name == "positive" else (12.8, 15.6)
        model.box(f"{name}_bend", (first, 12.6, 7.3), (second, 13.7, 8.7), COPPER, share="bend")

    model.box("signal_terminal", (7, 0, 15), (9, 1.6, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    model.box("signal_conduit", (7.4, 0.4, 14.2), (8.6, 1.2, 15), FRAME)
    return model


def rotor(texture):
    model = Model(texture)
    model.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 2.6), SHAFT_STEEL)
    hub = m.radial(SHAFT_AXIS, "z", [(0.9, 1.1), (1.5, 0.7)], m.STEEL, rim=m.metal(m.STEEL, edges=False, settle=0.0))
    model.drum("collar", SHAFT_AXIS, 1.4, 1.2, 2.1, hub, sides=8)
    return model


def main():
    texture = Texture("block/variable_speed_motor/variable_speed_motor", size=256)
    parts = {"body": body(texture), "rotor": rotor(texture)}

    for name, model in parts.items():
        print(model.save(f"variable_speed_motor/{name}"))

    print(Model(texture).extend(*parts.values()).save("variable_speed_motor/inventory"))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("variable_speed_motor", "variable_speed_motor/inventory")
