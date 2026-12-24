"""Models of the suction collector. The inlet is on top, the outlet is at the back.

python agent-tools/modelstudio/suction_collector.py
"""

import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
PAINT = (166, 116, 40)

FRAME = m.metal(m.DARK_IRON, grime=0.15)
BODY = m.painted(PAINT, chips=0.05, grime=0.12)
LOUVERS = m.fins(m.IRON, 2)
DARK = m.metal((30, 31, 33), grime=0.05, edges=False, settle=0.0)
BLADE = m.metal(m.PALE, grime=0.08)


def body(texture):
    model = Model(texture)
    model.box("base", (0.5, 0, 0.5), (15.5, 1.2, 15.5), FRAME)
    model.box("housing", (1.2, 1.2, 1.2), (14.8, 9.0, 14.8), m.by_face(BODY, up=DARK))

    model.box("louvers_front", (3.6, 2.6, 14.8), (12.4, 7.4, 15.2), LOUVERS)
    model.box("outlet", (3.4, 2.0, 0), (12.6, 8.2, 1.2), FRAME)
    model.box("outlet_opening", (4.4, 2.8, -0.04), (11.6, 7.4, 0.5), DARK)

    for side, low, high in (("left", 0.4, 1.2), ("right", 14.8, 15.6)):
        model.box(f"port_{side}", (low, 3.0, 5.4), (high, 7.0, 10.6), m.metal(m.COPPER, grime=0.14))

    # Rim of the inlet:
    model.box("rim_west", (0.6, 9.0, 0.6), (2.0, 14.4, 15.4), BODY)
    model.box("rim_east", (14.0, 9.0, 0.6), (15.4, 14.4, 15.4), BODY)
    model.box("rim_north", (2.0, 9.0, 0.6), (14.0, 14.4, 2.0), BODY)
    model.box("rim_south", (2.0, 9.0, 14.0), (14.0, 14.4, 15.4), BODY)

    for index, x in enumerate((4.0, 6.0, 8.0, 10.0, 12.0)):
        model.box(f"bar_{index}", (x - 0.25, 13.6, 2.0), (x + 0.25, 14.1, 14.0), FRAME, share="bar")

    model.box("cross_bar", (2.0, 13.3, 7.6), (14.0, 13.6, 8.4), FRAME)
    return model


def fan(texture):
    model = Model(texture)
    hub = m.radial(CENTER, "y", [(0.6, 0.6), (1.7, 1.0)], m.IRON)
    model.drum("hub", CENTER, 1.6, 9.1, 12.4, hub, axis="y", sides=8)

    for index, angle in enumerate((0.0, 45.0)):
        rotation = ("y", angle, CENTER) if angle else None
        height = 10.6 + 0.3 * index
        model.box(f"blade_x_{index}", (2.6, height, 7.1), (13.4, height + 0.25, 8.9), BLADE, rotation)
        model.box(f"blade_z_{index}", (7.1, height + 0.6, 2.6), (8.9, height + 0.85, 13.4), BLADE, rotation)

    return model


def main():
    texture = Texture("block/suction_collector/suction_collector", size=256, density=3)
    parts = {"body": body(texture), "fan": fan(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"suction_collector/{name}"))

    print(Model(texture).extend(*parts.values()).save("suction_collector/inventory"))
    print(texture.save())
    item_model("suction_collector", "suction_collector/inventory")


if __name__ == "__main__":
    main()
