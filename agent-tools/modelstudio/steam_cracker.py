"""Models of the steam cracker, 1 block wide and 2 tall: a brick-lined furnace with a tube coil behind a tall window.

The feed comes from the north, the products leave the drum on top in the west and in the east.
The heat ports are at the bottom in the west and in the east. The coil is white, the game tints it with its temperature.

python agent-tools/modelstudio/steam_cracker.py
"""

import materials as m
from studio import Model, Texture, item_model

DRUM = (8, 24, 8)
FEED = (8, 8, 0)
VENT = (8, 0, 4.6)
SHELL = m.metal((128, 134, 140), grime=0.24, rivets=5)
BRICK = m.metal((148, 98, 76), grime=0.3, edges=False, settle=0.0)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
PLINTH = m.metal(m.IRON, grime=0.3)
COPPER = m.metal(m.COPPER, grime=0.22, edges=False)
STEEL = m.metal(m.STEEL, grime=0.14, edges=False, settle=0.0)
RED = m.painted((170, 48, 38), chips=0.05, edges=False)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)
HOT = m.metal((236, 104, 34), grime=0.12, rough=0.04, edges=False, settle=0.0)
WHITE = m.metal((255, 255, 255), grime=0.08, rough=0.04, edges=False, settle=0.0)


def pipe(model, name, center, radius, start, end, material, axis="y"):
    face = m.radial(center, axis, [(radius * 0.55, 0.3), (radius, 1.0)], m.IRON, rim=material)
    model.drum(name, center, radius, start, end, face, axis=axis, sides=8)


def body(texture):
    model = Model(texture)
    model.box("plinth", (0.8, 0.05, 1.6), (15.2, 1.6, 15.4), PLINTH)
    model.box("wall_west", (1.4, 1.6, 2), (3.4, 20, 14.6), m.by_face(SHELL, east=BRICK), share=None)
    model.box("wall_east", (12.6, 1.6, 2), (14.6, 20, 14.6), m.by_face(SHELL, west=BRICK), share=None)
    model.box("wall_north", (3.4, 1.6, 2), (12.6, 20, 4), m.by_face(SHELL, south=BRICK))
    model.box("floor", (3.4, 1.6, 4), (12.6, 3, 14.6), m.by_face(SHELL, up=BRICK))
    model.box("lintel", (3.4, 18, 12.8), (12.6, 20, 14.6), SHELL)
    model.box("ceiling", (3.4, 18.6, 4), (12.6, 20, 12.8), BRICK)

    model.box("window_top", (3, 17.4, 14.6), (13, 18.2, 15.1), FRAME, share="window_level")
    model.box("window_sill", (3, 2.8, 14.6), (13, 3.6, 15.1), FRAME, share="window_level")
    model.box("window_west", (3, 3.6, 14.6), (3.8, 17.4, 15.1), FRAME, share="window_side")
    model.box("window_east", (12.2, 3.6, 14.6), (13, 17.4, 15.1), FRAME, share="window_side")
    model.box("window_bar", (7.7, 3.6, 14.65), (8.3, 17.4, 15.0), FRAME)
    model.box("window_rail", (3.8, 10.2, 14.7), (12.2, 10.8, 14.9), FRAME)

    for name, x in (("west", 0.9), ("east", 14.6)):
        for index, y in enumerate((5.4, 11.2, 17)):
            model.box(f"band_{name}_{index}", (x, y, 1.8), (x + 0.5, y + 1, 14.8), FRAME, share="band")

    for name, low, high in (("west", 0, 1.4), ("east", 14.6, 16)):
        model.box(f"heat_port_{name}", (low, 0, 6.6), (high, 2.4, 9.4), COPPER, share="heat_port")

    pipe(model, "feed", FEED, 1.5, 0.9, 2, STEEL, axis="z")
    face = m.radial(FEED, "z", [(1.0, 0.25), (1.6, 1.0), (1.8, 0.7), (2.4, 1.1)], m.IRON)
    model.drum("feed_flange", FEED, 2.1, 0, 0.9, face, axis="z", sides=8)

    model.box("roof", (0.9, 20, 1.6), (15.1, 21.2, 15), FRAME)
    pipe(model, "riser", (8, 0, 8), 1.4, 21.2, 22.2, STEEL)

    for name, x in (("west", 3.4), ("east", 11.2)):
        model.box(f"saddle_{name}", (x, 21.2, 6), (x + 1.4, 22.6, 10), PLINTH, share="saddle")

    shell = m.radial(DRUM, "x", [(1.4, 0.8), (2.6, 1.0)], (150, 156, 162), rim=SHELL)
    model.drum("drum", DRUM, 2.7, 2.2, 13.8, shell, axis="x", sides=8)

    for side, neck, flange in (("west", (0.9, 2.2), (0, 0.9)), ("east", (13.8, 15.1), (15.1, 16))):
        pipe(model, f"neck_{side}", DRUM, 1.5, *neck, STEEL, axis="x")
        face = m.radial(DRUM, "x", [(1.0, 0.25), (1.6, 1.0), (1.8, 0.7), (2.4, 1.1)], m.IRON)
        model.drum(f"outlet_{side}", DRUM, 2.1, *flange, face, axis="x", sides=8)

    pipe(model, "vent", VENT, 0.8, 21.2, 29.4, STEEL)
    pipe(model, "vent_cap", VENT, 1.3, 29.4, 30.2, FRAME)
    pipe(model, "valve_stem", (8, 0, 8), 0.5, 26.7, 28.2, STEEL)
    face = m.radial((8, 0, 8), "y", [(0.6, 0.7), (1.4, 0.3), (1.9, 1.0)], (170, 48, 38), spokes=4, spoke_color=(170, 48, 38), spoke_range=(0.5, 1.6), rim=RED)
    model.drum("valve_wheel", (8, 0, 8), 1.9, 28.2, 28.8, face, axis="y", sides=8)
    gauge = (11.6, 24.4, 0)
    model.drum("gauge", gauge, 1.2, 10.5, 11.4, m.radial(gauge, "z", [(0.8, 1.0)], (226, 222, 206), grime=0.05, rim=BRASS), axis="z", sides=8)
    return model


def coil(texture, material=WHITE):
    model = Model(texture)
    heights = [4.6 + 2.8 * index for index in range(5)]

    for index, y in enumerate(heights):
        model.drum(f"tube_{index}", (8, y, 9), 0.7, 4.4, 11.6, material, axis="x", sides=8)

    for index, (low, high) in enumerate(zip(heights, heights[1:])):
        x = 11 if index % 2 == 0 else 3.8
        model.box(f"bend_{index}", (x, low - 0.6, 8.4), (x + 1.2, high + 0.6, 9.6), material, share=f"bend_{index % 2}")

    model.box("inlet", (3.9, 3.95, 4), (5.1, 5.15, 8.3), material)
    model.box("outlet", (10.95, 15.2, 8.35), (12.15, 18.6, 9.65), material)
    return model


def main():
    texture = Texture("block/steam_cracker/steam_cracker", 256)
    parts = {"body": body(texture), "coil": coil(texture)}
    hot_coil = coil(texture, HOT)
    texture.reserve(*parts.values(), hot_coil)

    for name, model in parts.items():
        print(model.save(f"steam_cracker/{name}"))

    display = {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -3.8, 0], "scale": [0.42, 0.42, 0.42]},
        "ground": {"translation": [0, 2, 0], "scale": [0.22, 0.22, 0.22]},
        "fixed": {"translation": [0, -3, 0], "scale": [0.38, 0.38, 0.38]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1, 0], "scale": [0.26, 0.26, 0.26]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]},
    }
    display["gui"]["rotation"] = [30, 45, 0]
    inventory = Model(texture).extend(parts["body"], hot_coil)
    print(inventory.save("steam_cracker/inventory", display))
    print(texture.save())
    item_model("steam_cracker", "steam_cracker/inventory")


if __name__ == "__main__":
    main()
