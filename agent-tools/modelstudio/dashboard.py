"""Background of the dashboard that DashboardScreen draws: the panel, and the switches and their lamp below it.

python agent-tools/modelstudio/dashboard.py
"""

import math

import numpy as np
from PIL import Image, ImageDraw

from render import ASSETS

WIDTH, HEIGHT = 248, 124
DIALS = [(34, 46), (90, 46), (146, 46)]
DIAL_RADIUS = 24
DIAL_ANGLE = 120
SWITCH = (22, 40)
SWITCHES = [(182, 24), (212, 24)]
CREAM = (232, 226, 206, 255)
RED = (206, 58, 40, 255)
AMBER = (226, 160, 48, 255)
GREEN = (96, 184, 96, 255)


def panel(image):
    random = np.random.default_rng(4)
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, WIDTH - 1, HEIGHT - 1), 5, fill=(18, 20, 22, 255))
    draw.rounded_rectangle((1, 1, WIDTH - 2, HEIGHT - 2), 4, fill=(104, 110, 116, 255))
    draw.rounded_rectangle((2, 2, WIDTH - 2, HEIGHT - 2), 4, fill=(36, 39, 43, 255))
    draw.rounded_rectangle((2, 2, WIDTH - 3, HEIGHT - 3), 4, fill=(62, 67, 73, 255))

    pixels = np.array(image).astype(float)
    area = pixels[3:HEIGHT - 3, 3:WIDTH - 3, :3]
    area *= 1 + random.uniform(-0.035, 0.035, area.shape[:1] + (1, 1)) + random.uniform(-0.03, 0.03, area.shape[:2] + (1,))
    pixels[..., :3] = np.clip(pixels[..., :3], 0, 255)
    image.paste(Image.fromarray(pixels.astype(np.uint8), "RGBA"))

    draw = ImageDraw.Draw(image)
    draw.rectangle((8, 82, WIDTH - 9, HEIGHT - 9), fill=(28, 31, 34, 255), outline=(16, 18, 20, 255))
    draw.line((9, HEIGHT - 9, WIDTH - 9, HEIGHT - 9), fill=(92, 98, 104, 255))

    for x, y in ((6, 6), (WIDTH - 9, 6), (6, HEIGHT - 8), (WIDTH - 9, HEIGHT - 8)):
        draw.rectangle((x, y, x + 2, y + 2), fill=(150, 156, 160, 255))
        draw.line((x, y + 1, x + 2, y + 1), fill=(48, 52, 56, 255))


def dial(image, center, zones):
    """Draws at four times the size and shrinks the result, so that the round shapes are smooth."""
    scale = 4
    size = (DIAL_RADIUS + 3) * 2 + 1
    big = Image.new("RGBA", (size * scale, size * scale), (0, 0, 0, 0))
    draw = ImageDraw.Draw(big)
    middle = size * scale / 2

    def ring(radius, color):
        reach = radius * scale
        draw.ellipse((middle - reach, middle - reach, middle + reach, middle + reach), fill=color)

    ring(DIAL_RADIUS + 1.6, (20, 22, 24, 255))
    ring(DIAL_RADIUS + 0.8, (168, 172, 174, 255))
    ring(DIAL_RADIUS - 0.6, (74, 78, 82, 255))
    ring(DIAL_RADIUS - 1.4, (22, 24, 27, 255))

    for start, end, color in zones:
        reach = (DIAL_RADIUS - 3) * scale
        low, high = (-DIAL_ANGLE + 2 * DIAL_ANGLE * value - 90 for value in (start, end))
        draw.arc((middle - reach, middle - reach, middle + reach, middle + reach), low, high, fill=color, width=int(1.6 * scale))

    for index in range(9):
        angle = math.radians(-DIAL_ANGLE + 2 * DIAL_ANGLE * index / 8 - 90)
        outer = (DIAL_RADIUS - 3) * scale
        inner = outer - (5 if index % 4 == 0 else 3) * scale
        draw.line(
            (middle + math.cos(angle) * inner, middle + math.sin(angle) * inner,
             middle + math.cos(angle) * outer, middle + math.sin(angle) * outer),
            fill=CREAM, width=int((1.2 if index % 4 == 0 else 0.8) * scale)
        )

    small = big.resize((size, size), Image.LANCZOS)
    image.alpha_composite(small, (center[0] - size // 2, center[1] - size // 2))


def switch(image, x, is_on):
    draw = ImageDraw.Draw(image)
    y = HEIGHT
    draw.rounded_rectangle((x, y, x + SWITCH[0] - 1, y + SWITCH[1] - 1), 2, fill=(18, 20, 22, 255))
    draw.rounded_rectangle((x + 1, y + 1, x + SWITCH[0] - 2, y + SWITCH[1] - 2), 2, fill=(46, 50, 55, 255))
    draw.ellipse((x + 7, y + 1, x + 14, y + 8), fill=(20, 22, 24, 255))
    draw.ellipse((x + 8, y + 2, x + 13, y + 7), fill=(74, 40, 34, 255))
    draw.rounded_rectangle((x + 7, y + 12, x + 14, y + 35), 2, fill=(14, 15, 17, 255))

    lever = (y + 11, y + 23) if is_on else (y + 24, y + 36)
    draw.rounded_rectangle((x + 6, lever[0], x + 15, lever[1]), 2, fill=(176, 180, 184, 255))
    draw.rectangle((x + 7, lever[0] + 1, x + 14, lever[0] + 3), fill=(224, 226, 228, 255))
    draw.rectangle((x + 7, lever[1] - 2, x + 14, lever[1] - 1), fill=(112, 116, 120, 255))


def main():
    image = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    panel(image)
    dial(image, DIALS[0], [(0.0, 0.18, RED), (0.18, 0.35, AMBER)])
    dial(image, DIALS[1], [(0.0, 0.25, RED), (0.25, 0.6, AMBER), (0.6, 1.0, GREEN)])
    dial(image, DIALS[2], [])
    switch(image, 0, False)
    switch(image, SWITCH[0], True)

    draw = ImageDraw.Draw(image)
    lamp = 2 * SWITCH[0]
    draw.ellipse((lamp, HEIGHT, lamp + 5, HEIGHT + 5), fill=(110, 226, 96, 255))
    draw.rectangle((lamp + 1, HEIGHT + 1, lamp + 2, HEIGHT + 2), fill=(226, 255, 214, 255))

    target = ASSETS / "eln2/textures/gui/dashboard.png"
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target)
    print(target)


if __name__ == "__main__":
    main()
