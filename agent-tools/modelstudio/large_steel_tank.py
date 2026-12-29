"""Models of the large steel tank, 3 blocks wide, deep and tall. Its front is in the south.

Coordinates here start at the ground, at the block in the middle of the front. Models may only span from -16 to 32,
so they are saved SHIFT away, and the game moves them back. The pointer shows how full the tank is.

python agent-tools/modelstudio/large_steel_tank.py
"""

import materials as m
from studio import ShiftedModel, Texture, item_model

SHIFT = (0, -16, 16)
AXIS = (8, 0, -8)
RADIUS = 21.4
WALL_TOP = 42.0

SHELL_COLOR = (176, 180, 178)
SHELL = m.painted(SHELL_COLOR, chips=0.03, grime=0.14)
STRIPE = m.painted((178, 92, 44), chips=0.05, grime=0.14)
ROOF_COLOR = (150, 154, 154)
CONCRETE = m.metal((128, 126, 122), grime=0.1, rough=0.07)
STEEL = m.metal((112, 116, 120), grime=0.18, settle=0.0)
DARK = m.metal(m.DARK_IRON, grime=0.18, settle=0.0)
FLANGE_COLOR = (104, 108, 112)
FLANGE = m.metal(FLANGE_COLOR, grime=0.18, edges=False, settle=0.0)
BOARD = m.metal((226, 222, 204), grime=0.05, edges=False, settle=0.0)
POINTER = m.metal(m.RED, edges=False, settle=0.0)


def rings(center, axis, *arguments, **options):
    """The painter sees the shifted model, so its center has to move as well."""
    return m.radial(tuple(value + offset for value, offset in zip(center, SHIFT)), axis, *arguments, **options)


def shell(model):
    model.box("plinth", (-15.4, 0, -31.4), (31.4, 2, 15.4), CONCRETE)
    roof = rings(AXIS, "y", [(6, 1.06), (14, 1.0), (30, 0.92)], ROOF_COLOR, rim=SHELL)
    model.drum("wall", AXIS, RADIUS, 2, WALL_TOP, roof, axis="y", sides=16, omit=("down",))

    for index, y in enumerate((2.0, 15.0, 28.0, 40.6)):
        model.ring(f"band_{index}", AXIS, RADIUS - 0.4, RADIUS + 0.5, y, y + 1.4, STEEL, axis="y", share="band")

    model.ring("stripe", AXIS, RADIUS - 0.4, RADIUS + 0.2, 32.0, 36.0, STRIPE, axis="y", omit=("up", "down"))

    for index, (radius, low, high) in enumerate(((17.0, 42.0, 43.4), (12.0, 43.4, 44.8), (7.0, 44.8, 46.2))):
        ring = rings(AXIS, "y", [(4, 1.06), (30, 0.98)], ROOF_COLOR, rim=STEEL)
        model.drum(f"roof_{index}", AXIS, radius, low, high, ring, axis="y", sides=16, omit=("down",))


def flanges(model):
    """One pipe connection in the middle of every side and one on the roof."""
    x, _, z = AXIS

    def face(center, axis):
        return rings(center, axis, [(1.6, 0.2), (2.6, 0.7), (4.5, 1.0)], FLANGE_COLOR, rim=FLANGE)

    for name, axis, center, neck, plate in (
        ("south", "z", (x, 8, 0), (12.0, 14.6), (14.6, 16.0)),
        ("north", "z", (x, 8, 0), (-30.6, -28.0), (-32.0, -30.6)),
        ("west", "x", (0, 8, z), (-14.6, -12.0), (-16.0, -14.6)),
        ("east", "x", (0, 8, z), (28.0, 30.6), (30.6, 32.0)),
        ("top", "y", (x, 0, z), (46.0, 46.8), (46.8, 48.0)),
    ):
        model.drum(f"neck_{name}", center, 2.8, *neck, FLANGE, axis=axis, sides=8)
        model.drum(f"flange_{name}", center, 4.2, *plate, face(center, axis), axis=axis, sides=8)


def gauge(model):
    """A white board with marks, on which the pointer moves up."""
    model.box("board", (17.0, 5.0, 12.2), (21.4, 39.0, 12.8), BOARD)
    model.box("board_foot", (17.6, 3.4, 10.0), (20.8, 5.0, 12.8), DARK)
    model.box("board_head", (17.6, 39.0, 10.0), (20.8, 40.2, 12.8), DARK)
    model.box("rail", (18.0, 5.0, 12.8), (18.6, 39.0, 13.3), STEEL)

    for index in range(11):
        width = 1.8 if index % 5 == 0 else 1.1
        y = 7.0 + 3.0 * index
        model.box(f"mark_{index}", (21.2 - width, y - 0.2, 12.8), (21.2, y + 0.2, 12.95), DARK, share=f"mark_{width}")


def ladder(model):
    for index, x in enumerate((-6.0, -0.8)):
        model.box(f"ladder_{index}", (x, 2.0, 12.4), (x + 0.8, 45.0, 13.2), DARK, share="ladder")

    for index in range(14):
        y = 4.0 + 3.0 * index
        model.box(f"rung_{index}", (-5.2, y, 12.6), (-0.8, y + 0.6, 13.0), DARK, share="rung")

    for index, y in enumerate((14.0, 27.0, 40.4)):
        for side, x in enumerate((-6.0, -0.8)):
            model.box(f"ladder_hold_{index}_{side}", (x, y, 8.0), (x + 0.8, y + 0.8, 12.4), DARK, share="ladder_hold")


def body(texture):
    model = ShiftedModel(texture, SHIFT)
    shell(model)
    flanges(model)
    gauge(model)
    ladder(model)
    return model


def pointer(texture):
    model = ShiftedModel(texture, SHIFT)
    model.box("slider", (17.6, 6.2, 12.9), (19.0, 7.8, 13.7), DARK)
    model.box("arrow", (19.0, 6.6, 13.0), (20.4, 7.4, 13.5), POINTER)
    return model


def main():
    texture = Texture("block/tanks/large_steel_tank", size=512, density=2)
    parts = {"body": body(texture), "pointer": pointer(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"large_steel_tank/{name}"))

    print(ShiftedModel(texture, (0, 0, 0)).extend(*parts.values()).save("large_steel_tank/inventory"))
    print(texture.save())
    item_model("large_steel_tank", "large_steel_tank/inventory")


if __name__ == "__main__":
    main()
