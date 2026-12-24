"""Model of the electrolysis cell, 3 blocks wide: an acid-proof trough with electrode plates between two gas hoods.

The dark anodes are in the east and the bright cathodes in the west, where the block gives out their gases. Orange flanges take liquids in, blue ones give liquids and gases out,
which are the colors of the insertion and the extraction valve.

python agent-tools/modelstudio/electrolysis.py
"""

import json
from pathlib import Path

import materials as m
from studio import Model, Texture

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"

TROUGH = m.metal((58, 62, 68), grime=0.2, rivets=6)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
HOOD = m.painted((86, 104, 98), grime=0.16, chips=0.03, rivets=5)
RUBBER = m.metal(m.RUBBER, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.16, edges=False, settle=0.0)
CERAMIC = m.metal((196, 188, 172), grime=0.12, edges=False, settle=0.0)
GRAPHITE = m.metal((52, 52, 56), grime=0.16)
STEEL_PLATE = m.metal((150, 154, 158), grime=0.14)
GLASS = m.metal((92, 150, 176), grime=0.06, edges=False, settle=0.4)
FLANGE_COLOR = (118, 122, 126)
INPUT = m.metal((206, 112, 34), grime=0.12, edges=False, settle=0.0)
OUTPUT = m.metal((54, 104, 150), grime=0.12, edges=False, settle=0.0)


def flange(model, name, center, axis, start, end, rim):
    face = m.radial(center, axis, [(1.1, 0.22), (1.8, 0.7), (3.0, 1.0)], FLANGE_COLOR, rim=rim)
    model.drum(f"flange_{name}", center, 2.6, start, end, face, axis=axis, sides=8)


def cell(texture):
    model = Model(texture)

    for index, x in enumerate((-12, 6.6, 25.2)):
        model.box(f"skid_{index}", (x, 0, 1.4), (x + 2.8, 1.6, 14.6), FRAME, share="skid")

    model.box("trough", (-12.6, 1.6, 2), (28.6, 10.6, 14), TROUGH)
    model.box("rim", (-13, 10.6, 1.6), (29, 11.6, 14.4), RUBBER)

    for name, low in (("cathode", -12.4), ("anode", 19.2)):
        model.box(f"hood_{name}", (low, 11.6, 2.6), (low + 9.2, 14.2, 13.4), HOOD, share="hood")

    for index in range(8):
        x = -2.4 + index * 2.75
        is_anode = index >= 4
        plate = GRAPHITE if is_anode else STEEL_PLATE
        kind = "anode" if is_anode else "cathode"
        model.box(f"plate_{index}", (x, 11.6, 3.4), (x + 1.2, 13.6, 12.6), plate, share=f"plate_{kind}")

    for name, low, high in (("cathode", -3.2, 7.4), ("anode", 8.2, 19.2)):
        model.box(f"busbar_{name}", (low, 13.6, 4.6), (high, 14.4, 5.8), COPPER)
        model.box(f"busbar_far_{name}", (low, 13.6, 10.2), (high, 14.4, 11.4), COPPER)
        middle = (low + high) / 2
        model.box(f"bridge_{name}", (middle - 0.6, 13.7, 5.8), (middle + 0.6, 14.4, 10.2), COPPER)

    for name, z in (("south", 14), ("north", 1.6)):
        model.box(f"window_frame_{name}", (1.2, 3.4, z), (14.8, 9.4, z + 0.4), FRAME, share="window_frame")
        glass_z = 14.4 if name == "south" else 1.45
        model.box(f"window_{name}", (2.0, 4.2, glass_z), (14.0, 8.6, glass_z + 0.15), GLASS, share="window")

    for name, x in (("cathode", -8), ("anode", 24)):
        flange(model, f"input_{name}", (x, 8, 0), "z", 0, 2, INPUT)
        flange(model, f"output_{name}", (x, 8, 0), "z", 14, 16, OUTPUT)
        flange(model, f"gas_{name}", (x, 0, 8), "y", 14.2, 16, OUTPUT)

    for name, low, high in (("cathode", -16, -12.6), ("anode", 28.6, 32)):
        outer = (low, low + 0.6) if name == "cathode" else (high - 0.6, high)
        inner = (low + 0.03, high) if name == "cathode" else (low, high - 0.03)
        model.box(f"insulator_{name}", (inner[0], 0, 6.4), (inner[1], 2.6, 9.6), RUBBER, omit=("down",), share="insulator")
        model.box(f"contact_{name}", (outer[0], 0.2, 7), (outer[1], 1.5, 9), COPPER, share="contact")
        model.box(f"terminal_{name}", (low + 0.8, 2.6, 7), (high - 0.8, 3.2, 9), CERAMIC, share="terminal")
        post = (low + 1.6, high - 0.6) if name == "cathode" else (low + 0.6, high - 1.6)
        model.box(f"lead_{name}", (post[0], 3.2, 7.5), (post[1], 9.6, 8.5), COPPER, share="lead")
        model.box(f"ceramic_{name}", (post[0] - 0.2, 5.4, 7.2), (post[1] + 0.2, 7.0, 8.8), CERAMIC, share="ceramic")

    return model


def main():
    texture = Texture("block/electrolysis_main/electrolysis_main", size=256, density=2)
    model = cell(texture)
    texture.reserve(model)
    display = json.loads((DISPLAYS / "big_block_3x.json").read_text(encoding="utf-8"))["display"]
    print(model.save("electrolysis_main/electrolysis_main", display))
    print(texture.save())


if __name__ == "__main__":
    main()
