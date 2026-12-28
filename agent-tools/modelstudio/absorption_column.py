"""Model of the absorption column, 1 block wide and 3 tall, and of a drop that falls behind its sight glass.

The game moves the column 1 block up. The front with the sight glass faces south.

python agent-tools/modelstudio/absorption_column.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
FRAME = parts.FRAME
STONEWARE_COLOR = (168, 120, 84)
STONEWARE = m.metal(STONEWARE_COLOR, grime=0.12, edges=False, settle=0.06)
FLANGE_COLOR = (124, 82, 56)
FLANGE = m.metal(FLANGE_COLOR, grime=0.14, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
LEAD = m.metal((122, 126, 134), grime=0.12, edges=False)


def packing(surface):
    """Broken stoneware rings behind the sight glass."""
    noise = m.smooth_noise(surface, 3)
    colors = m.tint((150, 104, 74), 0.7 + 0.35 * m.steps((noise - noise.min()) / max(np.ptp(noise), 1e-6), 0.25))
    colors[surface.random.random(noise.shape) < 0.12] = (84, 58, 44)
    return colors


def ring_face(radius, color, rim):
    return m.radial(CENTER, "y", [(radius * 0.8, 0.8), (radius, 1.0)], color, rim=rim)


def column(texture):
    model = Model(texture)
    model.box("plinth", (0.8, -16, 0.8), (15.2, -14, 15.2), FRAME)

    for name, x, z in (("a", 1.4, 1.4), ("b", 13.0, 1.4), ("c", 1.4, 13.0), ("d", 13.0, 13.0)):
        model.box(f"leg_{name}", (x, -14, z), (x + 1.6, -5.4, z + 1.6), FRAME, share="leg")

    model.box("cradle", (1.2, -5.4, 1.2), (14.8, -4, 14.8), FRAME)

    # The sump, where the acid collects:
    model.drum("sump", CENTER, 5.2, -13, -4, ring_face(5.2, (122, 126, 134), LEAD), axis="y")

    for side, axis, start, end in (("west", "x", 0, 3.4), ("east", "x", 12.6, 16), ("north", "z", 0, 3.4), ("south", "z", 12.6, 16)):
        center = {"x": (0, -9, 8), "z": (8, -9, 0)}[axis]
        parts.nozzle(model, f"nozzle_{side}", center, axis, start, end, radius=2.2)

    model.drum("shell", CENTER, 6.0, -3, 26.2, ring_face(6.0, STONEWARE_COLOR, STONEWARE), axis="y")

    for index, (low, high) in enumerate(((-4, -2.8), (5.6, 7.4), (16, 17.8), (26.2, 27.2))):
        model.drum(f"flange_{index}", CENTER, 6.9, low, high, ring_face(6.9, FLANGE_COLOR, FLANGE), axis="y")

        for name, x, z in (("a", 3.0, 3.0), ("b", 12.2, 3.0), ("c", 3.0, 12.2), ("d", 12.2, 12.2)):
            model.box(f"bolt_{index}_{name}", (x, low + 0.3, z), (x + 0.8, high + 0.4, z + 0.8), BOLT, share="bolt")

    # The sight glass:
    model.box("glass_frame_left", (5.6, -2, 13.4), (6.4, 5, 14.6), FRAME, share="glass_frame")
    model.box("glass_frame_right", (9.6, -2, 13.4), (10.4, 5, 14.6), FRAME, share="glass_frame")
    model.box("glass_frame_low", (6.4, -2, 13.4), (9.6, -1.2, 14.6), FRAME, share="glass_frame_end")
    model.box("glass_frame_high", (6.4, 4.2, 13.4), (9.6, 5, 14.6), FRAME, share="glass_frame_end")
    model.box("packing", (6.4, -1.2, 13.4), (9.6, 4.2, 13.9), packing, omit=("north", "up", "down", "west", "east"))

    # The head with the water inlet, and the pipe that lifts water to it:
    model.drum("head", CENTER, 4.6, 27.2, 29.4, ring_face(4.6, STONEWARE_COLOR, STONEWARE), axis="y")
    parts.nozzle(model, "vent", CENTER, "y", 29.4, 32, radius=2.4)
    model.box("water_riser", (13.4, -9, 3.6), (14.4, 25.6, 4.6), LEAD)
    model.box("water_feed", (11.6, 24.6, 3.6), (13.4, 25.6, 4.6), LEAD)
    model.box("water_foot", (12.4, -9, 4.6), (14.4, -8, 7.0), LEAD)

    for index, y in enumerate((1.4, 11.8, 22.2)):
        model.box(f"clamp_{index}", (12.6, y, 3.4), (14.6, y + 0.8, 4.8), FRAME, share="clamp")

    return model


def drop(texture):
    """Falls behind the glass. Its bottom is at the bottom of its block."""
    model = Model(texture)
    model.box("drop", (7.8, 0, 13.95), (8.2, 0.8, 14.1), parts.plain((196, 226, 240)), omit=("north",))
    return model


def glass(texture):
    model = Model(texture)
    model.box("glass", (6.4, -1.2, 14.25), (9.6, 4.2, 14.4), m.glass, omit=("north", "up", "down", "west", "east"))
    return model


def main():
    texture = Texture("block/absorption_column/absorption_column", size=256)
    models = {"column": column(texture), "drop": drop(texture), "glass": glass(texture)}
    texture.reserve(*models.values())

    for name, model in models.items():
        print(model.save(f"absorption_column/{name}"))

    print(Model(texture).extend(models["column"], scale=0.36, offset=(5.12, 5.16, 5.12)).save("absorption_column/inventory"))
    print(texture.save())
    item_model("absorption_column", "absorption_column/inventory")


if __name__ == "__main__":
    main()
