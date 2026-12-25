"""Models and menu of the heavy assembly station.

The cabinet with the power source stands in the block of the machine and faces south, towards the player.
The table of 3x2 blocks is modelled in the block behind it, which the game places one block further north.
The gantry rolls along x on the rails of the table, the carriage slides along z on the beam and carries the torch.
Both are modelled in the middle of the table. The flash is white, the game colors and scales it.

python agent-tools/modelstudio/heavy_assembly_station.py
"""

import materials as m
from menu import DARK, LIGHT, SLOT, Menu
from studio import Model, Texture, item_model

BODY_COLOR = (58, 84, 112)
BODY = m.painted(BODY_COLOR, grime=0.18)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
GANTRY = m.painted(m.YELLOW, grime=0.18)
TOP = m.metal((150, 150, 154), grime=0.28, rivets=0)
SLOT_METAL = m.metal((52, 53, 56), grime=0.2, edges=False, settle=0.0)
RAIL = m.brushed(m.STEEL, axis="x")
BEAM_RAIL = m.brushed(m.STEEL, axis="z")
WORK = m.metal((112, 120, 134), grime=0.2, rivets=5)
WORK_TUBE = m.brushed((150, 156, 168), axis="x")
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BLACK = m.metal((38, 38, 41), grime=0.1, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)
HOT = m.metal((255, 255, 255), grime=0.0, rough=0.0, edges=False, settle=0.0)

PANEL = [
    "......................",
    ".kkkkkkk..kkkkkkk.....",
    ".kwwwwwk..kwwwwwk..rr.",
    ".kwwowwk..kwowwwk..rr.",
    ".kwowwwk..kwwowwk.....",
    ".kkkkkkk..kkkkkkk..gg.",
    "...................gg.",
    "..oo..oo..oo..yyy.....",
    "..oo..oo..oo..yyy.....",
    "......................",
]

PANEL_COLORS = {
    "k": (30, 32, 36), "w": (222, 218, 200), "o": (44, 46, 50), "r": (186, 52, 42), "g": (76, 158, 80),
    "y": (206, 160, 30),
}


def cabinet(texture):
    model = Model(texture)
    model.box("plinth", (0.8, 0.1, 0.4), (15.2, 1.6, 15), FRAME)
    model.box("body", (1.6, 1.6, 0), (14.4, 12.4, 14), m.decal(BODY, PANEL, PANEL_COLORS, ("south",), offset=(2, 3)))
    model.box("lid", (1.2, 12.4, 0), (14.8, 13.4, 14.4), m.metal(BODY_COLOR, grime=0.18, rivets=6))
    model.box("handle_west", (3.4, 13.4, 5), (4.2, 14.8, 5.8), FRAME, share="handle_foot")
    model.box("handle_east", (11.8, 13.4, 5), (12.6, 14.8, 5.8), FRAME, share="handle_foot")
    model.box("handle", (3.4, 14.8, 5), (12.6, 15.6, 5.8), BLACK)

    for name, low in (("left", 1.2), ("right", 14.4)):
        model.box(f"vent_{name}", (low, 4.6, 3), (low + 0.4, 11, 11), m.fins(m.DARK_IRON, 3), share="vent")

    for name, low, high, color in (("positive", 0, 1.8, m.RED), ("negative", 14.2, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0, 15), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def table(texture):
    model = Model(texture)

    for x, name in ((-15, "west"), (6.6, "middle"), (28.2, "east")):
        for z, side in ((-14.6, "north"), (11.8, "south")):
            model.box(f"leg_{name}_{side}", (x, 0, z), (x + 2.8, 8.4, z + 2.8), FRAME, share="leg")

    model.box("shelf", (-14.4, 2.2, -14), (30.4, 3.2, 14), FRAME)
    model.box("apron", (-15.6, 8.4, -15.4), (31.6, 9.8, 15.4), m.hazard(width=4))
    model.box("top", (-15.9, 9.8, -15.7), (31.9, 11.6, 15.7), TOP)

    for index, z in enumerate((-7.4, -0.6, 6.2)):
        model.box(f"groove_{index}", (-15.4, 11.6, z), (31.4, 11.66, z + 1.2), SLOT_METAL, share="groove")

    for name, z in (("north", -15), ("south", 12.6)):
        model.box(f"rail_bed_{name}", (-15.4, 11.6, z), (31.4, 12.4, z + 2.4), FRAME, share="rail_bed")
        model.box(f"rail_{name}", (-15.4, 12.4, z + 0.7), (31.4, 13.2, z + 1.7), RAIL, share="rail")

        for end, x in (("west", -15.8), ("east", 30.6)):
            model.box(f"stop_{name}_{end}", (x, 11.6, z - 0.1), (x + 1.2, 14.4, z + 2.5), m.metal(m.RED, settle=0.0), share="stop")

    for index, (x, z) in enumerate(((-6.4, -5), (-6.4, 3), (20.4, -5), (20.4, 3))):
        model.box(f"clamp_{index}", (x, 11.6, z), (x + 2, 15.2, z + 2), BLACK, share="clamp")
        model.box(f"clamp_screw_{index}", (x + 0.6, 15.2, z + 0.6), (x + 1.4, 16.8, z + 1.4), BRASS, share="clamp_screw")

    bottle = (27, 0, -4)
    model.drum("bottle", bottle, 2.6, 3.2, 8.4, m.metal((74, 104, 84), grime=0.18, settle=0.0), axis="y", sides=8)
    model.box("crate", (-12, 3.2, -8), (-3, 7.6, 2), m.wood())
    model.box("rods", (-11.4, 7.6, -7), (-3.6, 8.2, 1), BRASS)
    return model


def work(texture):
    model = Model(texture)
    model.box("plate", (-4, 11.66, -6.6), (20, 12.8, 6.6), WORK)
    model.box("beam_north", (-3, 12.8, -5.6), (19, 14.6, -3.6), WORK_TUBE, share="work_beam")
    model.box("beam_south", (-3, 12.8, 3.6), (19, 14.6, 5.6), WORK_TUBE, share="work_beam")
    model.box("cross_west", (-1.6, 12.8, -3.6), (0.4, 14.4, 3.6), WORK, share="work_cross")
    model.box("cross_middle", (7, 12.8, -3.6), (9, 14.4, 3.6), WORK, share="work_cross")
    model.box("cross_east", (15.6, 12.8, -3.6), (17.6, 14.4, 3.6), WORK, share="work_cross")
    return model


def gantry(texture):
    model = Model(texture)

    for name, z in (("north", -15.2), ("south", 12.4)):
        model.box(f"truck_{name}", (4.4, 13.2, z), (11.6, 15.6, z + 2.8), FRAME, share="truck")
        model.box(f"post_{name}", (6, 15.6, z + 0.3), (10, 25.6, z + 2.5), GANTRY, share="post")

    model.box("beam", (6.2, 25.6, -15.6), (9.8, 29.2, 15.6), GANTRY)
    model.box("beam_rail_low", (9.8, 26.2, -12), (10.4, 26.8, 12), BEAM_RAIL, share="beam_rail")
    model.box("beam_rail_high", (9.8, 28, -12), (10.4, 28.6, 12), BEAM_RAIL, share="beam_rail")
    model.box("drive", (6.6, 29.2, 9), (9.4, 31.6, 14.4), m.metal(m.BLUE, grime=0.16))
    model.box("lamp", (7.2, 29.2, -13.6), (8.8, 30.8, -12), m.metal((214, 116, 36), grime=0.05, edges=False, settle=0.0))
    return model


def carriage(texture):
    model = Model(texture)
    model.box("slider", (10.4, 25.4, -2.4), (12, 29.6, 2.4), FRAME)
    model.box("reel", (10.6, 29.6, -1.8), (12.4, 31.8, 1.8), BLACK)
    model.box("arm", (12, 24.4, -1.6), (14.6, 28.4, 1.6), m.painted(BODY_COLOR, grime=0.14))
    model.box("holder", (12.4, 20.4, -1), (14.2, 24.4, 1), BLACK)
    model.box("nozzle", (12.7, 17.4, -0.6), (13.9, 20.4, 0.6), COPPER)
    model.box("wire", (13.1, 15.6, -0.2), (13.5, 17.4, 0.2), BRASS)
    return model


def flash(texture):
    model = Model(texture)
    model.box("flash", (7.2, 7.2, 7.2), (8.8, 8.8, 8.8), HOT)
    return model


def draw_menu():
    menu = Menu()
    draw = menu.draw
    menu.slots(8, 18, 3, 3)
    menu.recess(66, 17, 74, 56)
    draw.rectangle((67, 18, 138, 71), fill=(112, 112, 114, 255))
    menu.recess(141, 17, 6, 56)
    menu.slots(152, 18, 1, 1)
    menu.recess(151, 39, 18, 4)
    menu.recess(149, 47, 22, 22)
    menu.player_slots()

    draw.rectangle((176, 0, 193, 17), fill=(74, 74, 76, 255))
    draw.rectangle((177, 1, 193, 17), fill=LIGHT)
    draw.rectangle((177, 1, 192, 16), fill=SLOT)
    draw.rectangle((176, 18, 193, 35), fill=DARK)
    draw.rectangle((177, 19, 192, 34), fill=(88, 128, 96, 255))
    draw.rectangle((194, 0, 211, 17), outline=(255, 214, 92, 255), width=1)
    draw.rectangle((176, 36, 179, 45), fill=(214, 214, 214, 255))
    draw.rectangle((176, 36, 178, 44), fill=LIGHT)
    menu.save("heavy_assembly_station")


def main():
    draw_menu()
    texture = Texture("block/heavy_assembly_station/heavy_assembly_station", size=512, density=2)
    parts = {
        "cabinet": cabinet(texture), "table": table(texture), "work": work(texture), "gantry": gantry(texture),
        "carriage": carriage(texture), "flash": flash(texture),
    }
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"heavy_assembly_station/{name}"))

    scale = 0.44
    inventory = Model(texture)
    inventory.extend(parts["cabinet"], offset=(8 * (1 - scale), 0, 11), scale=scale)
    inventory.extend(
        parts["table"], parts["work"], parts["gantry"], parts["carriage"],
        offset=(8 * (1 - scale), 0, 11 - 16 * scale), scale=scale
    )

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.28] * 3},
        "gui": {"rotation": [28, 145, 0], "translation": [0, -0.4, 0], "scale": [0.66] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.55] * 3},
    }
    print(inventory.save("heavy_assembly_station/inventory", display=display))
    print(texture.save())
    item_model("heavy_assembly_station", "heavy_assembly_station/inventory")


if __name__ == "__main__":
    main()
