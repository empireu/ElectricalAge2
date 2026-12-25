"""Models and menu of the crucible furnace: a banded brick hearth with a crucible in its top and a grate in the south.

The shaft comes from the north and turns the fan of the blower about z, in the middle of the block.
The glow has white parts, which the game tints by the temperature of the fire.

python agent-tools/modelstudio/crucible_furnace.py
"""

import json
from pathlib import Path

import materials as m
from menu import LIGHT, SLOT, Menu
from studio import Model, Texture, item_model

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"
SHAFT = (8, 8, 0)
CRUCIBLE = (8, 0, 9.5)

BAND = m.metal(m.DARK_IRON, grime=0.2, rivets=4)
PLINTH = m.metal(m.IRON, grime=0.28)
FRAME = m.metal((70, 71, 74), grime=0.2, edges=False)
BLACK = m.metal((34, 32, 32), grime=0.2, edges=False, settle=0.0)
HOUSING = m.painted((62, 88, 66), grime=0.2, chips=0.05)
STEEL = m.metal((156, 158, 164), grime=0.12, edges=False, settle=0.0)
CLAY = m.metal((112, 98, 88), grime=0.3, edges=False)
EMBERS = m.metal((226, 92, 24), grime=0.3, rough=0.12, edges=False, settle=0.0)
HOT = m.metal((255, 255, 255), grime=0.12, rough=0.06, edges=False, settle=0.0)


def body(texture):
    model = Model(texture)

    model.box("plinth", (0.8, 0, 3.6), (15.2, 1.4, 15.4), PLINTH)
    model.box("hearth_west", (1.4, 1.4, 4.2), (4.4, 11, 14.8), m.bricks)
    model.box("hearth_east", (11.6, 1.4, 4.2), (14.6, 11, 14.8), m.bricks)
    model.box("hearth_north", (4.4, 1.4, 4.2), (11.6, 11, 6.2), m.bricks)
    model.box("hearth_south_top", (4.4, 7, 12.8), (11.6, 11, 14.8), m.bricks)
    model.box("hearth_south_sill", (4.4, 1.4, 12.8), (11.6, 2.6, 14.8), m.bricks)
    model.box("hearth_floor", (4.4, 1.4, 6.2), (11.6, 2.2, 12.8), BLACK)

    model.box("band_low_south", (1.1, 1.9, 14.8), (4.6, 2.9, 15.1), BAND, share="band_short")
    model.box("band_low_south_east", (11.4, 1.9, 14.8), (14.9, 2.9, 15.1), BAND, share="band_short")
    model.box("band_low_west", (1.1, 1.9, 4), (1.4, 2.9, 14.8), BAND, share="band_side")
    model.box("band_low_east", (14.6, 1.9, 4), (14.9, 2.9, 14.8), BAND, share="band_side")
    model.box("band_high_south", (1.1, 9, 14.8), (14.9, 10, 15.1), BAND)
    model.box("band_high_west", (1.1, 9, 4), (1.4, 10, 14.8), BAND, share="band_side")
    model.box("band_high_east", (14.6, 9, 4), (14.9, 10, 14.8), BAND, share="band_side")

    model.box("rim_west", (1.0, 11, 3.8), (4.6, 12, 15.2), PLINTH)
    model.box("rim_east", (11.4, 11, 3.8), (15.0, 12, 15.2), PLINTH)
    model.box("rim_north", (4.6, 11, 3.8), (11.4, 12, 6.1), PLINTH)
    model.box("rim_south", (4.6, 11, 12.9), (11.4, 12, 15.2), PLINTH)

    model.box("door_top", (4.2, 6.6, 14.7), (11.8, 7.4, 15.3), FRAME)
    model.box("door_sill", (4.2, 2.2, 14.7), (11.8, 2.8, 15.5), FRAME)
    model.box("door_west", (4.2, 2.8, 14.7), (4.8, 6.6, 15.3), FRAME, share="door_side")
    model.box("door_east", (11.2, 2.8, 14.7), (11.8, 6.6, 15.3), FRAME, share="door_side")

    for index in range(5):
        x = 5.5 + 1.1 * index
        model.box(f"grate_{index}", (x, 2.6, 14.0), (x + 0.6, 7, 14.4), FRAME, share="grate")

    rings = [(1.1, 0.35), (2.4, 0.8), (3.5, 1.0)]
    face = m.radial(SHAFT, "z", rings, (62, 88, 66), grime=0.2, rim=FRAME)
    model.drum("blower", SHAFT, 3.6, 1.2, 3.8, face, sides=16)
    model.drum("intake", SHAFT, 2.2, 0.9, 1.2, FRAME, sides=16)
    model.box("outlet", (10.2, 3.4, 1.6), (13, 7.6, 3.4), HOUSING)
    model.box("outlet_neck", (10.6, 3.8, 3.4), (12.6, 5.8, 4.2), FRAME)
    model.box("stand_west", (4.6, 0.6, 1.4), (6, 5.2, 3.6), FRAME, share="stand")
    model.box("stand_east", (10, 0.6, 1.4), (11.4, 5.2, 3.6), FRAME, share="stand")
    model.box("stand_foot", (4, 0, 1), (12, 0.6, 3.6), PLINTH)

    wall = [(1.9, 0.45), (2.7, 1.05)]
    top = m.radial(CRUCIBLE, "y", wall, (120, 106, 96), grime=0.2)
    model.drum("crucible", CRUCIBLE, 2.7, 6, 13.2, m.by_face(CLAY, up=top), axis="y")

    model.box("tongs_west", (15.0, 1.4, 7.2), (15.4, 11.6, 7.7), STEEL, rotate=("x", 22.5, (15.2, 2, 7.4)), share="tongs")
    model.box("tongs_east", (15.1, 1.4, 11.3), (15.5, 11.6, 11.8), STEEL, rotate=("x", -22.5, (15.2, 2, 11.6)), share="tongs")
    model.box("tongs_hook", (14.9, 10.3, 8.8), (15.6, 11, 10.2), BLACK)

    return model


def fan(texture):
    model = Model(texture)
    model.drum("hub", SHAFT, 0.9, 0.1, 2.0, STEEL, sides=8)
    model.drum("shaft", SHAFT, 0.75, 0, 0.9, STEEL, sides=8)

    for index, (low, high) in enumerate((((7.7, 8.8, 0.6), (8.3, 10, 0.85)), ((7.7, 6, 0.6), (8.3, 7.2, 0.85)))):
        model.box(f"vane_upright_{index}", low, high, STEEL, share="vane_upright")

    for index, (low, high) in enumerate((((8.8, 7.7, 0.6), (10, 8.3, 0.85)), ((6, 7.7, 0.6), (7.2, 8.3, 0.85)))):
        model.box(f"vane_level_{index}", low, high, STEEL, share="vane_level")

    return model


def fire(texture):
    model = Model(texture)
    model.box("bed", (4.4, 2.2, 6.2), (11.6, 4.6, 12.8), HOT)
    model.box("embers_west", (4.9, 4.6, 10.6), (7.2, 5.6, 12.6), HOT)
    model.box("embers_east", (8.4, 4.6, 11), (10.8, 5.3, 12.7), HOT)
    model.box("throat", (4.6, 10.2, 6.2), (11.4, 10.4, 12.8), HOT)
    return model


def melt(texture):
    model = Model(texture)
    model.drum("melt", CRUCIBLE, 1.85, 13.0, 13.3, HOT, axis="y", sides=8)
    return model


def draw_menu():
    menu = Menu()
    draw = menu.draw
    menu.slots(35, 22, 2, 1)
    menu.recess(134, 18, 26, 26)
    menu.recess(9, 16, 10, 36)
    menu.recess(34, 44, 36, 5)
    menu.player_slots()
    menu.arrow(76, 25, SLOT, length=50)
    menu.arrow(176, 40, LIGHT, length=50)

    pixels = menu.image.load()

    for x in range(176, 226):
        for y in range(40, 52):
            if pixels[x, y][3]:
                blend = (x - 176) / 50
                pixels[x, y] = (255, int(96 + 130 * blend), int(24 + 90 * blend), 255)

    for y in range(34):
        blend = 1 - y / 33
        red = int(110 + 145 * min(1, blend * 1.6))
        green = int(24 + 190 * max(0, blend - 0.25))
        draw.rectangle((176, y, 183, y), fill=(red, green, int(20 + 80 * max(0, blend - 0.5)), 255))

    for x in range(34):
        shade = int(150 + 70 * x / 33)
        draw.rectangle((176 + x, 56, 176 + x, 58), fill=(shade - 60, shade, min(255, shade + 25), 255))

    menu.save("crucible_furnace")


def main():
    draw_menu()
    texture = Texture("block/crucible_furnace/crucible_furnace", size=128, density=2)
    parts = {"body": body(texture), "fan": fan(texture), "fire": fire(texture), "melt": melt(texture)}
    texture.reserve(*parts.values())
    display = json.loads((DISPLAYS / "standard_block.json").read_text(encoding="utf-8"))["display"]
    display["gui"]["rotation"] = [30, 45, 0]

    for name, model in parts.items():
        print(model.save(f"crucible_furnace/{name}"))

    embers = Model(texture)
    embers.box("embers", (4.4, 2.2, 6.2), (11.6, 4.6, 12.8), EMBERS)
    embers.drum("pool", CRUCIBLE, 1.85, 13.0, 13.3, EMBERS, axis="y", sides=8)
    texture.reserve(embers)
    inventory = Model(texture).extend(parts["body"], parts["fan"], embers)
    print(inventory.save("crucible_furnace/inventory", display))
    print(texture.save())
    item_model("crucible_furnace", "crucible_furnace/inventory")


if __name__ == "__main__":
    main()
