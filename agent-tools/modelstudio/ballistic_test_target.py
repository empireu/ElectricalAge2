"""Models of the ballistic test target: a frame with a paper target, its plates and the marks of hits.

python agent-tools/modelstudio/ballistic_test_target.py
"""

import numpy as np
from PIL import Image

import materials as m
from studio import ASSETS, Model, Texture, facing_blockstate, item_model

FRAME = m.painted((58, 66, 72), grime=0.16)
FOOT = m.metal(m.DARK_IRON, grime=0.2)
SCREW = m.metal(m.PALE, edges=False, settle=0.0)
SCREEN = m.metal((20, 26, 24), grime=0.0, edges=False, settle=0.0)
PAPER = (222, 212, 186)
INK = (52, 46, 42)
BULLSEYE = (168, 48, 36)
CENTER = (8.0, 6.1)
RINGS = ((0.75, BULLSEYE), (1.6, PAPER), (2.0, INK), (2.9, PAPER), (3.3, INK))


def target_paper(surface):
    x, y = surface.position[..., 0], surface.position[..., 1]
    distance = np.hypot(x - CENTER[0], y - CENTER[1])
    pixels = np.empty((surface.height, surface.width, 3))
    pixels[:] = PAPER

    if surface.face == "north":
        for radius, color in reversed(RINGS):
            pixels[distance < radius] = color

    return pixels * (1.0 + m.grain(surface, 0.03))[..., None]


def frame(texture):
    model = Model(texture)

    for index, x in enumerate((0.0, 13.0)):
        model.box(f"foot_{index}", (x, 0, 2), (x + 3, 1.0, 14), FOOT, share="foot")

    model.box("beam", (0, 1.0, 5.4), (16, 2.0, 10.6), FRAME)

    for index, x in enumerate((0.0, 14.5)):
        model.box(f"post_{index}", (x, 2.0, 5.4), (x + 1.5, 11.0, 10.6), FRAME, share="post")
        model.box(f"brace_{index}", (x + 0.35, 1.0, 10.6), (x + 1.15, 4.0, 13.0), FRAME, share="brace")

        for row, y in enumerate((3.4, 9.0)):
            model.box(
                f"clamp_{index}_{row}", (x + (1.5 if index == 0 else -0.7), y, 5.6),
                (x + (2.2 if index == 0 else 0.0), y + 0.9, 6.0), SCREW, share="clamp"
            )

    model.box("display", (0, 11.0, 5.2), (16, 16.0, 9.6), FRAME)
    model.box("screen", (0.6, 11.5, 5.0), (15.4, 15.6, 5.2), SCREEN)
    model.box("paper", (4.4, 2.5, 5.88), (11.6, 9.7, 5.96), target_paper)
    model.box("clip", (7.2, 9.4, 5.7), (8.8, 11.0, 5.88), SCREW)
    return model


def plates(texture, material):
    model = Model(texture)
    model.box("plates", (1.5, 2.0, 0), (14.5, 11.0, 16), material)
    return model


def tiles(color):
    """Square ceramic tiles with thin joints."""

    def paint(surface):
        colors = m.metal(color, grime=0.08, edges=False, settle=0.0)(surface)

        if surface.face in ("north", "south"):
            x, y = surface.position[..., 0] - 1.5, surface.position[..., 1] - 2.0
            colors[(x % 4.33 < 0.5) | (y % 4.5 < 0.5)] *= 0.62

        return colors

    return paint


def draw_marks():
    """Draws a hole, a scrape, a dent and cracks beside each other."""
    size = 16
    image = Image.new("RGBA", (4 * size, size))
    random = np.random.default_rng(7)

    for kind in range(3):
        for y in range(size):
            for x in range(size):
                dx, dy = x - 7.5, y - 7.5
                distance = np.hypot(dx * (0.45 if kind == 1 else 1.0), dy * (1.6 if kind == 1 else 1.0))
                edge = distance + random.uniform(-0.7, 0.7)

                if edge > (4.4 if kind == 1 else 6.4):
                    continue

                if kind == 0:
                    color = (14, 12, 12) if edge < 4.4 else (182, 184, 188) if dx + dy < 0 else (72, 72, 76)
                elif kind == 1:
                    color = (206, 208, 212) if dy < 0 else (96, 96, 102)
                else:
                    color = (58, 56, 58) if edge < 3.6 else (190, 192, 196) if dx + dy > 0 else (84, 84, 90)

                image.putpixel((kind * size + x, y), (*color, 255))

    for angle in np.arange(7) * 2 * np.pi / 7 + 0.3:
        x, y = 7.5, 7.5

        for step in range(int(random.uniform(9, 14))):
            angle += random.uniform(-0.45, 0.45)
            x, y = x + 0.6 * np.cos(angle), y + 0.6 * np.sin(angle)

            if 0 <= round(x) < size and 0 <= round(y) < size:
                shade = 16 if step < 7 else 40
                image.putpixel((3 * size + round(x), round(y)), (shade, shade, shade + 4, 255))

    image.save(ASSETS / "eln2/textures/block/gun/strike_marks.png")


def main():
    texture = Texture("block/gun/ballistic_test_target", size=256, density=2)
    model = frame(texture)
    steel = plates(texture, m.metal((128, 132, 138), grime=0.1))
    iron = plates(texture, m.metal((178, 172, 164), grime=0.14))
    boron_carbide = plates(texture, tiles((76, 78, 86)))
    silicon_carbide = plates(texture, tiles((92, 104, 100)))
    alumina = plates(texture, tiles((214, 212, 204)))
    aluminium = plates(texture, m.metal((192, 198, 206), grime=0.1))
    titanium = plates(texture, m.metal((140, 136, 142), grime=0.12))
    texture.reserve(model, steel, iron, boron_carbide, silicon_carbide, alumina, aluminium, titanium)
    print(model.save("gun/ballistic_test_target"))
    print(steel.save("gun/ballistic_test_target_steel"))
    print(iron.save("gun/ballistic_test_target_iron"))
    print(boron_carbide.save("gun/ballistic_test_target_boron_carbide"))
    print(silicon_carbide.save("gun/ballistic_test_target_silicon_carbide"))
    print(alumina.save("gun/ballistic_test_target_alumina"))
    print(aluminium.save("gun/ballistic_test_target_aluminium"))
    print(titanium.save("gun/ballistic_test_target_titanium"))
    print(texture.save())
    facing_blockstate("ballistic_test_target", "gun/ballistic_test_target", faces_player=False)
    item_model("ballistic_test_target", "gun/ballistic_test_target")
    draw_marks()


if __name__ == "__main__":
    main()
