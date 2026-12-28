"""Models of the wooden shafts: a straight joint, a hub and two gearboxes with cogs out of hardwood.

All parts lead north, the game turns them to the other sides.

python agent-tools/modelstudio/wooden_joints.py
"""

import materials as m
from drivetrain import plate
from joints import turned
from studio import Model, Texture, item_model

CENTER = (8, 8, 8)
OAK = (134, 104, 64)
DARK_OAK = (92, 68, 42)
PALE_WOOD = (172, 140, 94)

BEAM = m.wood(DARK_OAK)
PLANKS = m.wood(OAK)
PEG = m.wood(PALE_WOOD)


def shaft(texture, name, end):
    """The batten along the shaft and the pegs of the coupling show that it turns."""
    model = Model(texture)
    rod = m.radial(CENTER, "z", [(1.2, 1.0)], OAK, rim=PLANKS)
    model.drum(f"{name}_rod", CENTER, 1.1, 0.8, end, rod, sides=8, omit=("south",), joined=("north", "south"))
    model.box(f"{name}_batten", (7.6, 9.0, 0.8), (8.4, 9.5, end), BEAM, omit=("south",))
    face = m.radial(CENTER, "z", [(0.7, 0.75), (1.8, 1.0)], DARK_OAK, rim=BEAM)
    model.drum(f"{name}_coupling", CENTER, 1.7, 0, 0.8, face, sides=8, joined=("north", "south"))

    for peg, x, y in (("top", 0, 1), ("bottom", 0, -1), ("left", -1, 0), ("right", 1, 0)):
        low = (8 + x * 1.3 - 0.3, 8 + y * 1.3 - 0.3, 0.8)
        model.box(f"{name}_peg_{peg}", low, (low[0] + 0.6, low[1] + 0.6, 1.3), PEG, share="coupling_peg")

    return model


def trestle(texture):
    """Two posts that hold the shaft between a lower and an upper block."""
    model = Model(texture)
    model.box("trestle_sill", (4.7, 0, 0.6), (11.3, 1, 4.6), BEAM)

    for name, x in (("right", 5.0), ("left", 9.6)):
        model.box(f"trestle_post_{name}", (x, 1, 1.8), (x + 1.4, 9.8, 3.6), BEAM, share="trestle_post")
        model.box(f"trestle_peg_{name}", (x + 0.4, 5.4, 1.5), (x + 1.0, 6.0, 3.9), PEG, share="trestle_peg")

    model.box("trestle_lower", (6.4, 4.9, 1.9), (9.6, 6.9, 3.5), PLANKS)
    model.box("trestle_upper", (6.4, 9.1, 1.9), (9.6, 10.1, 3.5), PLANKS)
    return model


def straight_base(texture):
    model = Model(texture)

    for name, x in (("right", 5.0), ("left", 9.6)):
        model.box(f"base_rail_{name}", (x, 0, 4.6), (x + 1.4, 0.9, 11.4), PLANKS, share="base_rail")

    return model


def hub(texture):
    model = Model(texture)
    model.box("hub_sill", (5, 0, 5), (11, 1, 11), BEAM)

    for name, x, z in (("a", 5.7, 5.7), ("b", 9.1, 5.7), ("c", 5.7, 9.1), ("d", 9.1, 9.1)):
        model.box(f"hub_leg_{name}", (x, 1, z), (x + 1.2, 6.2, z + 1.2), BEAM, share="hub_leg")

    model.box("hub_box", (5.8, 5.8, 5.8), (10.2, 10.2, 10.2), PLANKS)

    for name, y in (("low", 5.5), ("high", 9.7)):
        model.box(f"hub_band_{name}", (5.5, y, 5.5), (10.5, y + 0.8, 10.5), BEAM, share="hub_band")

    return model


def cog_wheel(model, name, radius, start, end, teeth_length=0.8):
    """A wheel with 8 cogs, which are pegged into its rim."""
    rings = [(radius * 0.3, 0.8), (radius * 0.75, 1.0), (radius + 1, 0.86)]
    model.drum(f"{name}_wheel", CENTER, radius, start, end, m.radial(CENTER, "z", rings, OAK, rim=PLANKS))
    inner, outer, half = radius - 0.3, radius + teeth_length, 0.55
    low, high = start + 0.2, end - 0.2

    for index, rotation in enumerate((None, ("z", 45, CENTER))):
        for side, (x0, y0, x1, y1) in {
            "top": (-half, inner, half, outer), "bottom": (-half, -outer, half, -inner),
            "left": (inner, -half, outer, half), "right": (-outer, -half, -inner, half),
        }.items():
            model.box(
                f"{name}_cog_{side}_{index}", (8 + x0, 8 + y0, low), (8 + x1, 8 + y1, high), PEG, rotation,
                share=f"{name}_cog_{'upright' if side in ('top', 'bottom') else 'level'}"
            )


def gearbox(name, digit, big_radius):
    texture = Texture(f"block/gearbox/{name}")
    body = Model(texture)
    label = m.decal(PLANKS, plate(digit), {"y": DARK_OAK, ".": (196, 172, 128), "k": (44, 30, 20)}, ("east", "west"))

    body.box("sill", (2, 0, 1), (14, 1, 15), BEAM)
    body.box("housing", (3.4, 1, 5), (12.6, 12, 11), label)
    body.box("lid", (2.6, 12, 4.4), (13.4, 13, 11.6), BEAM)

    for corner, x, z in (("a", 2.9, 4.6), ("b", 11.7, 4.6), ("c", 2.9, 10.0), ("d", 11.7, 10.0)):
        body.box(f"post_{corner}", (x, 1, z), (x + 1.4, 12, z + 1.4), BEAM, share="post")

    fast, slow = Model(texture), Model(texture)
    rod = m.radial(CENTER, "z", [(1.2, 1.0)], OAK, rim=PLANKS)

    for model in (fast, slow):
        model.drum("rod", CENTER, 1.1, 0, 5, rod, sides=8, omit=("south",), joined=("north", "south"))

    cog_wheel(fast, "fast", 2.0, 2.4, 4.0, 0.6)
    cog_wheel(slow, "slow", big_radius, 2.4, 4.0)

    inventory = Model(texture).extend(body, fast)
    inventory.elements.extend(turned(slow, 2).elements)

    print(body.save(f"gearbox/{name}/body"))
    print(fast.save(f"gearbox/{name}/shaft_fast"))
    print(slow.save(f"gearbox/{name}/shaft_slow"))
    print(inventory.save(f"gearbox/{name}/inventory"))
    print(texture.save())


def joints():
    texture = Texture("block/joint/wooden/joints", size=128, density=2)

    parts = {
        "wooden_hub_joint/hub": hub(texture),
        "wooden_hub_joint/shaft": shaft(texture, "short", 7),
        "wooden_hub_joint/shaft_body": trestle(texture),
        "wooden_straight_joint/body": straight_base(texture),
        "wooden_straight_joint/shaft": shaft(texture, "long", 8),
        "wooden_straight_joint/shaft_body": trestle(texture),
    }

    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"joint/{name}"))

    for name, middle, quarters in (("hub", "hub", range(4)), ("straight", "body", (0, 2))):
        folder = f"wooden_{name}_joint"
        inventory = Model(texture)
        inventory.extend(parts[f"{folder}/{middle}"])

        for quarter in quarters:
            for part in ("shaft", "shaft_body"):
                inventory.elements.extend(turned(parts[f"{folder}/{part}"], quarter).elements)

        print(inventory.save(f"joint/{folder}/inventory"))
        item_model(folder, f"joint/{folder}/inventory")

    print(texture.save())


if __name__ == "__main__":
    joints()
    gearbox("wooden_gearbox_2", "2", 3.6)
    gearbox("wooden_gearbox_4", "4", 5.0)
    item_model("wooden_gearbox_2", "gearbox/wooden_gearbox_2/inventory")
    item_model("wooden_gearbox_4", "gearbox/wooden_gearbox_4/inventory")
