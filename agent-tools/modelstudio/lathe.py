"""Models of the lathe: a cast bed along x with the headstock in the west and the controls in the south.

The drive shaft of the work box runs through the bed at a height of 8. The chuck and the work turn about x at a height of 12.
The carriage moves along x and carries the tool.

python agent-tools/modelstudio/lathe.py
"""

import json
from pathlib import Path

import materials as m
from studio import Model, Texture

DISPLAYS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/eln2/models/block/displays"
SPINDLE = (0, 12, 8)

BODY_COLOR = (74, 98, 88)
CASTING = m.painted(BODY_COLOR, grime=0.2, chips=0.05)
COVER = m.painted((96, 122, 110), grime=0.14, chips=0.05, rivets=5)
PAN = m.metal(m.DARK_IRON, grime=0.3)
WAY = m.brushed((168, 170, 174), axis="x")
STEEL = m.metal((156, 158, 164), grime=0.12, edges=False, settle=0.0)
BLACK = m.metal((46, 47, 50), grime=0.1, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)
RED = m.metal(m.RED, grime=0.1, edges=False, settle=0.0)
WORK = m.brushed((188, 190, 196), axis="x")
CHIPS = m.metal((150, 140, 120), grime=0.35, edges=False)


def body(texture):
    model = Model(texture)

    model.box("foot_west", (0.6, 0, 3.4), (5.4, 5, 12.6), CASTING)
    model.box("foot_east", (11.2, 0, 3.4), (15.4, 5, 12.6), CASTING)
    model.box("door", (1.4, 0.8, 12.6), (4.6, 4.4, 12.8), COVER)
    model.box("door_handle", (3.8, 2.2, 12.8), (4.2, 3.2, 13.1), BLACK)
    model.box("shelf", (5.4, 1.2, 4.4), (11.2, 1.8, 11.6), PAN)
    model.box("pan", (0.4, 5, 2.4), (15.6, 5.6, 13.6), PAN)
    model.box("pan_lip_south", (0.4, 5.6, 13.1), (15.6, 6.4, 13.6), PAN)
    model.box("pan_lip_north", (0.4, 5.6, 2.4), (15.6, 6.4, 2.9), PAN)
    model.box("chips", (6.2, 5.6, 9.8), (11.4, 6.0, 12.8), CHIPS)
    model.box("bed", (0.6, 5.6, 5.2), (15.4, 9, 10.8), CASTING)
    model.box("way_south", (5.4, 9, 9.4), (15.4, 9.5, 10.6), WAY, share="way")
    model.box("way_north", (5.4, 9, 5.4), (15.4, 9.5, 6.6), WAY, share="way")
    model.box("lead_screw", (5.4, 7.0, 11.2), (15.2, 7.6, 11.8), WAY)
    model.box("screw_bracket", (14.6, 6.4, 10.8), (15.3, 8.2, 12.1), CASTING)

    model.box("headstock", (0.6, 9, 4.2), (5.2, 14.6, 11.8), CASTING)
    model.box("headstock_top", (0.3, 14.6, 3.9), (5.5, 15.4, 12.1), COVER)
    model.box("belt_cover", (0.05, 6.4, 5), (0.6, 14.2, 11), COVER)
    model.box("panel", (1.2, 10.6, 11.8), (4.6, 13.8, 12), BLACK)

    for name, x, color in (("start", 1.7, m.GREEN), ("stop", 2.9, m.RED)):
        button = (x + 0.4, 12.9, 0)
        model.drum(f"button_{name}", button, 0.4, 12, 12.4, m.metal(color, edges=False, settle=0.0), sides=8)

    speed = (2.4, 11.5, 0)
    dial = m.radial(speed, "z", [(0.3, 0.4), (0.8, 1.2)], (186, 182, 168), grime=0.05, rim=BRASS)
    model.drum("dial", speed, 0.7, 12, 12.3, dial, sides=8)
    model.box("lever", (4.0, 11.2, 12), (4.3, 13.4, 12.3), STEEL, rotate=("z", -22.5, (4.15, 11.4, 12.1)))
    model.box("lever_knob", (3.85, 13.2, 11.9), (4.45, 13.8, 12.5), RED, rotate=("z", -22.5, (4.15, 11.4, 12.1)))
    model.drum("nose", SPINDLE, 1.2, 5.2, 5.6, STEEL, axis="x", sides=8)

    model.box("tailstock_foot", (12.8, 9.5, 5.6), (15.2, 10.4, 10.4), CASTING)
    model.box("tailstock", (13, 10.4, 6.4), (15, 13.6, 9.6), CASTING)
    model.drum("quill", SPINDLE, 0.7, 12.5, 13, STEEL, axis="x", sides=8)
    model.drum("center", SPINDLE, 0.35, 12, 12.5, STEEL, axis="x", sides=8)
    wheel = m.radial(SPINDLE, "x", [(0.5, 1.1), (1.1, 0.45), (1.7, 1.0)], m.STEEL, spokes=4, spoke_color=m.STEEL, spoke_range=(0.5, 1.1))
    model.drum("tailstock_wheel", SPINDLE, 1.6, 15, 15.5, wheel, axis="x", sides=8)

    model.box("lamp_arm", (4.4, 15.4, 5), (4.8, 15.8, 8.2), BLACK)
    model.box("lamp_head", (4.2, 14.9, 8.2), (6.6, 15.9, 9.8), COVER)
    model.box("lamp_glass", (5.5, 14.7, 8.4), (6.5, 14.9, 9.6), m.metal((255, 236, 170), grime=0.0, edges=False, settle=0.0))

    return model


def chuck(texture):
    model = Model(texture)
    face = m.radial(SPINDLE, "x", [(0.8, 0.35), (1.4, 0.95), (2.0, 0.75), (2.5, 1.05)], (150, 152, 158), rim=STEEL)
    model.drum("chuck", SPINDLE, 2.4, 5.6, 6.9, face, axis="x")
    model.box("jaw_up", (6.9, 12.9, 7.5), (7.7, 14.2, 8.5), STEEL, share="jaw")
    model.box("jaw_down", (6.9, 9.8, 7.5), (7.7, 11.1, 8.5), STEEL, share="jaw")
    model.box("jaw_south", (6.9, 11.5, 8.9), (7.7, 12.5, 10.2), STEEL, share="jaw_side")
    model.box("jaw_north", (6.9, 11.5, 5.8), (7.7, 12.5, 7.1), STEEL, share="jaw_side")
    return model


def workpiece(texture):
    model = Model(texture)
    model.drum("raw", SPINDLE, 0.95, 6.9, 9.6, WORK, axis="x", sides=8)
    model.drum("turned", SPINDLE, 0.7, 9.6, 12, WORK, axis="x", sides=8)
    return model


def carriage(texture):
    model = Model(texture)
    model.box("saddle", (8.2, 9.5, 4.8), (10.8, 10.2, 11.4), STEEL)
    model.box("apron", (8.2, 6.7, 11.8), (10.8, 10.2, 12.5), CASTING)
    model.box("apron_top", (8.2, 9.5, 11.4), (10.8, 10.2, 11.8), CASTING)
    model.box("cross_slide", (8.6, 10.2, 9.6), (10.4, 10.9, 12.3), WAY)
    model.box("tool_post", (8.8, 10.9, 10.3), (10.2, 12.8, 11.7), BLACK)
    model.box("tool_post_bolt", (9.2, 12.8, 10.7), (9.8, 13.4, 11.3), STEEL)
    wheel_center = (9.5, 8.3, 0)
    wheel = m.radial(wheel_center, "z", [(0.4, 1.1), (0.9, 0.45), (1.5, 1.0)], m.STEEL, spokes=4, spoke_color=m.STEEL, spoke_range=(0.4, 0.9))
    model.drum("hand_wheel", wheel_center, 1.3, 12.5, 13, wheel, sides=8)
    model.box("hand_grip", (10.1, 8.9, 13), (10.5, 9.3, 13.7), RED)
    return model


def tool(texture):
    model = Model(texture)
    model.box("shank", (9.2, 11.8, 9.4), (9.8, 12.3, 10.3), m.metal((120, 124, 134), grime=0.05, edges=False, settle=0.0))
    model.box("tip", (9.25, 11.9, 8.75), (9.7, 12.2, 9.4), m.metal((206, 178, 96), grime=0.0, edges=False, settle=0.0))
    return model


def main():
    texture = Texture("block/lathe/lathe", size=128, density=2)
    parts = {
        "body": body(texture), "chuck": chuck(texture), "workpiece": workpiece(texture),
        "carriage": carriage(texture), "tool": tool(texture),
    }
    texture.reserve(*parts.values())
    display = json.loads((DISPLAYS / "standard_block.json").read_text(encoding="utf-8"))["display"]
    display["gui"]["rotation"] = [30, 45, 0]

    for name, model in parts.items():
        print(model.save(f"lathe/{name}", display))

    print(texture.save())


if __name__ == "__main__":
    main()
