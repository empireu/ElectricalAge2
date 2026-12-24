"""Model of the advanced coal burner, 2 blocks tall: a brick firebox between heat pipes under a coal hopper.

The fuel door is in the north. Smoke rises from (2, 27, 9), see AdvancedCoalBurnerBlock.

python agent-tools/modelstudio/advanced_coal_burner.py
"""

import json
import math
from pathlib import Path

import materials as m
from studio import Model, Texture

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"

STONE = m.metal((112, 110, 106), grime=0.24, rough=0.06)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal((88, 90, 92), grime=0.24, rivets=6)
DOOR = m.metal((66, 68, 72), grime=0.24, rivets=4, settle=0.3)
LID = m.painted((134, 58, 40), grime=0.18, chips=0.05, rivets=6)
STEEL = m.metal((150, 154, 158), grime=0.14, edges=False, settle=0.0)
SOCKET = m.metal(m.COPPER, grime=0.3, rivets=4)
PIPE_COLOR = m.COPPER
PIPE = m.metal(PIPE_COLOR, grime=0.24, edges=False, settle=0.2)
FLUE_COLOR = (74, 66, 62)
FLUE = m.metal(FLUE_COLOR, grime=0.3, edges=False, settle=0.0)
SOOT = m.metal((30, 28, 28), grime=0.2, edges=False, settle=0.0)

LID_FRONT = (24.4, 0.3)
LID_ANGLE = 22.5


def heat_pipe(model, name, x, z):
    center = (x, 0, z)
    end = m.radial(center, "y", [(1.4, 0.8)], PIPE_COLOR, rim=PIPE)
    model.drum(f"heat_pipe_{name}", center, 0.95, 2.4, 13, end, axis="y", sides=8, omit=("up", "down"))


def burner():
    texture = Texture("block/advanced_coal_burner/coal_burner", size=256, density=2)
    model = Model(texture)

    model.box("base", (0.4, 0, 0.4), (15.6, 1.6, 15.6), STONE)
    model.box("firebox", (2.4, 1.6, 2.4), (13.6, 13, 13.6), m.bricks)

    for name, x, z in (("a", 0.8, 0.8), ("b", 13.6, 0.8), ("c", 0.8, 13.6), ("d", 13.6, 13.6)):
        model.box(f"post_{name}", (x, 1.6, z), (x + 1.6, 13, z + 1.6), FRAME, share="post")

    for index, offset in enumerate((3.9, 12.1)):
        heat_pipe(model, f"front_{index}", offset, 1.6)
        heat_pipe(model, f"back_{index}", offset, 14.4)
        heat_pipe(model, f"right_{index}", 1.6, offset)
        heat_pipe(model, f"left_{index}", 14.4, offset)

    for name, low, high in (
        ("front", (5.6, 0, 0), (10.4, 2.6, 2.4)), ("back", (5.6, 0, 13.6), (10.4, 2.6, 16)),
        ("right", (0, 0, 5.6), (2.4, 2.6, 10.4)), ("left", (13.6, 0, 5.6), (16, 2.6, 10.4))
    ):
        model.box(f"socket_{name}", low, high, SOCKET, omit=("down",), share="socket")

    for name, low, high in (
        ("front", (6.6, 2.6, 0.9), (9.4, 13, 2.4)), ("back", (6.6, 2.6, 13.6), (9.4, 13, 15.1)),
        ("right", (0.9, 2.6, 6.6), (2.4, 13, 9.4)), ("left", (13.6, 2.6, 6.6), (15.1, 13, 9.4))
    ):
        model.box(f"riser_{name}", low, high, PIPE, share="riser")

    model.box("band", (0.5, 6.8, 0.5), (15.5, 7.8, 15.5), FRAME)
    model.box("collar", (0.2, 13, 0.2), (15.8, 14.6, 15.8), CASTING)
    model.box("hopper", (1, 14.6, 1), (15, 24, 15), CASTING)

    for index in range(7):
        start = 1 + index * 2
        top = LID_FRONT[0] + (start + 1 - LID_FRONT[1]) * math.tan(math.radians(LID_ANGLE)) + 0.3
        model.box(f"gable_{index}", (1, 24, start), (15, top, start + 2), CASTING)

    pivot = (8, LID_FRONT[0], LID_FRONT[1])
    model.box("lid", (0.4, LID_FRONT[0], 0.1), (15.6, LID_FRONT[0] + 1.3, 17), LID, ("x", -LID_ANGLE, pivot))

    for name, low in (("right", 0.2), ("left", 14.6)):
        board = ((low, LID_FRONT[0] - 0.5, 0), (low + 1.2, LID_FRONT[0] + 1.6, 17.1))
        model.box(f"board_{name}", *board, FRAME, ("x", -LID_ANGLE, pivot), share="board")

    model.box("door_frame", (3, 15.2, 0.4), (13, 23.4, 1), FRAME)
    model.box("door", (3.8, 16, -0.2), (12.2, 22.6, 0.4), DOOR)
    model.box("door_handle", (10.6, 18, -0.9), (11.3, 20.6, -0.2), STEEL)

    for name, y in (("low", 17), ("high", 20.6)):
        model.box(f"door_hinge_{name}", (3.2, y, -0.4), (6.4, y + 1, 0.1), FRAME, share="door_hinge")

    blower = (15, 19, 8)
    rotor = m.radial(
        blower, "x", [(0.8, 1.2), (2.5, 0.3), (3.4, 0.9)], m.IRON, spokes=8, spoke_color=(150, 152, 154), spoke_range=(0.8, 2.5), rim=FRAME
    )
    model.drum("blower", blower, 3.1, 14.9, 16, rotor, axis="x", sides=8)
    model.box("blower_duct", (15, 14.8, 6.8), (15.8, 16.6, 9.2), FRAME)

    chimney = (3, 0, 10)
    mouth = m.radial(chimney, "y", [(1.0, 0.2), (2.4, 1.0)], FLUE_COLOR, rim=FLUE)
    model.drum("chimney", chimney, 1.4, 26, 31.2, mouth, axis="y", sides=8)
    model.drum("chimney_ring", chimney, 1.8, 30.4, 31.6, mouth, axis="y", sides=8)

    return texture, model


def main():
    texture, model = burner()
    texture.reserve(model)
    display = json.loads((DISPLAYS / "big_block_2x.json").read_text(encoding="utf-8"))["display"]
    print(model.save("advanced_coal_burner/advanced_coal_burner", display))
    print(texture.save())


if __name__ == "__main__":
    main()
