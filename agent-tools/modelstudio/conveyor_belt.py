"""Models of the conveyor belt. The belt runs towards north if its shaft turns forwards.

python agent-tools/modelstudio/conveyor_belt.py

The ribs are two pixels apart and the belt moves by one rib for each turn of the shaft.
Eight ribs go around the rollers at the ends, which gives those their radius.
"""

import json
import math

import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

AXIS_HEIGHT = 8
RADIUS = 8 / math.pi
RIB = 0.4
PITCH = 2
LOW, HIGH = 2.2, 13.8
FRONT_ROLLER, BACK_ROLLER = 3, 13

FRAME = m.metal(m.DARK_IRON, grime=0.2)
RAIL = m.metal(m.STEEL, grime=0.2, rivets=9)
LIP = m.metal(m.IRON, grime=0.2, edges=False)
RUBBER = m.metal(m.RUBBER, grime=0.12, edges=False, settle=0.0)
RIBS = m.metal((66, 66, 71), grime=0.1, edges=False, settle=0.0)
SHAFT = m.brushed(m.STEEL, axis="x")
PAINT = m.painted(m.YELLOW, grime=0.18)
SCREEN = m.metal((122, 138, 128),grime=0.05, rough=0.01, edges=False, settle=0.0)

SORTING_DISPLAY = {
    name: {**view, "scale": [0.72 * value for value in view["scale"]]} if "scale" in view else view
    for name, view in DISPLAY.items()
}


def frame(texture, has_front, has_back):
    model = Model(texture)

    for side, low in {"left": 0.4, "right": 14.0}.items():
        high = low + 1.6
        model.box(f"rail_{side}", (low + 0.4, 5.8, 0), (high - 0.2, 9.8, 16), RAIL, share="rail")
        model.box(f"lip_{side}", (low, 9.8, 0), (high, 10.4, 16), LIP, share="lip")
        model.box(f"sill_{side}", (low, 5.2, 0), (high, 5.8, 16), LIP, share="sill")
        model.box(f"leg_{side}", (low + 0.3, 0.8, 7), (high - 0.3, 5.2, 9), FRAME, share="leg")
        model.box(f"foot_{side}", (low - 0.2, 0, 5.8), (high + 0.2, 0.8, 10.2), FRAME, share="foot")

        hub = (8, AXIS_HEIGHT, 8)
        start, end = (0.1, 1.2) if side == "left" else (14.8, 15.9)
        cap = m.radial(hub, "x", [(1.1, 0.3), (1.6, 1.1), (2.4, 0.8)], m.BRASS, rim=m.metal(m.BRASS, edges=False, settle=0.0))
        model.drum(f"hub_{side}", hub, 2.0, start, end, cap, axis="x", sides=8)

    model.box("brace", (1.7, 2.4, 7.4), (14.3, 3.6, 8.6), FRAME)

    start = FRONT_ROLLER if has_front else 0
    end = BACK_ROLLER if has_back else 16
    top, bottom = AXIS_HEIGHT + RADIUS, AXIS_HEIGHT - RADIUS

    model.box("belt_top", (2.0, top - 0.4, start), (14.0, top, end), RUBBER)
    model.box("belt_bottom", (2.0, bottom, start), (14.0, bottom + 0.4, end), RUBBER)

    for exists, name, position in ((has_front, "front", FRONT_ROLLER), (has_back, "back", BACK_ROLLER)):
        if exists:
            center = (8, AXIS_HEIGHT, position)
            model.drum(f"roller_{name}", center, RADIUS - 0.02, 2.05, 13.95, RUBBER, axis="x", sides=16)

    return model


def ribs(texture, first, last):
    """The ribs on top of the belt, which move by up to one pitch towards north."""
    model = Model(texture)
    top = AXIS_HEIGHT + RADIUS

    for index, position in enumerate(range(first, last + 1, PITCH)):
        model.box(f"rib_{index}", (LOW, top, position - 0.4), (HIGH, top + RIB, position + 0.4), RIBS, omit=("down",), share="rib")

    return model


def ribs_end(texture):
    """The ribs around a roller, centered in the block."""
    model = Model(texture)
    center = (8, AXIS_HEIGHT, 8)

    for angle in (0, 45):
        rotation = ("x", angle, center) if angle else None
        low, high = AXIS_HEIGHT - RADIUS - RIB, AXIS_HEIGHT + RADIUS + RIB
        inset = 0.01 * (angle > 0)

        for name, box in {
            "top": ((LOW + inset, high - RIB, 7.6), (HIGH - inset, high, 8.4)),
            "bottom": ((LOW + inset, low, 7.6), (HIGH - inset, low + RIB, 8.4)),
        }.items():
            model.box(f"end_{name}_{angle}", *box, RIBS, rotate=rotation, share="end_rib")

        for name, start in (("front", 8 - RADIUS - RIB), ("back", 8 + RADIUS)):
            model.box(
                f"end_{name}_{angle}", (LOW + inset, 7.6, start), (HIGH - inset, 8.4, start + RIB), RIBS,
                rotate=rotation, share="end_rib_side"
            )

    return model


def shaft(texture):
    model = Model(texture)
    model.box("stub_left", (0, 7.3, 7.3), (1.5, 8.7, 8.7), SHAFT, share="stub")
    model.box("stub_right", (14.5, 7.3, 7.3), (16, 8.7, 8.7), SHAFT, share="stub")
    return model


def scanner(texture):
    """The arch of the sorting belt, with a screen on both sides that shows the sorted item."""
    model = Model(texture)

    for side, low in {"left": 0.5, "right": 14.1}.items():
        model.box(f"post_{side}", (low, 10.4, 7.1), (low + 1.4, 20, 8.9), PAINT, share="post")

    model.box("beam", (1.9, 18.4, 7.1), (14.1, 20, 8.9), PAINT)
    model.box("housing", (4.4, 17.6, 6.6), (11.6, 24.4, 9.4), m.painted(m.BLUE, grime=0.16))
    model.box("screen_front", (5.2, 18.4, 6.4), (10.8, 23.6, 6.6), SCREEN, share="screen")
    model.box("screen_back", (5.2, 18.4, 9.4), (10.8, 23.6, 9.6), SCREEN, share="screen")
    model.box("eye", (6.6, 17.0, 7.3), (9.4, 17.6, 8.7), m.metal((196, 46, 40), grime=0.05, edges=False, settle=0.0))
    model.box("lamp", (7.4, 24.4, 7.4), (8.6, 25.2, 8.6), m.metal(m.GREEN, grime=0.05, edges=False, settle=0.0))
    return model


def save_sorting_blockstate(names):
    parts = []

    for facing, angle in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        rotation = {"y": angle} if angle else {}
        parts.append({"when": {"facing": facing}, "apply": {"model": "eln2:block/conveyor_belt/scanner", **rotation}})

        for (has_front, has_back), name in names.items():
            condition = {"facing": facing, "front_end": str(has_front).lower(), "back_end": str(has_back).lower()}
            parts.append({"when": condition, "apply": {"model": f"eln2:block/conveyor_belt/frame_{name}", **rotation}})

    path = ASSETS / "eln2/blockstates/sorting_belt.json"
    path.write_text(json.dumps({"multipart": parts}, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


def save_blockstate(names):
    variants = {}

    for facing, angle in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for (has_front, has_back), name in names.items():
            variant = {"model": f"eln2:block/conveyor_belt/frame_{name}"}

            if angle:
                variant["y"] = angle

            key = f"back_end={str(has_back).lower()},facing={facing},front_end={str(has_front).lower()}"
            variants[key] = variant

    path = ASSETS / "eln2/blockstates/conveyor_belt.json"
    path.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


def main():
    texture = Texture("block/conveyor_belt/conveyor_belt", size=256, density=2)

    parts = {
        "frame_middle": frame(texture, False, False),
        "frame_front": frame(texture, True, False),
        "frame_back": frame(texture, False, True),
        "frame_single": frame(texture, True, True),
        "ribs_middle": ribs(texture, 1, 15),
        "ribs_front": ribs(texture, FRONT_ROLLER + PITCH, 15),
        "ribs_back": ribs(texture, 1, BACK_ROLLER),
        "ribs_single": ribs(texture, FRONT_ROLLER + PITCH, BACK_ROLLER),
        "ribs_end": ribs_end(texture),
        "shaft": shaft(texture),
        "scanner": scanner(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"conveyor_belt/{name}"))

    inventory = Model(texture)
    inventory.extend(parts["frame_single"], ribs(texture, FRONT_ROLLER + PITCH, BACK_ROLLER - PITCH), parts["shaft"])
    inventory.extend(parts["ribs_end"], offset=(0, 0, FRONT_ROLLER - 8))
    inventory.extend(parts["ribs_end"], offset=(0, 0, BACK_ROLLER - 8))
    print(inventory.save("conveyor_belt/inventory", DISPLAY))
    item_model("conveyor_belt", "conveyor_belt/inventory")

    sorting = Model(texture)
    sorting.extend(inventory, parts["scanner"], offset=(0, -3, 0))
    print(sorting.save("conveyor_belt/sorting_inventory", SORTING_DISPLAY))
    item_model("sorting_belt", "conveyor_belt/sorting_inventory")
    print(texture.save())

    names = {(False, False): "middle", (True, False): "front", (False, True): "back", (True, True): "single"}
    save_blockstate(names)
    save_sorting_blockstate(names)


if __name__ == "__main__":
    main()
