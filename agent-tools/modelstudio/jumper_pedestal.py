"""Models of the pedestal that takes power from a parked car, and of the clamps of its jumper cables.

The side of the player is in the south. The jaws of the clamps close at the middle of the block and look down.

python agent-tools/modelstudio/jumper_pedestal.py
"""

import json

import machine_parts as parts
import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

FRAME = m.metal(m.DARK_IRON, grime=0.2, rivets=5)
SHELL = m.painted((206, 158, 44), chips=0.02, grime=0.2)
HEAD = m.metal((58, 60, 64), grime=0.16, rivets=4)
STEEL = m.metal(m.STEEL, grime=0.14, edges=False)
BRASS = m.metal(m.BRASS, grime=0.1, edges=False, settle=0.0)
CONDUIT = m.metal((40, 42, 46), grime=0.1, edges=False, settle=0.0)
RED_RUBBER = m.metal((158, 34, 30), grime=0.1, edges=False, settle=0.0)
BLUE_RUBBER = m.metal((44, 82, 124), grime=0.1, edges=False, settle=0.0)

BOLT = [
    "....XX",
    "...XX.",
    "..XX..",
    ".XXXX.",
    "...XX.",
    "..XX..",
    ".XX...",
    ".X....",
]


def pedestal(texture, is_attached):
    model = Model(texture)
    model.box("base", (2.4, 0, 2.4), (13.6, 1.4, 13.6), FRAME)
    parts.power_terminals(model)
    model.box("conduit_left", (1.8, 0.5, 7.4), (2.4, 1.7, 8.6), CONDUIT, share="conduit_end")
    model.box("conduit_right", (13.6, 0.5, 7.4), (14.2, 1.7, 8.6), CONDUIT, share="conduit_end")
    model.box("conduit_low_left", (2.4, 1.4, 7.4), (5.2, 2.4, 8.6), CONDUIT, share="conduit")
    model.box("conduit_low_right", (10.8, 1.4, 7.4), (13.6, 2.4, 8.6), CONDUIT, share="conduit")

    model.box("foot", (4.6, 1.4, 5.4), (11.4, 2.2, 10.6), FRAME)
    model.box("column", (5.2, 2.2, 6), (10.8, 10.6, 10), SHELL)

    bolt = m.decal(HEAD, BOLT, {"X": (236, 196, 60)}, ("south",))
    model.box("head", (3.2, 10.6, 5), (12.8, 13.6, 11), bolt)
    model.box("lid", (2.8, 13.6, 4.6), (13.2, 14.2, 11.4), FRAME)

    for name, x, color in (("positive", 5, m.RED), ("negative", 11, m.BLUE)):
        model.box(f"{name}_socket", (x - 0.9, 14.2, 7.1), (x + 0.9, 14.9, 8.9), m.metal(color, settle=0.0))
        model.box(f"{name}_stud", (x - 0.35, 14.9, 7.65), (x + 0.35, 15.6, 8.35), BRASS, share="stud")

    model.box("hook", (7.4, 8.2, 10), (8.6, 9, 12.4), STEEL)
    model.box("hook_tip", (7.4, 9, 11.9), (8.6, 9.8, 12.4), STEEL)

    if not is_attached:
        coil = m.fins((158, 34, 30), 2, horizontal=False)
        second_coil = m.fins((44, 82, 124), 2, horizontal=False)
        model.ring("coil_positive", (8, 6.62, 0), 2.4, 3.5, 10.05, 10.95, coil)
        model.ring("coil_negative", (8, 6.62, 0), 2.4, 3.5, 10.98, 11.88, second_coil)
        model.box("hanging_clamp_positive", (4.2, 2.6, 10.6), (5.2, 4.6, 11.4), RED_RUBBER)
        model.box("hanging_jaw_positive", (4.4, 1.6, 10.7), (5.0, 2.6, 11.3), STEEL, share="hanging_jaw")
        model.box("hanging_clamp_negative", (10.8, 2.6, 10.6), (11.8, 4.6, 11.4), BLUE_RUBBER)
        model.box("hanging_jaw_negative", (11.0, 1.6, 10.7), (11.6, 2.6, 11.3), STEEL, share="hanging_jaw")

    return model


def clamp(texture, rubber):
    model = Model(texture)
    model.box("jaw_back", (7.4, 7.3, 6.9), (8.6, 9.8, 7.5), STEEL, share="jaw")
    model.box("jaw_front", (7.4, 7.3, 8.5), (8.6, 9.8, 9.1), STEEL, share="jaw")
    model.box("pivot", (7.1, 9.5, 7.3), (8.9, 10.3, 8.7), BRASS)
    model.box("handle_back", (7.4, 9.8, 6.4), (8.6, 12.8, 7.3), rubber, share="handle")
    model.box("handle_front", (7.4, 9.8, 8.7), (8.6, 12.8, 9.6), rubber, share="handle")
    model.box("lug", (7.6, 10.3, 7.6), (8.4, 12.2, 8.4), rubber)
    return model


def attached_blockstate(name, model, attached_model):
    variants = {}

    for index, facing in enumerate(("north", "east", "south", "west")):
        turn = {"y": 90 * index} if index else {}

        for attached, path in (("false", model), ("true", attached_model)):
            variants[f"attached={attached},facing={facing}"] = {"model": f"eln2:block/{path}", **turn}

    target = ASSETS / "eln2/blockstates" / (name + ".json")
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")


def main():
    texture = Texture("block/jumper_pedestal/jumper_pedestal", size=128, density=2)

    blocks = {
        "jumper_pedestal": pedestal(texture, False),
        "jumper_pedestal_attached": pedestal(texture, True),
    }

    clamps = {
        "clamp_positive": clamp(texture, RED_RUBBER),
        "clamp_negative": clamp(texture, BLUE_RUBBER),
    }

    texture.reserve(*blocks.values(), *clamps.values())

    for name, model in blocks.items():
        print(model.save(f"jumper_pedestal/{name}", DISPLAY))

    for name, model in clamps.items():
        print(model.save(f"jumper_pedestal/{name}"))

    item_model("jumper_pedestal", "jumper_pedestal/jumper_pedestal")
    attached_blockstate(
        "jumper_pedestal", "jumper_pedestal/jumper_pedestal", "jumper_pedestal/jumper_pedestal_attached"
    )
    print(texture.save())


if __name__ == "__main__":
    main()
