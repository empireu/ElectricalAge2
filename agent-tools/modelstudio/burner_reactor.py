"""Model of the burner reactor: a cast vessel with a fire door in the south and flanges for pipes on the other sides.

python agent-tools/modelstudio/burner_reactor.py
"""

import materials as m
from studio import DISPLAY, Model, Texture, facing_blockstate, item_model

AXIS = (8, 8, 8)
CAST_COLOR = (78, 80, 84)
CAST = m.metal(CAST_COLOR, grime=0.24, edges=False, settle=0.1)
FRAME = m.metal(m.DARK_IRON, grime=0.22)
FLANGE = m.metal((120, 124, 128), grime=0.18, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
SCORCHED = m.metal((92, 70, 58), grime=0.34, edges=False, settle=0.3)
BRICK_DARK = m.metal((36, 34, 34), grime=0.3, edges=False, settle=0.0)
FIRE = (255, 164, 52)
COALS = (74, 40, 32)


def pipe_flange(model, name, axis, start, end, is_low):
    inner = m.radial(AXIS, axis, [(1.1, 0.25), (1.9, 0.8), (3.0, 1.0)], (120, 124, 128), rim=FLANGE)
    neck = (start + 0.9, end) if is_low else (start, end - 0.9)
    plate = (start, start + 0.9) if is_low else (end - 0.9, end)
    model.drum(f"{name}_neck", AXIS, 1.8, *neck, m.radial(AXIS, axis, [(2, 1.0)], CAST_COLOR, rim=CAST), axis=axis, sides=8)
    model.drum(f"{name}_flange", AXIS, 2.7, *plate, inner, axis=axis, sides=8)


def reactor(texture, is_lit):
    model = Model(texture)
    model.box("base", (1, 0, 1), (15, 1.4, 15), FRAME)

    for name, x, z in (("a", 1.6, 1.6), ("b", 12.4, 1.6), ("c", 1.6, 12.4), ("d", 12.4, 12.4)):
        model.box(f"foot_{name}", (x, 1.4, z), (x + 2, 3.4, z + 2), FRAME, share="foot")

    shell = m.radial(AXIS, "y", [(4.6, 0.9), (6.2, 1.05), (6.6, 0.8)], CAST_COLOR, rim=CAST)
    model.drum("vessel", AXIS, 6.0, 2.2, 12.2, shell, axis="y", sides=16)

    for name, y in (("low", 2.8), ("high", 10.6)):
        band = m.radial(AXIS, "y", [(6.8, 1.0)], m.DARK_IRON, rim=FRAME)
        model.drum(f"band_{name}", AXIS, 6.35, y, y + 1.0, band, axis="y", sides=16)

    model.drum("shoulder", AXIS, 4.8, 12.2, 13.4, m.radial(AXIS, "y", [(3.4, 0.8), (5.2, 1.0)], CAST_COLOR, rim=SCORCHED), axis="y", sides=16)
    model.drum("throat", AXIS, 3.4, 13.4, 14.3, m.radial(AXIS, "y", [(3.6, 1.0)], CAST_COLOR, rim=SCORCHED), axis="y", sides=8)
    pipe_flange(model, "top", "y", 14.0, 16, False)
    pipe_flange(model, "back", "z", 0, 2.4, True)
    pipe_flange(model, "right", "x", 0, 2.4, True)
    pipe_flange(model, "left", "x", 13.6, 16, False)

    glow = m.metal(FIRE, grime=0.35, rough=0.12, edges=False, settle=0.0) if is_lit else m.metal(COALS, grime=0.4, rough=0.1, edges=False, settle=0.0)
    model.box("door_frame", (3.6, 3.4, 13), (12.4, 11, 14.4), m.metal(m.DARK_IRON, grime=0.2, rivets=4))
    name = "fire_lit" if is_lit else "fire"
    model.box(name, (4.8, 4.6, 14.4), (11.2, 9.8, 14.55), glow)

    for index in range(4):
        x = 5.2 + index * 1.65
        model.box(f"bar_{index}", (x, 4.4, 14.5), (x + 0.65, 10, 15.1), BRICK_DARK, share="bar")

    model.box("rail_low", (4.4, 4.2, 14.4), (11.6, 4.9, 15.3), FRAME, share="rail")
    model.box("rail_high", (4.4, 9.5, 14.4), (11.6, 10.2, 15.3), FRAME, share="rail")
    model.box("hinge_low", (3.2, 4.6, 14.2), (4.4, 5.8, 15.2), BOLT, share="hinge")
    model.box("hinge_high", (3.2, 8.6, 14.2), (4.4, 9.8, 15.2), BOLT, share="hinge")
    model.box("latch", (11.6, 6.6, 14.4), (12.9, 7.6, 15.7), m.metal(m.BRASS, grime=0.1))
    model.box("ash_drawer", (4.6, 1.4, 13.2), (11.4, 3.4, 15), SCORCHED)
    model.box("ash_handle", (7, 2.1, 15), (9, 2.7, 15.6), BOLT)
    return model


def main():
    texture = Texture("block/burner_reactor/burner_reactor", size=256, density=2)
    parts = {"burner_reactor": reactor(texture, False), "burner_reactor_lit": reactor(texture, True)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"burner_reactor/{name}", DISPLAY))

    print(texture.save())
    facing_blockstate("burner_reactor", "burner_reactor/burner_reactor", "burner_reactor/burner_reactor_lit")
    item_model("burner_reactor", "burner_reactor/burner_reactor")


if __name__ == "__main__":
    main()
