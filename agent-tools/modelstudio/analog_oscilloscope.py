"""The analog oscilloscope: its model and the front panel for the menu.

python agent-tools/modelstudio/analog_oscilloscope.py
"""

import numpy as np
from PIL import Image, ImageDraw

import materials as m
from render import ASSETS
from studio import Model, Texture, item_model

NAME = "analog_oscilloscope"
CASE_COLOR = (62, 88, 104)
PANEL_COLOR = (178, 190, 188)
INK = (34, 38, 42)
YELLOW = (226, 176, 48)
BLUE = (64, 128, 196)
SCREEN_COLOR = (16, 34, 26)
GRID_COLOR = (44, 78, 60)
TRACE_COLOR = (120, 255, 150)

SCREEN_LOW = (2.3, 4.2)
SCREEN_HIGH = (9.3, 9.8)
DIVISION = 0.7
KNOB_COLUMNS = (10.65, 12.1, 13.55)
KNOB_ROWS = (9.7, 7.9, 6.1, 4.3)

CASE = m.painted(CASE_COLOR, grime=0.1)
PANEL = m.painted(PANEL_COLOR, chips=0.02, grime=0.05)
CHROME = m.metal(m.PALE, grime=0.05, edges=False, settle=0.0)
RUBBER = m.metal(m.RUBBER, edges=False, settle=0.0)


def plain(color):
    return m.metal(color, grime=0.0, rough=0.0, edges=False, settle=0.0)


def graticule(trace):
    def paint(surface):
        colors = np.zeros(surface.position.shape[:-1] + (3,))
        colors[...] = SCREEN_COLOR

        if surface.face != "south":
            return colors

        x = (surface.position[..., 0] - SCREEN_LOW[0]) / DIVISION
        y = (surface.position[..., 1] - SCREEN_LOW[1]) / DIVISION

        colors[(np.abs(x - np.round(x / 2.0) * 2.0) < 0.36) | (np.abs(y - np.round(y / 2.0) * 2.0) < 0.36)] = GRID_COLOR

        if trace:
            wave = 4.0 + 2.2 * np.sin(x / 10.0 * np.pi * 4.0)
            colors[np.abs(y - wave) < 0.75] = TRACE_COLOR

        return colors

    return paint


def build(texture, trace):
    body = Model(texture)

    for index, (x, z) in enumerate(((2.2, 2.4), (12.4, 2.4), (2.2, 11.8), (12.4, 11.8))):
        body.box(f"foot_{index}", (x, 0, z), (x + 1.4, 1.0, z + 1.4), RUBBER, share="foot")

    body.box("case", (1.5, 1, 1.5), (14.5, 11, 13), m.by_face(
        CASE, east=m.fins(CASE_COLOR, 2), west=m.fins(CASE_COLOR, 2), north=m.fins(CASE_COLOR, 2)
    ))
    body.box("tube_cover", (4, 5, 0.6), (8, 9, 1.5), CASE)
    body.box("panel", (1.2, 0.8, 13), (14.8, 11.2, 14), PANEL)

    left, bottom = SCREEN_LOW
    right, top = SCREEN_HIGH
    rim = 0.5
    bezel = plain((30, 32, 36))
    body.box("screen", (left, bottom, 14), (right, top, 14.1), graticule(trace), omit=("north",))
    body.box("bezel_top", (left - rim, top, 14), (right + rim, top + rim, 14.5), bezel, share="bezel_flat")
    body.box("bezel_bottom", (left - rim, bottom - rim, 14), (right + rim, bottom, 14.5), bezel, share="bezel_flat")
    body.box("bezel_left", (left - rim, bottom, 14), (left, top, 14.5), bezel, share="bezel_side")
    body.box("bezel_right", (right, bottom, 14), (right + rim, top, 14.5), bezel, share="bezel_side")

    for row, (y, accent) in enumerate(zip(KNOB_ROWS, (YELLOW, BLUE, INK, m.RED))):
        for column, x in enumerate(KNOB_COLUMNS):
            if column == 2:
                body.box(f"switch_{row}", (x - 0.35, y - 0.55, 14), (x + 0.35, y + 0.55, 14.2), plain(INK), share="switch")
                offset = 0.1 if row % 2 == 0 else -0.4
                body.box(f"lever_{row}", (x - 0.16, y + offset, 14.2), (x + 0.16, y + offset + 0.32, 14.9), CHROME,
                         share="lever")
                continue

            radius = 0.62 if column == 0 else 0.5
            cap = m.radial((x, y, 14), "z", [(0.28, 1.0), (0.7, 0.75)], accent, grime=0.0)
            body.drum(f"knob_{row}_{column}", (x, y, 14), radius, 14, 14.7, cap, sides=8)
            body.box(f"mark_{row}_{column}", (x - 0.08, y, 14.7), (x + 0.08, y + radius - 0.08, 14.76),
                     plain((240, 240, 236)), share=f"mark_{column}")

    for name, x, accent in (("first", 3.4, YELLOW), ("second", 6.6, BLUE)):
        body.box(f"{name}_flange", (x - 0.8, 1.6, 14), (x + 0.8, 3.2, 14.2), plain(accent))
        body.drum(f"{name}_jack", (x, 2.4, 14), 0.55, 14.2, 15,
                  m.radial((x, 2.4, 14), "z", [(0.2, 0.3), (0.55, 1.0)], m.PALE, grime=0.05), sides=8)

    body.box("lamp", (9, 2, 14), (9.8, 2.8, 14.4), plain((255, 116, 60)))
    body.box("power_switch", (10.6, 1.9, 14), (11.6, 2.9, 14.3), plain(INK))

    for name, x in (("left", 1), ("right", 14.5)):
        body.box(f"{name}_socket", (x, 0, 7.3), (x + 0.5, 1.6, 8.7), plain(YELLOW if name == "left" else BLUE))

    for name, x in (("left", 3), ("right", 12.2)):
        body.box(f"handle_{name}", (x, 11, 6.6), (x + 0.8, 12.2, 8.4), CHROME, share="handle_post")

    body.box("handle_grip", (3, 12.2, 6.8), (13, 12.8, 8.2), RUBBER)
    return body


FRONT = {"size": (344, 206), "screen": (14, 24, 180, 144), "columns": (225, 267, 309), "rows": (8, 56, 104, 152)}


def shade(color, factor):
    return tuple(min(255, int(channel * factor)) for channel in color)


def front_panel():
    image = Image.new("RGBA", (512, 256), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    width, height = FRONT["size"]
    generator = np.random.default_rng(465)

    draw.rounded_rectangle((0, 0, width - 1, height - 1), 5, fill=(18, 22, 26))
    draw.rounded_rectangle((1, 1, width - 2, height - 2), 4, fill=shade(PANEL_COLOR, 1.2))
    draw.rounded_rectangle((3, 3, width - 2, height - 2), 4, fill=shade(PANEL_COLOR, 0.62))
    draw.rounded_rectangle((3, 3, width - 4, height - 4), 3, fill=PANEL_COLOR)

    for x in range(3, width - 3):
        for y in range(3, height - 3):
            if image.getpixel((x, y))[:3] == PANEL_COLOR:
                image.putpixel((x, y), (*shade(PANEL_COLOR, 1.0 + generator.uniform(-0.018, 0.018)), 255))

    for x, y in ((8, 8), (width - 9, 8), (8, height - 9), (width - 9, height - 9)):
        draw.ellipse((x - 2, y - 2, x + 2, y + 2), fill=(120, 126, 128), outline=(70, 76, 80))
        draw.line((x - 1, y + 1, x + 1, y - 1), fill=(46, 50, 54))

    left, top, screen_width, screen_height = FRONT["screen"]
    draw.rounded_rectangle((left - 7, top - 7, left + screen_width + 6, top + screen_height + 6), 5, fill=(24, 26, 30))
    draw.rounded_rectangle((left - 5, top - 5, left + screen_width + 6, top + screen_height + 6), 4, fill=(58, 62, 68))
    draw.rounded_rectangle((left - 5, top - 5, left + screen_width + 4, top + screen_height + 4), 4, fill=(36, 38, 43))
    draw.rectangle((left, top, left + screen_width - 1, top + screen_height - 1), fill=(12, 26, 20))

    for column in range(11):
        x = left + min(column * 18, screen_width - 1)
        draw.line((x, top, x, top + screen_height - 1), fill=(30, 58, 44))

    for row in range(9):
        y = top + min(row * 18, screen_height - 1)
        draw.line((left, y, left + screen_width - 1, y), fill=(30, 58, 44))

    middle_x, middle_y = left + 90, top + 72
    draw.line((middle_x, top, middle_x, top + screen_height - 1), fill=(46, 88, 66))
    draw.line((left, middle_y, left + screen_width - 1, middle_y), fill=(46, 88, 66))

    for tick in range(51):
        x = left + min(round(tick * 3.6), screen_width - 1)
        draw.line((x, middle_y - 1, x, middle_y + 1), fill=(46, 88, 66))

    for tick in range(41):
        y = top + min(round(tick * 3.6), screen_height - 1)
        draw.line((middle_x - 1, y, middle_x + 1, y), fill=(46, 88, 66))

    for row, accent, knobs in zip(FRONT["rows"], (YELLOW, BLUE, INK, m.RED), (2, 2, 2, 1)):
        draw.rounded_rectangle((204, row, 330, row + 45), 3, outline=shade(PANEL_COLOR, 0.72))
        draw.line((206, row + 1, 328, row + 1), fill=accent)

        for column in FRONT["columns"][:knobs]:
            knob(draw, column, row + 26)

    for x, accent in ((40, YELLOW), (110, BLUE)):
        draw.ellipse((x - 11, 178, x + 11, 200), fill=accent, outline=shade(accent, 0.6))
        draw.ellipse((x - 8, 181, x + 8, 197), fill=(196, 200, 204), outline=(92, 96, 100))
        draw.ellipse((x - 5, 184, x + 5, 194), fill=(226, 224, 214), outline=(120, 122, 124))
        draw.ellipse((x - 2, 187, x + 2, 191), fill=(30, 30, 34))

    draw.ellipse((174, 184, 184, 194), fill=(255, 116, 60), outline=(110, 44, 24))
    draw.point((177, 187), fill=(255, 226, 190))
    return image


def knob(draw, x, y):
    draw.ellipse((x - 9, y - 8, x + 10, y + 11), fill=shade(PANEL_COLOR, 0.68))
    draw.ellipse((x - 9, y - 9, x + 9, y + 9), fill=(26, 28, 32))

    for index in range(12):
        angle = 2.0 * np.pi * index / 12
        draw.point((x + round(8.4 * np.cos(angle)), y + round(8.4 * np.sin(angle))), fill=(74, 78, 84))

    draw.ellipse((x - 6, y - 6, x + 6, y + 6), fill=(48, 51, 57), outline=(66, 70, 77))


def main():
    texture = Texture(f"block/{NAME}/{NAME}")
    body = build(texture, trace=False)
    inventory = build(texture, trace=True)

    print(body.save(f"{NAME}/body"))
    print(inventory.save(f"{NAME}/inventory"))
    print(texture.save())
    item_model(NAME, f"{NAME}/inventory")

    target = ASSETS / f"eln2/textures/gui/container/{NAME}.png"
    front_panel().save(target)
    print(target)


if __name__ == "__main__":
    main()
