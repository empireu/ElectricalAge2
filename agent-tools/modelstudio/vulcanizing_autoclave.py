"""Shell and door of the vulcanizing autoclave, 2 blocks long. The door is in the north, the heat port in the south.

The shelves, the soot and the loads keep the texture that was drawn by hand, this script leaves them in the body model.
The door turns around its lowest x and highest z, see VulcanizingAutoclaveMainBlockEntityVisual.

python agent-tools/modelstudio/vulcanizing_autoclave.py
"""

import json

import materials as m
from studio import DISPLAY, Model, Texture, dump
from render import ASSETS

FOLDER = "vulcanizing_autoclave/"
INTERIOR = ("shelf", "heat_diffuser_soot", "chamber_wall1")
CENTER = (8, 9.75685, 0)
INNER = 7.65686
OUTER = 9.65686

INSIDE = m.metal((96, 92, 86), grime=0.3)
SHELL = m.painted((74, 98, 104), grime=0.18, chips=0.04)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
BAND = m.metal((120, 124, 128), grime=0.18, rivets=3)
FLANGE = m.metal((104, 108, 112), grime=0.2, rivets=2)
STEEL = m.metal((160, 164, 168), grime=0.12, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.3, rivets=4)
BRASS = m.metal(m.BRASS, edges=False, settle=0.0)


def ring(model, name, inner, outer, start, end, material, inside=None):
    """Eight planks around the center, which are open in the middle."""
    x, y, _ = CENTER
    half = outer * 0.41421

    def faces(face):
        return material if inside is None else m.by_face(material, **{face: inside})

    for index, (angle, shift) in enumerate(((None, 0), (45, 0.03))):
        rotation = None if angle is None else ("z", angle, CENTER)
        low, high = start + shift, end - shift
        model.box(f"{name}_top_{index}", (x - half, y + inner, low), (x + half, y + outer, high), faces("down"), rotation)
        model.box(f"{name}_bottom_{index}", (x - half, y - outer, low), (x + half, y - inner, high), faces("up"), rotation)
        model.box(f"{name}_right_{index}", (x - outer, y - half, low), (x - inner, y + half, high), faces("east"), rotation)
        model.box(f"{name}_left_{index}", (x + inner, y - half, low), (x + outer, y + half, high), faces("west"), rotation)


def body(texture):
    model = Model(texture)
    ring(model, "shell", INNER, OUTER - 0.3, 5.3, 29.6, SHELL, INSIDE)
    ring(model, "mouth", INNER + 0.05, OUTER, 5.05, 6.6, FLANGE, INSIDE)

    for index, z in enumerate((13.2, 21.4)):
        ring(model, f"band_{index}", OUTER - 0.4, OUTER, z, z + 1.4, BAND)

    ring(model, "rear", INNER + 0.05, OUTER, 28.2, 29.8, FLANGE, INSIDE)

    head = m.radial(CENTER, "z", [(2.0, 1.12), (4.6, 1.0), (6.6, 0.88), (8.6, 0.76)], (92, 118, 124), rim=FRAME)
    model.drum("head", CENTER, 7.8, 28.6, 30.2, head, sides=8, omit=("north",))
    model.drum("head_cap", CENTER, 5.0, 30.2, 30.8, head, sides=8, omit=("north",))

    for name, z in (("front", 8.4), ("rear", 24.2)):
        model.box(f"saddle_{name}", (0.6, 0, z), (15.4, 2.6, z + 2.6), FRAME, omit=("down",), share="saddle")

        for side, x in (("right", 0.2), ("left", 13.4)):
            model.box(f"cheek_{name}_{side}", (x, 0, z + 0.3), (x + 2.4, 5.2, z + 2.3), FRAME, share="cheek")

    model.box("port_right", (5, 0, 29.9), (7, 2.8, 32), COPPER, share="port")
    model.box("port_left", (9, 0, 29.9), (11, 2.8, 32), COPPER, share="port")
    model.box("port_top", (7, 1.6, 29.9), (9, 2.8, 32), COPPER)
    model.box("port_floor", (7, 0.02, 29.9), (9, 0.12, 32), COPPER)

    pipe = (8, 0, 10.2)
    model.drum("gauge_pipe", pipe, 0.5, 18.9, 20.6, m.radial(pipe, "y", [(0.8, 1.0)], m.BRASS, rim=BRASS), axis="y", sides=8)
    gauge = (8, 21.8, 0)
    dial = m.radial(gauge, "z", [(0.35, 0.2), (1.2, 1.25), (1.8, 0.8)], (190, 184, 166), grime=0.04, rim=BRASS)
    model.drum("gauge", gauge, 1.5, 9.6, 10.8, dial, sides=8)

    valve = (8, 0, 18)
    model.drum("valve_pipe", valve, 0.9, 18.9, 20.8, m.radial(valve, "y", [(1.0, 1.0)], m.BRASS, rim=BRASS), axis="y", sides=8)
    model.box("valve_spring", (7.4, 20.8, 17.4), (8.6, 22.4, 18.6), m.fins(m.RED, 2))

    return model


def door(texture):
    model = Model(texture)
    ring(model, "door_ring", INNER, OUTER, 1.6, 5, FLANGE, INSIDE)
    ring(model, "door_step", INNER - 0.2, OUTER - 0.8, 0.8, 1.6, SHELL)

    face = m.radial(CENTER, "z", [(2.4, 1.1), (5.2, 1.0), (7.0, 0.88), (8.6, 0.76)], (92, 118, 124), rim=FRAME)
    model.drum("door_plate", CENTER, 7.9, 0.4, 2.2, face, sides=8)

    hub = m.radial(CENTER, "z", [(0.9, 1.0)], m.BRASS, rim=BRASS)
    model.drum("hub", CENTER, 0.9, -1.0, 0.4, hub, sides=8)
    wheel = m.radial(CENTER, "z", [(3.4, 1.0)], (150, 44, 36), rim=m.metal(m.RED, edges=False, settle=0.0))
    x, y, _ = CENTER

    for angle in (0, 45):
        rotation = ("z", angle, CENTER) if angle else None
        depth = (-0.8, -0.3) if angle else (-0.82, -0.28)
        flat = (depth[0] + 0.06, depth[1] - 0.06)
        upright = (depth[0] + 0.1, depth[1] - 0.1)
        model.box(f"spoke_flat_{angle}", (x - 3.2, y - 0.3, flat[0]), (x + 3.2, y + 0.3, flat[1]), STEEL, rotation, share="spoke")
        model.box(f"rim_top_{angle}", (x - 1.4, y + 3.0, depth[0]), (x + 1.4, y + 3.6, depth[1]), wheel, rotation, share="wheel")
        model.box(f"rim_bottom_{angle}", (x - 1.4, y - 3.6, depth[0]), (x + 1.4, y - 3.0, depth[1]), wheel, rotation, share="wheel")
        model.box(f"rim_right_{angle}", (x - 3.6, y - 1.4, depth[0]), (x - 3.0, y + 1.4, depth[1]), wheel, rotation, share="wheel_side")
        model.box(f"rim_left_{angle}", (x + 3.0, y - 1.4, depth[0]), (x + 3.6, y + 1.4, depth[1]), wheel, rotation, share="wheel_side")
        model.box(f"spoke_upright_{angle}", (x - 0.3, y - 3.2, upright[0]), (x + 0.3, y + 3.2, upright[1]), STEEL, rotation, share="spoke_upright")

        model.box(f"dog_top_{angle}", (x - 0.7, y + 6.4, 0), (x + 0.7, y + 9.2, 0.4), STEEL, rotation, share="dog")
        model.box(f"dog_bottom_{angle}", (x - 0.7, y - 9.2, 0), (x + 0.7, y - 6.4, 0.4), STEEL, rotation, share="dog")
        model.box(f"dog_right_{angle}", (x - 9.2, y - 0.7, 0), (x - 6.4, y + 0.7, 0.4), STEEL, rotation, share="dog_side")
        model.box(f"dog_left_{angle}", (x + 6.4, y - 0.7, 0), (x + 9.2, y + 0.7, 0.4), STEEL, rotation, share="dog_side")

    return model


def keep_interior(path):
    """The elements of the old body that are inside. They use the second texture."""
    data = json.loads((ASSETS / "eln2/models/block" / (path + ".json")).read_text(encoding="utf-8"))
    kept = [element for element in data["elements"] if str(element.get("name")).startswith(INTERIOR)]

    for element in kept:
        for face in element["faces"].values():
            face["texture"] = "#1"

    return kept


def add_elements(path, elements):
    target = ASSETS / "eln2/models/block" / (path + ".json")
    data = json.loads(target.read_text(encoding="utf-8"))
    data["elements"].extend(elements)
    data["textures"]["1"] = "eln2:block/vulcanizing_autoclave/vulcanizing_autoclave"
    target.write_text(dump(data), encoding="utf-8", newline="\n")


def main():
    interior = keep_interior(FOLDER + "body")
    texture = Texture("block/vulcanizing_autoclave/shell", size=256, density=2)
    body_model, door_model = body(texture), door(texture)
    texture.reserve(body_model, door_model)
    print(body_model.save(FOLDER + "body", DISPLAY))
    print(door_model.save(FOLDER + "door", DISPLAY))
    print(Model(texture).extend(body_model, door_model).save(FOLDER + "inventory", DISPLAY))
    add_elements(FOLDER + "body", interior)
    print(f"{len(interior)} boxes of the interior kept")
    print(texture.save())


if __name__ == "__main__":
    main()
