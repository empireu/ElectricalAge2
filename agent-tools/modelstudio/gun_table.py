"""Model of the gun table and the background of its menu.

python agent-tools/modelstudio/gun_table.py
"""

import json

import materials as m
from menu import Menu
from studio import ASSETS, Model, Texture, item_model

FRAME = m.metal(m.DARK_IRON, grime=0.2)
TOP = m.wood((126, 92, 58))
CABINET = m.painted((74, 78, 86), grime=0.16)
MAT = m.metal((52, 92, 74), grime=0.08, edges=False, settle=0.0)
STEEL = m.brushed(m.STEEL, axis="x")
HANDLE = m.metal(m.PALE, edges=False, settle=0.0)


def table(texture):
    model = Model(texture)

    for index, (x, z) in enumerate(((0.6, 0.6), (0.6, 13.4))):
        model.box(f"leg_{index}", (x, 0, z), (x + 2, 10.4, z + 2), FRAME, share="leg")

    model.box("shelf", (1.2, 2.6, 1.0), (8.4, 3.4, 15.0), FRAME)
    model.box("crate", (2.6, 3.4, 4.0), (7.4, 6.4, 11.4), m.wood())
    model.box("cabinet", (8.4, 0, 0.8), (15.4, 10.4, 15.2), CABINET)

    for index, y in enumerate((0.8, 4.0, 7.2)):
        model.box(f"drawer_{index}", (9.0, y, 0.4), (14.8, y + 2.7, 0.8), CABINET, share="drawer")
        model.box(f"handle_{index}", (10.6, y + 1.4, 0.0), (13.2, y + 1.9, 0.4), HANDLE, share="handle")

    model.box("top", (0, 10.4, 0), (16, 12.0, 16), TOP)
    model.box("mat", (4.4, 12.0, 2.0), (15.0, 12.2, 10.6), MAT)

    model.box("vise_base", (0.6, 12.0, 3.4), (3.6, 12.8, 9.0), FRAME)
    model.box("vise_jaw_back", (0.8, 12.8, 6.8), (3.4, 15.0, 8.8), m.painted(m.BLUE, grime=0.14))
    model.box("vise_jaw_front", (0.8, 12.8, 3.8), (3.4, 15.0, 5.4), m.painted(m.BLUE, grime=0.14))
    model.box("vise_screw", (1.7, 13.4, 1.6), (2.5, 14.2, 3.8), HANDLE)
    model.box("vise_lever", (0.4, 13.55, 1.2), (3.8, 14.05, 1.7), HANDLE)

    model.box("barrel", (5.4, 12.2, 4.6), (12.6, 13.4, 5.8), STEEL)

    for index in range(3):
        x = 6.0 + index * 1.9
        model.box(f"coil_{index}", (x, 12.21, 4.2), (x + 1.1, 13.8, 6.2), m.fins(m.COPPER, 2, horizontal=False), share="coil")

    model.box("receiver", (12.6, 12.2, 4.0), (14.6, 14.0, 6.4), m.painted((74, 78, 86), chips=0.05))
    model.box("screwdriver_blade", (5.4, 12.2, 8.6), (8.2, 12.6, 9.0), HANDLE)
    model.box("screwdriver_grip", (8.2, 12.2, 8.3), (10.6, 13.0, 9.3), m.metal(m.ORANGE, edges=False))

    model.box("board", (0.6, 12.0, 14.4), (15.4, 16.0, 15.4), CABINET)

    for index, (x, height, color) in enumerate(((2.0, 2.4, m.RED), (4.4, 2.9, m.STEEL), (6.8, 2.0, m.ORANGE))):
        model.box(f"tool_{index}", (x, 12.6, 13.9), (x + 1.0, 12.6 + height, 14.4), m.metal(color, edges=False))

    model.box("parts_box", (9.8, 12.0, 11.6), (14.6, 13.6, 14.2), m.by_face(FRAME, up=m.fins(m.BRASS, 3)))
    return model


def draw_menu():
    menu = Menu()
    menu.slots(17, 35, 1, 1)
    menu.recess(42, 17, 90, 53)
    menu.recess(176, 0, 18, 18)
    menu.player_slots()
    menu.save("gun_table")


def main():
    texture = Texture("block/gun/gun_table", size=128, density=2)
    model = table(texture)
    texture.reserve(model)
    print(model.save("gun/gun_table"))
    print(texture.save())
    item_model("gun_table", "gun/gun_table")
    draw_menu()

    variants = {}

    for facing, angle in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        variants[f"facing={facing}"] = {"model": "eln2:block/gun/gun_table", **({"y": angle} if angle else {})}

    target = ASSETS / "eln2/blockstates/gun_table.json"
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
