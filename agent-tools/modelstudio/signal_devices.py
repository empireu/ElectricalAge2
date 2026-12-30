"""Models of the signal opamp, reference, clamper and PID controller: open circuit boards with tubes and brass pins.

The output of the opamp and of the PID controller points straight ahead, to negative z.
The game turns every knob around the middle of its vertices, so the parts of a knob are symmetric.

python agent-tools/modelstudio/signal_devices.py
"""

import numpy as np

import materials as m
from machine_parts import BAKELITE
from studio import Model, Texture, item_model

BOARD_COLOR = (38, 38, 58)
COPPER_TRACE = (206, 120, 58)
PRINT = (226, 220, 200)
RED_COLOR = (178, 52, 42)
BLUE_COLOR = (62, 104, 150)
GREEN_COLOR = (74, 128, 70)

BASE = m.metal((66, 62, 58), grime=0.12, rough=0.03)
BOARD = m.metal(BOARD_COLOR, grime=0.1, rough=0.03, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, grime=0.05, settle=0.0)
RED = m.painted(RED_COLOR, chips=0.02, grime=0.05)
BLUE = m.painted(BLUE_COLOR, chips=0.02, grime=0.05)
GREEN = m.painted(GREEN_COLOR, chips=0.02, grime=0.05)
MARK = m.metal((236, 232, 220), edges=False, grime=0.0, settle=0.0)
SOCKET = m.metal((34, 32, 34), grime=0.08, settle=0.0)
SILVER = m.metal(m.PALE, grime=0.04, settle=0.0)
CERAMIC = m.metal((202, 178, 142), edges=False, grime=0.08, settle=0.0)
CAN = m.metal((70, 92, 128), grime=0.08)
WINDING = m.metal((176, 84, 44), edges=False, grime=0.12)
DIODE = m.metal((58, 58, 64), grime=0.08, settle=0.0)
DIAL = m.metal((214, 204, 178), edges=False, grime=0.04, rough=0.02, settle=0.0)
GRIP = m.metal((58, 36, 28), edges=False, grime=0.05, rough=0.03)

LOW, HIGH = 4.4, 11.6
FLOOR = 0.6
DENSITY = 4
PIN = 0.4
PIN_HEIGHT = 0.9
KNOB_RADIUS = 0.62

LETTERS = {
    "P": ("##.", "#.#", "##.", "#..", "#.."),
    "I": ("###", ".#.", ".#.", ".#.", "###"),
    "D": ("##.", "#.#", "#.#", "#.#", "##."),
    "+": ("...", ".#.", "###", ".#.", "..."),
    "-": ("...", "...", "###", "...", "..."),
}


class Board:
    """A circuit board with traces and print on it, both in the coordinates of the block."""

    def __init__(self):
        self.marks = []

    def line(self, start, end, color=COPPER_TRACE):
        steps = int(np.ceil(np.hypot(end[0] - start[0], end[1] - start[1]) * DENSITY * 2)) + 1

        for position in np.linspace(start, end, steps):
            self.marks.append((position[0], position[1], color))

        return self

    def write(self, text, x, z, color=PRINT):
        """Writes a letter with its middle at x and z, for a player who looks along the output."""
        for row, line in enumerate(LETTERS[text]):
            for column, symbol in enumerate(line):
                if symbol == "#":
                    self.marks.append((x + (column - 1) / DENSITY, z + (row - 2) / DENSITY, color))

        return self

    def material(self):
        def paint(surface):
            colors = BOARD(surface)

            if surface.face != "up":
                return colors

            for x, z, color in self.marks:
                column = int(np.floor((x - surface.low[0]) * DENSITY + 1e-6))
                row = int(np.floor((z - surface.low[2]) * DENSITY + 1e-6))

                if 0 <= column < surface.width and 0 <= row < surface.height:
                    colors[row, column] = color

            return colors

        return paint


def plate(model, board):
    model.box("base", (LOW, 0, LOW), (HIGH, 0.35, HIGH), BASE)
    model.box("board", (LOW + 0.1, 0.35, LOW + 0.1), (HIGH - 0.1, FLOOR, HIGH - 0.1), board.material())


def pin(model, name, x, z, collar):
    """x and z are the low corner, like in the code of the part."""
    middle_x, middle_z = x + PIN / 2, z + PIN / 2
    model.box(f"{name}_collar", (middle_x - 0.4, FLOOR, middle_z - 0.4), (middle_x + 0.4, FLOOR + 0.2, middle_z + 0.4), collar)
    model.box(name, (x, FLOOR + 0.2, z), (x + PIN, FLOOR + PIN_HEIGHT, z + PIN), BRASS)


def tube_glass(surface):
    """Dark glass with a glowing heater behind it, painted because the parts can't be translucent."""
    colors = m.tint((72, 66, 78), 1.0 + m.grain(surface, 0.04))

    if surface.face in ("up", "down"):
        return colors

    height = 1.0 - surface.row / max(1, surface.height - 1)
    colors[(height > 0.1) & (height < 0.6)] = (222, 104, 32)
    colors[(height > 0.25) & (height < 0.45)] = (255, 178, 70)
    return colors


def tube(model, name, x, z, height=2.6):
    model.drum(f"{name}_socket", (x, 0, z), 0.95, FLOOR, FLOOR + 0.45, SOCKET, axis="y", sides=8)
    model.drum(f"{name}_glass", (x, 0, z), 0.75, FLOOR + 0.45, FLOOR + height - 0.35, tube_glass, axis="y", sides=8, joined=("up",))
    model.drum(f"{name}_getter", (x, 0, z), 0.6, FLOOR + height - 0.35, FLOOR + height, SILVER, axis="y", sides=8)


def stripes(base, axis, bands):
    """Colored rings around a part along an axis. bands is a list of (from, to, color)."""
    index = "xyz".index(axis)

    def paint(surface):
        colors = base(surface)

        for start, end, color in bands:
            colors[(surface.position[..., index] >= start) & (surface.position[..., index] <= end)] = color

        return colors

    return paint


def axial(model, name, x, z, length, radius, material, axis="z"):
    """A small part that lies on its two leads."""
    middle = {"x": (0, FLOOR + radius + 0.1, z), "z": (x, FLOOR + radius + 0.1, 0)}[axis]
    along = x if axis == "x" else z
    height = middle[1]
    model.drum(name, middle, radius, along - length / 2, along + length / 2, material, axis=axis, sides=8)

    for side in (-1, 1):
        near, far = along + side * length / 2, along + side * (length / 2 + 0.35)
        first, last = min(near, far), max(near, far)
        foot_first, foot_last = (last - 0.12, last) if side > 0 else (first, first + 0.12)

        if axis == "z":
            model.box(f"{name}_lead_{side}", (x - 0.06, height - 0.06, first), (x + 0.06, height + 0.06, last), SILVER)
            model.box(f"{name}_foot_{side}", (x - 0.06, FLOOR, foot_first), (x + 0.06, height - 0.06, foot_last), SILVER)
        else:
            model.box(f"{name}_lead_{side}", (first, height - 0.06, z - 0.06), (last, height + 0.06, z + 0.06), SILVER)
            model.box(f"{name}_foot_{side}", (foot_first, FLOOR, z - 0.06), (foot_last, height - 0.06, z + 0.06), SILVER)


def resistor(model, name, x, z, bands, axis="z"):
    along = x if axis == "x" else z
    rings = [(along + offset - 0.13, along + offset + 0.13, color) for offset, color in zip((-0.4, 0.0, 0.4), bands)]
    axial(model, name, x, z, 1.5, 0.35, stripes(CERAMIC, axis, rings), axis)


def knob(texture, x, z, color=None, radius=KNOB_RADIUS, height=0.75, floor=FLOOR, grip=BAKELITE):
    model = Model(texture)
    bottom = floor

    if color is not None:
        model.drum("skirt", (x, 0, z), radius, floor, floor + 0.2, color, axis="y", sides=8)
        bottom = floor + 0.2

    model.drum("grip", (x, 0, z), radius - (0.1 if color is not None else 0.0), bottom, floor + height, grip, axis="y", sides=8)
    reach = radius - 0.12
    model.box("pointer", (x - 0.1, floor + height, z - reach), (x + 0.1, floor + height + 0.07, z), MARK)
    model.box("tail", (x - 0.1, floor + height, z), (x + 0.1, floor + height + 0.07, z + reach), grip)
    return model


def opamp_body(texture):
    board = Board()
    board.line((5.3, 8.0), (5.9, 8.0)).line((10.6, 8.0), (10.0, 8.0)).line((8.0, 5.4), (8.0, 5.0))

    for start, end in (((8.0, 5.6), (5.3, 10.8)), ((8.0, 5.6), (10.6, 10.8)), ((5.3, 10.8), (10.6, 10.8))):
        board.line(start, end, PRINT)

    model = Model(texture)
    plate(model, board)
    pin(model, "pin_a", 4.9, 7.8, RED)
    pin(model, "pin_b", 10.7, 7.8, BLUE)
    pin(model, "pin_output", 7.8, 4.7, GREEN)
    tube(model, "tube_a", 7.0, 9.2)
    tube(model, "tube_b", 9.0, 9.2)
    resistor(model, "resistor", 5.5, 5.8, (RED_COLOR, (30, 30, 30), COPPER_TRACE))
    return model


def reference_body(texture):
    board = Board()

    for end in ((8.0, 4.4), (8.0, 11.5), (4.4, 8.0), (11.5, 8.0)):
        board.line((8.0, 8.0), end)

    model = Model(texture)
    plate(model, board)
    model.drum("dial", (8, 0, 8), 2.5, FLOOR, FLOOR + 0.35, DIAL, axis="y", sides=16)

    for index in range(8):
        angle = index * np.pi / 4
        x, z = 8 + 2.1 * np.sin(angle), 8 - 2.1 * np.cos(angle)
        size = 0.17 if index % 2 == 0 else 0.11
        model.box(f"tick_{index}", (x - size, FLOOR + 0.35, z - size), (x + size, FLOOR + 0.39, z + size), SOCKET)

    pin(model, "pin_output", 10.6, 10.6, GREEN)
    tube(model, "tube", 5.5, 5.5, 2.2)
    resistor(model, "resistor", 10.4, 5.3, ((30, 30, 30), RED_COLOR, COPPER_TRACE), axis="x")
    return model


def clamper_body(texture):
    board = Board()
    board.line((8.0, 5.0), (8.0, 11.0))

    model = Model(texture)
    plate(model, board)
    pin(model, "pin_input", 7.8, 4.7, RED)
    pin(model, "pin_output", 7.8, 10.9, BLUE)
    model.box("bus", (7.85, FLOOR, 5.5), (8.15, FLOOR + 0.5, 10.7), BRASS)

    for name, x, line in (("low", 6.5, 6.9), ("high", 9.5, 9.1)):
        axial(model, f"diode_{name}", x, 7.0, 1.4, 0.45, stripes(DIODE, "x", [(line - 0.14, line + 0.14, PRINT)]), axis="x")

    tube(model, "tube", 5.5, 5.3, 2.2)
    return model


def pid_body(texture):
    board = Board()
    board.line((5.3, 8.0), (10.7, 8.0)).line((8.0, 8.0), (8.0, 5.0))

    for letter, x in zip("PID", (5.9, 8.0, 10.1)):
        board.write(letter, x, 10.7)

    model = Model(texture)
    plate(model, board)
    pin(model, "pin_reference", 4.9, 7.8, BLUE)
    pin(model, "pin_input", 10.7, 7.8, RED)
    pin(model, "pin_output", 7.8, 4.7, GREEN)
    tube(model, "tube_a", 5.7, 5.7)
    tube(model, "tube_b", 10.3, 5.7)
    resistor(model, "resistor", 6.5, 7.4, (COPPER_TRACE, (30, 30, 30), RED_COLOR), axis="x")
    model.drum("can", (8, 0, 6.6), 0.6, FLOOR, FLOOR + 1.7, CAN, axis="y", sides=8)
    model.drum("can_lid", (8, 0, 6.6), 0.45, FLOOR + 1.7, FLOOR + 1.8, SILVER, axis="y", sides=8)
    axial(model, "coil", 9.5, 7.4, 1.4, 0.4, WINDING, axis="x")
    return model


DEVICES = {
    "signal_opamp": (opamp_body, {"gain_knob": (10.3, 5.7, None)}),
    "signal_reference": (reference_body, {"value_knob": (8.0, 8.0, None, 1.4, 1.35, FLOOR + 0.35, GRIP)}),
    "signal_clamper": (clamper_body, {"min_knob": (5.9, 9.7, BLUE, 0.85), "max_knob": (10.1, 9.7, RED, 0.85)}),
    "signal_pid": (pid_body, {"kp_knob": (5.9, 9.3, None), "ki_knob": (8.0, 9.3, None), "kd_knob": (10.1, 9.3, None)}),
}


def main():
    for name, (body, knobs) in DEVICES.items():
        texture = Texture(f"block/{name}/{name}", density=DENSITY)
        parts = {"body": body(texture), **{part: knob(texture, *options) for part, options in knobs.items()}}

        for part, model in parts.items():
            print(model.save(f"{name}/{part}"))

        print(Model(texture).extend(*parts.values()).save(f"{name}/inventory"))
        print(texture.save())
        item_model(name, f"{name}/inventory")


if __name__ == "__main__":
    main()
