"""Models of the thermal conduit block and the thermal radiator block, which hang in the air like fluid pipes.

An arm leads north to another block of this kind. A floor arm bends down to a conduit or a heat port on the floor.
The game tints the radiator with its temperature, so its colors are light.

python agent-tools/modelstudio/thermal_joints.py
"""

import json

import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

CENTER = (8, 8, 8)
FIN_COUNT = 8
FIN_SPACING = 1.5
COPPER_COLOR = (190, 106, 64)
COPPER = m.metal(COPPER_COLOR, grime=0.16, edges=False, settle=0.0)
COPPER_BLOCK = m.metal(COPPER_COLOR, grime=0.18, settle=0.0)
CLAMP_COLOR = (74, 76, 80)
CLAMP = m.metal(CLAMP_COLOR, grime=0.18, edges=False, settle=0.0)
FRAME = m.metal(CLAMP_COLOR, grime=0.18)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
PLATE = m.metal((150, 156, 162), grime=0.18, settle=0.0)
FIN = m.metal((214, 220, 226), grime=0.08, rough=0.02, edges=False, settle=0.25)
LIGHT_COPPER = m.metal((214, 126, 78), grime=0.14, edges=False, settle=0.0)
FLOOR_TURNS = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}
TURNS = {**FLOOR_TURNS, "up": {"x": 270}, "down": {"x": 90}}


def clamp(model, name, start, end, radius=2.5):
    face = m.radial(CENTER, "z", [(1.2, 0.5), (1.9, 1.0), (2.6, 1.0)], CLAMP_COLOR, rim=CLAMP)
    model.drum(name, CENTER, radius, start, end, face, sides=8)


def arm(texture):
    model = Model(texture)
    end = m.radial(CENTER, "z", [(1.0, 0.7), (2.0, 1.0)], COPPER_COLOR, rim=COPPER)
    model.drum("tube", CENTER, 1.9, 0, 5.6, end, sides=8, joined=("north", "south"))
    clamp(model, "clamp", 0.3, 1.2)
    return model


def core(texture):
    model = Model(texture)
    model.box("body", (5.8, 5.8, 5.8), (10.2, 10.2, 10.2), COPPER_BLOCK)

    for axis in range(3):
        for index, (first, second) in enumerate(((5.5, 5.5), (5.5, 9.7), (9.7, 5.5), (9.7, 9.7))):
            shift = 0.01 * axis
            low = [first + shift, second + shift]
            low.insert(axis, 5.5 + shift)
            high = [first + 0.8 - shift, second + 0.8 - shift]
            high.insert(axis, 10.5 - shift)
            model.box(f"edge_{'xyz'[axis]}_{index}", low, high, FRAME, share=f"edge_{'xyz'[axis]}")

    return model


def floor_arm(texture):
    model = Model(texture)
    model.box("stub", (6.4, 6.4, 3.8), (9.6, 9.6, 5.6), COPPER, omit=("south",))
    model.box("elbow", (6.1, 6.1, 1.0), (9.9, 9.9, 4.4), COPPER_BLOCK)
    model.box("riser", (6.5, 2.4, 1.4), (9.5, 6.1, 4.2), COPPER, omit=("up", "down"))
    model.box("clamp", (6.1, 3.6, 1.0), (9.9, 4.6, 4.6), CLAMP)
    model.box("foot", (6.3, 0.02, 0.8), (9.7, 2.4, 4.4), COPPER_BLOCK)
    model.box("nose", (6.5, 0.04, 0), (9.5, 2.1, 0.8), COPPER, omit=("south",))
    return model


def radiator(texture):
    model = Model(texture)

    for index in range(FIN_COUNT):
        x = 8 + (index - (FIN_COUNT - 1) / 2) * FIN_SPACING
        model.box(f"fin_{index}", (x - 0.25, 2.4, 2), (x + 0.25, 13.6, 14), FIN, share=f"fin_{index % 2}")

    for index, (y, z) in enumerate(((4.4, 4.4), (4.4, 10.8), (10.8, 4.4), (10.8, 10.8))):
        model.box(f"heat_pipe_{index}", (2.2, y, z), (13.8, y + 0.8, z + 0.8), LIGHT_COPPER, share="heat_pipe")

    for side, x in (("west", 2), ("east", 13.4)):
        model.box(f"end_{side}", (x, 2, 2.4), (x + 0.6, 14, 13.6), PLATE, share="end")

    model.box("core", (6.4, 6.4, 2.02), (9.6, 9.6, 13.98), LIGHT_COPPER)
    model.box("core_upright", (6.42, 2, 6.4), (9.58, 14, 9.6), LIGHT_COPPER)
    return model


def radiator_socket(texture):
    model = Model(texture)
    end = m.radial(CENTER, "z", [(1.0, 0.7), (2.0, 1.0)], COPPER_COLOR, rim=COPPER)
    model.drum("socket", CENTER, 1.9, 0, 2.4, end, sides=8, joined=("north", "south"))
    clamp(model, "socket_clamp", 1.0, 2.0)
    return model


def radiator_floor_socket(texture):
    model = Model(texture)
    model.box("socket_nose", (6.5, 0.04, 0), (9.5, 2.1, 1.0), COPPER, omit=("south",))
    model.box("socket_foot", (6.3, 0.02, 1.0), (9.7, 2.3, 5.0), COPPER_BLOCK)
    return model


def turned_south(element):
    """The same box at the other end of the block. It is painted again, because its ends are swapped."""
    copy = element.moved((0, 0, 0))
    copy.name = f"{element.name}_south"
    copy.source = None
    copy.faces = {}
    copy.omit = tuple({"north": "south", "south": "north"}.get(face, face) for face in element.omit)
    copy.low[2], copy.high[2] = 16 - element.high[2], 16 - element.low[2]
    return copy


def inventory(texture, body, joint):
    model = Model(texture)
    model.extend(body, joint)
    model.elements.extend(turned_south(element) for element in joint.elements)
    return model


def blockstate(folder, center, floor, always=None):
    parts = [] if always is None else [{"apply": {"model": f"eln2:block/{folder}/{always}"}}]

    for joint, name, turns in (("center", center, TURNS), ("floor", floor, FLOOR_TURNS)):
        for side, turn in turns.items():
            parts.append({"when": {side: joint}, "apply": {"model": f"eln2:block/{folder}/{name}", **turn}})

    return {"multipart": parts}


def save_block(folder, parts, texture, states, item):
    for name, model in parts.items():
        print(model.save(f"{folder}/{name}"))

    display = {name: dict(values) for name, values in DISPLAY.items()}
    display["gui"] = {"rotation": [30, 45, 0], "scale": [0.8] * 3}
    print(item.save(f"{folder}/inventory", display))
    item_model(folder, f"{folder}/inventory")
    path = ASSETS / f"eln2/blockstates/{folder}.json"
    path.write_text(json.dumps(states, indent=4) + "\n", encoding="utf-8", newline="\n")
    print(texture.save())


def main():
    texture = Texture("block/thermal_conduit_block", size=128, density=2)
    parts = {"core": core(texture), "arm": arm(texture), "floor_arm": floor_arm(texture)}
    texture.reserve(*parts.values())
    item = inventory(texture, parts["core"], parts["arm"])
    states = blockstate("thermal_conduit_block", "arm", "floor_arm", "core")
    save_block("thermal_conduit_block", parts, texture, states, item)

    texture = Texture("block/thermal_radiator_block", size=128, density=2)
    parts = {
        "body": radiator(texture), "socket": radiator_socket(texture), "floor_socket": radiator_floor_socket(texture),
    }
    texture.reserve(*parts.values())
    item = inventory(texture, parts["body"], parts["socket"])
    states = blockstate("thermal_radiator_block", "socket", "floor_socket")
    save_block("thermal_radiator_block", parts, texture, states, item)


if __name__ == "__main__":
    main()
