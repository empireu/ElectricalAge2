"""Models of the cooling fan. The head turns around the x axis, and it blows towards the back.

python agent-tools/modelstudio/cooling_fan.py
"""

import materials as m
from studio import Model, Texture, item_model

PIVOT = (8, 8.5, 8)
PAINT = (74, 98, 122)

FRAME = m.metal(m.DARK_IRON, grime=0.15)
SHELL = m.painted(PAINT, chips=0.05, grime=0.12)
BLADE = m.metal(m.PALE, grime=0.08)
BARS = m.metal(m.STEEL, grime=0.08, edges=False)


def stand(texture):
    model = Model(texture)
    model.box("foot_left", (0.6, 0, 1.5), (3.0, 1.3, 14.5), FRAME, share="foot")
    model.box("foot_right", (13.0, 0, 1.5), (15.4, 1.3, 14.5), FRAME, share="foot")
    model.box("crossbeam", (3.0, 0.1, 6.6), (13.0, 1.1, 9.4), FRAME)
    model.box("post_left", (0.6, 1.3, 6.8), (1.5, 10.2, 9.2), FRAME, share="post")
    model.box("post_right", (14.5, 1.3, 6.8), (15.4, 10.2, 9.2), FRAME, share="post")
    model.box("port_left", (0.0, 1.4, 6.2), (0.6, 4.4, 9.8), m.metal(m.COPPER, grime=0.14), share="port")
    model.box("port_right", (15.4, 1.4, 6.2), (16.0, 4.4, 9.8), m.metal(m.COPPER, grime=0.14), share="port")
    model.box("signal_cable", (7.5, 0, 9.4), (8.5, 0.6, 14.4), m.metal(m.RUBBER, edges=False, settle=0.0))
    model.box("signal_terminal", (7.0, 0, 14.4), (9.0, 1.6, 16.0), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def head(texture):
    model = Model(texture)
    face = m.radial(PIVOT, "z", [(5.5, 0.32), (6.3, 1.0)], PAINT, grime=0.1, rim=SHELL)
    model.drum("shell", PIVOT, 6.2, 5.0, 11.4, face, axis="z", sides=16)
    rim = m.radial(PIVOT, "z", [(5.4, 0.3), (6.6, 1.0)], m.IRON)
    model.drum("lip", PIVOT, 6.45, 9.8, 10.6, rim, axis="z", sides=16)

    motor = m.radial(PIVOT, "z", [(0.8, 0.6), (2.4, 1.0)], m.IRON)
    model.drum("motor", PIVOT, 2.3, 11.4, 13.4, motor, axis="z", sides=8)

    model.box("pin_left", (1.5, 7.7, 7.2), (2.4, 9.3, 8.8), BARS, share="pin")
    model.box("pin_right", (13.6, 7.7, 7.2), (14.5, 9.3, 8.8), BARS, share="pin")

    for index, offset in enumerate((-4.0, -2.0, 0.0, 2.0, 4.0)):
        length = (5.9 ** 2 - offset ** 2) ** 0.5
        y = PIVOT[1] + offset
        model.box(f"bar_{index}", (8 - length, y - 0.16, 3.1), (8 + length, y + 0.16, 3.4), BARS)

    model.box("cage_top", (7.5, 14.0, 3.0), (8.5, 14.5, 5.0), BARS)
    model.box("cage_bottom", (7.5, 2.5, 3.0), (8.5, 3.0, 5.0), BARS)
    model.box("cage_post", (7.7, 2.8, 3.4), (8.3, 14.2, 3.7), BARS)
    return model


def blades(texture):
    model = Model(texture)
    hub = m.radial(PIVOT, "z", [(0.7, 0.6), (1.4, 1.0)], m.IRON)
    model.drum("hub", PIVOT, 1.3, 3.8, 5.0, hub, axis="z", sides=8)

    for index, angle in enumerate((0.0, 45.0)):
        rotation = ("z", angle, PIVOT) if angle else None
        depth = 4.0 + 0.2 * index
        model.box(f"blade_x_{index}", (3.0, 7.6, depth), (13.0, 9.4, depth + 0.15), BLADE, rotation)
        model.box(f"blade_y_{index}", (7.1, 3.5, depth + 0.4), (8.9, 13.5, depth + 0.55), BLADE, rotation)

    return model


def main():
    texture = Texture("block/cooling_fan/cooling_fan", size=256, density=3)
    parts = {"stand": stand(texture), "head": head(texture), "blades": blades(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"cooling_fan/{name}"))

    print(Model(texture).extend(*parts.values()).save("cooling_fan/inventory"))
    print(texture.save())
    item_model("cooling_fan", "cooling_fan/inventory")


if __name__ == "__main__":
    main()
