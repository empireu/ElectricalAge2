"""Menu of the lathe: a bar that is turned down to a stepped shaft, with the slot of the tool below it.

python agent-tools/modelstudio/lathe_menu.py
"""

from menu import Menu

SHADOW = (139, 139, 139, 255)
OUTLINE = (85, 85, 85, 255)
STEEL = (214, 219, 226, 255)
HIGHLIGHT = (245, 248, 252, 255)
CENTER = 43
PROFILE = ((54, 74, 8), (75, 96, 6), (97, 113, 4), (114, 127, 2))
TOOL = (82, 58)


def bar(menu, fill, highlight):
    for start, end, radius in PROFILE:
        menu.draw.rectangle((start, CENTER - radius, end, CENTER + radius), fill=fill)

        if highlight is not None:
            menu.draw.rectangle((start, CENTER - radius // 2, end, CENTER - radius // 2 + 1), fill=highlight)
            menu.draw.line((start, CENTER + radius, end, CENTER + radius), fill=OUTLINE)


def frame():
    menu = Menu()
    menu.slots(33, 35, 1, 1)
    menu.slots(131, 35, 1, 1)
    menu.slots(*TOOL, 1, 1)
    menu.player_slots()
    return menu


def main():
    base = frame()
    bar(base, SHADOW, None)
    base.save("lathe_base")
    progress = frame()
    bar(progress, STEEL, HIGHLIGHT)
    progress.save("lathe_progress")


if __name__ == "__main__":
    main()
