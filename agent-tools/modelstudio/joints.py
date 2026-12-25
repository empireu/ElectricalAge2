"""Models of the kinetic joints: the shafts, which turn around the middle of the block, their bearings and the hub.

All parts lead north, the game turns them to the other sides.

python agent-tools/modelstudio/joints.py
"""

import materials as m
from studio import Model, Texture

CENTER = (8, 8, 8)
CAST_COLOR = (84, 88, 92)
CAST = m.metal(CAST_COLOR, grime=0.22)
CAST_RIM = m.metal(CAST_COLOR, grime=0.22, edges=False, settle=0.0)
BASE = m.metal(m.DARK_IRON, grime=0.22)
SHAFT = m.brushed(m.STEEL, "z")
BRONZE = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)


def shaft(texture, name, end):
    """The key along the shaft and the bolts of the coupling show that it turns. The two halves of a straight joint meet at end."""
    model = Model(texture)
    steel = m.radial(CENTER, "z", [(1.0, 1.0)], m.STEEL, rim=SHAFT)
    model.drum(f"{name}_rod", CENTER, 0.8, 0.8, end, steel, sides=8, omit=("south",), joined=("north", "south"))
    key = m.metal(m.DARK_IRON, edges=False, settle=0.0)
    model.box(f"{name}_key", (7.7, 8.7, 0.8), (8.3, 9.05, end), key, omit=("south",))
    face = m.radial(CENTER, "z", [(0.6, 0.7), (1.6, 1.0)], (140, 142, 146), rim=m.metal((140, 142, 146), edges=False, settle=0.0))
    model.drum(f"{name}_coupling", CENTER, 1.5, 0, 0.8, face, sides=8, joined=("north", "south"))

    for bolt, x, y in (("top", 0, 1), ("bottom", 0, -1), ("left", -1, 0), ("right", 1, 0)):
        low = (8 + x * 1.1 - 0.25, 8 + y * 1.1 - 0.25, 0.8)
        model.box(f"{name}_bolt_{bolt}", low, (low[0] + 0.5, low[1] + 0.5, 1.15), BOLT, share="coupling_bolt")

    return model


def bearing(texture):
    """A pillow block on the base plate."""
    model = Model(texture)
    model.box("bearing_base", (5, 0, 0), (11, 1, 5), BASE)
    model.box("bearing_foot", (5.3, 1, 1.3), (10.7, 2, 4.1), CAST)
    model.box("bearing_column", (6.3, 2, 1.6), (9.7, 6.6, 3.8), CAST)

    for name, x in (("right", 5.5), ("left", 9.7)):
        model.box(f"bearing_bolt_{name}", (x, 2, 2.3), (x + 0.8, 2.6, 3.1), BOLT, share="bearing_bolt")
        rib = (5.6, 6.3) if name == "right" else (9.7, 10.4)
        model.box(f"bearing_rib_{name}", (rib[0], 2, 2.45), (rib[1], 4.6, 2.95), CAST, share="bearing_rib")

    housing = m.radial(CENTER, "z", [(1.2, 0.5), (1.5, 1.1), (2.1, 0.92)], CAST_COLOR, rim=CAST_RIM)
    model.drum("bearing_housing", CENTER, 1.9, 1.4, 4.0, housing, sides=16)
    model.drum("bearing_bush", CENTER, 1.15, 1.2, 4.2, m.radial(CENTER, "z", [(1.2, 1.0)], m.BRASS, rim=BRONZE), sides=8)
    model.box("bearing_oiler", (7.65, 9.8, 2.35), (8.35, 10.4, 3.05), BRONZE)
    return model


def straight_base(texture):
    model = Model(texture)
    model.box("base_plate", (5, 0, 5), (11, 1, 11), BASE)
    model.box("base_rib", (7.4, 1, 4.1), (8.6, 2.2, 11.9), CAST)
    return model


def hub(texture):
    model = Model(texture)
    model.box("hub_plate", (5, 0, 5), (11, 1, 11), BASE)
    foot = m.radial(CENTER, "y", [(2.8, 1.0)], CAST_COLOR, rim=CAST_RIM)
    model.drum("hub_foot", CENTER, 2.4, 1, 1.8, foot, axis="y", sides=8)
    model.drum("hub_column", CENTER, 1.5, 1.8, 6.0, m.radial(CENTER, "y", [(1.6, 1.0)], CAST_COLOR, rim=CAST_RIM), axis="y", sides=8)

    wide, narrow = 2.2, 1.7

    for axis in range(3):
        inset = narrow - 0.03 * axis
        low, high = [8 - inset] * 3, [8 + inset] * 3
        low[axis], high[axis] = 8 - wide, 8 + wide
        model.box(f"hub_side_{'xyz'[axis]}", low, high, CAST)

    model.box("hub_housing", (8 - wide + 0.25,) * 3, (8 + wide - 0.25,) * 3, CAST)

    for name, axis, start in (
        ("north", "z", 5.4), ("south", "z", 10.2), ("west", "x", 5.4), ("east", "x", 10.2), ("top", "y", 10.2)
    ):
        ring = m.radial(CENTER, axis, [(0.7, 0.3), (1.2, 1.0)], m.BRASS, rim=BRONZE)
        model.drum(f"hub_ring_{name}", CENTER, 1.1, start, start + 0.4, ring, axis=axis, sides=8)

    for name, x, z in (("a", 5.3, 5.3), ("b", 10.1, 5.3), ("c", 5.3, 10.1), ("d", 10.1, 10.1)):
        model.box(f"hub_bolt_{name}", (x, 1, z), (x + 0.6, 1.5, z + 0.6), BOLT, share="hub_bolt")

    return model


def turned(model, quarters):
    """A copy that is turned around the vertical axis. Its boxes are painted again, because their faces change places."""
    result = Model(model.texture)

    for element in model.elements:
        low, high, rotation = element.low.copy(), element.high.copy(), element.rotation

        for _ in range(quarters):
            low, high = turn_box(low, high)

            if rotation is not None:
                axis, angle, origin = rotation
                rotation = ({"x": "z", "z": "x", "y": "y"}[axis], -angle if axis == "z" else angle, turn_point(origin))

        omit = tuple(turn_face(face, quarters) for face in element.omit)
        result.box(f"{element.name}_{quarters}", low, high, element.material, rotation, omit, element.share)

    return result


def turn_point(point):
    return 16 - point[2], point[1], point[0]


def turn_box(low, high):
    corners = turn_point(low), turn_point(high)
    return [min(a, b) for a, b in zip(*corners)], [max(a, b) for a, b in zip(*corners)]


def turn_face(face, quarters):
    circle = ("north", "east", "south", "west")
    return circle[(circle.index(face) + quarters) % 4] if face in circle else face


def main():
    texture = Texture("block/joint/standard_iron/joints", size=128, density=2)

    parts = {
        "standard_iron_hub_joint/hub": hub(texture),
        "standard_iron_hub_joint/shaft": shaft(texture, "short", 7),
        "standard_iron_hub_joint/shaft_body": bearing(texture),
        "standard_iron_straight_joint/body": straight_base(texture),
        "standard_iron_straight_joint/shaft": shaft(texture, "long", 8),
        "standard_iron_straight_joint/shaft_body": bearing(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"joint/{name}"))

    for name, middle, quarters in (("hub", "hub", range(4)), ("straight", "body", (0, 2))):
        folder = f"standard_iron_{name}_joint"
        inventory = Model(texture)
        inventory.extend(parts[f"{folder}/{middle}"])

        for quarter in quarters:
            for part in ("shaft", "shaft_body"):
                inventory.elements.extend(turned(parts[f"{folder}/{part}"], quarter).elements)

        print(inventory.save(f"joint/{folder}/inventory"))

    print(texture.save())


if __name__ == "__main__":
    main()
