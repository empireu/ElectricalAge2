"""Model of the DC to DC converter: a transformer on a housing with cooling fins, between four terminal posts.

The display is in the south, towards the player who places it.
The posts must stay where PrimitivePowerConverterBlockEntity.createTerminals has them. Blue ones are in the west.

python agent-tools/modelstudio/dc_to_dc_converter.py
"""

import json
from pathlib import Path

import materials as m
from studio import Model, Texture

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"

FRAME = m.metal(m.DARK_IRON, grime=0.2)
HOUSING = m.painted((70, 84, 96), grime=0.16, chips=0.04, rivets=5)
VENT = m.fins(m.DARK_IRON, 3)
FIN = m.metal((150, 154, 158), grime=0.12, settle=0.2)
CERAMIC = m.metal((196, 188, 172), grime=0.12, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.14, edges=False, settle=0.0)
WINDING = m.fins((190, 104, 56), 2, horizontal=False, gap=0.25)
CORE = m.fins((104, 106, 110), 2, gap=0.3)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)
SCREEN = m.metal((24, 34, 30), grime=0.04, edges=False, settle=0.0)
DIGIT = m.metal((236, 120, 40), grime=0.0, edges=False, settle=0.0)
SIGNAL = m.metal(m.ORANGE, edges=False, settle=0.0)
PLUS = m.metal((176, 50, 40), edges=False, settle=0.0)
MINUS = m.metal((48, 78, 130), edges=False, settle=0.0)


def terminal(model, name, x, z, mark):
    model.box(f"insulator_{name}", (x - 1.1, 8, z - 1.1), (x + 1.1, 8.5, z + 1.1), CERAMIC, share="insulator")
    model.box(f"mark_{name}", (x - 1.35, 7.98, z - 1.35), (x + 1.35, 8.2, z + 1.35), mark)
    model.box(f"post_{name}", (x - 0.8, 8.5, z - 0.8), (x + 0.8, 11.5, z + 0.8), COPPER, share="post")
    model.box(f"nut_{name}", (x - 1.0, 9.0, z - 1.0), (x + 1.0, 9.7, z + 1.0), BRASS, share="nut")


def converter():
    texture = Texture("block/primitive_dc_to_dc_converter/dc_to_dc_converter", size=128, density=2)
    model = Model(texture)

    model.box("base", (0.4, 0, 0.4), (15.6, 1, 15.6), FRAME)
    model.box("housing", (3, 1, 1), (15, 7.4, 15), HOUSING)
    model.box("lid", (2.6, 7.4, 0.7), (15.3, 8, 15.3), FRAME)

    for index in range(6):
        z = 1.8 + index * 2.3
        model.box(f"fin_{index}", (0.7, 1, z), (3, 7.0, z + 0.9), FIN, share="fin", omit=("east",))

    model.box("vent_north", (5, 2.4, 0.75), (13, 6.2, 1), m.by_face(FRAME, north=VENT))
    model.box("vent_east", (15, 2.4, 4), (15.25, 6.2, 12), m.by_face(FRAME, east=VENT))

    model.box("panel", (3.8, 2, 15), (14.2, 6.8, 15.3), FRAME)
    model.box("screen", (4.6, 3.6, 15.3), (10.4, 6.2, 15.45), SCREEN)

    for index, x in enumerate((5.3, 7.05, 8.8)):
        model.box(f"digit_{index}", (x, 4.2, 15.45), (x + 0.9, 5.6, 15.5), DIGIT, share="digit")

    dial = (12.3, 4.9, 15.3)
    face = m.radial(dial, "z", [(0.5, 0.5), (1.2, 1.0)], m.BRASS, rim=BRASS)
    model.drum("dial", dial, 1.1, 15.3, 15.75, face, sides=8)

    model.box("core", (5.4, 8, 5.2), (12.6, 10.8, 10.8), CORE)
    model.box("winding_right", (6.0, 8, 4.6), (8.4, 11.3, 11.4), WINDING, share="winding")
    model.box("winding_left", (9.6, 8, 4.6), (12.0, 11.3, 11.4), WINDING, share="winding")
    model.box("clamp_back", (5.0, 8, 7.4), (13.0, 11.45, 8.6), FRAME)

    for name, x, z, mark in (
        ("south_west", 4.5, 13.5, MINUS), ("south_east", 13.5, 13.5, PLUS),
        ("north_west", 4.5, 2.5, MINUS), ("north_east", 13.5, 2.5, PLUS)
    ):
        terminal(model, name, x, z, mark)

    for name, low, high in (
        ("north", (7.2, 0, 0), (8.8, 1.3, 0.75)), ("south", (7.2, 0, 15.25), (8.8, 1.3, 16)),
        ("west", (0, 0, 7.2), (0.7, 1.3, 8.8)), ("east", (15.3, 0, 7.2), (16, 1.3, 8.8))
    ):
        model.box(f"signal_{name}", low, high, SIGNAL, omit=("down",), share="signal")

    return texture, model


def main():
    texture, model = converter()
    texture.reserve(model)
    display = json.loads((DISPLAYS / "standard_block.json").read_text(encoding="utf-8"))["display"]
    print(model.save("primitive_dc_to_dc_converter/primitive_dc_to_dc_converter", display))
    print(texture.save())


if __name__ == "__main__":
    main()
