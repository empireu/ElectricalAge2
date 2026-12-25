"""Models of the flare stack, 1 block wide and 5 tall, and of its flame.

The base stands on the ground and takes pipes on all four sides. The segment is used three times.
The game scales the flame in height, its layers glow and turn against each other.

python agent-tools/modelstudio/flare_stack.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 8, 8)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
STEEL = m.metal(m.STEEL, grime=0.16, edges=False, settle=0.0)
WHITE = m.painted((214, 212, 204), chips=0.05, edges=False)
RED = m.painted((176, 46, 36), chips=0.05, edges=False)
SOOT = m.metal((46, 44, 44), grime=0.3, edges=False)


def plain(color):
    def paint(surface):
        return np.ones((surface.height, surface.width, 1)) * np.array(color, dtype=float)

    return paint


def flame_paint(low, high):
    """Goes from one color at the bottom to another at the top, in steps."""
    def paint(surface):
        shares = np.linspace(1.0, 0.0, surface.height)
        shares = np.round(shares * 5) / 5
        rows = np.array(low, dtype=float)[None, :] * (1 - shares[:, None]) + np.array(high, dtype=float)[None, :] * shares[:, None]
        noise = surface.random.uniform(0.92, 1.06, (surface.height, surface.width, 1))
        return np.clip(rows[:, None, :] * noise, 0, 255)

    return paint


def pipe(model, name, radius, start, end, material, sides=8):
    face = m.radial(CENTER, "y", [(radius * 0.6, 0.3), (radius, 1.0)], m.DARK_IRON, rim=material)
    model.drum(name, CENTER, radius, start, end, face, axis="y", sides=sides)


def base(texture):
    model = Model(texture)
    model.box("plinth", (1, 0, 1), (15, 1.6, 15), FRAME)
    model.drum("drum", CENTER, 5.4, 1.6, 10.6, m.radial(CENTER, "y", [(3, 0.7), (5.4, 1.0)], m.STEEL, rim=m.metal(m.STEEL, grime=0.2, edges=False)), axis="y", sides=16)
    model.drum("band", CENTER, 5.7, 9.4, 10.2, m.radial(CENTER, "y", [(5.7, 0.8)], m.DARK_IRON, rim=FRAME), axis="y", sides=16)
    model.drum("shoulder", CENTER, 3.8, 10.6, 12.4, m.radial(CENTER, "y", [(3.8, 0.9)], m.STEEL, rim=STEEL), axis="y", sides=16)
    pipe(model, "neck", 2.2, 12.4, 16, STEEL)

    for side, axis, start, end in (("west", "x", 0, 3.4), ("east", "x", 12.6, 16), ("north", "z", 0, 3.4), ("south", "z", 12.6, 16)):
        center = {"x": ((start + end) / 2, 8, 8), "z": (8, 8, (start + end) / 2)}[axis]
        face = m.radial(center, axis, [(1.0, 0.25), (1.6, 1.0), (1.8, 0.7), (2.4, 1.1)], m.IRON)
        model.drum(f"nozzle_{side}", center, 2.1, start, end, face, axis=axis, sides=8)

    model.box("igniter", (11.2, 1.6, 11.2), (14.4, 7.4, 14.4), m.metal((66, 72, 80), grime=0.16))
    model.box("igniter_lamp", (12.4, 5.4, 14.4), (13.2, 6.2, 14.7), plain((222, 70, 40)))
    model.box("igniter_plate", (11.8, 2.6, 14.4), (13.8, 4.4, 14.5), m.hazard(width=2), omit=("north",))
    model.box("conduit", (11.4, 7.4, 11.4), (12.2, 16, 12.2), m.metal(m.COPPER, edges=False, settle=0.0))
    return model


def segment(texture):
    model = Model(texture)
    pipe(model, "pipe_low", 2.0, 0, 8, RED)
    pipe(model, "pipe_high", 2.0, 8, 16, WHITE)
    pipe(model, "flange", 2.8, 15.1, 15.9, FRAME)

    for x in (6.6, 9.0):
        model.box(f"rail_{x}", (x, 0, 11.6), (x + 0.4, 16, 12.0), FRAME, share="rail")

    for index in range(4):
        height = 1.8 + 4 * index
        model.box(f"rung_{index}", (7.0, height, 11.7), (9.0, height + 0.4, 11.9), FRAME, share="rung")

    model.box("bracket", (7.4, 7.6, 9.8), (8.6, 8.4, 11.7), FRAME)
    model.box("conduit", (11.4, 0, 11.4), (12.2, 16, 12.2), m.metal(m.COPPER, edges=False, settle=0.0))
    model.box("clamp", (9.2, 3.6, 9.2), (11.9, 4.4, 11.9), FRAME)
    return model


def tip(texture):
    model = Model(texture)
    pipe(model, "pipe", 2.0, 0, 7, STEEL)
    pipe(model, "flange", 2.8, 0.1, 0.9, FRAME)
    model.drum("platform", CENTER, 6.4, 2.6, 3.2, m.by_face(FRAME, up=m.fins(m.IRON, 2), down=m.fins(m.IRON, 2)), axis="y", sides=8)
    pipe(model, "burner", 2.6, 7, 11, SOOT)
    face = m.radial(CENTER, "y", [(2.6, 0.2), (3.4, 0.9)], (46, 44, 44), rim=SOOT)
    model.drum("shield", CENTER, 3.4, 11, 13, face, axis="y", sides=8)

    for name, x, z in (("a", 4.0, 7.6), ("b", 11.2, 7.6), ("c", 7.6, 4.0), ("d", 7.6, 11.2)):
        model.box(f"pilot_{name}", (x, 3.2, z), (x + 0.8, 13.8, z + 0.8), SOOT, share="pilot")

    model.box("conduit", (11.4, 0, 11.4), (12.2, 2.6, 12.2), m.metal(m.COPPER, edges=False, settle=0.0))
    return model


def flame(texture, name, widths, low, high):
    """A stack of boxes, 16 units tall, that gets narrow at the top."""
    model = Model(texture)
    height = 16 / len(widths)

    for index, width in enumerate(widths):
        share = index / (len(widths) - 1)
        first = np.array(low) * (1 - share) + np.array(high) * share
        last = np.array(low) * (1 - min(1, share + 0.2)) + np.array(high) * min(1, share + 0.2)
        model.box(f"{name}_{index}", (8 - width / 2, index * height, 8 - width / 2), (8 + width / 2, (index + 1) * height, 8 + width / 2), flame_paint(first, last))

    return model


def main():
    texture = Texture("block/flare_stack/flare_stack", 256)
    parts = {
        "base": base(texture), "segment": segment(texture), "tip": tip(texture),
        "flame_outer": flame(texture, "outer", (3.4, 6.2, 7.4, 6.6, 5.0, 3.2, 1.6), (250, 150, 40), (214, 62, 22)),
        "flame_inner": flame(texture, "inner", (2.6, 4.2, 4.6, 3.8, 2.4, 1.2), (255, 246, 190), (255, 178, 58)),
    }
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"flare_stack/{name}"))

    display = {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -5.2, 0], "scale": [0.24, 0.24, 0.24]},
        "ground": {"translation": [0, 2, 0], "scale": [0.16, 0.16, 0.16]},
        "fixed": {"translation": [0, -4, 0], "scale": [0.22, 0.22, 0.22]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1, 0], "scale": [0.18, 0.18, 0.18]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.2, 0.2, 0.2]},
    }
    inventory = Model(texture).extend(parts["base"], offset=(0, -16, 0)).extend(parts["segment"]).extend(parts["tip"], offset=(0, 16, 0))
    print(inventory.save("flare_stack/inventory", display))
    texture.save()
    item_model("flare_stack", "flare_stack/inventory")


if __name__ == "__main__":
    main()
