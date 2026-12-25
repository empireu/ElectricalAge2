"""Models and menu of the stirred reactor: a jacketed vessel with a window in the south, through which the impeller is visible.

The shaft comes from the north, turns the drive about z and, through the gearbox, the impeller about y.
The heat ports are in the west and in the east. The charge is white, the game tints it and scales it in height.

python agent-tools/modelstudio/stirred_reactor.py
"""

import json
from pathlib import Path

import materials as m
from menu import SLOT, Menu
from studio import Model, Texture, item_model

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"
SHAFT = (8, 8, 0)
STIRRER = (8, 0, 9.4)

SHELL = m.metal((150, 156, 162), grime=0.16, rivets=0)
LID = m.metal((132, 138, 146), grime=0.18, rivets=5)
INSIDE = m.metal((66, 70, 76), grime=0.25, edges=False, settle=0.0)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
PLINTH = m.metal(m.IRON, grime=0.28)
GEARBOX = m.painted((150, 74, 48), grime=0.18, chips=0.05)
COPPER = m.metal(m.COPPER, grime=0.22, edges=False)
STEEL = m.metal((168, 172, 180), grime=0.1, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)
WHITE = m.metal((255, 255, 255), grime=0.05, rough=0.03, edges=False, settle=0.0)
WALL = dict(west=SHELL, east=SHELL, south=SHELL, north=SHELL, up=INSIDE, down=FRAME)


def body(texture):
    model = Model(texture)
    model.box("plinth", (1, 0.05, 2.6), (15, 1.2, 15), PLINTH)

    for name, x in (("west", 2.6), ("east", 11.6)):
        for side, z in (("north", 4.2), ("south", 12.6)):
            model.box(f"foot_{name}_{side}", (x, 1.2, z), (x + 1.8, 2.4, z + 1.6), FRAME, share="foot")

    model.box("floor", (2.4, 2.4, 4), (13.6, 3.2, 14.4), m.by_face(SHELL, up=INSIDE, down=FRAME))
    model.box("wall_west", (2.4, 3.2, 4), (4.2, 12.4, 14.4), m.by_face(SHELL, east=INSIDE), share=None)
    model.box("wall_east", (11.8, 3.2, 4), (13.6, 12.4, 14.4), m.by_face(SHELL, west=INSIDE), share=None)
    model.box("wall_north", (4.2, 3.2, 4), (11.8, 12.4, 5.4), m.by_face(SHELL, south=INSIDE))
    model.box("wall_south", (4.2, 11.2, 13), (11.8, 12.4, 14.4), SHELL)

    model.box("window_top", (3.8, 10.9, 14.4), (12.2, 11.7, 14.9), FRAME, share="window_level")
    model.box("window_sill", (3.8, 3, 14.4), (12.2, 3.8, 14.9), FRAME, share="window_level")
    model.box("window_west", (3.8, 3.8, 14.4), (4.6, 10.9, 14.9), FRAME, share="window_side")
    model.box("window_east", (11.4, 3.8, 14.4), (12.2, 10.9, 14.9), FRAME, share="window_side")
    model.box("window_guard", (7.75, 3.8, 14.45), (8.25, 10.9, 14.8), FRAME)

    for index, y in enumerate((4.4, 6.6, 8.8)):
        model.box(f"jacket_west_{index}", (1.8, y, 5), (2.4, y + 1, 13.4), COPPER, share="jacket")
        model.box(f"jacket_east_{index}", (13.6, y, 5), (14.2, y + 1, 13.4), COPPER, share="jacket")

    for name, low, high, riser in (("west", 0, 2.4, 1.2), ("east", 13.6, 16, 13.8)):
        model.box(f"heat_port_{name}", (low, 0, 6.6), (high, 2.4, 9.4), COPPER, share="heat_port")
        model.box(f"riser_{name}", (riser, 2.4, 7.2), (riser + 1, 10.1, 8.8), COPPER, share="riser")

    model.box("lid", (1.8, 12.4, 3.6), (14.2, 13.3, 15), LID)

    for name, x in (("west", 4.2), ("east", 11.8)):
        model.drum(f"nozzle_{name}", (x, 0, 12.4), 0.9, 13.3, 14.7, STEEL, axis="y", sides=8)
        model.drum(f"flange_{name}", (x, 0, 12.4), 1.3, 14.7, 15.3, FRAME, axis="y", sides=8)

    model.box("gauge_pipe", (11.6, 13.3, 6), (12, 14, 6.4), BRASS)
    model.drum("gauge", (11.8, 14.9, 0), 1.0, 5.7, 6.7, m.radial((11.8, 14.9, 0), "z", [(0.7, 1.0)], (226, 222, 206), grime=0.05, rim=BRASS), sides=8)

    model.drum("bearing", SHAFT, 2.4, 0.9, 2.2, FRAME, sides=16)
    model.box("gearbox", (5.4, 5.4, 1.4), (10.6, 16, 3.6), GEARBOX)
    model.box("gearbox_foot", (6, 0, 1.4), (10, 5.4, 3.2), FRAME)
    model.box("arm", (6.2, 14.4, 3.6), (9.8, 16, 11.2), GEARBOX)
    return model


def drive(texture):
    model = Model(texture)
    model.drum("shaft", SHAFT, 0.8, 0, 0.9, STEEL, sides=8)
    model.box("key", (7.7, 8.6, 0.1), (8.3, 9.2, 0.85), FRAME)
    return model


def impeller(texture):
    model = Model(texture)
    model.drum("shaft", STIRRER, 0.6, 3.4, 14.4, STEEL, axis="y", sides=8)
    model.drum("coupling", STIRRER, 1.5, 13.45, 14.25, FRAME, axis="y", sides=8)

    for name, z in (("north", 7.6), ("south", 10.4)):
        model.box(f"bolt_{name}", (7.6, 13.5, z), (8.4, 14.2, z + 0.8), BRASS, share="bolt")

    model.box("paddle_low", (4.9, 4.2, 9.2), (11.1, 5.9, 9.6), STEEL)
    model.box("paddle_high", (7.8, 7.4, 6.3), (8.2, 9.0, 12.5), STEEL)
    return model


def charge(texture):
    model = Model(texture)
    model.box("charge", (4.22, 3.2, 5.42), (11.78, 11.2, 14.38), WHITE)
    return model


def draw_menu():
    menu = Menu()
    draw = menu.draw
    menu.recess(9, 16, 10, 42)

    for x in (25, 42, 117, 134):
        menu.recess(x, 16, 14, 42)

    menu.slots(62, 18, 1, 1)
    menu.slots(62, 38, 1, 1)
    menu.slots(152, 28, 1, 1)
    menu.recess(83, 44, 30, 5)
    menu.arrow(84, 28, SLOT, length=28)
    menu.arrow(176, 42, (255, 150, 60, 255), length=28)
    menu.player_slots()

    for y in range(40):
        blend = 1 - y / 39
        red = int(110 + 145 * min(1, blend * 1.6))
        green = int(24 + 190 * max(0, blend - 0.25))
        draw.rectangle((176, y, 183, y), fill=(red, green, int(20 + 80 * max(0, blend - 0.5)), 255))

    menu.save("stirred_reactor")


def main():
    draw_menu()
    texture = Texture("block/stirred_reactor/stirred_reactor", size=256, density=2)
    parts = {"body": body(texture), "drive": drive(texture), "impeller": impeller(texture), "charge": charge(texture)}
    texture.reserve(*parts.values())
    display = json.loads((DISPLAYS / "standard_block.json").read_text(encoding="utf-8"))["display"]
    display["gui"]["rotation"] = [30, 45, 0]

    for name, model in parts.items():
        print(model.save(f"stirred_reactor/{name}"))

    inventory = Model(texture).extend(parts["body"], parts["drive"], parts["impeller"])
    print(inventory.save("stirred_reactor/inventory", display))
    print(texture.save())
    item_model("stirred_reactor", "stirred_reactor/inventory")


if __name__ == "__main__":
    main()
