"""Models of the Stirling engine. The hot cylinder is on the left, the cold one on the right, the shaft leaves at the back.

python agent-tools/modelstudio/stirling_engine.py
"""

import materials as m
from studio import Model, Texture, item_model

SHAFT = (8, 8, 0)
CYLINDER = (0, 8, 9.1)
CRANK_RADIUS = 1.6

FRAME = m.metal(m.DARK_IRON, grime=0.15)
BASE = m.painted((112, 52, 44), chips=0.05, grime=0.12)
STEEL_X = m.brushed(m.STEEL, "x")
STEEL_Z = m.brushed(m.STEEL, "z")
COPPER = m.metal(m.COPPER, grime=0.16)
FINS = m.fins(m.PALE, 2, horizontal=False)


def body(texture):
    model = Model(texture)
    model.box("base", (1.0, 0, 1.6), (15.0, 1.8, 14.6), BASE)
    model.box("saddle_left", (1.4, 1.8, 7.4), (4.0, 5.2, 10.8), FRAME)
    model.box("saddle_right", (12.0, 1.8, 7.4), (14.6, 5.2, 10.8), FRAME)
    model.box("port_left", (0.0, 1.0, 6.4), (1.0, 5.4, 11.8), COPPER)
    model.box("port_right", (15.0, 1.0, 6.4), (16.0, 5.4, 11.8), COPPER)

    rings = m.radial(CYLINDER, "x", [(1.2, 0.4), (3.0, 1.0)], m.COPPER, rim=COPPER)
    model.drum("hot_cylinder", CYLINDER, 2.9, 2.6, 4.4, rings, axis="x", sides=16)
    collar = m.radial(CYLINDER, "x", [(1.2, 0.4), (3.5, 1.0)], m.IRON)
    model.drum("hot_collar", CYLINDER, 3.4, 4.0, 4.7, collar, axis="x", sides=16)

    cold = m.radial(CYLINDER, "x", [(1.2, 0.4), (3.0, 1.0)], m.PALE, rim=FINS)
    model.drum("cold_cylinder", CYLINDER, 2.9, 11.6, 15.4, cold, axis="x", sides=16)

    for index, x in enumerate((12.2, 13.2, 14.2, 15.2)):
        face = m.radial(CYLINDER, "x", [(3.9, 1.0)], m.PALE)
        model.drum(f"fin_{index}", CYLINDER, 3.8, x, x + 0.35, face, axis="x", sides=16)

    model.drum("cold_collar", CYLINDER, 3.4, 11.3, 12.0, collar, axis="x", sides=16)

    model.box("bearing_post", (6.6, 1.8, 5.2), (9.4, 6.4, 6.6), FRAME)
    bearing = m.radial(SHAFT, "z", [(1.1, 0.4), (2.0, 1.0)], m.BRASS)
    model.drum("bearing", SHAFT, 1.9, 5.0, 6.8, bearing, axis="z", sides=8)
    model.box("plate", (5.4, 0.5, 14.6), (10.6, 1.4, 14.75), m.metal(m.BRASS, settle=0.0))
    return model


def heater(texture):
    model = Model(texture)
    white = m.metal((236, 236, 236), grime=0.0, rough=0.02, edges=False, settle=0.0)
    model.drum("heater", CYLINDER, 3.1, 0.6, 2.6, white, axis="x", sides=16)
    return model


def rotor(texture):
    model = Model(texture)
    model.box("shaft", (7, 7, 0), (9, 9, 7.0), STEEL_Z)
    wheel = m.radial(SHAFT, "z", [(1.8, 0.9), (4.4, 0.4), (5.6, 1.0)], m.IRON, spokes=6, spoke_color=m.IRON,
                     spoke_range=(1.8, 4.4))
    model.drum("flywheel", SHAFT, 5.6, 2.4, 4.4, wheel, axis="z", sides=16)
    crank = m.radial(SHAFT, "z", [(0.8, 0.6), (2.5, 1.0)], m.STEEL)
    model.drum("crank", SHAFT, 2.5, 7.0, 8.2, crank, axis="z", sides=16)
    model.box("pin", (8 + CRANK_RADIUS - 0.6, 7.4, 8.2), (8 + CRANK_RADIUS + 0.6, 8.6, 9.9), m.metal(m.BRASS, settle=0.0))
    return model


def yoke(texture):
    """The middle position. It moves along x with the crank pin."""
    model = Model(texture)
    model.box("rod_left", (2.4, 7.5, 8.6), (6.6, 8.5, 9.6), STEEL_X)
    model.box("rod_right", (9.4, 7.5, 8.6), (13.6, 8.5, 9.6), STEEL_X)
    model.box("bar_left", (6.6, 5.2, 8.5), (7.35, 10.8, 9.7), STEEL_X)
    model.box("bar_right", (8.65, 5.2, 8.5), (9.4, 10.8, 9.7), STEEL_X)
    model.box("bridge_top", (7.35, 10.1, 8.5), (8.65, 10.8, 9.7), STEEL_X)
    model.box("bridge_bottom", (7.35, 5.2, 8.5), (8.65, 5.9, 9.7), STEEL_X)
    return model


def main():
    texture = Texture("block/stirling_engine/stirling_engine", size=256, density=3)
    parts = {"body": body(texture), "heater": heater(texture), "rotor": rotor(texture), "yoke": yoke(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"stirling_engine/{name}"))

    inventory = Model(texture).extend(parts["body"], parts["heater"], parts["rotor"])
    inventory.extend(parts["yoke"], offset=(CRANK_RADIUS, 0, 0))
    print(inventory.save("stirling_engine/inventory"))
    print(texture.save())
    item_model("stirling_engine", "stirling_engine/inventory")


if __name__ == "__main__":
    main()
