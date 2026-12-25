"""Screens of the oscilloscopes: dark for the block, whose signals the game draws, and with traces for the items.

python agent-tools/modelstudio/oscilloscope_screens.py
"""

import math

from PIL import Image

from render import ASSETS

SIZE = 32
SCREEN = (35, 37, 38, 255)
GRID = (52, 62, 60, 255)
YELLOW = (250, 214, 72, 255)
CYAN = (84, 214, 240, 255)


def sine(x):
    return math.sin(x / SIZE * math.tau * 1.5)


def square(x):
    return 1.0 if x // 8 % 2 == 0 else -1.0


def screen(*traces):
    image = Image.new("RGBA", (SIZE, SIZE), SCREEN)

    if traces:
        for y in range(SIZE):
            for x in range(SIZE):
                if x % 8 == 0 or y % 8 == 0:
                    image.putpixel((x, y), GRID)

    for signal, middle, height, color in traces:
        rows = [round(middle - signal(x) * height) for x in range(SIZE)]

        for x, row in enumerate(rows):
            low, high = sorted((row, rows[max(x - 1, 0)]))

            for y in range(low, high + 2):
                image.putpixel((x, y), color)

    return image


def main():
    folder = ASSETS / "eln2/textures/block/oscilloscopes"

    for name, image in (
        ("screen", screen()),
        ("screen_one_trace", screen((sine, 15, 9, YELLOW))),
        ("screen_two_traces", screen((sine, 8, 5, YELLOW), (square, 23, 4, CYAN))),
    ):
        image.save(folder / (name + ".png"))
        print(name)


if __name__ == "__main__":
    main()
