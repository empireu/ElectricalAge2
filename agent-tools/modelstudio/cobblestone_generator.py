"""Model, water and menu of the cobblestone generator: lava and water meet on a stone below a drill with diamond teeth.

python agent-tools/modelstudio/cobblestone_generator.py
"""

import json

import numpy as np
from PIL import Image

import materials as m
from machine_parts import BRASS, COPPER
from menu import LIGHT, SHADE, SLOT, Menu
from render import ASSETS
from studio import Model, Sprite, Texture

FOLDER = "cobblestone_generator"
HOUSING = m.metal((104, 108, 108), grime=0.16, rivets=10)
FOUNDATION = m.metal(m.DARK_IRON, grime=0.2)
STEEL = m.metal(m.STEEL, grime=0.1, settle=0.0)
DIAMOND = m.metal((92, 214, 208), grime=0.12, edges=False, settle=0.0)
LAVA = Sprite("minecraft:block/lava_still", glow=15)
WATER = Sprite(f"eln2:block/{FOLDER}/water")
STONE = Sprite("minecraft:block/cobblestone")

WATER_SIZE = 16
WATER_FRAMES = 24
WATER_COLORS = np.array([(28, 62, 148), (36, 78, 172), (46, 96, 196), (62, 120, 216), (104, 160, 236)], dtype=float)

FLOOR = 10.0
STONE_TOP = 11.4
LEVEL = 11.9
RIM = 12.6


def paint_water():
    """Waves that repeat in both directions and in time, so that the loop has no seam."""
    row, column = np.mgrid[0:WATER_SIZE, 0:WATER_SIZE] / WATER_SIZE
    frames = []

    for frame in range(WATER_FRAMES):
        time = frame / WATER_FRAMES
        height = np.zeros((WATER_SIZE, WATER_SIZE))

        for across, along, speed, phase, strength in (
            (1, 1, 1, 0.0, 1.0), (2, -1, -1, 0.3, 0.8), (-1, 3, 2, 0.6, 0.6), (3, 2, -2, 0.1, 0.5), (-3, 4, 1, 0.8, 0.35)
        ):
            height += strength * np.sin(2 * np.pi * (across * column + along * row + speed * time + phase))

        shade = np.clip((height + 2.4) / 4.8 * len(WATER_COLORS), 0, len(WATER_COLORS) - 1).astype(int)
        frames.append(WATER_COLORS[shade])

    image = Image.fromarray(np.concatenate(frames).astype(np.uint8), "RGB")
    target = ASSETS / f"eln2/textures/block/{FOLDER}/water.png"
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target)
    animation = {"animation": {"frametime": 3, "interpolate": True}}
    target.with_suffix(".png.mcmeta").write_text(json.dumps(animation, indent=2) + "\n", encoding="utf-8", newline="\n")
    return target


def housing(body):
    body.box("foundation", (0.5, 0, 0.5), (15.5, 2.4, 15.5), FOUNDATION)
    body.box("housing", (1.2, 2.4, 1.2), (14.8, 9.2, 14.8), HOUSING)
    body.box("collar", (0.6, 9.2, 0.6), (15.4, FLOOR, 15.4), m.hazard(width=4), share="collar")

    for name, start, end in (("left", 0.2, 1.2), ("right", 14.8, 15.8)):
        body.drum(f"bearing_{name}", (0, 8, 8), 1.2, start, end, BRASS, axis="x", sides=8, omit=("east" if start < 8 else "west",))


def window(body):
    """Shows the finished stones to the player."""
    body.box("window_stones", (4.4, 3.7, 14.8), (11.6, 7.9, 14.9), STONE, omit=("north",))

    for name, low, high in (
        ("bottom", (3.6, 3.0, 14.8), (12.4, 3.7, 15.4)),
        ("top", (3.6, 7.9, 14.8), (12.4, 8.6, 15.4)),
        ("left", (3.6, 3.7, 14.8), (4.4, 7.9, 15.4)),
        ("right", (11.6, 3.7, 14.8), (12.4, 7.9, 15.4)),
    ):
        body.box(f"window_{name}", low, high, STEEL)

    for x in (6.0, 7.8, 9.6):
        body.box(f"window_bar_{x}", (x, 3.7, 15.0), (x + 0.4, 7.9, 15.25), STEEL, share="window_bar")


def chute(body):
    body.box("chute_opening", (4.6, 3.6, 1.1), (11.4, 7.6, 1.2), m.metal((24, 24, 26), settle=0.0), omit=("south",))

    for name, low, high in (("left", 3.8, 4.6), ("right", 11.4, 12.2)):
        body.box(f"chute_{name}", (low, 2.8, 0.1), (high, 8.2, 1.2), m.metal(m.ORANGE), share="chute_side")

    body.box("chute_top", (4.6, 7.6, 0.1), (11.4, 8.2, 1.2), m.metal(m.ORANGE))
    body.box("chute_slide", (4.6, 2.8, 0.05), (11.4, 3.6, 1.2), m.metal(m.ORANGE))


def tank(body, name, low, high, wall, liquid, spout):
    """A basin over the whole depth. spout is where its inner wall has a gap for the liquid."""
    inner = high if low < 8 else low
    outer = low if low < 8 else high
    outer_low, outer_high = sorted((outer, outer + (0.8 if low < 8 else -0.8)))
    inner_low, inner_high = sorted((inner, inner + (-0.8 if low < 8 else 0.8)))
    body.box(f"{name}_outer", (outer_low, FLOOR, 1.0), (outer_high, RIM, 15.0), wall)
    body.box(f"{name}_far", (low + 0.8, FLOOR, 1.0), (high - 0.8, RIM, 1.8), wall)
    body.box(f"{name}_near", (low + 0.8, FLOOR, 14.2), (high - 0.8, RIM, 15.0), wall)
    body.box(f"{name}_inner_far", (inner_low, FLOOR, 1.0), (inner_high, RIM, spout[0]), wall)
    body.box(f"{name}_inner_near", (inner_low, FLOOR, spout[1]), (inner_high, RIM, 15.0), wall)
    body.box(f"{name}_sill", (inner_low, FLOOR, spout[0]), (inner_high, STONE_TOP, spout[1]), wall)
    body.box(f"{name}_liquid", (low + 0.8, FLOOR, 1.8), (high - 0.8, LEVEL, 14.2), liquid, omit=("down",))
    end = 6.3 if low < 8 else 9.7
    start = inner - 0.8 if low < 8 else inner + 0.8
    body.box(f"{name}_flow", (min(start, end), STONE_TOP, spout[0]), (max(start, end), LEVEL - 0.05, spout[1]), liquid, omit=("down",))


def gantry(body):
    for name, low, high in (("far", 1.0, 2.6), ("near", 13.4, 15.0)):
        body.box(f"post_{name}", (7.2, FLOOR, low), (8.8, 14.6, high), STEEL, share="post")

    body.box("beam", (6.8, 14.6, 1.0), (9.2, 15.6, 15.0), FOUNDATION)
    body.drum("motor", (8, 0, 8), 2.1, 14.1, 15.9, m.by_face(m.fins(m.IRON), up=HOUSING, down=FOUNDATION), axis="y", sides=8)
    body.drum("motor_cap", (8, 0, 8), 1.0, 15.7, 16.0, COPPER, axis="y", sides=8, omit=("down",))


def drill_model(texture):
    drill = Model(texture)
    drill.drum("spindle", (8, 0, 8), 0.7, 12.5, 14.2, STEEL, axis="y", sides=8)
    drill.drum("head", (8, 0, 8), 1.6, 11.9, 12.6, STEEL, axis="y", sides=8)

    for index, (x, z) in enumerate(((1.0, 0.0), (0.0, 1.0), (-1.0, 0.0), (0.0, -1.0))):
        center = np.array((8 + x, 11.6, 8 + z))
        drill.box(f"tooth_{index}", center - (0.4, 0.3, 0.4), center + (0.4, 0.3, 0.4), DIAMOND, share="tooth")

    drill.box("tip", (7.6, 11.1, 7.6), (8.4, 11.9, 8.4), DIAMOND, share="tip")
    return drill


def paint_menu():
    """Lava and water run together, an arrow leads to the finished stone."""
    for name, color in (("base", SLOT), ("progress", LIGHT)):
        menu = Menu()
        menu.slots(130, 35, 1, 1)
        menu.player_slots()

        for x, colors in ((34, ((206, 84, 18, 255), (240, 150, 40, 255))), (62, ((36, 78, 172, 255), (92, 148, 230, 255)))):
            menu.recess(x - 1, 34, 18, 18)
            menu.draw.rectangle((x, 38, x + 15, 50), fill=colors[0])

            for step in range(4):
                left = x + 1 + 4 * step
                menu.draw.line((left, 40 + 3 * (step % 2), left + 2, 40 + 3 * (step % 2)), fill=colors[1])
                menu.draw.line((left, 46 - 2 * (step % 2), left + 1, 46 - 2 * (step % 2)), fill=colors[1])

        menu.draw.line((53, 42, 57, 42), fill=SHADE)
        menu.draw.line((55, 40, 55, 44), fill=SHADE)
        menu.arrow(86, 37, color, length=36)
        menu.save(f"{FOLDER}_{name}")


def main():
    print(paint_water())
    texture = Texture(f"block/{FOLDER}/{FOLDER}", size=256, density=4)
    body = Model(texture)
    housing(body)
    window(body)
    chute(body)
    tank(body, "lava", 1.0, 5.4, m.bricks, LAVA, (6.4, 9.6))
    tank(body, "water", 10.6, 15.0, COPPER, WATER, (6.4, 9.6))
    body.box("stone", (5.4, FLOOR, 4.6), (10.6, STONE_TOP, 11.4), STONE, omit=("down",))
    gantry(body)
    drill = drill_model(texture)
    texture.reserve(body, drill)
    print(body.save(f"{FOLDER}/body"))
    print(drill.save(f"{FOLDER}/drill"))
    print(texture.save())
    paint_menu()


if __name__ == "__main__":
    main()
