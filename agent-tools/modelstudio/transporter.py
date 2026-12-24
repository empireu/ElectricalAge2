"""Models of the transporter: a console, a pad of 3x3 blocks behind it, their glowing parts, and the destination card.

The pad is modelled around its own middle block and saved LIFT lower, because models may only span from -16 to 32.
The game moves it 2 blocks back and LIFT up.
The glowing parts are painted in shades of gray, the game gives them their color.

python agent-tools/modelstudio/transporter.py
"""

import numpy as np
from PIL import Image

import materials as m
from render import ASSETS
from studio import LoweredModel, Model, Texture, item_model

LIFT = 16
CENTER = (8, 0, 8)
PAINT = (222, 224, 222)

FRAME = m.metal(m.DARK_IRON, grime=0.18)
CASTING = m.metal((92, 98, 104), grime=0.16, rivets=9)
SHELL = m.metal(PAINT, grime=0.1, settle=0.06)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
DECK = m.metal((104, 110, 116), grime=0.14)

DESK = [
    "....................",
    ".kkkkkkkkkkkk..rr...",
    ".k..........k..rr...",
    ".k..........k.......",
    ".k..........k..g.g..",
    ".k..........k.......",
    ".k..........k..o.o..",
    ".kkkkkkkkkkkk.......",
    "....................",
    ".wwwwwwwwwwwwwwwwww.",
    ".w.w.w.w.w.w.w.w.w..",
    ".wwwwwwwwwwwwwwwwww.",
    "....................",
]

SCREEN = [
    "..bbb.....",
    ".b...b..c.",
    ".b.c.b.ccc",
    ".b...b..c.",
    "..bbb.....",
]

CARD = [
    "................",
    "................",
    "................",
    ".kkkkkkkkkkkkkk.",
    ".kwwwwwwwwwwwwk.",
    ".kwddddddddddwk.",
    ".kwwwwwwwwwwwwk.",
    ".kwyyywwbbbbwwk.",
    ".kwyoywwbccbwwk.",
    ".kwyyywwbccbwwk.",
    ".kwwwwwwbbbbwwk.",
    ".kwggwgwwwwwwsk.",
    ".kssssssssssssk.",
    ".kkkkkkkkkkkkkk.",
    "................",
    "................",
]

CARD_COLORS = {
    "k": (40, 46, 52), "w": (214, 220, 222), "s": (164, 172, 176), "d": (60, 66, 72), "y": (226, 184, 72),
    "o": (164, 122, 34), "b": (48, 132, 150), "c": (128, 236, 246), "g": (120, 128, 132),
}


def gray(value):
    return value, value, value


def flat(value):
    def paint(surface):
        return np.full((surface.height, surface.width, 3), float(value))

    return paint


def emitter_plate(surface):
    """Bright rings and eight spokes on a dark plate."""
    dx = surface.position[..., 0] - CENTER[0]
    dz = surface.position[..., 2] - CENTER[2]
    distance = np.hypot(dx, dz)
    angle = np.arctan2(dz, dx)
    value = np.full(distance.shape, 26.0)

    for radius, width, brightness in ((3.2, 0.7, 255), (8.0, 0.55, 210), (13.4, 0.55, 210), (17.2, 0.8, 255)):
        value[np.abs(distance - radius) < width] = brightness

    phase = (angle * 8 / (2 * np.pi)) % 1.0
    spoke = np.minimum(phase, 1.0 - phase) * 2 * np.pi / 8 * distance < 0.4
    value[spoke & (distance > 8.0) & (distance < 13.4)] = 170
    value[distance < 1.4] = 255
    return np.repeat(value[..., None], 3, axis=-1)


def console(texture):
    model = Model(texture)
    model.box("foot", (1, 0.1, 2), (15, 1.4, 15), FRAME)
    model.box("column", (2.6, 1.4, 4), (13.4, 9, 12.4), SHELL)
    model.box("grille", (4.4, 2.6, 12.4), (11.6, 7.4, 12.7), m.fins(m.DARK_IRON, 3), omit=("north",))
    model.box("stripe", (2.4, 7.8, 3.8), (13.6, 8.6, 12.6), m.metal((60, 130, 148), edges=False, settle=0.0))

    legend = {
        "k": (24, 26, 28), "r": (196, 52, 40), "g": (70, 150, 74), "o": (214, 140, 40), "w": (120, 128, 134),
    }
    desk = m.decal(m.metal((186, 190, 190), grime=0.08), DESK, legend, ("up",))
    tilt = ("x", 22.5, (8, 10, 8))
    model.box("desk", (1.6, 8.6, 1.8), (14.4, 10.6, 14.4), m.by_face(SHELL, up=desk), rotate=tilt)
    model.box("card_slot", (10.4, 10.6, 9.6), (13.4, 11.4, 10.8), m.metal(m.BRASS, settle=0.0), rotate=tilt)

    model.box("mast", (2.6, 11, 2), (3.8, 16.4, 3.2), FRAME)
    model.box("mast_cap", (2.2, 17.8, 1.6), (4.2, 18.4, 3.6), FRAME)

    for name, low, high, color in (("positive", 0, 1.4, m.RED), ("negative", 14.6, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0, 15), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    model.box("conduit", (5, 0, -0.5), (11, 3, 4), m.fins(m.DARK_IRON, 2, horizontal=False))
    return model


def console_light(texture):
    model = Model(texture)
    screen = m.decal(flat(60), SCREEN, {"b": gray(255), "c": gray(220)}, ("up",))
    # The screen sits in the frame that is painted on the desk:
    model.box("screen", (4.1, 10.6, 5.8), (9.1, 10.7, 8.3), screen, rotate=("x", 22.5, (8, 10, 8)), omit=("down",))
    model.box("lamp", (2.5, 16.4, 1.9), (3.9, 17.8, 3.3), flat(255))
    return model


def pad(texture):
    model = LoweredModel(texture, LIFT)
    model.box("base", (-15, 0, -15), (31, 2.4, 31), FRAME)
    model.box("body", (-15.8, 2.4, -15.8), (31.8, 6.2, 31.8), m.by_face(CASTING, up=FRAME))

    for name, low, high in (
        ("north", (-10, 2.9, -16), (26, 5.7, -15.8)), ("south", (-10, 2.9, 31.8), (26, 5.7, 32)),
        ("west", (-16, 2.9, -10), (-15.8, 5.7, 26)), ("east", (31.8, 2.9, -10), (32, 5.7, 26)),
    ):
        model.box(f"vents_{name}", low, high, m.fins(m.DARK_IRON, 3, horizontal=False), share="vents")

    model.box("deck", (-16, 6.2, -16), (32, 7.9, 32), DECK)

    for index, (x, z) in enumerate(((-16, -16), (26, -16), (-16, 26), (26, 26))):
        inward_x, inward_z = (1 if x < 8 else -1), (1 if z < 8 else -1)
        middle_x, middle_z = x + 3, z + 3
        model.box(f"socket_{index}", (x, 7.9, z), (x + 6, 12, z + 6), FRAME, share="socket")
        model.box(f"shaft_{index}", (x + 1, 12, z + 1), (x + 5, 36, z + 5), SHELL, share="shaft")
        model.box(f"band_{index}", (x + 0.8, 22, z + 0.8), (x + 5.2, 23.4, z + 5.2), m.metal((60, 130, 148), edges=False), share="band")
        model.box(f"head_{index}", (x + 0.4, 36, z + 0.4), (x + 5.6, 43, z + 5.6), CASTING, share="head")
        model.box(f"crown_{index}", (x + 1.4, 43, z + 1.4), (x + 4.6, 45, z + 4.6), FRAME, share="crown")

        # The arm points at the middle of the pad:
        turn = ("y", -45 if inward_x == inward_z else 45, (middle_x, 0, middle_z))

        for name, near, far, low, high, half, material in (
            ("arm", 2, 7.4, 38.6, 41, 1.1, COPPER),
            ("holder", 7.4, 8.2, 37.4, 41.8, 1.9, FRAME),
            ("hood", 8.2, 11.6, 41.4, 42.2, 1.9, FRAME),
        ):
            low_x, high_x = sorted((middle_x + near * inward_x, middle_x + far * inward_x))
            model.box(
                f"{name}_{index}", (low_x, low, middle_z - half), (high_x, high, middle_z + half),
                material, rotate=turn, share=name
            )

    return model


def pad_light(texture):
    model = LoweredModel(texture, LIFT)
    plate = m.by_face(flat(40), up=emitter_plate)
    model.drum("plate", (8, 0, 8), 18.4, 7.9, 8.1, plate, axis="y", sides=16, omit=("down",))

    for index, (x, z) in enumerate(((-13, -13), (29, -13), (-13, 29), (29, 29))):
        inward_x, inward_z = (1 if x < 8 else -1), (1 if z < 8 else -1)
        turn = ("y", -45 if inward_x == inward_z else 45, (x, 0, z))
        low_x, high_x = sorted((x + 8.2 * inward_x, x + 11.2 * inward_x))
        model.box(f"emitter_{index}", (low_x, 38.2, z - 1.5), (high_x, 41.4, z + 1.5), flat(255), rotate=turn, share="emitter")

        for part, (low, high) in enumerate(((13, 21), (24.4, 35))):
            low_x, high_x = sorted((x + 2 * inward_x, x + 2.08 * inward_x))
            model.box(f"strip_x_{index}_{part}", (low_x, low, z - 0.5), (high_x, high, z + 0.5), flat(180), share="strip")
            low_z, high_z = sorted((z + 2 * inward_z, z + 2.08 * inward_z))
            model.box(f"strip_z_{index}_{part}", (x - 0.5, low, low_z), (x + 0.5, high, high_z), flat(180), share="strip")

    return model


def card():
    image = np.zeros((16, 16, 4), dtype=np.uint8)

    for y, line in enumerate(CARD):
        for x, symbol in enumerate(line):
            if symbol in CARD_COLORS:
                image[y, x] = (*CARD_COLORS[symbol], 255)

    Image.fromarray(image, "RGBA").save(ASSETS / "eln2/textures/item/transporter_card.png")
    (ASSETS / "eln2/models/item/transporter_card.json").write_text(
        '{\n    "parent": "item/generated",\n    "textures": {\n        "layer0": "eln2:item/transporter_card"\n    }\n}\n',
        encoding="utf-8", newline="\n"
    )


def main():
    texture = Texture("block/transporter/transporter", size=512, density=2)
    parts = {
        "console": console(texture),
        "console_light": console_light(texture),
        "pad": pad(texture),
        "pad_light": pad_light(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"transporter/{name}"))

    scale = 0.62
    inventory = Model(texture)
    inventory.extend(parts["pad"], parts["pad_light"], offset=(8 * (1 - scale), LIFT * scale, -2.6), scale=scale)
    inventory.extend(parts["console"], parts["console_light"], offset=(8 * (1 - scale), 0, 17.2), scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.22] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.22] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.18] * 3},
        "gui": {"rotation": [28, 145, 0], "translation": [0, -0.6, 0], "scale": [0.37] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.34] * 3},
    }
    print(inventory.save("transporter/inventory", display=display))
    print(texture.save())
    card()


if __name__ == "__main__":
    main()
    item_model("transporter", "transporter/inventory")
