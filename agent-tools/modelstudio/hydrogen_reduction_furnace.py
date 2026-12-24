"""Model of the hydrogen reduction furnace: an insulated tube furnace with its door in the south.

The electrical terminals are on the floor in the west and the east, the other flanges are for hydrogen.

python agent-tools/modelstudio/hydrogen_reduction_furnace.py
"""

import materials as m
from studio import DISPLAY, Model, Texture, facing_blockstate, item_model

AXIS = (8, 8, 8)
ENAMEL_COLOR = (186, 190, 184)
ENAMEL = m.painted(ENAMEL_COLOR, grime=0.16, chips=0.012, rivets=5)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
STEEL = m.metal((124, 128, 132), grime=0.16, edges=False, settle=0.0)
DOOR = m.metal((86, 90, 94), grime=0.18, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.16, edges=False, settle=0.0)
RUBBER = m.metal(m.RUBBER, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
HYDROGEN = m.painted((172, 52, 44), grime=0.12, chips=0.03)


def hydrogen_flange(model, name, axis, start, end):
    face = m.radial(AXIS, axis, [(1.1, 0.25), (1.9, 0.75), (3.0, 1.0)], (124, 128, 132), rim=HYDROGEN)
    model.drum(f"flange_{name}", AXIS, 2.6, start, end, face, axis=axis, sides=8)


def furnace(texture):
    model = Model(texture)

    for name, x in (("right", 1.6), ("left", 11.8)):
        model.box(f"rail_{name}", (x, 0, 0.8), (x + 2.6, 1.8, 15.2), FRAME, share="rail")

    model.box("body", (1, 1.8, 1), (15, 13.6, 13.4), ENAMEL)
    model.box("roof", (0.6, 13.6, 0.6), (15.4, 14.6, 13.8), FRAME)
    model.box("vent_right", (1.6, 14.6, 1.8), (4.6, 15.3, 12.6), m.fins(m.DARK_IRON, 2), share="vent")
    model.box("vent_left", (11.4, 14.6, 1.8), (14.4, 15.3, 12.6), m.fins(m.DARK_IRON, 2), share="vent")

    for name, x in (("right", 0.7), ("left", 14.3)):
        for side, z in (("back", 0.7), ("front", 12.7)):
            model.box(f"corner_{name}_{side}", (x, 1.6, z), (x + 1, 13.6, z + 1), FRAME, share="corner")

    model.box("panel", (2.4, 2.4, 13.4), (13.6, 13.2, 14), m.metal((104, 108, 112), grime=0.18, rivets=4))
    ring = m.radial(AXIS, "z", [(3.6, 0.7), (4.6, 1.05), (5.2, 0.85)], (86, 90, 94), rim=DOOR)
    model.drum("door", AXIS, 4.7, 14, 15.1, ring, sides=16)
    glass = m.radial(AXIS, "z", [(0.8, 1.1), (1.5, 0.95), (2.3, 0.7)], (232, 118, 48), grime=0.03, rim=DOOR)
    model.drum("window", AXIS, 1.9, 15.1, 15.4, glass, sides=8)

    for index, (x, y) in enumerate(((-3.2, -3.2), (3.2, -3.2), (-3.2, 3.2), (3.2, 3.2))):
        model.box(f"clamp_{index}", (8 + x - 0.6, 8 + y - 0.6, 14.6), (8 + x + 0.6, 8 + y + 0.6, 15.6), BOLT, share="clamp")

    model.box("hinge", (2.6, 6.6, 14), (3.8, 9.4, 15.3), FRAME)
    model.box("thermometer", (11.6, 11, 14), (13, 12.6, 14.5), m.metal((222, 214, 190), grime=0.05))

    hydrogen_flange(model, "top", "y", 14.6, 16)
    hydrogen_flange(model, "back", "z", 0, 1.2)
    hydrogen_flange(model, "right", "x", 0, 1.2)
    hydrogen_flange(model, "left", "x", 14.8, 16)

    for name, low, high in (("right", 0, 1.6), ("left", 14.4, 16)):
        contact = (0, 0.6) if name == "right" else (15.4, 16)
        model.box(f"terminal_{name}", (low, 0, 6.4), (high, 2.4, 9.6), RUBBER, share="terminal")
        model.box(f"contact_{name}", (contact[0] - 0.02, 0.2, 7), (contact[1] + 0.02, 1.5, 9), COPPER, share="contact")
        model.box(f"cable_{name}", (low + 0.4, 2.4, 7.4), (high - 0.4, 5.6, 8.6), RUBBER, share="cable")

    return model


def main():
    texture = Texture("block/hydrogen_reduction_furnace/hydrogen_reduction_furnace", size=256, density=2)
    model = furnace(texture)
    texture.reserve(model)
    print(model.save("hydrogen_reduction_furnace/hydrogen_reduction_furnace", DISPLAY))
    print(texture.save())

    facing_blockstate(
        "hydrogen_reduction_furnace", "hydrogen_reduction_furnace/hydrogen_reduction_furnace", faces_player=False
    )

    item_model("hydrogen_reduction_furnace", "hydrogen_reduction_furnace/hydrogen_reduction_furnace")


if __name__ == "__main__":
    main()
