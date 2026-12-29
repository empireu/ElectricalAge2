"""Models of the grid switch, 2 blocks wide, 1 deep and 3 tall. Its front is in the south.

The blade turns up around HINGE. The arc climbs up the two horns, whose shape GridSwitch.kt also has.
Coordinates here start at the ground. Models may only span from -16 to 32, so all of them are saved LIFT lower,
and the game moves them back up.

python agent-tools/modelstudio/grid_switch.py
"""

from math import cos, radians, sin

import numpy as np

import materials as m
from studio import LoweredModel, Texture, item_model

LIFT = 16

CONCRETE = m.metal((128, 126, 122), grime=0.1, rough=0.07)
FRAME = m.metal(m.DARK_IRON, grime=0.18)
BEAM = m.metal(m.IRON, grime=0.18, rivets=8)
CABINET = m.painted((74, 92, 88), chips=0.05, grime=0.12)
PANEL = m.painted((178, 170, 148), chips=0.05, grime=0.12)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BRASS = m.metal(m.BRASS, grime=0.1, settle=0.0)
CERAMIC = m.metal((126, 62, 44), grime=0.05, settle=0.04)
POLISHED = m.brushed(m.PALE, "x")
HORN = m.metal((150, 146, 140), grime=0.12, settle=0.0)
ROD = m.metal((178, 160, 112), grime=0.12, settle=0.0)

COLUMNS = ((5.5, m.BLUE), (26.5, m.RED))
COLUMN_Z = 8.0
HINGE = (5.5, 28.0)
JAW_X = 25.2
HORN_BASES = ((9.5, -1), (22.5, 1))
HORN_Z = 4.0
HORN_BOTTOM = 27.4
HORN_PARTS = ((6.0, 0.0), (10.0, 22.5), (4.0, 45.0))
LAMPS = {"open_lamp": (13.0, (92, 214, 96)), "closed_lamp": (17.4, (236, 74, 52))}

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


def base(model):
    """The concrete foot, the beam that carries the insulators and the drive at the front."""
    model.box("plinth", (0.4, 0, 1.0), (31.6, 2, 15.6), CONCRETE)

    for index, x in enumerate((2.6, 23.6)):
        model.box(f"leg_{index}", (x, 2, 5.2), (x + 5.8, 7, 10.8), FRAME, share="leg")

    model.box("beam", (0.8, 7, 4.4), (31.2, 9.4, 11.6), BEAM)
    model.box("drive", (9.4, 2, 9.0), (22.6, 12.4, 14.8), CABINET)
    model.box("drive_lid", (9.0, 12.4, 8.6), (23.0, 13.2, 15.2), FRAME)
    model.box("drive_panel", (10.4, 3.0, 14.8), (21.6, 11.6, 15.1), PANEL)

    for name, (x, _) in LAMPS.items():
        model.box(f"{name}_ring", (x - 0.4, 8.6, 15.1), (x + 2.0, 11.0, 15.35), BRASS, share="lamp_ring")

    legend = {"k": (32, 32, 34), "y": m.YELLOW}
    model.box("warning", (13.4, 3.6, 15.1), (18.6, 8.2, 15.3), m.decal(PANEL, WARNING, legend, ("south",)))
    model.box("signal", (7, 0.02, 15.0), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))


def columns(model):
    """The insulators with their caps and the terminals at the outer ends."""
    for index, (x, color) in enumerate(COLUMNS):
        center = (x, 0, COLUMN_Z)
        model.drum(f"flange_{index}", center, 3.4, 9.4, 10.4, FRAME, axis="y", sides=8)

        for disc in range(6):
            low = 10.4 + disc * 2.3
            model.drum(f"disc_{index}_{disc}", center, 3.3, low, low + 0.9, CERAMIC, axis="y", sides=8)
            model.drum(f"core_{index}_{disc}", center, 2.1, low + 0.9, low + 2.3, CERAMIC, axis="y", sides=8)

        model.drum(f"band_{index}", center, 2.6, 24.2, 25.0, m.metal(color, settle=0.0), axis="y", sides=8)

    model.box("cap_0", (3.4, 25.0, 3.0), (10.4, 26.6, 10.6), POLISHED)
    model.box("cap_1", (21.6, 25.0, 3.0), (28.6, 26.6, 10.6), POLISHED)

    for index, x in enumerate((0.2, 28.6)):
        model.box(f"stud_{index}", (x, 25.4, 6.6), (x + 3.2, 26.4, 9.4), COPPER, share="stud")
        model.box(f"bolt_{index}", (x + 0.9, 26.4, 7.3), (x + 2.3, 28.2, 8.7), BRASS, share="bolt")

    # The rod that lifts the blade:
    model.drum("rod", (10.8, 0, 9.6), 0.5, 13.2, 27.0, ROD, axis="y", sides=8)


def contacts(model):
    """The hinge on the left and the jaw on the right."""
    x, y = HINGE

    for index, z in enumerate((6.2, 9.2)):
        model.box(f"hinge_{index}", (x - 1.0, 26.6, z), (x + 1.0, y + 1.0, z + 0.6), BRASS, share="hinge")
        model.box(f"jaw_{index}", (JAW_X - 0.4, 26.6, z), (JAW_X + 2.0, y + 1.4, z + 0.6), COPPER, share="jaw")

    model.drum("hinge_pin", (x, y, 0), 0.45, 5.8, 10.2, FRAME, axis="z", sides=8)


def horns(model):
    """Two rods that lean away from each other, so that the arc gets longer while it climbs."""
    for index, (base_x, direction) in enumerate(HORN_BASES):
        x, y = base_x, HORN_BOTTOM
        model.box(f"horn_foot_{index}", (x - 1.0, 26.6, HORN_Z - 1.0), (x + 1.0, 27.4, HORN_Z + 1.0), BRASS, share="horn_foot")

        for part, (length, lean) in enumerate(HORN_PARTS):
            rotate = ("z", -direction * lean, (x, y, HORN_Z)) if lean else None
            model.box(
                f"horn_{index}_{part}", (x - 0.45, y - 0.15, HORN_Z - 0.45), (x + 0.45, y + length + 0.15, HORN_Z + 0.45),
                HORN, rotate=rotate, share=f"horn_{part}"
            )
            x += direction * length * sin(radians(lean))
            y += length * cos(radians(lean))


def body(texture):
    model = LoweredModel(texture, LIFT)
    base(model)
    columns(model)
    contacts(model)
    horns(model)
    return model


def blade(texture):
    model = LoweredModel(texture, LIFT)
    x, y = HINGE

    for index, z in enumerate((7.0, 8.4)):
        model.box(f"blade_{index}", (x - 0.8, y - 0.7, z), (JAW_X + 1.8, y + 0.7, z + 0.6), COPPER, share="blade")

    for index, position in enumerate((10.0, 15.6, 21.2)):
        model.box(f"spacer_{index}", (position, y - 0.5, 7.6), (position + 0.8, y + 0.5, 8.4), BRASS, share="spacer")

    return model


def lamp(name):
    x, color = LAMPS[name]

    def build(texture):
        model = LoweredModel(texture, LIFT)
        bright = tuple(min(255, value + 60) for value in color)
        model.box(name, (x, 9.0, 15.35), (x + 1.6, 10.6, 15.6), glowing(color, bright))
        return model

    return build


def main():
    texture = Texture("block/grid_switch/grid_switch", size=256, density=2)
    parts = {name: lamp(name)(texture) for name in LAMPS}
    parts.update({"body": body(texture), "blade": blade(texture)})
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"grid_switch/{name}"))

    print(LoweredModel(texture, 0).extend(*parts.values()).save("grid_switch/inventory"))
    print(texture.save())
    item_model("grid_switch", "grid_switch/inventory")


if __name__ == "__main__":
    main()
