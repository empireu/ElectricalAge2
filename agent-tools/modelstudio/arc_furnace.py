"""Models of the electric arc furnace: a transformer, a vessel of 3x3 blocks behind it, its electrodes, the parts
that glow when it is hot, and the background of its menu.

The vessel is modelled around its own middle block and saved LIFT lower, because models may only span from -16 to 32.
The game moves it 2 blocks back and LIFT up. The glowing parts are white, the game gives them their color.

python agent-tools/modelstudio/arc_furnace.py
"""

import math

import numpy as np
from PIL import Image, ImageDraw

import materials as m
from render import ASSETS
from studio import LoweredModel, Model, Texture, item_model

LIFT = 16
CENTER = (8, 0, 8)
SHELL_COLOR = (104, 72, 60)
ROOF_COLOR = (176, 104, 48)
MAST_COLOR = (206, 164, 52)
TANK_COLOR = (88, 108, 120)
GRAPHITE = (52, 52, 58)

FRAME = m.metal(m.DARK_IRON, grime=0.2)
SHELL = m.metal(SHELL_COLOR, grime=0.24, rivets=7)
BAND = m.metal((74, 76, 82), grime=0.2, edges=False)
PIPE = m.metal(m.COPPER, grime=0.24, edges=False)
MAST = m.metal(MAST_COLOR, grime=0.18)
TANK = m.metal(TANK_COLOR, grime=0.14)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
CERAMIC = m.metal((150, 82, 52), grime=0.1, settle=0.0, edges=False)

ELECTRODES = [(8 + 5.2 * math.sin(a), 8 + 5.2 * math.cos(a)) for a in (0, 2 * math.pi / 3, 4 * math.pi / 3)]
MAST_FRONT = 27.4

PANEL = [
    "......................",
    ".kkkkkkk.kkkkkkk......",
    ".kwwwwwk.kwwwwwk..r...",
    ".kwwbwwk.kwbwwwk......",
    ".kwbwwwk.kwwbwwk..g...",
    ".kwkkkwk.kwkkkwk......",
    ".kkkkkkk.kkkkkkk..o...",
    "......................",
    "..yyyyyyyyyyyyyyyyyy..",
    "......................",
]

PANEL_COLORS = {
    "k": (34, 36, 40), "w": (226, 224, 210), "b": (178, 44, 36), "r": (204, 54, 42), "g": (76, 158, 80),
    "o": (222, 146, 42), "y": m.YELLOW,
}


def white(surface):
    return np.full((surface.height, surface.width, 3), 255.0)


def disc(rings, color, rim, **options):
    return m.radial(CENTER, "y", rings, color, rim=rim, **options)


def transformer(texture):
    model = Model(texture)
    model.box("foot", (1, 0.1, 1), (15, 1.6, 15), FRAME)
    front = m.decal(TANK, PANEL, PANEL_COLORS, ("south",), offset=(2, 4))
    model.box("tank", (1.8, 1.6, 2.4), (14.2, 21, 13.6), front)
    model.box("lid", (1.4, 21, 2), (14.6, 22.4, 14), m.by_face(FRAME, up=m.metal(TANK_COLOR, grime=0.2, rivets=6)))

    for index, z in enumerate((3.4, 6, 8.6, 11.2)):
        model.box(f"fin_left_{index}", (0.6, 5, z), (1.8, 19, z + 1.4), m.fins(m.DARK_IRON, 3), share="fin")
        model.box(f"fin_right_{index}", (14.2, 5, z), (15.4, 19, z + 1.4), m.fins(m.DARK_IRON, 3), share="fin")

    model.box("conservator_mount", (2.6, 22.4, 11), (4, 25, 12.4), FRAME)
    model.box("conservator_mount_2", (12, 22.4, 11), (13.4, 25, 12.4), FRAME, share="conservator_mount")
    ends = m.radial((8, 26.6, 11.7), "x", [(1.2, 0.8), (2.2, 1.05)], TANK_COLOR, rim=TANK)
    model.drum("conservator", (8, 26.6, 11.7), 2.2, 1.6, 14.4, ends, axis="x", sides=8)

    for index, x in enumerate((3.8, 8, 12.2)):
        center = (x, 0, 5.4)

        for step in range(4):
            low = 22.4 + 1.5 * step
            radius = 1.5 if step % 2 == 0 else 1.05
            ring = m.radial(center, "y", [(radius, 0.95)], (150, 82, 52), rim=CERAMIC)
            model.drum(f"bushing_{index}_{step}", center, radius, low, low + 1.5, ring, axis="y", sides=8)

        cap = m.radial(center, "y", [(0.8, 1.1)], m.COPPER, rim=COPPER)
        model.drum(f"cap_{index}", center, 0.8, 28.4, 30.4, cap, axis="y", sides=8)
        model.box(f"strap_{index}", (x - 0.6, 29, -3.6), (x + 0.6, 29.8, 5.4), COPPER, share="strap")

    for name, low, high, color in (("positive", 0, 1.8, m.RED), ("negative", 14.2, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))

    model.box("signal_terminal", (7, 0, 15), (9, 1.4, 16), m.metal(m.ORANGE, edges=False, settle=0.0))
    return model


def vessel(texture):
    model = LoweredModel(texture, LIFT)

    # The cradle and the platform around the vessel:
    model.box("skid_left", (-9, 0, -14), (-4, 3.4, 30), FRAME, share="skid")
    model.box("skid_right", (20, 0, -14), (25, 3.4, 30), FRAME, share="skid")
    model.box("beam_back", (-8.8, 0.6, -9), (24.8, 2.8, -5), FRAME, share="beam")
    model.box("beam_front", (-8.8, 0.6, 21), (24.8, 2.8, 25), FRAME, share="beam")

    for index, (x, z) in enumerate(((-12.5, -12.5), (25.5, -12.5), (-12.5, 25.5), (25.5, 25.5))):
        model.box(f"post_{index}", (x, 0, z), (x + 3, 20, z + 3), FRAME, share="post")
        model.box(f"post_cap_{index}", (x - 0.5, 20, z - 0.5), (x + 3.5, 21.4, z + 3.5), MAST, share="post_cap")
        inward_x, inward_z = (1 if x < 8 else -1), (1 if z < 8 else -1)
        angle = 45 if inward_x == inward_z else -45
        middle = (x + 1.5, 0, z + 1.5)
        low, high = sorted((x + 1.5, x + 1.5 + 9 * inward_x))
        model.box(f"arm_{index}", (low, 15, z + 0.6), (high, 17.4, z + 2.4), FRAME, rotate=("y", -angle, middle), share="arm")

    rim = m.metal(SHELL_COLOR, grime=0.24, rivets=6)
    bottom = [(14, 0.5), (18, 0.7)]
    model.drum("bowl_low", CENTER, 14, 3, 6, disc(bottom, SHELL_COLOR, m.metal(SHELL_COLOR, grime=0.24, edges=False)), axis="y")
    model.drum("bowl", CENTER, 17.4, 6, 9.6, disc(bottom, SHELL_COLOR, m.metal(SHELL_COLOR, grime=0.24, edges=False)), axis="y")
    model.drum("shell", CENTER, 19.4, 9.6, 26, disc([(19.4, 0.8)], SHELL_COLOR, rim), axis="y")

    for index, (low, high) in enumerate(((9.2, 11), (23.6, 25.2))):
        model.drum(f"band_{index}", CENTER, 20.1, low, high, disc([(20.1, 1.0)], (74, 76, 82), BAND), axis="y")

    model.drum("pipe", CENTER, 20.3, 12.6, 13.8, disc([(20.3, 1.0)], m.COPPER, PIPE), axis="y")

    # The roof is held up a little, the hearth shines through the gap:
    model.drum("roof_ring", CENTER, 20.6, 27.4, 29.6, disc([(17.4, 0.7), (20.6, 1.0)], (74, 76, 82), BAND), axis="y")
    model.drum("roof", CENTER, 17, 29.6, 31.4, disc([(17, 0.95)], ROOF_COLOR, m.metal(ROOF_COLOR, edges=False), spokes=12,
                                                    spoke_color=(120, 70, 36), spoke_range=(9, 17)), axis="y")
    model.drum("roof_top", CENTER, 9.6, 31.4, 33.4, disc([(9.6, 0.9)], (150, 140, 128), m.metal((150, 140, 128), edges=False)), axis="y")

    for index, (x, z) in enumerate(ELECTRODES):
        center = (x, 0, z)
        collar = m.radial(center, "y", [(1.9, 0.4), (3, 1.0)], m.DARK_IRON, rim=FRAME)
        model.drum(f"collar_{index}", center, 3, 33.4, 35, collar, axis="y", sides=8)

    # Doors on both sides:
    door = m.metal((86, 88, 94), grime=0.2, rivets=6)
    for name, low, high, sign in (("left", -12.6, -11, -1), ("right", 27, 28.6, 1)):
        model.box(f"door_{name}", (low, 12, 2.6), (high, 23, 13.4), door, share="door")
        outer = low if sign < 0 else high
        first, second = sorted((outer, outer + 0.9 * sign))
        model.box(f"door_bar_{name}", (first, 20.6, 1.6), (second, 22, 14.4), FRAME, share="door_bar")
        model.box(f"door_sill_{name}", (first, 12, 3), (second, 13.2, 13), FRAME, share="door_sill")

    # The mast that carries the electrodes stands between the vessel and the transformer:
    for name, x in (("left", -0.4), ("right", 13.2)):
        model.box(f"mast_{name}", (x, 0.2, 28), (x + 3.2, 46, 31.2), MAST, share="mast")
        model.box(f"mast_shoe_{name}", (x - 0.8, 0, 27.4), (x + 4, 3, 31.8), FRAME, share="mast_shoe")

    model.box("mast_brace_low", (2.8, 25, 28.8), (13.2, 27.4, 30.6), FRAME, share="mast_brace")
    model.box("mast_brace_high", (2.8, 44, 28.4), (13.2, 46.4, 30.8), m.hazard(width=3))
    return model


def electrodes(texture):
    model = LoweredModel(texture, LIFT)

    for index, (x, z) in enumerate(ELECTRODES):
        center = (x, 0, z)
        rod = m.radial(center, "y", [(1.2, 0.8), (1.9, 1.1)], GRAPHITE, rim=m.metal(GRAPHITE, grime=0.24, edges=False, settle=0.0))
        model.drum(f"rod_{index}", center, 1.9, 27.8, 43.8, rod, axis="y", sides=8)
        clamp = m.radial(center, "y", [(1.9, 0.5), (2.9, 1.0)], m.COPPER, rim=COPPER)
        model.drum(f"clamp_{index}", center, 2.9, 37.8, 41, clamp, axis="y", sides=8)
        model.box(f"arm_{index}", (x - 0.9, 38.4, z + 2.4), (x + 0.9, 40.4, MAST_FRONT), COPPER, share=f"arm_{index}")

    model.box("carriage", (1.4, 37.6, MAST_FRONT), (14.6, 41.2, 28.4), FRAME)
    return model


def glow(texture):
    model = LoweredModel(texture, LIFT)
    model.drum("gap", CENTER, 18.6, 26, 27.4, white, axis="y", omit=("up", "down"))

    for name, low, high in (("left", -12.8, -12.6), ("right", 28.6, 28.8)):
        model.box(f"window_{name}", (low, 14.6, 4.6), (high, 19.4, 11.4), white, share="window")

    return model


def draw_menu():
    """The background of the menu in the style of the vanilla ones, 176x166 with the moving parts to the right."""
    image = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    panel, light, shade, slot = (198, 198, 198, 255), (255, 255, 255, 255), (85, 85, 85, 255), (139, 139, 139, 255)
    dark = (55, 55, 55, 255)

    draw.rounded_rectangle((0, 0, 175, 165), 3, fill=(0, 0, 0, 255))
    draw.rounded_rectangle((1, 1, 173, 163), 2, fill=light)
    draw.rounded_rectangle((3, 3, 174, 164), 2, fill=shade)
    draw.rectangle((3, 3, 172, 162), fill=panel)

    def recess(x, y, width, height):
        draw.rectangle((x, y, x + width - 1, y + height - 1), fill=light)
        draw.rectangle((x, y, x + width - 2, y + height - 2), fill=dark)
        draw.rectangle((x + 1, y + 1, x + width - 2, y + height - 2), fill=slot)

    for index in range(4):
        recess(26 + 18 * (index % 2), 16 + 18 * (index // 2), 18, 18)

    for index in range(3):
        recess(72 + 18 * index, 16, 18, 18)
        x = 72 + 18 * index
        draw.rectangle((x + 7, 19, x + 10, 29), fill=(122, 122, 124, 255))
        draw.rectangle((x + 8, 30, x + 9, 30), fill=(122, 122, 124, 255))

    recess(141, 21, 26, 26)
    recess(9, 16, 10, 36)
    recess(72, 35, 54, 4)

    for row in range(3):
        for column in range(9):
            recess(7 + 18 * column, 83 + 18 * row, 18, 18)

    for column in range(9):
        recess(7 + 18 * column, 141, 18, 18)

    def arrow(x, y, color):
        draw.rectangle((x, y + 4, x + 43, y + 7), fill=color)

        for step in range(10):
            draw.rectangle((x + 44 + step, y + max(0, step // 2 + 1), x + 44 + step, y + min(11, 10 - step // 2)), fill=color)

    arrow(72, 43, slot)
    arrow(176, 40, (255, 255, 255, 255))

    # Molten metal along the arrow, and the scale of the thermometer:
    pixels = image.load()
    for x in range(176, 230):
        for y in range(40, 52):
            if pixels[x, y][3]:
                blend = (x - 176) / 54
                pixels[x, y] = (255, int(96 + 130 * blend), int(24 + 90 * blend), 255)

    for y in range(34):
        blend = 1 - y / 33
        color = (int(110 + 145 * min(1, blend * 1.6)), int(24 + 190 * max(0, blend - 0.25)), int(20 + 80 * max(0, blend - 0.5)), 255)
        draw.rectangle((176, y, 183, y), fill=color)

    target = ASSETS / "eln2/textures/gui/container/arc_furnace.png"
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target)


def main():
    texture = Texture("block/arc_furnace/arc_furnace", size=512, density=2)
    parts = {
        "transformer": transformer(texture),
        "vessel": vessel(texture),
        "electrodes": electrodes(texture),
        "glow": glow(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"arc_furnace/{name}"))

    scale = 0.62
    inventory = Model(texture)
    inventory.extend(
        parts["vessel"], parts["electrodes"], parts["glow"],
        offset=(8 * (1 - scale), LIFT * scale, -2.6), scale=scale
    )
    inventory.extend(parts["transformer"], offset=(8 * (1 - scale), 0, 17.2), scale=scale)

    display = {
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.22] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.22] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.18] * 3},
        "gui": {"rotation": [28, 145, 0], "translation": [0, -0.6, 0], "scale": [0.37] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.34] * 3},
    }
    print(inventory.save("arc_furnace/inventory", display=display))
    print(texture.save())
    draw_menu()


if __name__ == "__main__":
    main()
    item_model("arc_furnace", "arc_furnace/inventory")
