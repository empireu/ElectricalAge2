"""Backgrounds for menus in the style of the vanilla ones, 176x166 pixels with the moving parts to the right of them."""

from PIL import Image, ImageDraw

from render import ASSETS

PANEL = (198, 198, 198, 255)
LIGHT = (255, 255, 255, 255)
SHADE = (85, 85, 85, 255)
SLOT = (139, 139, 139, 255)
DARK = (55, 55, 55, 255)


class Menu:
    def __init__(self):
        self.image = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
        self.draw = ImageDraw.Draw(self.image)
        self.draw.rounded_rectangle((0, 0, 175, 165), 3, fill=(0, 0, 0, 255))
        self.draw.rounded_rectangle((1, 1, 173, 163), 2, fill=LIGHT)
        self.draw.rounded_rectangle((3, 3, 174, 164), 2, fill=SHADE)
        self.draw.rectangle((3, 3, 172, 162), fill=PANEL)

    def recess(self, x, y, width, height):
        self.draw.rectangle((x, y, x + width - 1, y + height - 1), fill=LIGHT)
        self.draw.rectangle((x, y, x + width - 2, y + height - 2), fill=DARK)
        self.draw.rectangle((x + 1, y + 1, x + width - 2, y + height - 2), fill=SLOT)

    def slots(self, x, y, columns, rows):
        """x and y are the position of the first item, like in the code of the menu."""
        for row in range(rows):
            for column in range(columns):
                self.recess(x - 1 + 18 * column, y - 1 + 18 * row, 18, 18)

    def player_slots(self):
        self.slots(8, 84, 9, 3)
        self.slots(8, 142, 9, 1)

    def arrow(self, x, y, color, length=54):
        """An arrow of 12 pixels height that points to the right."""
        shaft = length - 10
        self.draw.rectangle((x, y + 4, x + shaft - 1, y + 7), fill=color)

        for step in range(10):
            column = x + shaft + step
            self.draw.rectangle((column, y + max(0, step // 2 + 1), column, y + min(11, 10 - step // 2)), fill=color)

    def save(self, name):
        target = ASSETS / f"eln2/textures/gui/container/{name}.png"
        target.parent.mkdir(parents=True, exist_ok=True)
        self.image.save(target)
        print(target)
