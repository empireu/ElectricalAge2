"""Models of the industrial battery. An open steel rack with two tiers of twelve cells in translucent cases.

The positive end is the north side and the negative end is the south side.
The copper bars at both ends reach the edge of the block, so they join up with the ones of the next rack.

python agent-tools/modelstudio/industrial_battery.py
"""

import numpy as np

import materials as m
from studio import Model, Texture, item_model

FRAME = m.painted((70, 84, 92), chips=0.07, grime=0.16)
SHELF = m.metal(m.DARK_IRON, grime=0.2)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BRIGHT_COPPER = m.metal((206, 120, 74), grime=0.12, settle=0.0)
LEAD = m.metal((112, 114, 120), grime=0.14, edges=False, settle=0.0)
CERAMIC = m.metal((206, 198, 182), grime=0.1, edges=False, settle=0.0)
PLUS = m.metal((168, 42, 34), grime=0.08, edges=False, settle=0.0)
MINUS = m.metal((48, 82, 128), grime=0.08, edges=False, settle=0.0)
CAP = m.metal((214, 164, 38), grime=0.08, edges=False, settle=0.0)
LID = m.metal((52, 54, 58), grime=0.1)

COLUMNS = [(1.55, 5.65), (5.95, 10.05), (10.35, 14.45)]
ROWS = [(0.9, 4.25), (4.55, 7.9), (8.1, 11.45), (11.75, 15.1)]
TIERS = [2.3, 8.7]
CASE_HEIGHT = 4.5
ACID_HEIGHT = 3.7


def plates(surface):
    """The edges of the plates, brown for the positive ones and gray for the negative ones."""
    if surface.face in ("up", "down"):
        return m.tint((74, 72, 74), 1.0 + m.grain(surface, 0.06))

    colors = np.zeros((surface.height, surface.width, 3))
    palette = [(98, 62, 46), (40, 40, 44), (128, 130, 136), (40, 40, 44)]

    for index, color in enumerate(palette):
        colors[surface.column % len(palette) == index] = color

    shade = 1.0 + 0.1 * m.smooth_noise(surface, 5) + m.grain(surface, 0.05)
    shade -= 0.22 * (surface.row / max(1, surface.height - 1)) ** 2
    colors *= m.steps(shade)[..., None]
    colors[0] = np.array((150, 152, 156)) * shade[0][:, None]
    return colors


def case(surface):
    """Milky plastic. The acid makes it darker up to its level, and a scale marks the lowest and highest level."""
    colors = np.zeros((surface.height, surface.width, 4))
    colors[..., :3] = (206, 220, 222)
    colors[..., 3] = 70

    if surface.face in ("up", "down"):
        return colors

    acid = surface.position[..., 1] - surface.low[1] < ACID_HEIGHT
    colors[acid, :3] = (112, 172, 186)
    colors[acid, 3] = 112
    first_acid = acid & ~np.roll(acid, 1, axis=0)
    colors[first_acid, :3] = (226, 238, 238)
    colors[first_acid, 3] = 190
    colors[:, 0] = colors[:, -1] = (226, 236, 236, 150)
    colors[0] = colors[-1] = (220, 230, 230, 165)

    if surface.width >= 8:
        glint = (surface.column == 2) & (surface.row > 1) & (surface.row < surface.height - 3)
        colors[glint, :3] = (244, 250, 250)
        colors[glint, 3] = 120

        for level in (surface.height // 3, 2 * surface.height // 3):
            colors[level, -4:-1] = (60, 72, 78, 210)

    return colors


case.transparent = True


def plus_side(row, column):
    """The cells of a tier are in series along a winding path, so the side of the positive pole alternates."""
    return 1 if (row % 2 == 0) == (column < 2) else -1


def middle(span):
    return (span[0] + span[1]) / 2


def cells():
    for tier, bottom in enumerate(TIERS):
        for column, (left, right) in enumerate(COLUMNS):
            for row, (back, front) in enumerate(ROWS):
                yield f"{tier}_{column}_{row}", tier, column, row, left, right, back, front, bottom


def rack(texture):
    model = Model(texture)

    for name, x, z in (("a", 0, 0), ("b", 14.9, 0), ("c", 0, 14.9), ("d", 14.9, 14.9)):
        model.box(f"foot_{name}", (x, 0, z), (x + 1.1, 0.5, z + 1.1), SHELF, share="foot")
        model.box(f"post_{name}", (x + 0.1, 0.5, z + 0.1), (x + 1.0, 15.0, z + 1.0), FRAME, share="post_frame")

    for tier, bottom in enumerate(TIERS):
        low, high = bottom - 0.9, bottom - 0.15

        for name, x in (("left", 0.2), ("right", 15.1)):
            model.box(f"rail_{name}_{tier}", (x, low, 1.0), (x + 0.7, high, 15.0), FRAME, share="rail")
            model.box(
                f"guard_{name}_{tier}", (x + 0.15, bottom + 1.5, 1.0), (x + 0.55, bottom + 1.9, 15.0), FRAME, share="guard"
            )

        for name, z in (("back", 0.25), ("front", 15.05)):
            model.box(f"beam_{name}_{tier}", (1.0, low, z), (15.0, high, z + 0.7), FRAME, share="beam")

        model.box(f"shelf_{tier}", (0.9, bottom - 0.35, 0.95), (15.1, bottom, 15.05), SHELF, share="shelf")

    for name, z in (("back", 0.25), ("front", 15.05)):
        model.box(f"top_beam_{name}", (1.0, 14.3, z), (15.0, 15.0, z + 0.7), FRAME, share="beam")

    for name, x in (("left", 0.2), ("right", 15.1)):
        model.box(f"top_rail_{name}", (x, 14.3, 1.0), (x + 0.7, 15.0, 15.0), FRAME, share="rail")

    for name, tier, column, row, left, right, back, front, bottom in cells():
        middle_x, middle_z = (left + right) / 2, (back + front) / 2
        top = bottom + CASE_HEIGHT
        model.box(f"plates_{name}", (left + 0.35, bottom + 0.2, back + 0.35), (right - 0.35, bottom + 3.5, front - 0.35), plates, share="plates")
        model.box(f"lid_{name}", (left - 0.05, top, back - 0.05), (right + 0.05, top + 0.3, front + 0.05), LID, share="lid")
        model.box(f"cap_{name}", (middle_x - 0.45, top + 0.3, middle_z - 0.45), (middle_x + 0.45, top + 0.75, middle_z + 0.45), CAP, share="cap")

        side = 1.3 * plus_side(row, column)

        for pole, x, material in (("plus", middle_x + side, PLUS), ("minus", middle_x - side, MINUS)):
            model.box(f"{pole}_ring_{name}", (x - 0.42, top + 0.3, middle_z - 0.42), (x + 0.42, top + 0.42, middle_z + 0.42), material, share=f"{pole}_ring")
            model.box(f"{pole}_post_{name}", (x - 0.26, top + 0.42, middle_z - 0.26), (x + 0.26, top + 0.74, middle_z + 0.26), LEAD, share="pole_post")

    for tier, bottom in enumerate(TIERS):
        low, high = bottom + CASE_HEIGHT + 0.6, bottom + CASE_HEIGHT + 0.88

        for column, span in enumerate(COLUMNS):
            for row in range(len(ROWS) - 1):
                x = middle(span) + 1.3 * plus_side(row, column) * (1 if column == 1 else -1)
                start, end = middle(ROWS[row]) - 0.3, middle(ROWS[row + 1]) + 0.3
                model.box(f"link_{tier}_{column}_{row}", (x - 0.3, low, start), (x + 0.3, high, end), COPPER, share="link")

        # From the first column to the second one, and over the caps from the second one to the third one:
        z = middle(ROWS[3])
        start, end = middle(COLUMNS[0]) + 1.0, middle(COLUMNS[1]) - 1.0
        model.box(f"cross_first_{tier}", (start, low, z - 0.3), (end, high, z + 0.3), COPPER, share="cross")
        z = middle(ROWS[0])
        start, end = middle(COLUMNS[1]) - 1.6, middle(COLUMNS[2]) - 1.0

        model.box(f"cross_second_{tier}", (start, high, z - 0.3), (end, high + 0.2, z + 0.3), COPPER, share="cross_long")

        for name, x in (("start", start), ("end", end - 0.6)):
            model.box(f"cross_leg_{name}_{tier}", (x, low, z - 0.29), (x + 0.6, high, z + 0.29), COPPER, share="cross_leg")

    # From the first and the last cell of the upper tier to the bus bars:
    low, high = TIERS[1] + CASE_HEIGHT + 0.6, TIERS[1] + CASE_HEIGHT + 0.88
    x = middle(COLUMNS[0]) + 1.3
    model.box("first_link", (x - 0.3, low, 1.6), (x + 0.3, high, middle(ROWS[0]) + 0.3), COPPER, share="end_link")
    model.box("first_bar", (x - 0.3, low, 1.0), (8.6, high, 1.6), COPPER, share="end_bar")
    model.box("first_end", (7.4, low, 0.22), (8.6, high, 1.0), COPPER, share="end_stub")
    x = middle(COLUMNS[2]) - 1.3
    model.box("last_link", (x - 0.3, low, middle(ROWS[3]) - 0.3), (x + 0.3, high, 14.4), COPPER, share="end_link")
    model.box("last_bar", (7.4, low, 14.4), (x + 0.3, high, 15.0), COPPER, share="end_bar")
    model.box("last_end", (7.4, low, 15.0), (8.6, high, 15.78), COPPER, share="end_stub")

    # The bus bars, from the ground up to the terminals for cables:
    for name, low, high, inside, color in (("plus", 0.0, 0.22, 1.0, PLUS), ("minus", 15.78, 16.0, 15.0, MINUS)):
        inner = sorted((inside, low if name == "minus" else high))
        model.box(f"{name}_bar", (7.2, 1.1, low), (8.8, 15.0, high), BRIGHT_COPPER, share="bar")

        for level in (1.55, 7.95, 14.4):
            model.box(f"{name}_clamp_{level}", (6.8, level, inner[0]), (9.2, level + 0.55, inner[1]), color, share=f"{name}_clamp")

        near, far = (0.0, 2.6) if name == "plus" else (13.4, 16.0)
        model.box(f"{name}_foot", (7.0, 0.02, near), (9.0, 1.1, far), COPPER, share="bus_foot")
        center = 1.5 if name == "plus" else 14.5
        inner_end = sorted((low, 2.1)) if name == "plus" else sorted((13.9, high))
        model.box(f"{name}_strap", (7.4, 15.0, inner_end[0]), (8.6, 15.3, inner_end[1]), BRIGHT_COPPER, share="strap")
        model.box(f"{name}_insulator", (7.2, 14.1, center - 0.55), (8.8, 15.0, center + 0.55), CERAMIC, share="insulator")
        model.box(f"{name}_washer", (7.45, 15.3, center - 0.55), (8.55, 15.5, center + 0.55), color, share=f"{name}_washer")
        model.box(f"{name}_stud", (7.7, 15.5, center - 0.3), (8.3, 16.0, center + 0.3), LEAD, share="stud")

    return model


def cases(texture):
    model = Model(texture)

    for name, _, _, _, left, right, back, front, bottom in cells():
        model.box(f"case_{name}", (left, bottom + 0.02, back), (right, bottom + CASE_HEIGHT, front), case, omit=("up", "down"), share="case")

    return model


def main():
    texture = Texture("block/industrial_battery/industrial_battery", size=256, density=3)
    parts = {"rack": rack(texture), "cases": cases(texture)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"industrial_battery/{name}"))

    print(Model(texture).extend(*parts.values()).save("industrial_battery/inventory"))
    print(texture.save())
    item_model("industrial_battery", "industrial_battery/inventory")


if __name__ == "__main__":
    main()
