"""Models of the bucket elevator: base, shaft, frame, head, and one block of chain and one bucket, which the game repeats.

The buckets rise on the north side, which is also where the head throws the items out. The bucket is modelled at the
height of the shaft, and the game moves it up. For the way down, the game turns it around the shaft.

python agent-tools/modelstudio/bucket_elevator.py
"""

import json

import materials as m
from render import ASSETS
from studio import Model, Texture, item_model

PAINT = (58, 104, 126)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BODY = m.painted(PAINT, grime=0.16)
POST = m.painted(PAINT, grime=0.2, chips=0.05)
BRACE = m.metal(m.IRON, grime=0.22, edges=False)
SHAFT_STEEL = m.brushed(m.STEEL, axis="x")
BUCKET = m.metal(m.STEEL, grime=0.16)
LINK = m.fins(m.IRON, 2)
AXIS = (8, 8, 8)


def base(texture):
    model = Model(texture)
    model.box("plinth", (0.6, 0.1, 0.6), (15.4, 1.6, 15.4), FRAME)
    model.box("side_left", (1.2, 1.6, 1.2), (3, 14.4, 14.8), BODY, share="side")
    model.box("side_right", (13, 1.6, 1.2), (14.8, 14.4, 14.8), BODY, share="side")
    model.box("trough_front", (3, 1.6, 1.2), (13, 7, 2.6), BODY, share="trough")
    model.box("trough_back", (3, 1.6, 13.4), (13, 7, 14.8), BODY, share="trough")
    model.box("rim_front", (2.6, 7, 0.8), (13.4, 8, 2.8), FRAME, share="rim")
    model.box("rim_back", (2.6, 7, 13.2), (13.4, 8, 15.2), FRAME, share="rim")

    for index, (x, z) in enumerate(((0.8, 0.8), (13.4, 0.8), (0.8, 13.4), (13.4, 13.4))):
        model.box(f"corner_{index}", (x, 14.4, z), (x + 1.8, 16, z + 1.8), FRAME, share="corner")

    ring = m.radial(AXIS, "x", [(1.4, 0.4), (3, 1.0)], m.STEEL)
    model.drum("bearing_left", AXIS, 2.8, 0.3, 1.2, ring, axis="x", sides=8)
    model.drum("bearing_right", AXIS, 2.8, 14.8, 15.7, ring, axis="x", sides=8)
    return model


def shaft(texture):
    model = Model(texture)
    model.box("shaft", (0, 7, 7), (16, 9, 9), SHAFT_STEEL)
    sprocket = m.radial(AXIS, "x", [(1.6, 0.8), (3, 1.0), (3.6, 0.7)], m.IRON, spokes=6)
    model.drum("sprocket", AXIS, 3.4, 7.3, 8.7, sprocket, axis="x", sides=8)
    return model


def frame(texture):
    model = Model(texture)

    for index, (x, z) in enumerate(((0.8, 0.8), (13.6, 0.8), (0.8, 13.6), (13.6, 13.6))):
        model.box(f"post_{index}", (x, 0, z), (x + 1.6, 16, z + 1.6), POST, omit=("up", "down"), share="post")

    for name, y in (("low", 0.6), ("high", 14.4)):
        for side, z in (("front", 1.1), ("back", 13.9)):
            model.box(f"rail_{name}_{side}", (2.4, y, z), (13.6, y + 1, z + 1), BRACE, share="rail_x")

        for side, x in (("left", 1.1), ("right", 13.9)):
            model.box(f"rail_{name}_{side}", (x, y, 2.4), (x + 1, y + 1, 13.6), BRACE, share="rail_z")

    for index, (x, angle) in enumerate(((1.35, 45), (1.45, -45), (14.05, 45), (14.15, -45))):
        model.box(f"cross_{index}", (x, 0.4, 7.65), (x + 0.5, 15.6, 8.35), BRACE, ("x", angle, AXIS), share="cross")

    return model


def head(texture):
    model = Model(texture)
    model.box("cap", (0.4, 16, 0.4), (15.6, 17.4, 15.6), m.by_face(BODY, up=m.painted(PAINT, grime=0.18, rivets=5)))
    model.box("cap_rim", (0, 15.4, 0), (16, 16.2, 16), FRAME)
    model.box("head_shaft", (1.8, 7.3, 7.3), (14.2, 8.7, 8.7), SHAFT_STEEL)
    sprocket = m.radial(AXIS, "x", [(1.6, 0.8), (3, 1.0), (3.6, 0.7)], m.IRON, spokes=6)
    model.drum("head_sprocket", AXIS, 3.4, 7.35, 8.65, sprocket, axis="x", sides=8)
    model.box("chute_floor", (3, 9.6, -0.4), (13, 10.4, 2.8), BUCKET, ("x", -22.5, (8, 10, 1)))
    model.box("chute_left", (2.4, 9, -0.2), (3, 13.4, 2.4), BODY, share="chute_side")
    model.box("chute_right", (13, 9, -0.2), (13.6, 13.4, 2.4), BODY, share="chute_side")
    model.box("chute_hood", (2.4, 13.4, -0.2), (13.6, 14, 2.4), BODY)
    return model


def chain(texture):
    model = Model(texture)

    for name, z in (("rising", 4.4), ("sinking", 11.1)):
        model.box(f"chain_{name}", (7.4, 0, z), (8.6, 16, z + 0.5), LINK, omit=("up", "down"), share="chain")

    return model


def bucket(texture):
    model = Model(texture)
    model.box("bucket_back", (3.8, 6.6, 3.9), (12.2, 10, 4.4), BUCKET)
    model.box("bucket_floor", (3.9, 6.4, 1.9), (12.1, 7, 4.2), BUCKET)
    model.box("bucket_front", (3.7, 6.7, 1.5), (12.3, 8.8, 2), BUCKET)
    model.box("bucket_left", (3.5, 6.5, 1.6), (4, 9.4, 4.3), BUCKET, share="bucket_side")
    model.box("bucket_right", (12, 6.5, 1.6), (12.5, 9.4, 4.3), BUCKET, share="bucket_side")
    return model


def main():
    texture = Texture("block/bucket_elevator/bucket_elevator", size=256, density=2)
    parts = {
        "base": base(texture),
        "shaft": shaft(texture),
        "frame": frame(texture),
        "head": head(texture),
        "chain": chain(texture),
        "bucket": bucket(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"bucket_elevator/{name}"))

    inventory = Model(texture).extend(parts["base"], parts["shaft"], parts["bucket"])
    print(inventory.save("bucket_elevator/inventory"))
    print(texture.save())

    item_model("bucket_elevator", "bucket_elevator/inventory")
    item_model("bucket_elevator_frame", "bucket_elevator/frame")

    path = ASSETS / "eln2/blockstates/bucket_elevator_frame.json"
    states = {"variants": {"": {"model": "eln2:block/bucket_elevator/frame"}}}
    path.write_text(json.dumps(states, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


if __name__ == "__main__":
    main()
