"""Model of the vacuum sealing machine: a chamber with a round window in the south, above its vacuum pump.

The work box adds its cable or shaft along x, at a height of up to 1.5 for the cable.

python agent-tools/modelstudio/vacuum_sealing.py
"""

import json
from pathlib import Path

import materials as m
from studio import Model, Texture

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"

FRAME = m.metal(m.DARK_IRON, grime=0.2)
CHAMBER = m.painted((92, 116, 112), grime=0.16, chips=0.04, rivets=6)
LID = m.metal((104, 108, 110), grime=0.2, rivets=6)
STEEL = m.metal((150, 154, 158), grime=0.14, edges=False, settle=0.0)
PUMP_COLOR = (150, 92, 40)
PUMP = m.painted(PUMP_COLOR, grime=0.18, chips=0.04)
MOTOR = m.fins((74, 88, 102), 2, gap=0.3)
BRASS_COLOR = m.BRASS
BRASS = m.metal(BRASS_COLOR, edges=False, settle=0.0)
RUBBER = m.metal(m.RUBBER, edges=False, settle=0.0)


def machine():
    texture = Texture("block/vacuum_sealing/vacuum_sealer", size=128, density=2)
    model = Model(texture)

    model.box("base", (1, 0, 1), (15, 2, 15), FRAME)

    for name, x, z in (("a", 1.4, 1.4), ("b", 13, 1.4), ("c", 1.4, 13), ("d", 13, 13)):
        model.box(f"post_{name}", (x, 2, z), (x + 1.6, 7, z + 1.6), FRAME, share="post")

    pump = (0, 4.4, 9.4)
    model.drum("pump", pump, 2.3, 3.4, 7.2, m.radial(pump, "x", [(0.9, 0.5), (3.0, 1.0)], PUMP_COLOR, rim=PUMP), axis="x", sides=8)
    model.drum("coupling", pump, 0.8, 7.2, 8.8, m.radial(pump, "x", [(1.0, 0.8)], m.STEEL, rim=STEEL), axis="x", sides=8)
    model.box("motor", (8.8, 2.4, 7.4), (12.8, 6.4, 11.4), MOTOR)
    model.box("motor_foot", (9.4, 2, 7.8), (12.2, 2.4, 11), FRAME)
    model.box("pump_foot", (4.2, 2, 8.2), (6.6, 2.4, 10.6), FRAME)
    model.box("suction_pipe", (4.7, 6.2, 8.8), (5.9, 7, 10.0), STEEL)
    model.box("oil_glass", (4.6, 3.4, 11.65), (6.0, 4.8, 11.9), m.metal((196, 150, 52), grime=0.1, edges=False))

    model.box("floor", (0.6, 7, 0.6), (15.4, 8, 15.4), LID)
    model.box("chamber", (1.4, 8, 1.4), (14.6, 14.4, 14.6), CHAMBER)
    model.box("gasket", (1.1, 14.4, 1.1), (14.9, 14.8, 14.9), RUBBER)
    model.box("lid", (0.8, 14.8, 0.8), (15.2, 16, 15.2), LID)

    window = (6.6, 11.2, 0)
    frame = m.radial(window, "z", [(3.4, 1.0)], (120, 124, 126), rim=STEEL)
    glass = m.radial(window, "z", [(0.7, 2.2), (1.3, 1.6), (2.0, 1.1), (2.7, 0.8)], (108, 84, 60), grime=0.02, rim=RUBBER)
    model.drum("window_frame", window, 2.9, 14.6, 15.3, frame, sides=8)
    model.drum("window_glass", window, 2.1, 15.3, 15.5, glass, sides=8)

    gauge = (12.2, 12.2, 0)
    dial = m.radial(gauge, "z", [(0.35, 0.2), (1.1, 1.25), (1.6, 0.8)], (190, 184, 166), grime=0.04, rim=BRASS)
    model.drum("gauge", gauge, 1.3, 14.6, 15.2, dial, sides=8)
    valve = (12.2, 9.4, 0)
    wheel = m.radial(valve, "z", [(0.4, 1.1), (0.8, 0.5), (1.4, 1.0)], m.RED)
    model.drum("valve", valve, 1.0, 14.6, 15.4, wheel, sides=8)

    for name, x in (("left", 2.4), ("right", 11.6)):
        model.box(f"latch_{name}", (x, 13.4, 15.2), (x + 2, 15.4, 15.5), STEEL, share="latch")
        model.box(f"hinge_{name}", (x, 13.6, 0.5), (x + 2, 15.6, 1.4), FRAME, share="hinge")

    return texture, model


def main():
    texture, model = machine()
    texture.reserve(model)
    display = json.loads((DISPLAYS / "standard_block.json").read_text(encoding="utf-8"))["display"]
    display["gui"]["rotation"] = [30, 45, 0]
    print(model.save("vacuum_sealing/vacuum_sealing", display))
    print(texture.save())


if __name__ == "__main__":
    main()
