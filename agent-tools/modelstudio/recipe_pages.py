"""The texture that all recipe pages in JEI share: slots, arrow, panels and the icons of the facts.

python agent-tools/modelstudio/recipe_pages.py
"""

from PIL import Image, ImageDraw

from menu import DARK, LIGHT, Menu, SLOT
from render import ASSETS

COLORS = {
    "#": (30, 32, 38), "w": (238, 238, 238), "g": (160, 166, 174), "d": (98, 104, 114), "o": (255, 148, 38), "y": (255, 214, 92),
    "r": (226, 62, 48), "b": (92, 168, 232), "c": (178, 224, 248), "n": (190, 112, 66), "k": (112, 116, 128), "e": (104, 190, 116),
}

ICONS = {
    "time": ("..www....", ".w...w...", "w..g..w..", "w..g..w..", "w..ggow..", "w.....w..", ".w...w...", "..www....", "........."),
    "energy": ("....yy...", "...yy....", "..yy.....", ".yyyyy...", "...yyo...", "..yyo....", ".yyo.....", ".yo......", "........."),
    "power": ("..g..g...", "..g..g...", ".wwwwww..", ".wwwwww..", ".wggggw..", "..wggw...", "...gg....", "...gg....", "........."),
    "temperature": ("...ww....", "..w..w...", "..wr.w...", "..wr.w...", "..wr.w...", ".w.rr.w..", ".wrrrrw..", ".w.rr.w..", "..wwww..."),
    "cooling": ("...c.....", ".c.c.c...", "..ccc....", "cccwccc..", "..ccc....", ".c.c.c...", "...c.....", ".........", "........."),
    "flame": ("...o.....", "...oo....", "..oro....", ".orro.o..", ".oryoro..", "oryyyro..", "oryyyro..", ".oyyyo...", "........."),
    "shaft": ("...g.....", ".g.g.g...", "..ggg....", "gggkggg..", "..ggg....", ".g.g.g...", "...g.....", ".........", "........."),
    "torque": ("..ooo....", ".o...o...", "o.....o..", "o.....o..", "o..g.ooo.", "o.....o..", ".o.......", "..oo.....", "........."),
    "pressure": ("ddddddd..", "..ggg....", "...g.....", ".........", "ooooooo..", ".........", "...g.....", "..ggg....", "ddddddd.."),
    "resistance": (".........", "..o...o..", "..oo..oo.", ".o.o.o.o.", "go.o.o.og", "...oo..o.", "...o...o.", ".........", "........."),
    "density": ("...ggg...", "..g...g..", "...ggg...", "..ddddd..", ".ddddddd.", ".ddddddd.", "ddddddddd", "ddddddddd", "........."),
    "heat": (".r..r..r.", "r..r..r..", "r..r..r..", ".r..r..r.", "..r..r..r", "..r..r..r", ".r..r..r.", ".........", "ddddddddd"),
    "trays": ("..ggggg..", ".........", ".ooooooo.", ".........", ".ooooooo.", ".........", ".ooooooo.", ".........", "..ggggg.."),
    "catalyst": ("...www...", "....w....", "...w.w...", "...w.w...", "..w...w..", "..weeew..", ".weeeeew.", ".weeeeew.", "..wwwww.."),
    "rate": ("...b.....", "...b.....", "..bcb....", "..bcb....", ".bcbbb...", ".bcbbb...", ".bbbbb...", "..bbb....", "........."),
    "fuel": (".........", "...kk....", "..kddk...", ".kdkkkk..", ".kkkkdkk.", "kkdkkkkk.", "kkkkkkdk.", ".kkkkkk..", "........."),
}


def frame(draw, x, y, size, fill, light, dark, rivet):
    """A square that is stretched between its corners of 4 pixels."""
    draw.rectangle((x, y, x + size - 1, y + size - 1), fill=light)
    draw.rectangle((x, y, x + size - 2, y + size - 2), fill=dark)
    draw.rectangle((x + 1, y + 1, x + size - 2, y + size - 2), fill=fill)

    for column in (x + 2, x + size - 3):
        for row in (y + 2, y + size - 3):
            draw.point((column, row), fill=rivet)


def main():
    menu = Menu()
    menu.image = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    menu.draw = ImageDraw.Draw(menu.image)

    menu.recess(0, 0, 18, 18)
    menu.recess(20, 0, 26, 26)
    frame(menu.draw, 48, 0, 16, (184, 184, 184, 255), LIGHT, (120, 120, 120, 255), (120, 120, 120, 255))
    frame(menu.draw, 66, 0, 16, (46, 49, 57, 255), LIGHT, (24, 26, 31, 255), (92, 98, 110, 255))

    menu.arrow(0, 30, SLOT)
    menu.arrow(0, 44, LIGHT)
    pixels = menu.image.load()

    for x in range(54):
        for y in range(44, 56):
            if pixels[x, y][3]:
                blend = x / 54
                pixels[x, y] = (255, int(96 + 130 * blend), int(24 + 90 * blend), 255)

    for index, (name, rows) in enumerate(ICONS.items()):
        assert len(rows) == 9 and all(len(row) == 9 for row in rows), name

        for y, row in enumerate(rows):
            for x, character in enumerate(row):
                if character != ".":
                    pixels[index * 10 + x, 60 + y] = (*COLORS[character], 255)

    menu.save("recipe_pages")
    print("Icons:", ", ".join(ICONS))


if __name__ == "__main__":
    main()
