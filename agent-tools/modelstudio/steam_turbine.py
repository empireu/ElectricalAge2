"""Models of the steam turbine, 4 blocks wide, 3 tall and 3 deep. It is drawn at half size and the game scales it up.

The shaft lies along x at y = 12 and z = 12. The casing is closed, only the ends of the shaft are seen turning.
Steam comes in at the bottom in the west, water leaves in the east. The cooling water comes in at the front.
The copper plates at the back are the heat ports.

python agent-tools/modelstudio/steam_turbine.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (0, 12, 12)
SECTIONS = ((8.0, 13.2, 5.4), (13.2, 17.2, 7.0), (17.2, 24.4, 9.4))

CASING = m.painted((60, 92, 106), grime=0.16, chips=0.04, rivets=8)
GLASS = m.metal((92, 150, 176), grime=0.06, edges=False, settle=0.4)
FLANGE = m.metal(m.IRON, grime=0.2)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CONDENSER = m.metal((126, 132, 136), grime=0.24, rivets=7)
COPPER = m.metal(m.COPPER, grime=0.22)
STEEL = m.metal(m.STEEL, grime=0.14, edges=False, settle=0.0)
SHAFT = m.brushed(m.STEEL, "x")
RED = m.painted((168, 52, 40), chips=0.05, edges=False)
BLUE = m.painted((52, 98, 158), chips=0.05, edges=False)


def flange(model, name, center, axis, start, end, material):
    face = m.radial(center, axis, [(1.0, 0.18), (1.5, 1.0), (1.8, 0.7), (2.3, 1.1)], m.IRON, rim=material)
    model.drum(name, center, 2.1, start, end, face, axis=axis, sides=8)


def pipe(model, name, center, radius, start, end, axis, material):
    model.drum(name, center, radius, start, end, material, axis=axis, sides=8)


def casing(model, name, start, end, radius):
    """A closed section of the casing, split at the height of the shaft and bolted together there."""
    y, z = AXIS[1], AXIS[2]
    model.drum(name, AXIS, radius, start, end, CASING, axis="x", sides=8, omit=("east", "west"))

    count = max(2, int((end - start) // 1.8))
    spacing = (end - start - 0.4) / count

    for side, low, bolt in (("front", z + radius - 0.3, z + radius + 0.05), ("back", z - radius - 0.7, z - radius - 0.55)):
        model.box(f"{name}_flange_{side}", (start + 0.3, y - 0.6, low), (end - 0.1, y + 0.6, low + 1), FLANGE)

        for index in range(count):
            x = start + 0.6 + spacing * index
            model.box(f"{name}_bolt_{side}_{index}", (x, y + 0.6, bolt), (x + 0.5, y + 0.9, bolt + 0.5), STEEL, omit=("down",), share="bolt")


def sight_glass(model, start, end, radius):
    """A framed pane in the plate that faces up and to the front."""
    y, z = AXIS[1] + radius, AXIS[2]
    turn = ("x", 45, AXIS)
    model.box("glass_pane", (start + 0.5, y - 0.2, z - 1.5), (end - 0.5, y + 0.2, z + 1.5), GLASS, turn)

    for side, low, high in (
        ("west", (start, z - 2.0), (start + 0.5, z + 2.0)),
        ("east", (end - 0.5, z - 2.0), (end, z + 2.0)),
        ("top", (start + 0.5, z - 2.0), (end - 0.5, z - 1.5)),
        ("bottom", (start + 0.5, z + 1.5), (end - 0.5, z + 2.0)),
    ):
        model.box(f"glass_frame_{side}", (low[0], y - 0.2, low[1]), (high[0], y + 0.5, high[1]), FRAME, turn)


def body(texture):
    model = Model(texture)
    model.box("bed", (1, 0, 1.5), (31, 1.2, 22.5), FRAME)
    model.box("condenser", (8, 1.2, 1.4), (24.4, 6.4, 22.2), CONDENSER)
    model.box("condenser_band", (7.7, 3.4, 1.2), (24.7, 4.2, 22.5), FRAME)
    model.box("hood", (17.4, 6.4, 4.6), (24.2, 9, 19.4), CONDENSER)
    model.box("saddle", (8.6, 6.4, 8), (13, 8, 16), FRAME)

    for index, (start, end, radius) in enumerate(SECTIONS):
        casing(model, f"section_{index}", start, end, radius)

    sight_glass(model, 19, 22.8, SECTIONS[2][2])
    walls = (("inlet_wall", 7.6, 0.6, 5.7), ("step_low", 13.0, 0.5, 7.4), ("step_high", 17.0, 0.5, 9.8), ("exhaust_wall", 24.2, 0.6, 9.8))

    for name, x, thickness, radius in walls:
        rings = [(1.6, 0.35), (2.2, 1.1), (radius - 0.9, 0.9), (radius, 1.1)]
        face = m.radial(AXIS, "x", rings, (84, 104, 114), rim=FLANGE)
        model.drum(name, AXIS, radius, x, x + thickness, face, axis="x", sides=8)

    for name, x in (("west", 2.2), ("east", 26.4)):
        model.box(f"pedestal_{name}", (x, 1.2, 8.2), (x + 3.6, 11, 15.8), FRAME, share="pedestal")
        cap = m.radial(AXIS, "x", [(1.6, 0.3), (2.2, 1.1), (3.0, 0.85), (3.6, 1.05)], m.IRON, rim=FLANGE)
        model.drum(f"bearing_{name}", AXIS, 3.4, x - 0.3, x + 3.9, cap, axis="x", sides=8)

    # Steam inlet with the control valve:
    flange(model, "inlet", (0, 4, 12), "x", 0, 1, RED)
    pipe(model, "inlet_pipe", (0, 4, 12), 1.4, 1, 7.4, "x", RED)
    pipe(model, "inlet_cross", (6.4, 4, 0), 1.33, 4, 13.3, "z", RED)
    pipe(model, "riser", (6.4, 0, 4.4), 1.46, 2.5, 17, "y", RED)
    model.box("valve_chest", (4.6, 13.4, 2.6), (8.2, 17.4, 6.2), FLANGE)
    pipe(model, "nozzle_pipe", (0, 15, 5.2), 1.2, 8.2, 10.6, "x", RED)
    pipe(model, "nozzle", (10.2, 15, 0), 1.27, 3.9, 8.4, "z", RED)
    pipe(model, "valve_stem", (6.4, 0, 4.4), 0.5, 17.4, 20, "y", STEEL)
    wheel = m.radial((6.4, 0, 4.4), "y", [(0.5, 0.7), (1.5, 0.3), (2.1, 1.0)], (168, 52, 40), spokes=4, spoke_color=(168, 52, 40), spoke_range=(0.4, 1.7), rim=RED)
    model.drum("valve_wheel", (6.4, 0, 4.4), 2.0, 20, 20.6, wheel, axis="y", sides=8)

    # Water outlet and cooling water:
    flange(model, "outlet", (0, 4, 12), "x", 31, 32, STEEL)
    pipe(model, "outlet_pipe", (0, 4, 12), 1.4, 24.4, 31, "x", STEEL)
    flange(model, "cooling", (20, 4, 0), "z", 23, 24, BLUE)
    pipe(model, "cooling_pipe", (20, 4, 0), 1.4, 22.2, 23, "z", BLUE)

    for name, x in (("a", 9), ("b", 17)):
        model.box(f"heat_port_{name}", (x, 1.2, 0), (x + 6, 6.8, 1.4), m.by_face(COPPER, north=m.fins(m.COPPER, 4, False, 0.6)), share="heat_port")

    # Vapor of the cooling water:
    model.box("vent_box", (26, 1.2, 17.4), (30.4, 9, 21.8), CONDENSER)
    pipe(model, "vent_duct", (0, 5, 19.6), 1.5, 24.4, 26, "x", STEEL)
    model.box("vent_stack", (26.6, 9, 18), (29.8, 21, 21.2), m.metal((126, 132, 136), grime=0.24))
    model.box("vent_rim", (26.2, 21, 17.6), (30.2, 22, 21.6), m.by_face(FRAME, up=m.fins((40, 42, 44), 2)))

    # Switch cabinet:
    model.box("cabinet", (1.6, 1.2, 17.4), (7, 11.6, 22.2), m.painted((94, 100, 92), chips=0.03))
    model.box("cabinet_door", (2.2, 2.2, 22.2), (6.4, 10.8, 22.5), m.painted((108, 114, 104), chips=0.03))
    model.box("cabinet_handle", (5.6, 6, 22.5), (5.9, 7.6, 22.8), FRAME)
    return model


def rotor(texture):
    model = Model(texture)
    face = m.radial(AXIS, "x", [(0.7, 0.5), (1.5, 1.0)], m.STEEL, rim=SHAFT)
    model.drum("shaft", AXIS, 1.3, 0, 32, face, axis="x", sides=8)
    model.box("key_west", (0.02, 13.2, 11.7), (2, 13.7, 12.3), FRAME, share="key")
    model.box("key_east", (30, 13.2, 11.7), (31.98, 13.7, 12.3), FRAME, share="key")
    return model


def main():
    texture = Texture("block/steam_turbine/steam_turbine", 256)
    parts = {"body": body(texture), "rotor": rotor(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"steam_turbine/{name}"))

    display = {
        "gui": {"rotation": [30, 35, 0], "translation": [0, -0.5, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [0.18] * 3},
        "fixed": {"translation": [0, 0, 0], "scale": [0.34] * 3},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2, 0], "scale": [0.2] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.22] * 3},
    }
    inventory = Model(texture)

    for model in parts.values():
        inventory.extend(model, offset=(-8, -4, -4))

    print(inventory.save("steam_turbine/inventory", display))
    print(texture.save())
    item_model("steam_turbine", "steam_turbine/inventory")


if __name__ == "__main__":
    main()
