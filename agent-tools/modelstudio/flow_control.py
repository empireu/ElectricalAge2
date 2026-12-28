"""Models of the signal valve, the flow meter and the flow controller. Fluid goes from the left to the right.

python agent-tools/modelstudio/flow_control.py
"""

import materials as m
from instruments import dial, needle
from machine_parts import BRASS, FRAME, nozzle
from studio import Model, Texture, item_model

AXIS = (8, 8, 8)
TUBE_COLOR = (150, 156, 160)
TUBE = m.metal(TUBE_COLOR, grime=0.16, edges=False, settle=0.0)
CASTING_COLOR = (112, 118, 122)
CASTING = m.metal(CASTING_COLOR, grime=0.18, settle=0.0)
LOOP = m.metal((186, 190, 190), grime=0.08, edges=False, settle=0.0)
HOUSING_COLORS = {"valve": (158, 48, 36), "meter": (52, 96, 140), "controller": (72, 104, 74)}
STEM = m.metal((214, 176, 60), grime=0.05, edges=False, settle=0.0)
SIGNAL_IN = m.metal(m.ORANGE, edges=False, settle=0.0)
SIGNAL_OUT = m.metal(m.GREEN, edges=False, settle=0.0)

ARROW = (
    "....#...",
    "....##..",
    "#######.",
    "########",
    "#######.",
    "....##..",
    "....#...",
)


def paint(color):
    return m.painted(color, grime=0.12, chips=0.03)


def tube(model, name, start, end, radius=1.6):
    model.drum(name, AXIS, radius, start, end, m.radial(AXIS, "x", [(radius, 0.8)], TUBE_COLOR, rim=TUBE), axis="x",
               sides=8, omit=("west", "east"))


def pipe_ends(model, inner_left, inner_right):
    nozzle(model, "inlet", AXIS, "x", 0, 0.9, radius=2.5)
    nozzle(model, "outlet", AXIS, "x", 15.1, 16, radius=2.5)
    tube(model, "tube_left", 0.9, inner_left)
    tube(model, "tube_right", inner_right, 15.1)


def stand(model, sockets):
    """Carries the device and leads the signals to the sides."""
    model.box("stand_plate", (4.5, 0, 4.5), (11.5, 0.9, 11.5), FRAME)
    model.box("stand_post", (7, 0.9, 7), (9, 5.6, 9), FRAME)

    for side, material in sockets.items():
        low, high = (0, 1.2) if side == "north" else (14.8, 16)
        start, end = (1.2, 4.5) if side == "north" else (11.5, 14.8)
        model.box(f"signal_{side}", (7, 0.02, low), (9, 1.5, high), material)
        model.box(f"signal_{side}_cable", (7.5, 0.02, start), (8.5, 0.8, end), m.metal(m.DARK_IRON, edges=False, settle=0.0),
                  share="signal_cable")


def globe(model, name, x, color):
    """The body of a valve with a bonnet and a drive on top. The stem comes out of the drive."""
    for index, (start, end, radius) in enumerate(((-3.0, -2.0, 2.2), (-2.0, 2.0, 3.0), (2.0, 3.0, 2.2))):
        face = m.radial(AXIS, "x", [(radius, 0.9)], CASTING_COLOR, rim=CASTING)
        model.drum(f"{name}_globe_{index}", AXIS, radius, x + start, x + end, face, axis="x", sides=8)

    middle = (x, 0, 8)
    bonnet = m.radial(middle, "y", [(2.0, 0.8), (2.6, 1.05)], CASTING_COLOR, rim=CASTING)
    model.drum(f"{name}_bonnet", middle, 2.5, 10.4, 11.3, bonnet, axis="y", sides=8)
    drive = m.by_face(paint(color), up=m.radial(middle, "y", [(0.9, 0.4), (1.5, 1.2), (4.0, 1.0)], color))
    model.box(f"{name}_drive", (x - 2.4, 11.3, 5.6), (x + 2.4, 13.9, 10.4), drive)

    for offset in (11.9, 13.0):
        model.box(f"{name}_band_{offset}", (x - 2.5, offset, 5.5), (x + 2.5, offset + 0.35, 10.5), BRASS, share=f"{name}_band")


def stem(texture, name, x):
    """Drawn closed, the game lifts it by 2 pixels."""
    model = Model(texture)
    model.box(f"{name}_rod", (x - 0.5, 11.6, 7.5), (x + 0.5, 13.95, 8.5), LOOP)
    model.box(f"{name}_cap", (x - 0.9, 13.92, 7.1), (x + 0.9, 14.4, 8.9), STEM)
    return model


def signal_valve(texture):
    body = Model(texture)
    pipe_ends(body, 5, 11)
    stand(body, {"north": SIGNAL_IN, "south": SIGNAL_IN})
    globe(body, "valve", 8, HOUSING_COLORS["valve"])
    arrow_plate(body, "valve", 8)
    return {"body": body, "stem": stem(texture, "valve_stem", 8)}


def arrow_plate(model, name, x):
    """Shows the direction of the flow on both sides."""
    legend = {"#": m.PALE}
    south = m.decal(FRAME, ARROW, legend, ("south",))
    north = m.decal(FRAME, [row[::-1] for row in ARROW], legend, ("north",))
    model.box(f"{name}_plate_south", (x - 1.4, 6.8, 11), (x + 1.4, 9.2, 11.25), south)
    model.box(f"{name}_plate_north", (x - 1.4, 6.8, 4.75), (x + 1.4, 9.2, 5), north)


def loops(model, left, right, low):
    """The two bent tubes of a Coriolis meter, which twist when mass flows through them."""
    for name, z in (("north", 5.9), ("south", 10.1)):
        depth = (z - 0.65, z + 0.65)
        model.box(f"loop_{name}_left", (left - 0.65, low, depth[0]), (left + 0.65, 8.5, depth[1]), LOOP, share="loop_leg")
        model.box(f"loop_{name}_right", (right - 0.65, low, depth[0]), (right + 0.65, 8.5, depth[1]), LOOP, share="loop_leg")
        model.box(f"loop_{name}_bottom", (left + 0.65, low, depth[0]), (right - 0.65, low + 1.3, depth[1]), LOOP, share="loop_bottom")

    middle = (left + right) / 2
    model.box("loop_coil", (middle - 0.8, low - 0.2, 6.55), (middle + 0.8, low + 1.5, 9.45), m.metal(m.COPPER, grime=0.12))


def manifold(model, name, x):
    model.box(f"{name}_block", (x - 1.3, 6.1, 4.9), (x + 1.3, 9.9, 11.1), CASTING, share="manifold")


def head(model, name, x, color, width, height, radius):
    top = height + 2.3
    model.box(f"{name}_neck", (x - 1.1, 9.4, 6.9), (x + 1.1, height, 9.1), CASTING, share="neck")
    model.box(f"{name}_head", (x - width, height, 8 - width), (x + width, top, 8 + width), dial(paint(color), (x, 8), radius, m.RED))
    return top


def flow_meter(texture):
    body = Model(texture)
    pipe_ends(body, 2.7, 13.3)
    stand(body, {"north": SIGNAL_OUT, "south": SIGNAL_OUT})
    tube(body, "tube_middle", 5.3, 10.7)
    manifold(body, "manifold_left", 4)
    manifold(body, "manifold_right", 12)
    loops(body, 4, 12, 2.2)
    arrow_plate(body, "meter", 8)
    top = head(body, "meter", 8, HOUSING_COLORS["meter"], 3.5, 11, 3.0)
    return {"body": body, "needle": needle(texture, "meter_needle", (8, 8), top, 2.3, m.RED)}


def flow_controller(texture):
    body = Model(texture)
    pipe_ends(body, 2.4, 14.5)
    stand(body, {"north": SIGNAL_OUT, "south": SIGNAL_IN})
    tube(body, "tube_left_middle", 3.4, 5.6)
    tube(body, "tube_right_middle", 7.6, 8.6)
    manifold(body, "manifold_left", 2.6)
    manifold(body, "manifold_right", 6.4)
    loops(body, 2.6, 6.4, 2.2)
    globe(body, "controller", 11.6, HOUSING_COLORS["controller"])
    arrow_plate(body, "controller", 11.6)
    top = head(body, "controller", 4.5, HOUSING_COLORS["controller"], 2.9, 11, 2.5)
    return {
        "body": body,
        "needle": needle(texture, "controller_needle", (4.5, 8), top, 1.9, m.RED),
        "stem": stem(texture, "controller_stem", 11.6),
    }


def main():
    texture = Texture("block/flow_control/flow_control", size=256, density=4)

    devices = {
        "signal_valve": signal_valve(texture),
        "flow_meter": flow_meter(texture),
        "flow_controller": flow_controller(texture),
    }

    for name, parts in devices.items():
        for part, model in parts.items():
            print(model.save(f"{name}/{part}"))

        print(Model(texture).extend(*parts.values()).save(f"{name}/inventory"))
        item_model(name, f"{name}/inventory")

    print(texture.save())


if __name__ == "__main__":
    main()
