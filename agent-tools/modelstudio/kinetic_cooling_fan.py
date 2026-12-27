"""Models of the kinetic cooling fan. The shaft runs along the x axis at a height of 8. The head turns around it, and it blows towards the back.

python agent-tools/modelstudio/kinetic_cooling_fan.py
"""

import cooling_fan
import materials as m
from studio import Model, Texture, item_model

PIVOT = (8, 8, 8)
PAINT = (128, 62, 46)

FRAME = m.metal(m.DARK_IRON, grime=0.15)
SHELL = m.painted(PAINT, chips=0.05, grime=0.12)
CASTING = m.metal(m.IRON, grime=0.14)
BARS = m.metal(m.STEEL, grime=0.08, edges=False)
SHAFT_STEEL = m.brushed(m.STEEL, axis="x")


def stand(texture):
    model = Model(texture)
    model.box("foot_left", (0.6, 0, 1.5), (3.0, 1.3, 14.5), FRAME, share="foot")
    model.box("foot_right", (13.0, 0, 1.5), (15.4, 1.3, 14.5), FRAME, share="foot")
    model.box("crossbeam", (3.0, 0.1, 6.6), (13.0, 1.1, 9.4), FRAME)
    model.box("post_left", (0.5, 1.3, 6.5), (1.5, 8, 9.5), FRAME, share="post")
    model.box("post_right", (14.5, 1.3, 6.5), (15.5, 8, 9.5), FRAME, share="post")

    bearing = m.radial(PIVOT, "x", [(1.3, 0.35), (1.8, 0.75), (2.4, 1.0)], m.PALE)
    model.drum("bearing_left", PIVOT, 2.3, 0.2, 1.7, bearing, axis="x", sides=8)
    model.drum("bearing_right", PIVOT, 2.3, 14.3, 15.8, bearing, axis="x", sides=8)
    return model


def shaft(texture):
    model = Model(texture)
    model.box("shaft", (0, 7, 7), (16, 9, 9), SHAFT_STEEL)

    collar = m.radial(PIVOT, "x", [(1.2, 0.7), (1.9, 1.0)], m.IRON, spokes=4)
    model.drum("collar_left", PIVOT, 1.7, 2.6, 3.6, collar, axis="x", sides=8)
    model.drum("collar_right", PIVOT, 1.7, 12.4, 13.4, collar, axis="x", sides=8)
    return model


def head(texture):
    model = Model(texture)
    face = m.radial(PIVOT, "z", [(5.5, 0.32), (6.3, 1.0)], PAINT, grime=0.1, rim=SHELL)
    model.drum("ring", PIVOT, 6.2, 5.0, 6.4, face, axis="z", sides=16)

    model.box("gearbox", (5.6, 5.4, 6.4), (10.4, 10.6, 11.0), CASTING)
    model.box("gearbox_lid", (6.2, 6.0, 11.0), (9.8, 10.0, 11.5), SHELL)
    model.box("gearbox_flange_left", (5.0, 6.2, 6.6), (5.6, 9.8, 10.2), CASTING, share="flange")
    model.box("gearbox_flange_right", (10.4, 6.2, 6.6), (11.0, 9.8, 10.2), CASTING, share="flange")
    model.box("rib_top", (7.4, 10.6, 6.4), (8.6, 13.4, 7.2), FRAME, share="rib")
    model.box("rib_bottom", (7.4, 2.6, 6.4), (8.6, 5.4, 7.2), FRAME, share="rib")

    for index, offset in enumerate((-4.0, -2.0, 0.0, 2.0, 4.0)):
        length = (5.9 ** 2 - offset ** 2) ** 0.5
        y = PIVOT[1] + offset
        model.box(f"bar_{index}", (8 - length, y - 0.16, 3.1), (8 + length, y + 0.16, 3.4), BARS)

    model.box("cage_top", (7.5, 13.5, 3.0), (8.5, 14.0, 5.0), BARS)
    model.box("cage_bottom", (7.5, 2.0, 3.0), (8.5, 2.5, 5.0), BARS)
    model.box("cage_post", (7.7, 2.3, 3.4), (8.3, 13.7, 3.7), BARS)
    return model


def blades(texture):
    return Model(texture).extend(cooling_fan.blades(texture), offset=(0, PIVOT[1] - cooling_fan.PIVOT[1], 0))


def main():
    texture = Texture("block/kinetic_cooling_fan/kinetic_cooling_fan", size=256, density=3)
    parts = {"stand": stand(texture), "shaft": shaft(texture), "head": head(texture), "blades": blades(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"kinetic_cooling_fan/{name}"))

    print(Model(texture).extend(*parts.values()).save("kinetic_cooling_fan/inventory"))
    print(texture.save())
    item_model("kinetic_cooling_fan", "kinetic_cooling_fan/inventory")


if __name__ == "__main__":
    main()
