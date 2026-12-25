"""Models of the gas wellhead, 1 block wide and 2 tall.

The shaft comes from the north and turns the table while the well is drilled. Gas leaves in the west and in the east.
The needle points straight up, the game turns it about z.

python agent-tools/modelstudio/gas_wellhead.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 8, 8)
GAUGE = (8, 28.4, 8)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
STEEL = m.metal(m.STEEL, grime=0.16, edges=False, settle=0.0)
CASTING = m.painted((58, 104, 78), chips=0.05)
RED = m.painted((176, 46, 36), chips=0.05, edges=False)
SHAFT_STEEL = m.brushed(m.STEEL, "z")


def plain(color):
    def paint(surface):
        return np.ones((surface.height, surface.width, 1)) * np.array(color, dtype=float)

    return paint


def pipe(model, name, radius, start, end, material, axis="y", center=CENTER, sides=8):
    face = m.radial(center, axis, [(radius * 0.6, 0.8), (radius, 1.0)], m.IRON, rim=material)
    model.drum(name, center, radius, start, end, face, axis=axis, sides=sides)


def wheel(model, name, center, radius, start, end, axis):
    face = m.radial(center, axis, [(0.8, 0.7), (radius - 0.7, 0.3), (radius, 1.0)], (176, 46, 36), spokes=4,
                    spoke_color=(176, 46, 36), spoke_range=(0.6, radius - 0.5), rim=RED)
    model.drum(name, center, radius, start, end, face, axis=axis, sides=8)


def body(texture):
    model = Model(texture)
    model.box("plinth", (1.6, 0, 1.6), (14.4, 1.4, 14.4), FRAME)
    pipe(model, "head", 4.2, 1.4, 4.6, STEEL, sides=16)
    pipe(model, "head_flange", 5.2, 4.6, 5.4, FRAME, sides=16)
    model.box("spool", (5, 5.4, 5), (11, 10.6, 11), CASTING)

    for side, start, end in (("west", 0, 5), ("east", 11, 16)):
        center = ((start + end) / 2, 8, 8)
        flange = (0, 1.0) if side == "west" else (15, 16)
        pipe(model, f"arm_{side}", 1.5, start + (0.9 if side == "west" else 0), end - (0.9 if side == "east" else 0), STEEL, axis="x", center=center)
        face = m.radial(center, "x", [(1.0, 0.25), (1.6, 1.0), (1.8, 0.7), (2.4, 1.1)], m.IRON)
        model.drum(f"nozzle_{side}", center, 2.1, *flange, face, axis="x", sides=8)

    model.box("gear_housing", (5.2, 4.2, 0.8), (10.8, 11.6, 5), CASTING, omit=("south",))
    model.box("gear_lid", (4.8, 11.6, 0.6), (11.2, 12.2, 5.2), FRAME)
    pipe(model, "gland", 1.7, 0.3, 0.8, FRAME, axis="z")
    model.box("gear_foot", (6, 1.4, 1.8), (10, 4.2, 4.4), FRAME)
    pipe(model, "table_ring", 4.6, 10.6, 11.4, FRAME, sides=16)

    pipe(model, "tree", 1.6, 11.3, 25.8, STEEL)
    model.box("valve_low", (5.6, 14.4, 5.6), (10.4, 18.2, 10.4), CASTING)
    pipe(model, "stem_low", 0.6, 10.4, 12.4, STEEL, axis="z", center=(8, 16.3, 8))
    wheel(model, "wheel_low", (8, 16.3, 8), 2.7, 12.4, 13.0, "z")
    pipe(model, "flange_mid", 2.6, 19.0, 19.8, FRAME)
    model.box("valve_high", (5.9, 20.6, 5.9), (10.1, 24, 10.1), CASTING)

    for side, stem, rim in (("west", (4.2, 5.9), (3.7, 4.2)), ("east", (10.1, 11.8), (11.8, 12.3))):
        pipe(model, f"stem_{side}", 0.5, *stem, STEEL, axis="x", center=(8, 22.3, 8))
        wheel(model, f"wheel_{side}", (8, 22.3, 8), 2.1, *rim, "x")

    pipe(model, "cap", 2.4, 25.8, 26.6, FRAME)
    pipe(model, "gauge_neck", 0.6, 26.6, 27.0, m.metal(m.BRASS, edges=False, settle=0.0))
    face = m.radial(GAUGE, "z", [(0.5, 0.5), (2.0, 1.1), (2.3, 0.6)], (226, 222, 206), rim=m.metal(m.BRASS, edges=False, settle=0.0))
    model.drum("gauge", GAUGE, 2.3, 7.2, 8.8, face, axis="z", sides=8)
    return model


def shaft(texture):
    model = Model(texture)
    model.drum("shaft", CENTER, 0.75, 0, 0.7, SHAFT_STEEL, axis="z", sides=8)
    model.box("key", (7.7, 8.6, 0.05), (8.3, 9.1, 0.3), FRAME)
    return model


def table(texture):
    model = Model(texture)
    face = m.radial(CENTER, "y", [(1.8, 0.5), (3.6, 0.9), (4.2, 1.1)], m.IRON, spokes=8, spoke_color=m.YELLOW, spoke_range=(2.4, 3.6), rim=m.hazard(width=2))
    model.drum("table", CENTER, 4.2, 11.4, 12.6, face, axis="y", sides=8)
    model.box("grip_west", (4.9, 12.6, 7.3), (6.2, 13.6, 8.7), FRAME, share="grip")
    model.box("grip_east", (9.8, 12.6, 7.3), (11.1, 13.6, 8.7), FRAME, share="grip")
    return model


def needle(texture):
    model = Model(texture)
    model.box("needle", (7.85, 28.0, 8.8), (8.15, 30.1, 8.95), plain((186, 34, 28)), omit=("north",))
    model.box("pin", (7.7, 28.1, 8.8), (8.3, 28.7, 9.05), plain((40, 40, 42)), omit=("north",))
    return model


def main():
    texture = Texture("block/gas_wellhead/gas_wellhead", 256)
    parts = {"body": body(texture), "shaft": shaft(texture), "table": table(texture), "needle": needle(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"gas_wellhead/{name}"))

    display = {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -3.8, 0], "scale": [0.42, 0.42, 0.42]},
        "ground": {"translation": [0, 2, 0], "scale": [0.22, 0.22, 0.22]},
        "fixed": {"translation": [0, -3, 0], "scale": [0.38, 0.38, 0.38]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1, 0], "scale": [0.26, 0.26, 0.26]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]},
    }
    inventory = Model(texture).extend(*parts.values())
    print(inventory.save("gas_wellhead/inventory", display))
    print(texture.save())
    item_model("gas_wellhead", "gas_wellhead/inventory")


if __name__ == "__main__":
    main()
