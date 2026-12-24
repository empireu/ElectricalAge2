"""Models of the fertilizer plant and the sprinkler, and the texture of the fertilizer.

The compressor of the plant stands in the block of the machine and faces south, towards the player. The reactor is
modelled in its own block, which the game places one block further north. There is one piston, which the game shows
twice.

python agent-tools/modelstudio/agriculture.py
"""

import json

import numpy as np
from PIL import Image

import materials as m
from render import ASSETS
from studio import Model, Texture, item_model

BODY_COLOR = (86, 118, 62)
CREAM = (206, 200, 176)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BODY = m.painted(BODY_COLOR, grime=0.16)
VESSEL = m.painted(CREAM, grime=0.2, chips=0.03)
BAND = m.metal(m.STEEL, grime=0.18, edges=False)
ROD = m.brushed(m.PALE, axis="y")
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)

PANEL = [
    "..............",
    ".ggggg..rr.kk.",
    ".gwwwg..rr.kk.",
    ".gwkwg........",
    ".gwwwg..bb.kk.",
    ".ggggg..bb.kk.",
    "..............",
]

PANEL_COLORS = {
    "g": (52, 54, 54), "w": (222, 214, 190), "k": (36, 36, 38), "r": (186, 52, 42), "b": (70, 104, 150),
}

SACK = [
    "................",
    "......dddd......",
    ".....dllhdd.....",
    "......dddd......",
    ".....dlhhld.....",
    "....dlhhhhld....",
    "...dlhhhhhhld...",
    "...dlhhhhghld...",
    "..dlhhgghgghld..",
    "..dlhhgeggehmd..",
    "..dlhhhgeghhmd..",
    "..dlhhhhehhhmd..",
    "..dlhhhhehhmmd..",
    "..ddlhhhhhmmdd..",
    "...dddmmmmddd...",
    ".....dddddd.....",
]

SACK_COLORS = {
    "d": (92, 74, 48), "l": (196, 172, 124), "h": (214, 194, 150), "m": (168, 142, 98),
    "g": (92, 154, 58), "e": (58, 108, 40),
}


def compressor(texture):
    model = Model(texture)
    model.box("plinth", (0.8, 0.1, 0.4), (15.2, 1.6, 15), FRAME)
    model.box("body", (1.6, 1.6, 0), (14.4, 10, 14), m.decal(BODY, PANEL, PANEL_COLORS, ("south",), offset=(5, 3)))
    model.box("lid", (1.2, 10, 0), (14.8, 11, 14.4), m.by_face(FRAME, up=m.metal(BODY_COLOR, grime=0.18, rivets=6)))

    for name, x in (("left", 5), ("right", 11)):
        center = (x, 0, 7)
        model.drum(f"cylinder_{name}", center, 2.2, 11, 13, m.fins(m.IRON, 2), axis="y", sides=8)

    for name, low, high, color in (("positive", 0, 1.8, m.RED), ("negative", 14.2, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0, 15), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def piston(texture):
    model = Model(texture)
    model.box("piston_rod", (4.4, 11.4, 6.4), (5.6, 15.2, 7.6), ROD)
    model.box("piston_head", (3.6, 15.2, 5.6), (6.4, 16.4, 8.4), m.metal(m.BRASS, grime=0.12))
    return model


def reactor(texture):
    model = Model(texture)
    center = (8, 0, 8)
    model.box("reactor_base", (0.4, 0.1, 0.4), (15.6, 2, 15.6), FRAME)

    shell = m.radial(center, "y", [(3, 1.05), (6, 1.0)], CREAM, rim=VESSEL)
    model.drum("reactor_shell", center, 6, 2, 28, shell, axis="y", sides=16)
    model.drum("reactor_dome", center, 4.6, 28, 29.6, shell, axis="y", sides=16)

    for index, height in enumerate((6, 14.5, 23)):
        model.drum(f"reactor_band_{index}", center, 6.3, height, height + 1.6, BAND, axis="y", sides=16)

    # The feed line runs up the left side and enters at the top:
    model.box("feed_riser", (0.6, 2, 7.2), (2.2, 30.6, 8.8), COPPER)
    model.box("feed_top", (2.2, 29, 7.2), (6, 30.6, 8.8), COPPER)
    model.box("feed_flange", (0.2, 16, 6.8), (2.6, 17.4, 9.2), FRAME)
    model.box("safety_valve", (7.2, 29.6, 7.2), (8.8, 31.6, 8.8), m.metal(m.RED, grime=0.1))

    model.box("chute", (13.4, 2, 5), (15.8, 8, 11), m.painted(BODY_COLOR, grime=0.2))
    model.box("chute_mouth", (15.4, 2.6, 5.8), (15.9, 7, 10.2), m.metal((30, 30, 32), edges=False, settle=0.0))
    return model


def sprinkler(texture):
    core = Model(texture)
    center = (8, 0, 8)
    core.box("foot", (4, 0, 4), (12, 1, 12), FRAME)
    core.box("leg", (7, 1, 7), (9, 6, 9), m.metal(m.STEEL, grime=0.2))
    core.drum("hub", center, 2.6, 6, 10, m.radial(center, "y", [(1.6, 1.1), (2.6, 0.95)], m.BRASS), axis="y", sides=8)
    core.box("riser", (7.3, 10, 7.3), (8.7, 13.2, 8.7), m.metal(m.STEEL, grime=0.16))
    core.box("nozzle_arm", (5.4, 13.2, 7.4), (10.6, 14.4, 8.6), m.metal(m.BRASS, grime=0.14))
    core.box("nozzle_left", (4.4, 13.4, 7.2), (5.4, 15, 8.8), m.metal(m.GREEN), share="nozzle")
    core.box("nozzle_right", (10.6, 13.4, 7.2), (11.6, 15, 8.8), m.metal(m.GREEN), share="nozzle")

    side = Model(texture)
    side.box("stub_side", (6.8, 6.8, 0), (9.2, 9.2, 5.5), m.metal(m.STEEL, grime=0.2), omit=("south",))

    down = Model(texture)
    down.box("stub_down", (6.6, 0, 6.6), (9.4, 1.4, 9.4), m.metal(m.STEEL, grime=0.2), omit=("up",))
    return core, side, down


def draw_sack():
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    noise = np.random.default_rng(3).uniform(0.94, 1.06, (16, 16))

    for y, row in enumerate(SACK):
        for x, letter in enumerate(row):
            if letter != ".":
                image.putpixel((x, y), tuple(int(min(255, part * noise[y, x])) for part in SACK_COLORS[letter]) + (255,))

    path = ASSETS / "eln2/textures/item/fertilizer.png"
    image.save(path)
    print(path)

    path = ASSETS / "eln2/models/item/fertilizer.json"
    model = {"parent": "item/generated", "textures": {"layer0": "eln2:item/fertilizer"}}
    path.write_text(json.dumps(model, indent=4) + "\n", encoding="utf-8", newline="\n")


def write_sprinkler_states():
    parts = [{"apply": {"model": "eln2:block/sprinkler/core"}}]

    for facing, angle in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        variant = {"model": "eln2:block/sprinkler/side"}

        if angle:
            variant["y"] = angle

        parts.append({"when": {facing: "true"}, "apply": variant})

    parts.append({"when": {"down": "true"}, "apply": {"model": "eln2:block/sprinkler/down"}})
    path = ASSETS / "eln2/blockstates/sprinkler.json"
    path.write_text(json.dumps({"multipart": parts}, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


def main():
    texture = Texture("block/fertilizer_plant/fertilizer_plant", size=256, density=2)
    parts = {"compressor": compressor(texture), "reactor": reactor(texture), "piston": piston(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"fertilizer_plant/{name}"))

    scale = 0.7
    front = (8 * (1 - scale), 0, 8)
    inventory = Model(texture)
    inventory.extend(parts["compressor"], parts["piston"], offset=front, scale=scale)
    inventory.extend(parts["piston"], offset=(front[0] + 6 * scale, 0, 8), scale=scale)
    inventory.extend(parts["reactor"], offset=(front[0], 0, 8 - 16 * scale), scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.36] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.28] * 3},
        "gui": {"rotation": [28, 145, 0], "translation": [0, -1.2, 0], "scale": [0.6] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.55] * 3},
    }
    print(inventory.save("fertilizer_plant/inventory", display=display))
    print(texture.save())

    sprinkler_texture = Texture("block/sprinkler/sprinkler", size=128, density=3)
    core, side, down = sprinkler(sprinkler_texture)
    print(core.save("sprinkler/core"))
    print(side.save("sprinkler/side"))
    print(down.save("sprinkler/down"))
    print(sprinkler_texture.save())

    draw_sack()
    write_sprinkler_states()
    item_model("fertilizer_plant", "fertilizer_plant/inventory")
    item_model("sprinkler", "sprinkler/core")


if __name__ == "__main__":
    main()
