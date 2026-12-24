"""Model of the diesel engine, 1 block wide, 2 tall and 3 long.

The front block, with the shaft and the ports, is at z = 16 to 32. The game moves the model one block back.

python agent-tools/modelstudio/diesel_engine.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 8, 24)
SHAFT = 1.4
CYLINDERS = (-7.5, 1.25, 10.0)
CYLINDER_LENGTH = 7.0
STACK = (3.1, 25, -3.5)

PAINT = (70, 102, 78)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
PAINTED = m.painted(PAINT, grime=0.16)
CRANKCASE = m.painted(PAINT, grime=0.18, rivets=8)
HOT_IRON = m.metal((104, 74, 58), grime=0.3)
PIPE = m.metal(m.BRASS, edges=False, settle=0.0)
SHAFT_STEEL = m.brushed(m.STEEL, "z")


def flange(axis, center, color):
    return m.radial(center, axis, [(1.0, 0.25), (1.9, 1.0), (2.2, 0.7), (2.9, 1.1)], color)


def frame(texture):
    model = Model(texture)

    model.box("rail_left", (1.5, 0, -15.5), (3.5, 1.6, 31.5), FRAME, share="rail")
    model.box("rail_right", (12.5, 0, -15.5), (14.5, 1.6, 31.5), FRAME, share="rail")

    for index, z in enumerate((-14.5, 0.5, 14, 29)):
        model.box(f"tie_{index}", (3.5, 0.2, z), (12.5, 1.2, z + 2), FRAME, share="tie")

    # Front bearing with the coolant and signal ports:
    model.box("pedestal", (4.5, 1.2, 22.2), (11.5, 10.6, 28.6), CASTING)
    model.box("pedestal_cap", (5, 10.6, 22.8), (11, 11.6, 28), PAINTED)
    model.box("plate", (5.5, 2, 28.6), (10.5, 4.5, 28.7), m.hazard(), omit=("north",))
    bearing = m.radial(AXIS, "z", [(1.5, 0.3), (2.4, 0.8), (2.7, 0.5), (3.3, 1.05)], m.PALE)
    model.drum("bearing", AXIS, 3, 28, 29.2, bearing, sides=8)

    coolant = (0.6, 3.4, 24)
    model.box("coolant_pump", (1.6, 1.6, 21.8), (4.5, 6.4, 26.2), m.metal(m.COPPER, grime=0.2))
    model.drum("coolant_flange", coolant, 2.2, 0, 1.6, flange("x", coolant, m.COPPER), axis="x", sides=8)

    model.box("terminal_box", (11.5, 2, 21.8), (15, 6.6, 26.2), m.metal(m.IRON, grime=0.12, rivets=5))
    model.box("terminal", (15, 2.6, 23.25), (16, 4.1, 24.75), m.metal(m.BLUE, edges=False, settle=0.0))
    model.box("terminal_cable", (15.2, 0, 23.6), (16, 2.6, 24.4), m.metal(m.RUBBER, edges=False, settle=0.0))

    # Fuel unit with a flange on each open side of the back block:
    model.box("fuel_unit", (2, 1.6, -15), (14, 13, -10.6), m.painted((150, 48, 36), grime=0.16, rivets=10))
    model.box("fuel_lid", (3, 13, -14.4), (13, 13.8, -11.2), FRAME)
    model.box("filler_neck", (10, 13.8, -13.6), (11.8, 15, -11.8), m.metal(m.BRASS))

    left, right, back = (1, 8, -12.8), (15, 8, -12.8), (8, 8, -15.5)
    model.drum("fuel_left", left, 2.2, 0, 2, flange("x", left, m.IRON), axis="x", sides=8)
    model.drum("fuel_right", right, 2.2, 14, 16, flange("x", right, m.IRON), axis="x", sides=8)
    model.drum("fuel_back", back, 2.2, -16, -15, flange("z", back, m.IRON), axis="z", sides=8)
    return model


def engine(texture):
    model = Model(texture)

    model.box("sump", (4, 1.8, -8.6), (12, 4, 15.4), m.metal(m.DARK_IRON, rivets=7))
    model.box("crankcase", (3, 4, -9.6), (13, 11, 16.4), CRANKCASE)
    model.box("block", (4.2, 11, -8.6), (11.8, 17, 17.4), PAINTED)
    model.box("water_jacket", (3.9, 12, -7.6), (12.1, 15.6, 16.4), m.painted(PAINT, grime=0.2, rivets=12))

    for index, z in enumerate((-7, 1.75, 10.5)):
        model.box(f"hatch_{index}", (13, 5.2, z), (13.4, 9.8, z + 6), CASTING, share="hatch")

    for index, z in enumerate(CYLINDERS):
        end = z + CYLINDER_LENGTH
        middle = 0.5 * (z + end)
        model.box(f"head_{index}", (4.6, 17, z), (11.4, 20.4, end), m.metal(m.IRON, grime=0.18, rivets=4), share="head")
        model.box(f"rocker_cover_{index}", (5.8, 20.4, z + 0.7), (10.2, 23, end - 0.7), PAINTED, share="cover")
        model.box(f"knob_{index}", (7.5, 23, middle - 0.5), (8.5, 23.6, middle + 0.5), m.metal(m.BRASS), share="knob")
        model.box(f"exhaust_port_{index}", (3.8, 17.8, middle - 1.2), (4.6, 20, middle + 1.2), HOT_IRON, share="exhaust")
        model.box(f"intake_port_{index}", (11.4, 18, middle - 1), (12.2, 19.8, middle + 1), CASTING, share="intake")
        model.box(f"injector_line_{index}", (12.6, 13.8, middle - 0.2), (13, 21.4, middle + 0.2), PIPE, share="line")
        model.box(f"injector_bend_{index}", (10.2, 21.4, middle - 0.2), (13, 21.8, middle + 0.2), PIPE, share="bend")

    model.box("manifold", (1.9, 17.4, -7.2), (3.8, 20.4, 16.4), HOT_IRON)
    model.box("stack_base", (1.7, 20.4, -5), (4.5, 21.6, -2), HOT_IRON)
    soot = m.radial(STACK, "y", [(0.95, 0.12), (1.5, 0.9)], m.DARK_IRON,
                    rim=m.metal((86, 66, 56), grime=0.3, edges=False, settle=0.3))
    model.drum("stack", STACK, 1.3, 21.6, 30, soot, axis="y", sides=8)

    model.box("injection_pump", (12.1, 11.2, 0.5), (14.2, 13.8, 13), m.metal(m.STEEL, grime=0.2, rivets=6))
    model.box("intake_manifold", (12.2, 17.8, -6.6), (13.8, 20, 16), m.metal(m.STEEL, grime=0.16))
    filter_center = (13, 22.4, 9)
    paper = m.radial(filter_center, "z", [(0.6, 0.6), (2.2, 1.0), (2.5, 0.7)], m.DARK_IRON,
                     rim=m.fins((150, 140, 116), 2, horizontal=False))
    model.box("filter_neck", (12.4, 20, 8), (13.6, 21, 10), CASTING)
    model.drum("air_filter", filter_center, 2.4, 5, 13, paper, axis="z", sides=8)

    model.box("housing", (5, 5, 16.4), (11, 11, 17.2), CASTING)
    model.box("back_cover", (4.6, 4.6, -10.4), (11.4, 11.4, -9.6), CASTING)
    return model


def flywheel(texture):
    model = Model(texture)
    faces = m.radial(
        AXIS, "z",
        [(1.4, 1.2), (2.4, 0.75), (4.7, 0.4), (5.0, 0.7), (6.2, 1.1), (6.4, 0.8), (6.8, 1.2)],
        m.IRON, spokes=5, spoke_color=m.IRON, spoke_range=(2.0, 4.8),
        rim=m.metal(m.STEEL, grime=0.12, edges=False, settle=0.0),
    )
    model.box("shaft", (8 - SHAFT, 8 - SHAFT, 17.2), (8 + SHAFT, 8 + SHAFT, 32), SHAFT_STEEL)
    model.drum("wheel", AXIS, 6.4, 17.6, 21.4, faces)
    return model


def flap(texture):
    x, _, z = STACK
    model = Model(texture)
    model.box("flap", (x - 1.5, 30.1, z - 1.5), (x + 1.5, 30.5, z + 1.5), m.metal(m.DARK_IRON, edges=False, settle=0.0))
    model.box("weight", (x - 0.4, 29.9, z + 1.5), (x + 0.4, 30.7, z + 2.3), m.metal(m.IRON, edges=False, settle=0.0))
    return model


def main():
    texture = Texture("block/diesel_engine/diesel_engine", size=256, density=2)
    parts = {
        "frame": frame(texture),
        "engine": engine(texture),
        "flywheel": flywheel(texture),
        "flap": flap(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"diesel_engine/{name}"))

    inventory = Model(texture).extend(*parts.values())

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.22] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.22] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.15] * 3},
        "gui": {"rotation": [25, 145, 0], "translation": [0, -1.5, 0], "scale": [0.38] * 3},
        "fixed": {"scale": [0.35] * 3},
    }

    print(inventory.save("diesel_engine/inventory", display))
    print(texture.save())
    item_model("diesel_engine", "diesel_engine/inventory")


if __name__ == "__main__":
    main()
