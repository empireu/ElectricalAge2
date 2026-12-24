"""Model of the chainsaw. The guide bar points north, towards negative z.

python agent-tools/modelstudio/chainsaw.py
"""

import materials as m
from studio import DISPLAY, Model, Texture, item_model

BAR_HEIGHT = 7.4
NOSE = -7.0
HOUSING_FRONT = 9.5
CHAIN = (48, 49, 52)
TOOTH_PITCH = 2.1

FRAME = m.metal(m.DARK_IRON, grime=0.14)
BODY = m.painted(m.ORANGE, chips=0.06, grime=0.1)
STEEL = m.brushed(m.STEEL, "z")
LINKS = m.fins(CHAIN, 2, horizontal=False)
GRIP = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)


def chainsaw(texture):
    x = 8.0
    model = Model(texture)
    nose = (x, BAR_HEIGHT, NOSE)

    model.box("guide_bar", (x - 0.3, BAR_HEIGHT - 1.4, NOSE), (x + 0.3, BAR_HEIGHT + 1.4, HOUSING_FRONT), STEEL)

    links = m.by_face(LINKS, up=m.fins(CHAIN, 2), down=m.fins(CHAIN, 2))
    model.box("chain_top", (x - 0.45, BAR_HEIGHT + 1.4, NOSE), (x + 0.45, BAR_HEIGHT + 1.85, HOUSING_FRONT), links)
    model.box("chain_bottom", (x - 0.45, BAR_HEIGHT - 1.85, NOSE), (x + 0.45, BAR_HEIGHT - 1.4, HOUSING_FRONT), links)

    sprocket = m.radial(nose, "x", [(1.3, 1.0), (1.85, 0.32)], m.STEEL, grime=0.08, rim=m.metal(CHAIN, edges=False))
    model.drum("nose", nose, 1.8, x - 0.4, x + 0.4, sprocket, axis="x", sides=16)

    tooth = m.metal(m.PALE, grime=0.05, edges=False, settle=0.0)

    for index in range(7):
        start = NOSE + 1.0 + index * TOOTH_PITCH
        model.box(f"tooth_top_{index}", (x - 0.25, BAR_HEIGHT + 1.85, start),
                  (x + 0.25, BAR_HEIGHT + 2.2, start + 0.6), tooth)
        model.box(f"tooth_bottom_{index}", (x - 0.25, BAR_HEIGHT - 2.2, start + 1.0),
                  (x + 0.25, BAR_HEIGHT - 1.85, start + 1.6), tooth)

    model.box("housing", (x - 2.4, BAR_HEIGHT - 2.6, HOUSING_FRONT), (x + 2.4, BAR_HEIGHT + 2.4, 18.0), BODY)
    model.box("sole", (x - 2.0, BAR_HEIGHT - 3.2, HOUSING_FRONT + 0.4), (x + 2.0, BAR_HEIGHT - 2.6, 17.4), FRAME)
    model.box("chain_cover", (x + 2.4, BAR_HEIGHT - 2.0, HOUSING_FRONT + 0.4), (x + 2.9, BAR_HEIGHT + 1.7, 16.2), FRAME)
    model.box("spikes", (x - 1.8, BAR_HEIGHT - 2.4, HOUSING_FRONT - 0.7), (x - 0.7, BAR_HEIGHT + 0.4, HOUSING_FRONT),
              STEEL)

    motor = (x, BAR_HEIGHT, 13.4)
    cap = m.radial(motor, "x", [(0.6, 0.5), (1.3, 0.9), (1.75, 0.65)], m.IRON, grime=0.1, rim=FRAME)
    model.drum("motor", motor, 1.75, x - 3.4, x - 2.4, cap, axis="x", sides=8)

    model.box("battery", (x - 1.7, BAR_HEIGHT + 2.4, 12.6), (x + 1.7, BAR_HEIGHT + 4.0, 17.4), m.painted(m.BLUE))
    model.box("battery_strap", (x - 1.85, BAR_HEIGHT + 2.4, 14.4), (x + 1.85, BAR_HEIGHT + 4.15, 15.2), FRAME)

    model.box("hand_guard", (x - 2.6, BAR_HEIGHT + 2.4, 8.4), (x + 2.6, BAR_HEIGHT + 6.0, 8.9), FRAME,
              ("x", -22.5, (x, BAR_HEIGHT + 2.4, 8.9)))
    model.box("front_post_left", (x - 2.3, BAR_HEIGHT + 2.4, 10.6), (x - 1.6, BAR_HEIGHT + 5.6, 11.4), GRIP)
    model.box("front_post_right", (x + 1.6, BAR_HEIGHT + 2.4, 10.6), (x + 2.3, BAR_HEIGHT + 5.6, 11.4), GRIP)
    model.box("front_handle", (x - 2.3, BAR_HEIGHT + 5.6, 10.5), (x + 2.3, BAR_HEIGHT + 6.4, 11.5), GRIP)

    model.box("rear_handle_top", (x - 0.8, BAR_HEIGHT + 0.6, 18.0), (x + 0.8, BAR_HEIGHT + 2.0, 23.0), GRIP)
    model.box("rear_handle_bottom", (x - 0.8, BAR_HEIGHT - 2.6, 18.0), (x + 0.8, BAR_HEIGHT - 1.6, 23.0), GRIP)
    model.box("rear_handle_end", (x - 0.8, BAR_HEIGHT - 1.6, 21.7), (x + 0.8, BAR_HEIGHT + 0.6, 23.0), GRIP)
    model.box("trigger", (x - 0.25, BAR_HEIGHT - 0.1, 18.8), (x + 0.25, BAR_HEIGHT + 0.6, 19.6), STEEL)

    return model


def main():
    texture = Texture("block/chainsaw", size=128, density=3)
    first_person = {"rotation": [0, 4, 0], "translation": [0.5, 2.0, 0.5], "scale": [0.62] * 3}
    third_person = {"rotation": [72, 0, 0], "translation": [0, 3.4, 1.4], "scale": [0.72] * 3}

    display = {
        **DISPLAY,
        "firstperson_righthand": first_person,
        "firstperson_lefthand": first_person,
        "thirdperson_righthand": third_person,
        "thirdperson_lefthand": third_person,
        "ground": {"translation": [0, 3, 0], "scale": [0.45] * 3},
        "gui": {"rotation": [20, 125, 0], "translation": [0, 0.2, 0], "scale": [0.6] * 3},
        "fixed": {"rotation": [0, 90, 0], "scale": [0.7] * 3},
    }

    print(chainsaw(texture).save("chainsaw", display))
    item_model("chainsaw", "chainsaw")
    print(texture.save())


if __name__ == "__main__":
    main()
