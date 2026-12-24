"""Models of the assembler and the background of its menu.

The cabinet stands in the block of the machine and faces south, towards the player. The table with the gantry is
modelled in its own block, which the game places one block further north. The carriage slides along the gantry and
carries the tool, which moves down onto the table.

python agent-tools/modelstudio/assembler.py
"""

import materials as m
from menu import SLOT, Menu
from studio import Model, Texture, item_model

BODY_COLOR = (66, 106, 98)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BODY = m.painted(BODY_COLOR, grime=0.16)
GANTRY = m.painted(m.YELLOW, grime=0.18)
PLATE = m.metal(m.STEEL, grime=0.16, rivets=6)
RAIL = m.brushed(m.STEEL, axis="x")
ROD = m.brushed(m.PALE, axis="y")
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)

PANEL = [
    "........................",
    ".kkkkkkkkkk....rrr..ggg.",
    ".kaakaakaak....rrr..ggg.",
    ".kaakaakaak....rrr..ggg.",
    ".kkkkkkkkkk.............",
    ".kaakbbkaak....wwwwwwww.",
    ".kaakbbkaak....w.w.w.ww.",
    ".kkkkkkkkkk....wwwwwwww.",
    ".kaakaakaak.............",
    ".kaakaakaak....oooooooo.",
    ".kkkkkkkkkk....oooooooo.",
    "........................",
]

PANEL_COLORS = {
    "k": (30, 34, 36), "a": (112, 172, 140), "b": (206, 226, 176), "r": (186, 52, 42), "g": (76, 158, 80),
    "w": (206, 206, 196), "o": (48, 50, 52),
}


def cabinet(texture):
    model = Model(texture)
    model.box("plinth", (0.8, 0.1, 0.4), (15.2, 1.6, 15), FRAME)
    model.box("body", (1.6, 1.6, 0), (14.4, 12, 14), m.decal(BODY, PANEL, PANEL_COLORS, ("south",), offset=(1, 4)))
    model.box("lid", (1.2, 12, 0), (14.8, 13.2, 14.4), m.by_face(FRAME, up=m.metal(BODY_COLOR, grime=0.18, rivets=6)))

    for name, low in (("left", 1.2), ("right", 14.4)):
        model.box(f"vent_{name}", (low, 4, 3), (low + 0.4, 10, 11), m.fins(m.DARK_IRON, 3), share="vent")

    for name, low, high, color in (("positive", 0, 1.8, m.RED), ("negative", 14.2, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0, 15), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def table(texture):
    model = Model(texture)

    for index, (x, z) in enumerate(((0.8, 0.8), (13, 0.8), (0.8, 13), (13, 13))):
        model.box(f"leg_{index}", (x, 0, z), (x + 2.2, 8.2, z + 2.2), FRAME, share="leg")

    model.box("shelf", (1.4, 2.6, 1.4), (14.6, 3.6, 14.6), FRAME)
    model.box("apron", (0.4, 8.2, 0.4), (15.6, 9.6, 15.6), m.hazard(width=3))
    model.box("top", (0, 9.6, 0), (16, 10.95, 16), PLATE)

    # The gantry stands at the far side of the table:
    for name, x in (("left", 0.4), ("right", 13.2)):
        model.box(f"column_{name}", (x, 10.95, 0.6), (x + 2.4, 27.8, 3.4), GANTRY, share="column")
        model.box(f"shoe_{name}", (x - 0.2, 10.96, 0.4), (x + 2.6, 12.4, 4.2), FRAME, share="shoe")

    model.box("rail_high", (2.8, 26.2, 1.2), (13.2, 27.4, 2.8), RAIL, share="rail")
    model.box("rail_low", (2.8, 23.8, 1.2), (13.2, 25, 2.8), RAIL, share="rail")
    model.box("drive", (0.2, 27.8, 0.4), (4.6, 29.6, 3.6), m.metal(m.BLUE, grime=0.16))
    model.box("lamp", (13.8, 27.8, 1.4), (15, 29.2, 2.6), m.metal((214, 116, 36), grime=0.05, edges=False, settle=0.0))
    return model


def carriage(texture):
    model = Model(texture)
    model.box("slider", (6, 23.2, 0.7), (10, 28.2, 3.5), FRAME)
    model.box("arm", (6.8, 24.6, 3.5), (9.2, 27.2, 6.4), GANTRY)
    model.box("holder", (6.2, 22.8, 6.4), (9.8, 28.4, 9.6), m.painted(BODY_COLOR, grime=0.14))
    model.box("holder_cap", (6.6, 28.4, 6.8), (9.4, 29.2, 9.2), FRAME)
    return model


def tool(texture):
    model = Model(texture)
    model.box("spindle", (7.3, 20.4, 7.3), (8.7, 27.6, 8.7), ROD)
    model.box("wrist", (6.4, 19, 6.8), (9.6, 20.4, 9.2), FRAME)
    model.box("finger_left", (6.4, 17, 7.2), (7.2, 19, 8.8), m.metal(m.BRASS, settle=0.0), share="finger")
    model.box("finger_right", (8.8, 17, 7.2), (9.6, 19, 8.8), m.metal(m.BRASS, settle=0.0), share="finger")
    return model


def draw_menu():
    menu = Menu()
    menu.slots(26, 17, 3, 3)
    menu.slots(146, 17, 1, 3)
    menu.player_slots()
    menu.arrow(88, 37, SLOT, length=46)
    menu.arrow(176, 0, (92, 176, 116, 255), length=46)
    menu.save("assembler")


def main():
    texture = Texture("block/assembler/assembler", size=256, density=2)
    parts = {"cabinet": cabinet(texture), "table": table(texture), "carriage": carriage(texture), "tool": tool(texture)}

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"assembler/{name}"))

    scale = 0.7
    inventory = Model(texture)
    inventory.extend(parts["cabinet"], offset=(8 * (1 - scale), 0, 8), scale=scale)
    inventory.extend(parts["table"], parts["carriage"], parts["tool"], offset=(8 * (1 - scale), 0, 8 - 16 * scale), scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.28] * 3},
        "gui": {"rotation": [28, 145, 0], "translation": [0, -0.8, 0], "scale": [0.62] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.55] * 3},
    }
    print(inventory.save("assembler/inventory", display=display))
    print(texture.save())
    draw_menu()


if __name__ == "__main__":
    main()
    item_model("assembler", "assembler/inventory")
