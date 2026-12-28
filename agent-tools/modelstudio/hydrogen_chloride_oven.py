"""Models of the hydrogen chloride oven, 1 block wide and 2 tall, with its quartz window and its white flame.

The game scales the flame in height, its layers turn against each other. The front faces south.

python agent-tools/modelstudio/hydrogen_chloride_oven.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
FRAME = parts.FRAME
COPPER = parts.COPPER
SHELL_COLOR = (70, 74, 84)
SHELL = m.metal(SHELL_COLOR, grime=0.18, rivets=6)
CASTING = m.metal((104, 106, 110), grime=0.16)
BRICK = m.metal((206, 196, 176), grime=0.16, edges=False)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
QUARTZ_RIM = m.metal((224, 220, 212), grime=0.05, edges=False, settle=0.0)
HYDROGEN_BAND = (196, 60, 48)
CHLORINE_BAND = (176, 190, 62)


def lining(surface):
    """Light firebrick with joints."""
    colors = BRICK(surface)
    row = np.floor(surface.position[..., 1] / 2.0)
    along = surface.position[..., 0] + surface.position[..., 2] + row * 1.7
    joint = (surface.position[..., 1] % 2.0 < 0.5) | (along % 3.4 < 0.5)
    colors[joint] *= 0.78
    return colors


def body(texture):
    model = Model(texture)
    model.box("plinth", (0.8, 0, 0.8), (15.2, 1.8, 15.2), FRAME)
    model.box("floor", (2.0, 1.8, 2.0), (14.0, 5.0, 13.6), SHELL)
    model.box("wall_back", (2.0, 5, 2.0), (14.0, 25, 3.4), SHELL)
    model.box("wall_left", (2.0, 5, 3.4), (3.4, 25, 13.6), SHELL, share="wall_side")
    model.box("wall_right", (12.6, 5, 3.4), (14.0, 25, 13.6), SHELL, share="wall_side")
    model.box("roof", (2.0, 25, 2.0), (14.0, 28, 13.6), SHELL)

    model.box("lining_back", (3.4, 5, 3.4), (12.6, 25, 4.4), lining, omit=("north",))
    model.box("lining_left", (3.4, 5, 4.4), (4.4, 25, 12.8), lining, omit=("west",), share="lining_side")
    model.box("lining_right", (11.6, 5, 4.4), (12.6, 25, 12.8), lining, omit=("east",), share="lining_side")

    # The front with the frame of the quartz window:
    model.box("front_low", (3.4, 5, 12.8), (12.6, 7.0, 14.4), CASTING, share="front")
    model.box("front_high", (3.4, 22.6, 12.8), (12.6, 25, 14.4), CASTING, share="front_high")
    model.box("front_left", (3.4, 7.0, 12.8), (4.9, 22.6, 14.4), CASTING, share="front_side")
    model.box("front_right", (11.1, 7.0, 12.8), (12.6, 22.6, 14.4), CASTING, share="front_side")
    model.box("quartz_low", (4.9, 7.0, 13.2), (11.1, 7.6, 14.1), QUARTZ_RIM, share="quartz_end")
    model.box("quartz_high", (4.9, 22.0, 13.2), (11.1, 22.6, 14.1), QUARTZ_RIM, share="quartz_end")

    for index, y in enumerate((5.6, 14.4, 23.4)):
        for name, x in (("left", 3.75), ("right", 11.45)):
            model.box(f"bolt_{name}_{index}", (x, y, 14.4), (x + 0.8, y + 0.8, 14.9), BOLT, omit=("north",), share="bolt")

    # The burner: chlorine comes up in the middle, hydrogen around it.
    model.drum("burner", CENTER, 2.4, 5, 6.2, m.radial(CENTER, "y", [(1.0, 0.4), (1.5, 1.0), (2.0, 0.4), (2.4, 1.0)], (150, 146, 138)), axis="y", sides=8)
    model.drum("burner_tip", CENTER, 1.4, 6.2, 7.0, m.radial(CENTER, "y", [(0.8, 0.35), (1.4, 1.0)], (206, 200, 188)), axis="y", sides=8)

    # The water jacket around the shell:
    for index, y in enumerate((9.0, 14.0, 19.0)):
        model.box(f"coil_left_{index}", (1.1, y, 3.0), (2.0, y + 1.0, 13.2), COPPER, omit=("east",), share="coil")
        model.box(f"coil_right_{index}", (14.0, y, 3.0), (14.9, y + 1.0, 13.2), COPPER, omit=("west",), share="coil")
        model.box(f"coil_back_{index}", (1.1, y, 1.1), (14.9, y + 1.0, 2.0), COPPER, omit=("south",), share="coil_back")

    parts.nozzle(model, "hydrogen", (0, 3.4, 8), "x", 0, 2.0, radius=2.0, band=HYDROGEN_BAND)
    parts.nozzle(model, "chlorine", (0, 3.4, 8), "x", 14.0, 16, radius=2.0, band=CHLORINE_BAND)
    parts.nozzle(model, "back", (8, 3.4, 0), "z", 0, 2.0, radius=2.0)
    model.box("lid", (3.0, 28, 3.0), (13.0, 29.2, 12.6), FRAME)
    parts.nozzle(model, "outlet", CENTER, "y", 29.2, 32, radius=2.6)
    return model


def quartz(surface):
    """Clearer than glass, with a cold tint and two reflections."""
    colors = np.zeros((surface.height, surface.width, 4))
    colors[...] = (220, 232, 246, 30)
    slant = surface.position[..., 0] + surface.position[..., 1]
    colors[np.abs(slant - 27.0) < 0.9] = (250, 252, 255, 104)
    colors[np.abs(slant - 24.6) < 0.4] = (250, 252, 255, 84)
    return colors


quartz.transparent = True


def window(texture):
    model = Model(texture)
    model.box("window", (4.9, 7.6, 13.5), (11.1, 22.0, 13.8), quartz, omit=("up", "down", "west", "east", "north"))
    return model


def flame_paint(low, high):
    """Goes from one color at the bottom to another at the top, in steps."""
    def paint(surface):
        shares = np.round(np.linspace(1.0, 0.0, surface.height) * 5) / 5
        rows = np.array(low, dtype=float) * (1 - shares[:, None]) + np.array(high, dtype=float) * shares[:, None]
        noise = surface.random.uniform(0.95, 1.04, (surface.height, surface.width, 1))
        return np.clip(rows[:, None, :] * noise, 0, 255)

    return paint


def flame(texture, name, widths, low, high):
    """A stack of boxes on the bottom of the block, 14 units tall."""
    model = Model(texture)
    height = 14 / len(widths)

    for index, width in enumerate(widths):
        first, last = (np.array(low) * (1 - share) + np.array(high) * share for share in (index / len(widths), (index + 1) / len(widths)))
        half = width / 2
        model.box(f"{name}_{index}", (8 - half, index * height, 8 - half), (8 + half, (index + 1) * height, 8 + half), flame_paint(first, last))

    return model


def main():
    texture = Texture("block/hydrogen_chloride_oven/hydrogen_chloride_oven", size=256)
    models = {
        "body": body(texture), "window": window(texture),
        "flame_outer": flame(texture, "outer", (2.0, 3.2, 3.8, 3.4, 2.6, 1.8, 1.0), (206, 222, 250), (226, 236, 236)),
        "flame_inner": flame(texture, "inner", (2.4, 3.9, 3.0, 2.0, 0.9), (255, 255, 255), (255, 255, 250)),
    }
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"hydrogen_chloride_oven/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], scale=0.5, offset=(4, 0, 4))
    inventory.extend(models["flame_outer"], scale=0.5, offset=(4, 3.5, 4))
    print(inventory.save("hydrogen_chloride_oven/inventory"))
    print(texture.save())
    item_model("hydrogen_chloride_oven", "hydrogen_chloride_oven/inventory")


if __name__ == "__main__":
    main()
