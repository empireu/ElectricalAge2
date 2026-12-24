"""Model of the coke oven: a brick oven between iron buckstays, with its doors in the north and the gas main on its roof.

It is 2 blocks wide, tall and deep, and stands from x = -8 to 24. The flanges for pipes are in the south.

python agent-tools/modelstudio/coke_oven.py
"""

import materials as m
from studio import Model, Texture

STONE = m.metal((112, 110, 106), grime=0.24, rough=0.06)
IRON = m.metal(m.DARK_IRON, grime=0.22)
DOOR = m.metal((74, 76, 80), grime=0.26, rivets=5, settle=0.3)
SOOT = m.metal((40, 36, 36), grime=0.3, edges=False, settle=0.0)
STEEL = m.metal((124, 128, 132), grime=0.16, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
PIPE_COLOR = (92, 74, 62)
PIPE = m.metal(PIPE_COLOR, grime=0.3, edges=False, settle=0.0)
FLANGE_COLOR = (120, 124, 128)
FLANGE = m.metal(FLANGE_COLOR, grime=0.18, edges=False, settle=0.0)


def rear_flange(model, name, y):
    center = (8, y, 32)
    face = m.radial(center, "z", [(1.1, 0.22), (1.8, 0.7), (3.0, 1.0)], FLANGE_COLOR, rim=FLANGE)
    model.drum(f"flange_{name}", center, 2.5, 30.6, 32, face, sides=8)


def fire_door(model, name, x):
    model.box(f"fire_frame_{name}", (x, 1.9, -0.1), (x + 6, 6.2, 1), IRON, share="fire_frame")
    model.box(f"fire_{name}", (x + 0.7, 2.5, -0.25), (x + 5.3, 5.6, -0.1), SOOT, share="fire")

    for index in range(3):
        left = x + 1.1 + index * 1.5
        model.box(f"fire_bar_{name}_{index}", (left, 2.3, -0.6), (left + 0.6, 5.8, -0.2), IRON, share="fire_bar")


def oven():
    texture = Texture("block/coking_oven/coke_oven", size=512, density=2)
    model = Model(texture)
    model.box("plinth", (-8, 0, 0.4), (24, 1.8, 31.8), STONE)
    model.box("firebox", (-7.2, 1.8, 1), (23.2, 9, 31), m.bricks)
    model.box("ledge", (-7.8, 9, 0.5), (23.8, 10.4, 31.5), STONE)
    model.box("chamber", (-7.2, 10.4, 1), (23.2, 20.6, 31), m.bricks)

    model.box("arch_low", (-6.4, 20.6, 1.2), (22.4, 22.8, 30.8), m.bricks)
    model.box("arch_middle", (-4.0, 22.8, 1.4), (20.0, 24.6, 30.9), m.bricks)
    model.box("arch_high", (0.4, 24.6, 1.6), (15.6, 26.0, 31), m.bricks)

    for index, z in enumerate((2.4, 11.0, 19.6, 28.2)):
        for name, low in (("right", -7.9), ("left", 22.9)):
            model.box(f"stay_{name}_{index}", (low, 1.8, z), (low + 1, 21.4, z + 1.6), IRON, share="stay")

    for index, z in enumerate((2.7, 28.5)):
        model.box(f"tie_{index}", (-7.4, 21.0, z), (23.4, 21.8, z + 1), IRON, share="tie")

    fire_door(model, "right", -7)
    fire_door(model, "left", 17)
    model.box("ash_door", (4, 2.2, 0.3), (12, 7.4, 1.1), DOOR)
    model.box("ash_handle", (6.6, 5.6, -0.2), (9.4, 6.2, 0.3), BOLT)

    model.box("door_frame", (0.4, 10.0, 0), (15.6, 20.4, 1.1), IRON)
    model.box("door", (1.6, 11.0, -0.5), (14.4, 19.4, 0), DOOR)
    model.box("door_beam", (0, 14.6, -1.2), (16, 16.0, -0.5), IRON)
    model.box("door_latch_right", (0.2, 13.8, -1.0), (1.4, 16.8, 0), STEEL, share="latch")
    model.box("door_latch_left", (14.6, 13.8, -1.0), (15.8, 16.8, 0), STEEL, share="latch")
    wheel = (8, 15.3, 0)
    spokes = m.radial(wheel, "z", [(0.7, 1.05), (1.7, 0.4), (2.4, 1.0)], m.BRASS, spokes=4, spoke_range=(0.6, 1.8))
    model.drum("door_wheel", wheel, 2.2, -1.7, -1.2, spokes, sides=8)

    riser = (8, 0, 6)
    end = m.radial(riser, "y", [(1.0, 0.4), (2.2, 1.0)], PIPE_COLOR, rim=PIPE)
    model.drum("riser", riser, 1.9, 26, 28.2, end, axis="y", sides=8)
    main = (8, 28.0, 0)
    face = m.radial(main, "z", [(3, 1.0)], PIPE_COLOR, rim=PIPE)
    model.drum("gas_main", main, 1.6, 4.2, 29.8, face, sides=8)

    for index, z in enumerate((9.4, 17.4, 25.4)):
        model.box(f"saddle_{index}", (6.0, 26, z), (10.0, 27.4, z + 1.2), IRON, share="saddle")
        band = m.radial(main, "z", [(3, 1.0)], (70, 58, 50), rim=IRON)
        model.drum(f"pipe_band_{index}", main, 1.85, z + 0.2, z + 1.0, band, sides=8)

    drop = (8, 0, 30.4)
    model.drum("drop", drop, 1.3, 25.6, 29.2, m.radial(drop, "y", [(3, 1.0)], PIPE_COLOR, rim=PIPE), axis="y", sides=8)
    rear_flange(model, "high", 24)
    rear_flange(model, "low", 8)
    return texture, model


def main():
    texture, model = oven()
    texture.reserve(model)
    print(model.save("coking_oven/coking_oven"))
    print(texture.save())


if __name__ == "__main__":
    main()
