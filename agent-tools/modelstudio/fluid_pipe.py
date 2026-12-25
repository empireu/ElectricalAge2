"""Models of the fluid pipe: an arm that leads north, the fittings in the middle, and the valves on an arm.

A straight pipe gets a plain tube in its middle, every other shape gets a fitting.

python agent-tools/modelstudio/fluid_pipe.py
"""

import itertools
import json

import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

CENTER = (8, 8, 8)
RADIUS = 1.6
FITTING = 2.1
TUBE_COLOR = (150, 156, 160)
TUBE = m.metal(TUBE_COLOR, grime=0.18, edges=False, settle=0.0)
FITTING_METAL = m.metal((112, 118, 122), grime=0.2, settle=0.0)
FLANGE = m.metal((96, 100, 104), grime=0.2, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
EXTRACTION = (54, 104, 150)
INSERTION = (206, 112, 34)
OPPOSITE = {"north": "south", "east": "west", "up": "down"}
ARMS = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}


def tube(model, name, start, end):
    end_face = m.radial(CENTER, "z", [(0.9, 0.25), (1.7, 1.0)], TUBE_COLOR, rim=TUBE)
    model.drum(name, CENTER, RADIUS, start, end, end_face, sides=8, joined=("north", "south"))


def arm(texture):
    model = Model(texture)
    tube(model, "tube", 0.7, 6.0)
    face = m.radial(CENTER, "z", [(1.0, 0.25), (1.7, 0.7), (2.6, 1.0)], (96, 100, 104), rim=FLANGE)
    model.drum("flange", CENTER, 2.4, 0, 0.7, face, sides=8, joined=("north", "south"))

    for name, x, y in (("a", -1, -1), ("b", 1, -1), ("c", -1, 1), ("d", 1, 1)):
        low = (8 + x * 1.55 - 0.3, 8 + y * 1.55 - 0.3, 0.7)
        model.box(f"bolt_{name}", low, (low[0] + 0.6, low[1] + 0.6, 1.1), BOLT, share="bolt")

    collar = m.radial(CENTER, "z", [(1.7, 0.8), (2.2, 1.0)], (112, 118, 122), rim=FITTING_METAL)
    model.drum("collar", CENTER, 1.95, 5.1, 5.9, collar, sides=8, joined=("north", "south"))
    return model


def fitting(texture):
    model = Model(texture)
    wide, narrow = FITTING, FITTING - 0.5

    for axis in range(3):
        inset = narrow - 0.03 * axis
        low, high = [8 - inset] * 3, [8 + inset] * 3
        low[axis], high[axis] = 8 - wide, 8 + wide
        model.box(f"fitting_{'xyz'[axis]}", low, high, FITTING_METAL)

    model.box("fitting_body", (8 - wide + 0.25,) * 3, (8 + wide - 0.25,) * 3, FITTING_METAL)
    return model


def straight(texture):
    model = Model(texture)
    tube(model, "middle", 6.0, 10.0)
    return model


def valve(texture, color, is_extraction):
    """The cone points the way the fluid flows: into the pipe for an extraction valve, to the machine for the other one."""
    model = Model(texture)
    body = m.painted(color, grime=0.12, chips=0.03)
    name = "extraction" if is_extraction else "insertion"
    radii = (3.0, 2.6, 2.2) if is_extraction else (2.2, 2.6, 3.0)

    for index, radius in enumerate(radii):
        start = 1.3 + 0.8 * index
        face = m.radial(CENTER, "z", [(1.7, 0.6), (3.2, 1.0)], color, rim=body)
        model.drum(f"{name}_{index}", CENTER, radius, start, start + 0.8, face, sides=8, joined=("north", "south"))

    return model


def is_true(*directions):
    return {direction: "true" for direction in directions}


def blockstate():
    parts = [{"when": is_true(name), "apply": {"model": "eln2:block/fluid_pipe/pipe", **turn}} for name, turn in ARMS.items()]

    for first, second in OPPOSITE.items():
        others = {name: "false" for name in ARMS if name not in (first, second)}
        parts.append({
            "when": {**is_true(first, second), **others},
            "apply": {"model": "eln2:block/fluid_pipe/straight", **ARMS[first]},
        })

    corners = [
        is_true(first, second) for first, second in itertools.combinations(ARMS, 2)
        if OPPOSITE.get(first) != second and OPPOSITE.get(second) != first
    ]

    ends = [{name: str(name == only).lower() for name in ARMS} for only in (*ARMS, None)]
    parts.append({"when": {"OR": corners + ends}, "apply": {"model": "eln2:block/fluid_pipe/core"}})
    return {"multipart": parts}


def main():
    texture = Texture("block/fluid_pipe/fluid_pipe", size=128, density=2)

    parts = {
        "pipe": arm(texture),
        "core": fitting(texture),
        "straight": straight(texture),
        "import_gate_module": valve(texture, EXTRACTION, True),
        "export_gate_module": valve(texture, INSERTION, False),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"fluid_pipe/{name}"))

    inventory = Model(texture)
    inventory.extend(parts["pipe"], parts["straight"])

    for element in parts["pipe"].elements:
        inventory.elements.append(mirrored(element))

    display = {name: dict(values) for name, values in DISPLAY.items()}
    display["gui"] = {"rotation": [30, 45, 0], "scale": [0.95] * 3}
    print(inventory.save("fluid_pipe/inventory", display))
    item_model("fluid_pipe", "fluid_pipe/inventory")
    print(texture.save())

    path = ASSETS / "eln2/blockstates/fluid_pipe.json"
    path.write_text(json.dumps(blockstate(), indent=4) + "\n", encoding="utf-8", newline="\n")
    print(path)


def mirrored(element):
    """The same box at the other end of the pipe. It is painted again, because its ends are swapped."""
    copy = element.moved((0, 0, 0))
    copy.name = f"{element.name}_south"
    copy.source = None
    copy.faces = {}
    copy.omit = tuple({"north": "south", "south": "north"}.get(face, face) for face in element.omit)
    copy.low[2], copy.high[2] = 16 - element.high[2], 16 - element.low[2]
    return copy


if __name__ == "__main__":
    main()
