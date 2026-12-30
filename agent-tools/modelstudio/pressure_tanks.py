"""Models of the pressure tanks: small upright ones out of three metals and a large one of steel that lies on its side.

The front is in the south. The small tanks are 1 block wide and 2 blocks tall. The large one is 2 blocks wide and tall
and 4 blocks deep. It is made of two halves, because models may only span from -16 to 32, and the game puts the second
half behind the first one.

python agent-tools/modelstudio/pressure_tanks.py
"""

import materials as m
from joints import turned
from studio import Model, Texture, item_model

DIAL_COLOR = (228, 226, 214)
DARK = m.metal(m.DARK_IRON, grime=0.16, settle=0.0)
STEEL = m.metal((128, 132, 138), grime=0.16, edges=False, settle=0.0)
FLANGE_COLOR = (104, 108, 112)
FLANGE = m.metal(FLANGE_COLOR, grime=0.16, edges=False, settle=0.0)
VALVE = m.metal(m.RED, edges=False, settle=0.0)
NEEDLE = m.metal((170, 34, 28), edges=False, settle=0.0)
CONCRETE = m.metal((128, 126, 122), grime=0.1, rough=0.07)

METALS = {
    "bronze": ((176, 122, 62), (120, 78, 40)),
    "steel": ((116, 132, 158), (70, 80, 98)),
    "aluminium": ((206, 212, 218), (92, 132, 172)),
}

# The lined tank has red bands, the color of hydrogen on the other machines:
LARGE_TANKS = {
    "large_steel_pressure_tank": METALS["steel"][1],
    "large_lined_pressure_tank": (150, 48, 42),
}

SMALL_AXIS = (8, 0, 8)
SMALL_RADIUS = 6.4
SMALL_DIAL = (8, 20, 0)
LARGE_AXIS = (16, 17, 0)
LARGE_RADIUS = 14.2
LARGE_DIAL = (16, 17, 0)


def flange_face(center, axis):
    return m.radial(center, axis, [(1.5, 0.2), (2.4, 0.7), (4.5, 1.0)], FLANGE_COLOR, rim=FLANGE)


def dial(model, center, radius, start, end):
    face = m.radial(center, "z", [(radius * 0.14, 0.3), (radius * 0.74, 1.0), (radius * 0.86, 0.55), (radius, 0.35)],
                    DIAL_COLOR, rim=DARK)
    model.drum("dial", center, radius, start, end, face, sides=16, omit=("north",))


def small_tank(texture, metal):
    color, trim_color = METALS[metal]
    shell = m.metal(color, grime=0.14, edges=False, settle=0.0)
    trim = m.metal(trim_color, grime=0.14, edges=False, settle=0.0)
    cap = m.radial(SMALL_AXIS, "y", [(2.6, 1.08), (4.6, 1.0), (8, 0.92)], color, rim=shell)

    model = Model(texture)
    model.box("base", (1.5, 0, 1.5), (14.5, 1.2, 14.5), DARK)
    model.drum("skirt", SMALL_AXIS, 5.6, 1.2, 3.0, trim, axis="y", sides=16, omit=("down", "up"))
    model.drum("shell", SMALL_AXIS, SMALL_RADIUS, 3.0, 25.4, cap, axis="y", sides=16)

    for index, y in enumerate((3.6, 13.4, 23.6)):
        model.ring(f"band_{index}", SMALL_AXIS, SMALL_RADIUS - 0.3, SMALL_RADIUS + 0.4, y, y + 1.2, trim, axis="y",
                   share="band")

    for index, (radius, low, high) in enumerate(((5.4, 25.4, 26.6), (3.8, 26.6, 27.6))):
        model.drum(f"dome_{index}", SMALL_AXIS, radius, low, high, cap, axis="y", sides=16, omit=("down",))

    for name, axis, center, neck, plate in (
        ("south", "z", (8, 8, 0), (14.0, 14.8), (14.8, 16.0)),
        ("north", "z", (8, 8, 0), (1.2, 2.0), (0.0, 1.2)),
        ("west", "x", (0, 8, 8), (1.2, 2.0), (0.0, 1.2)),
        ("east", "x", (0, 8, 8), (14.0, 14.8), (14.8, 16.0)),
        ("top", "y", (8, 0, 8), (27.6, 30.8), (30.8, 32.0)),
    ):
        model.drum(f"neck_{name}", center, 2.4, *neck, FLANGE, axis=axis, sides=8)
        model.drum(f"flange_{name}", center, 3.6, *plate, flange_face(center, axis), axis=axis, sides=8)

    model.box("dial_mount", (7.2, 19.2, 13.8), (8.8, 20.8, 14.6), DARK)
    dial(model, SMALL_DIAL, 2.6, 14.6, 15.3)
    return model


def small_needle(texture):
    """It points up, the game turns it around the center of the dial."""
    model = Model(texture)
    model.box("needle", (7.75, 19.5, 15.3), (8.25, 21.9, 15.55), NEEDLE)
    return model


def large_half(texture, trim_color):
    """Half of the lying tank, from its middle in the north to its end in the south."""
    shell = m.painted((214, 214, 206), chips=0.03, grime=0.12)
    trim = m.metal(trim_color, grime=0.14, edges=False, settle=0.0)
    cap = m.radial(LARGE_AXIS, "z", [(5, 1.06), (10, 1.0), (22, 0.92)], (206, 206, 198), rim=shell, swirl=0.0)

    model = Model(texture)
    model.drum("shell", LARGE_AXIS, LARGE_RADIUS, -16.0, 9.4, cap, sides=16, omit=("north",))

    for index, (radius, start, end) in enumerate(((12.6, 9.4, 11.4), (9.6, 11.4, 13.0), (5.6, 13.0, 14.0))):
        model.drum(f"end_{index}", LARGE_AXIS, radius, start, end, cap, sides=16, omit=("north",))

    for index, z in enumerate((-15.2, -4.0, 7.4)):
        model.ring(f"band_{index}", LARGE_AXIS, LARGE_RADIUS - 0.3, LARGE_RADIUS + 0.5, z, z + 1.4, trim, share="band")

    model.box("saddle_foot", (2.0, 0, -7.0), (30.0, 1.6, 1.0), CONCRETE)
    model.box("saddle", (5.0, 1.6, -5.4), (27.0, 6.4, -0.6), DARK)

    for index, x in enumerate((8, 24)):
        center = (x, 8, 0)
        model.drum(f"neck_{index}", center, 2.4, 8.0, 14.8, FLANGE, sides=8, omit=("north",))
        model.drum(f"flange_{index}", center, 3.6, 14.8, 16.0, flange_face(center, "z"), sides=8)

    model.drum("hatch", (16, 0, -9), 4.6, 30.4, 31.4, m.radial((16, 0, -9), "y", [(2.6, 1.05), (5, 0.8)], trim_color,
               rim=trim), axis="y", sides=16, omit=("down",))
    model.box("valve_stem", (15.4, 31.4, -9.6), (16.6, 32.0, -8.4), VALVE)
    return model


def large_dial(texture):
    model = Model(texture)
    model.box("dial_mount", (15.0, 16.0, 14.0), (17.0, 18.0, 14.6), DARK)
    dial(model, LARGE_DIAL, 4.0, 14.6, 15.3)
    return model


def large_needle(texture):
    model = Model(texture)
    model.box("needle", (15.65, 16.3, 15.3), (16.35, 20.0, 15.6), NEEDLE)
    return model


def main():
    for metal in METALS:
        name = f"{metal}_pressure_tank"
        texture = Texture(f"block/tanks/{name}", size=256, density=2)
        parts = {"body": small_tank(texture, metal), "needle": small_needle(texture)}
        texture.reserve(*parts.values())

        for part, model in parts.items():
            print(model.save(f"{name}/{part}"))

        print(Model(texture).extend(*parts.values()).save(f"{name}/inventory"))
        print(texture.save())
        item_model(name, f"{name}/inventory")

    for name, trim_color in LARGE_TANKS.items():
        texture = Texture(f"block/tanks/{name}", size=512, density=2)
        half = large_half(texture, trim_color)
        parts = {"half": half, "dial": large_dial(texture), "needle": large_needle(texture)}
        texture.reserve(*parts.values())

        for part, model in parts.items():
            print(model.save(f"{name}/{part}"))

        inventory = Model(texture)
        inventory.extend(half, parts["dial"], parts["needle"], offset=(0, 0, 16), scale=0.5)
        inventory.extend(turned(half, 2), offset=(8, 0, -8), scale=0.5)
        print(inventory.save(f"{name}/inventory"))
        print(texture.save())
        item_model(name, f"{name}/inventory")


if __name__ == "__main__":
    main()
