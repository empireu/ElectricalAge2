"""Models of the coating chamber, 1 block wide and 2 tall: a cabinet with an inverter under a glass bell jar.

The game turns the wafer carrier, shows the wafers, colors the glowing filament and the plasma. The front faces south.

python agent-tools/modelstudio/coating_chamber.py
"""

import numpy as np

import machine_parts as parts
import materials as m
from studio import Model, Texture, item_model

CENTER = (8, 0, 8)
FRAME = parts.FRAME
COPPER = parts.COPPER
CASING_COLOR = (178, 170, 148)
CASING = m.metal(CASING_COLOR, grime=0.14, rivets=5)
PANEL = m.metal((52, 54, 58), grime=0.1)
DECK_COLOR = (138, 142, 146)
DECK = m.metal(DECK_COLOR, grime=0.12)
STEEL = m.metal((150, 154, 158), grime=0.1, edges=False)
ROD = m.brushed(m.STEEL, axis="y")
GASKET = m.metal(m.RUBBER, grime=0.05, edges=False, settle=0.0)
TARGET_COLOR = (164, 166, 176)

TUBES = [("a", 9.6), ("b", 12.2)]
TUBE_BASE = (2.6, 11.7)
TUBE_HEIGHT = 7.4

JAR_RADIUS = 6.0
JAR = (15.6, 27.0)
CARRIER_HEIGHT = 25.0
WAFER_RADIUS = 1.7
WAFER_ORBIT = 2.9

VACUUM_GAUGE = [
    " kkkkk ",
    "kbwbwbk",
    "kwwwwwk",
    "kbwwrbk",
    "kwwrwwk",
    "kwwkwwk",
    " kkkkk ",
]

SWITCHES = [
    "kkkkkkk",
    "kgkrkyk",
    "kkkkkkk",
    "ksksksk",
    "ksksksk",
    "kkkkkkk",
]

LEGEND = {
    "k": (28, 30, 34), "w": (232, 228, 212), "b": (64, 64, 68), "r": (190, 46, 36),
    "g": (74, 156, 84), "y": (214, 168, 52), "s": (170, 174, 178),
}


def disc(radius, color, rim, brightness=0.88):
    return m.radial(CENTER, "y", [(radius * 0.8, brightness), (radius, 1.02)], color, rim=rim)


def bell_glass(surface):
    """Almost clear, with two long reflections that stay on the same side of the jar."""
    colors = np.zeros((surface.height, surface.width, 4))
    colors[...] = (206, 224, 226, 44)
    x, z = surface.position[..., 0] - 8, surface.position[..., 2] - 8
    angle = np.degrees(np.arctan2(x, z))

    for center, width, alpha in ((-34, 7, 150), (-20, 3, 96), (146, 7, 130), (62, 3, 70)):
        colors[np.abs(angle - center) < width] = (246, 252, 252, alpha)

    if surface.face in ("up", "down"):
        colors[...] = (214, 230, 232, 60)
    else:
        colors[(surface.row == 0) | (surface.row == surface.height - 1)] = (226, 240, 242, 130)

    return colors


def bell_outline(surface):
    """For the item, where the glass can't be translucent."""
    colors = bell_glass(surface)
    x, z = surface.position[..., 0] - 8, surface.position[..., 2] - 8
    reflection = np.abs(np.degrees(np.arctan2(x, z)) + 34) < 3.5
    rim = (surface.row == 0) | (surface.row == surface.height - 1)
    colors[..., 3] = np.where(reflection | rim, 255, 0)
    return colors


bell_glass.transparent = bell_outline.transparent = True


def body(texture):
    model = Model(texture)
    model.box("plinth", (0.8, 0, 0.8), (15.2, 1.4, 15.2), FRAME)
    model.box("cabinet", (1.4, 1.4, 1.4), (14.6, 12.6, 9.3), CASING)
    panel = m.decal(m.decal(PANEL, VACUUM_GAUGE, LEGEND, ("south",), offset=(2, 2)), SWITCHES, LEGEND, ("south",), offset=(2, 12))
    model.box("panel", (1.4, 1.4, 9.3), (7.6, 12.6, 14.4), m.by_face(CASING, south=panel))
    model.box("cheek", (13.8, 1.4, 9.3), (14.6, 12.6, 14.4), CASING)
    model.box("shelf", (7.6, 1.4, 9.3), (13.8, 2.6, 14.2), parts.BAKELITE)
    model.box("rail", (7.6, 11.6, 13.4), (13.8, 12.6, 14.4), FRAME)

    for name, x in TUBES:
        parts.thyratron(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)
        model.box(f"lead_{name}", (x - 0.2, 10.7, 11.5), (x + 0.2, 12.6, 11.9), COPPER, share="lead")

    parts.power_terminals(model)
    parts.signal_socket(model)

    model.box("deck", (0.8, 12.6, 0.8), (15.2, 14.2, 15.2), DECK)
    model.drum("base", CENTER, 6.8, 14.2, 15.0, disc(6.8, DECK_COLOR, STEEL), axis="y")
    model.drum("gasket", CENTER, 6.4, 15.0, 15.6, disc(6.4, m.RUBBER, GASKET), axis="y")
    model.drum("floor", CENTER, 5.2, 15.6, 15.9, disc(5.2, (112, 116, 120), STEEL), axis="y")

    # The posts that hold the filament:
    for name, x in (("left", 5.0), ("right", 10.2)):
        model.box(f"post_{name}", (x, 16.7, 9.6), (x + 0.8, 19.4, 10.4), COPPER, share="post")
        model.box(f"foot_{name}", (x - 0.4, 15.9, 9.2), (x + 1.2, 16.7, 10.8), parts.PORCELAIN, share="foot")

    # The target for sputtering, on its magnet:
    target = (8, 0, 6.0)
    model.drum("magnet", target, 2.2, 15.9, 17.1, m.radial(target, "y", [(2.2, 0.9)], (74, 78, 86), rim=PANEL), axis="y", sides=8)
    rings = m.radial(target, "y", [(0.7, 1.05), (1.2, 0.74), (1.8, 1.05)], TARGET_COLOR, rim=m.metal(TARGET_COLOR, edges=False))
    model.drum("target", target, 1.8, 17.1, 17.6, rings, axis="y", sides=8)

    # The hoist that lifts the bell jar:
    model.box("mast", (7.2, 14.2, 0.9), (8.8, 30.6, 1.9), ROD)
    model.box("arm", (7.3, 30.6, 0.9), (8.7, 31.6, 8.7), FRAME)
    model.box("clamp", (6.9, 22.0, 1.3), (9.1, 23.0, 2.1), FRAME)
    model.drum("knob", CENTER, 1.2, 29.6, 30.6, disc(1.2, m.BRASS, parts.BRASS), axis="y", sides=8)

    # The argon bottle and its pipe:
    bottle = (13.4, 0, 2.4)
    model.drum("bottle", bottle, 1.2, 14.2, 21.4, m.radial(bottle, "y", [(1.2, 0.9)], (74, 98, 122), rim=m.metal((74, 98, 122), edges=False)), axis="y", sides=8)
    model.drum("bottle_neck", bottle, 0.7, 21.4, 22.4, m.radial(bottle, "y", [(0.7, 0.9)], m.BRASS, rim=parts.BRASS), axis="y", sides=8)
    model.box("gas_pipe", (11.4, 21.6, 2.1), (12.7, 22.2, 2.7), COPPER)
    model.box("gas_pipe_down", (10.8, 14.2, 2.1), (11.4, 22.2, 2.7), COPPER)

    # The vacuum valve on the other side:
    valve = (2.6, 0, 2.6)
    model.drum("valve", valve, 1.3, 14.2, 17.0, m.radial(valve, "y", [(1.3, 0.9)], m.IRON, rim=STEEL), axis="y", sides=8)
    model.drum("valve_wheel", valve, 1.6, 17.0, 17.6, m.radial(valve, "y", [(0.5, 1.2), (1.0, 0.5), (1.6, 1.0)], m.RED), axis="y", sides=8)
    return model


def carrier(texture):
    """Turns around the middle of the block."""
    model = Model(texture)
    model.drum("hub", CENTER, 1.0, CARRIER_HEIGHT - 0.6, CARRIER_HEIGHT + 1.6, disc(1.0, m.BRASS, parts.BRASS), axis="y", sides=8)
    model.box("spindle", (7.6, CARRIER_HEIGHT + 1.6, 7.6), (8.4, 29.6, 8.4), ROD)
    rim = m.radial(CENTER, "y", [(4.7, 0.8), (5.4, 1.08)], (150, 154, 160), rim=STEEL)
    model.ring("rim", CENTER, 4.7, 5.4, CARRIER_HEIGHT - 0.5, CARRIER_HEIGHT + 0.1, rim, axis="y")

    # The spokes run between the wafers:
    for index, angle in enumerate((45.0, -45.0)):
        model.box(
            f"spoke_{index}", (3.2, CARRIER_HEIGHT - 0.35, 7.7), (12.8, CARRIER_HEIGHT, 8.3), STEEL,
            rotate=("y", angle, (8, 8, 8)), share="spoke"
        )

    return model


def wafers(texture):
    """White, because the game colors them. They lie between the spokes of the carrier."""
    model = Model(texture)

    for index, (x, z) in enumerate(((1, 0), (0, 1), (-1, 0), (0, -1))):
        center = (8 + x * WAFER_ORBIT, 0, 8 + z * WAFER_ORBIT)
        face = m.radial(center, "y", [(0.9, 1.0), (WAFER_RADIUS, 0.84)], (255, 255, 255), grime=0.0)
        model.drum(f"wafer_{index}", center, WAFER_RADIUS, CARRIER_HEIGHT - 0.45, CARRIER_HEIGHT - 0.05, face, axis="y", sides=8)

    return model


def filament(texture):
    """A tungsten wire that zigzags between the posts. White, because the game colors it."""
    model = Model(texture)
    model.box("wire_left", (5.8, 18.7, 9.85), (6.6, 19.0, 10.15), parts.white, share="wire_end")
    model.box("wire_right", (9.4, 18.7, 9.85), (10.2, 19.0, 10.15), parts.white, share="wire_end")

    for index in range(4):
        x = 6.6 + index * 0.7
        model.box(f"turn_{index}", (x, 17.7, 9.7), (x + 0.35, 19.0, 10.3), parts.white, share="turn")

        if index < 3:
            model.box(f"link_{index}", (x + 0.35, 17.7, 9.85), (x + 0.7, 18.0, 10.15), parts.white, share="link")

    return model


def plasma(texture):
    """The glowing gas above the target. White, because the game colors it."""
    model = Model(texture)
    target = (8, 0, 6.0)
    model.ring("racetrack", target, 1.0, 1.7, 17.6, 18.3, parts.white, axis="y")
    model.drum("column", target, 0.8, 17.6, 20.4, parts.white, axis="y", sides=8)
    return model


def jar(texture, name="jar", material=bell_glass):
    model = Model(texture)
    low, high = JAR
    model.drum(name, CENTER, JAR_RADIUS, low, high, material, axis="y", omit=("up", "down"))
    model.drum(f"{name}_shoulder", CENTER, 5.2, high, high + 1.4, material, axis="y", omit=("up", "down"))
    model.drum(f"{name}_crown", CENTER, 3.6, high + 1.4, high + 2.6, material, axis="y", omit=("down",))
    return model


def tube_glass(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glass(model, f"tube_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def tube_glow(texture):
    model = Model(texture)

    for name, x in TUBES:
        parts.thyratron_glow(model, f"glow_{name}", x, *TUBE_BASE, height=TUBE_HEIGHT)

    return model


def main():
    texture = Texture("block/coating_chamber/coating_chamber", size=256)
    models = {
        "body": body(texture), "carrier": carrier(texture), "wafers": wafers(texture), "filament": filament(texture),
        "plasma": plasma(texture), "jar": jar(texture), "tube_glass": tube_glass(texture), "tube_glow": tube_glow(texture),
    }
    outline = jar(texture, "jar_outline", bell_outline)
    texture.reserve(*models.values(), outline)

    for name, model in models.items():
        print(model.save(f"coating_chamber/{name}"))

    inventory = Model(texture)
    inventory.extend(models["body"], models["carrier"], outline, scale=0.5, offset=(4, 0, 4))
    print(inventory.save("coating_chamber/inventory"))
    print(texture.save())
    item_model("coating_chamber", "coating_chamber/inventory")


if __name__ == "__main__":
    main()
