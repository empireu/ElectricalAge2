"""Models of the two battery controllers. Both have the same front panel, terminals and signal sockets.

The primitive one is an open chassis with a transformer and vacuum tubes.
The other one is a closed cabinet with heat sinks and transistor modules behind a window.
The bar, the lamps and the glow light up in the game, so their shading is painted.

python agent-tools/modelstudio/battery_controller.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

FRAME = m.metal(m.DARK_IRON, grime=0.18)
PLATE = m.metal(m.IRON, grime=0.18, rivets=9)
DARK = m.metal((24, 26, 28), grime=0.05, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BRASS = m.metal(m.BRASS, grime=0.1, settle=0.0)
CERAMIC = m.metal((210, 202, 186), grime=0.1, edges=False, settle=0.0)
LAMINATE = m.fins(m.IRON, 2, horizontal=False, gap=0.7)
WINDING = m.fins(m.COPPER, 3, gap=0.5)
PAPER = m.metal((196, 176, 128), grime=0.08, edges=False, settle=0.0)
BAKELITE = m.metal((74, 44, 30), grime=0.14)
CABINET = m.painted((92, 108, 104), chips=0.05, grime=0.12)
PANEL_GREEN = m.painted((62, 82, 74), chips=0.05, grime=0.1)
PANEL_IVORY = m.painted((178, 170, 148), chips=0.05, grime=0.12)
ALUMINIUM = m.fins((150, 154, 158), 2, horizontal=False, gap=0.5)
ALUMINIUM_TOP = m.metal((140, 144, 148), grime=0.1)

TERMINALS = [(2.1, m.BLUE), (5.1, m.RED), (9.1, m.BLUE), (12.1, m.RED)]
LAMPS = {"charging_lamp": (4.0, (92, 214, 96)), "discharging_lamp": (7.4, (250, 178, 56)), "fault_lamp": (10.8, (236, 62, 44))}

# An arrow into the battery, an arrow out of it, and an exclamation mark, above the lamps:
MARKS = [
    "..k.........k.........k..",
    "..k........kkk........k..",
    "kkkkk.....kkkkk.......k..",
    ".kkk........k............",
    "..k.........k.........k..",
]


def glowing(color, bright):
    """A bright core between darker edges."""

    def paint(surface):
        distance = surface.edge_distance()
        colors = m.tint(color, m.steps(np.where(distance == 0, 0.74, 1.0) + m.grain(surface, 0.05), 0.08))
        colors[distance >= 2] = bright
        return colors

    return paint


def charge_segments(surface):
    """Ten green segments with dark gaps."""
    colors = m.tint((96, 208, 92), 1.0 + m.grain(surface, 0.04))
    colors[surface.column % 3 == 2] = (30, 74, 34)
    colors[0] = colors[0] * 1.15
    return colors


def filament(surface):
    colors = m.tint((244, 128, 34), 0.95 + m.grain(surface, 0.08))
    colors[surface.edge_distance() >= 1] = (255, 214, 120)
    return colors


def dial(center_x, center_y):
    """An instrument with a white face and a needle."""

    def paint(surface):
        dx = surface.position[..., 0] - center_x
        dy = surface.position[..., 1] - center_y
        distance = np.hypot(dx, dy)
        colors = m.tint((232, 228, 214), 1.0 + m.grain(surface, 0.03))
        colors[distance > 1.25] = (52, 52, 54)
        ticks = (distance > 0.9) & (distance < 1.25) & (dy > 0.1) & (surface.column % 2 == 0)
        colors[ticks] = (90, 88, 82)
        needle = (np.abs(dx - dy * 0.55) < 0.2) & (dy > -0.2) & (distance < 1.05)
        colors[needle] = (168, 36, 28)
        return colors

    return paint


def front(model, material, name):
    model.box(name, (2.4, 2.8, 13.9), (13.6, 9.8, 15.2), m.decal(material, MARKS, {"k": (30, 32, 34)}, ("south",), (4, 11)))

    for name, low, high in (("top", 9.8, 10.2), ("bottom", 2.4, 2.8)):
        model.box(f"panel_{name}", (2.2, low, 13.7), (13.8, high, 15.4), FRAME, share="panel_edge")

    model.box("bar_bed", (3.0, 7.3, 15.2), (13.0, 8.9, 15.28), DARK)

    for name, (x, color) in LAMPS.items():
        model.box(f"{name}_ring", (x - 0.2, 3.4, 15.2), (x + 1.4, 5.0, 15.4), BRASS, share="lamp_ring")


def connections(model):
    """Cable terminals along the back of the top and the signal sockets at the sides."""
    model.box("terminal_board", (1.4, 12.2, 1.4), (14.6, 13.0, 4.6), BAKELITE)

    for index, (x, color) in enumerate(TERMINALS):
        center = x + 0.9
        rings = m.radial((center, 0, 3), "y", [(0.4, 0.7), (0.9, 1.05)], (210, 202, 186), rim=CERAMIC)
        model.drum(f"insulator_{index}", (center, 0, 3), 0.9, 13.0, 14.6, rings, axis="y", sides=8)
        model.box(f"collar_{index}", (center - 0.7, 14.6, 2.3), (center + 0.7, 15.0, 3.7), m.metal(color, settle=0.0), share=f"collar_{index % 2}")
        model.box(f"stud_{index}", (center - 0.35, 15.0, 2.65), (center + 0.35, 16.0, 3.35), COPPER, share="stud")

    # A bar over the terminals of the bus and a battery sign over the other two:
    model.box("bus_sign", (3.0, 13.0, 4.0), (6.9, 13.3, 4.5), m.metal((214, 206, 190), settle=0.0))
    model.box("battery_sign", (10.0, 13.0, 4.0), (13.9, 13.3, 4.5), m.metal((92, 168, 84), settle=0.0))

    for name, low, high in (("input", 0.0, 1.2), ("output", 14.8, 16.0)):
        model.box(f"signal_{name}", (low, 0.02, 7.0), (high, 1.4, 9.0), m.metal(m.ORANGE, edges=False, settle=0.0), share="signal")


def primitive_body(texture):
    model = Model(texture)
    model.box("base", (0.5, 0, 0.5), (15.5, 1.5, 15.5), FRAME)
    model.box("deck", (1.2, 1.5, 1.2), (14.8, 2.4, 14.8), PLATE)

    for name, x, z in (("a", 1.4, 1.4), ("b", 13.6, 1.4)):
        model.box(f"post_{name}", (x, 2.4, z), (x + 1.0, 12.2, z + 1.0), FRAME, share="post")

    for name, x in (("a", 1.4), ("b", 13.6)):
        model.box(f"brace_{name}", (x, 11.4, 2.4), (x + 1.0, 12.2, 4.6), FRAME, share="brace")

    # The transformer, which stands across the chassis:
    model.box("core_bottom", (2.8, 2.4, 5.4), (13.2, 4.0, 8.6), LAMINATE)
    model.box("core_top", (2.8, 9.4, 5.4), (13.2, 11.0, 8.6), LAMINATE)

    for index, x in enumerate((2.8, 7.1, 11.4)):
        model.box(f"core_leg_{index}", (x, 4.0, 5.6), (x + 1.8, 9.4, 8.4), LAMINATE, share="core_leg")

    for index, x in enumerate((2.3, 6.6, 10.9)):
        model.box(f"spacer_low_{index}", (x, 4.05, 4.5), (x + 2.8, 4.45, 9.5), PAPER, share="spacer")
        model.box(f"winding_{index}", (x + 0.15, 4.45, 4.65), (x + 2.65, 8.95, 9.35), WINDING, share="winding")
        model.box(f"spacer_high_{index}", (x, 8.95, 4.5), (x + 2.8, 9.35, 9.5), PAPER, share="spacer")

    # Leads from the windings to the terminals:
    for index, (x, _) in enumerate(TERMINALS):
        model.box(f"lead_{index}", (x + 0.6, 9.8, 2.7), (x + 1.2, 12.2, 3.3), COPPER, share="lead")
        model.box(f"lead_bend_{index}", (x + 0.6, 9.8, 3.3), (x + 1.2, 10.4, 5.4), COPPER, share="lead_bend")

    # The shelf with the tubes:
    model.box("shelf", (2.0, 10.4, 9.8), (14.0, 11.1, 14.0), BAKELITE)

    for name, x in (("left", 2.2), ("right", 13.0)):
        model.box(f"shelf_leg_{name}", (x, 2.4, 11.6), (x + 0.8, 10.4, 12.4), FRAME, share="shelf_leg")

    for index, x in enumerate((3.8, 6.6, 9.4, 12.2)):
        model.box(f"tube_base_{index}", (x - 0.9, 11.1, 11.0), (x + 0.9, 11.6, 12.8), DARK, share="tube_base")
        model.box(f"tube_plate_{index}", (x - 0.45, 11.6, 11.3), (x + 0.45, 13.6, 11.45), m.metal((104, 106, 110), settle=0.0), share="tube_plate")
        model.box(f"tube_cap_{index}", (x - 0.4, 14.3, 11.5), (x + 0.4, 14.7, 12.3), BRASS, share="tube_cap")

    front(model, PANEL_IVORY, "ivory_panel")

    for name, x in (("left", 5.2), ("right", 10.8)):
        model.box(f"dial_{name}", (x - 1.5, 10.8, 14.0), (x + 1.5, 11.0, 14.2), FRAME, share="dial_foot")

    connections(model)
    return model


def glass(surface):
    colors = np.zeros((surface.height, surface.width, 4))
    colors[...] = (214, 226, 226, 60)
    edge = surface.edge_distance() == 0
    colors[edge] = (232, 240, 240, 130)
    colors[(surface.column == 1) & ~edge] = (250, 252, 252, 150)
    return colors


def glass_outline(surface):
    """For the item, where the glass can't be translucent."""
    colors = glass(surface)
    colors[..., 3] = np.where(colors[..., 3] > 100, 255, 0)
    return colors


glass.transparent = glass_outline.transparent = True


def primitive_glass(texture, material=glass, name="tube"):
    model = Model(texture)

    for index, x in enumerate((3.8, 6.6, 9.4, 12.2)):
        model.box(f"{name}_{index}", (x - 0.8, 11.6, 11.1), (x + 0.8, 14.3, 12.7), material, share=name)

    return model


def primitive_glow(texture):
    model = Model(texture)

    for index, x in enumerate((3.8, 6.6, 9.4, 12.2)):
        model.box(f"filament_{index}", (x - 0.25, 11.8, 11.75), (x + 0.25, 13.4, 12.15), filament, share="filament")

    return model


def body(texture):
    model = Model(texture)
    model.box("base", (0.5, 0, 0.5), (15.5, 1.5, 15.5), FRAME)
    model.box("cabinet", (2.6, 1.5, 1.4), (13.4, 12.2, 13.9), CABINET)
    model.box("roof", (2.2, 11.6, 4.8), (13.8, 12.6, 14.4), FRAME)

    for name, low, high in (("left", 0.8, 2.6), ("right", 13.4, 15.2)):
        model.box(f"sink_plate_{name}", (low + (0.9 if low < 8 else 0.0), 2.2, 2.0), (high - (0.0 if low < 8 else 0.9), 11.2, 13.4), ALUMINIUM_TOP, share="sink_plate")

        for index in range(7):
            z = 2.4 + index * 1.6
            fin_low, fin_high = (low, low + 0.9) if low < 8 else (high - 0.9, high)
            model.box(f"fin_{name}_{index}", (fin_low, 2.4, z), (fin_high, 11.0, z + 0.7), ALUMINIUM_TOP, share="fin")

    # Fan grilles on the roof:
    for index, x in enumerate((5.2, 10.8)):
        rings = m.radial((x, 0, 9.4), "y", [(0.7, 1.2), (2.2, 0.35), (2.6, 1.3)], m.DARK_IRON, spokes=6, spoke_color=m.IRON, spoke_range=(0.7, 2.2))
        model.drum(f"fan_{index}", (x, 0, 9.4), 2.6, 12.6, 13.2, rings, axis="y", sides=16)

    front(model, PANEL_GREEN, "green_panel")

    # A window over the transistor modules:
    model.box("window_bed", (3.4, 10.5, 13.9), (12.6, 11.4, 14.0), DARK)
    model.box("bus_bar_top", (3.6, 12.6, 5.0), (12.4, 12.95, 5.8), COPPER)

    for index, (x, _) in enumerate(TERMINALS):
        model.box(f"lead_{index}", (x + 0.5, 12.3, 4.6), (x + 1.3, 12.9, 5.4), COPPER, share="short_lead")

    connections(model)
    return model


def glow(texture):
    model = Model(texture)

    for index in range(6):
        x = 3.8 + index * 1.5
        model.box(f"module_{index}", (x, 10.7, 14.0), (x + 0.9, 11.2, 14.1), glowing((210, 150, 60), (255, 220, 140)), share="module")

    return model


def bar(texture):
    model = Model(texture)
    model.box("bar", (3.3, 7.6, 15.28), (12.7, 8.6, 15.36), charge_segments)
    return model


def lamp(name):
    x, color = LAMPS[name]

    def build(texture):
        model = Model(texture)
        model.box(name, (x, 3.6, 15.4), (x + 1.2, 4.8, 15.62), glowing(color, tuple(min(255, value + 60) for value in color)))
        return model

    return build


def main():
    texture = Texture("block/battery_controller/battery_controller", size=256, density=3)
    parts = {"bar": bar(texture)}
    parts.update({name: lamp(name)(texture) for name in LAMPS})
    bodies = {
        "primitive_body": primitive_body(texture), "primitive_glass": primitive_glass(texture),
        "primitive_glow": primitive_glow(texture), "body": body(texture), "glow": glow(texture),
    }
    outline = primitive_glass(texture, glass_outline, "tube_outline")
    texture.reserve(*parts.values(), *bodies.values(), outline)

    for name, model in {**parts, **bodies}.items():
        print(model.save(f"battery_controller/{name}"))

    primitive = (bodies["primitive_body"], bodies["primitive_glow"], outline, *parts.values())
    print(Model(texture).extend(*primitive).save("battery_controller/primitive_inventory"))
    print(Model(texture).extend(bodies["body"], bodies["glow"], *parts.values()).save("battery_controller/inventory"))
    print(texture.save())
    item_model("primitive_battery_controller", "battery_controller/primitive_inventory")
    item_model("battery_controller", "battery_controller/inventory")


if __name__ == "__main__":
    main()
