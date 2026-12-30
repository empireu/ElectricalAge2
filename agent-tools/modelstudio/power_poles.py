"""Models of the poles that carry more than one grid cable.

The double pole is 6 blocks tall and has 2 channels, the lattice tower is 12 blocks tall and has 4.
Every channel has a colored plate at eye height, which is where the player clicks, and an insulator of the same color.

python agent-tools/modelstudio/power_poles.py
"""

import json

import materials as m
from studio import DISPLAY, Model, Texture, item_model
from render import ASSETS

DOUBLE_POLE_SCALE = 3.0
TOWER_SCALE = 6.0

CENTER = 8.0
RED = (178, 44, 38)
BLUE = (46, 84, 168)
YELLOW = (214, 170, 48)
GREEN = (62, 138, 74)

CONCRETE = m.metal((128, 126, 122), grime=0.1, rough=0.07, edges=True)
FRAME = m.metal(m.DARK_IRON, grime=0.12)
STEEL = m.metal((112, 116, 122), grime=0.1, rivets=0)
LATTICE = m.metal((134, 138, 142), grime=0.12, edges=False)
BRACE = m.metal((116, 120, 126), grime=0.12, edges=False)
COPPER = m.metal(m.COPPER, grime=0.08)


def plate(model, name, low, high, color):
    model.box(name, low, high, m.painted(color, chips=0.012))


def upright_insulator(model, name, x, base, color):
    """Stands on the arm. The cable attaches 7.5 above the base."""
    glaze = m.metal(color, grime=0.05, settle=0.04)
    model.drum(f"{name}_pin", (x, 0, CENTER), 1.1, base, base + 5.4, FRAME, axis="y", sides=8)

    for index, radius in enumerate((2.9, 2.3, 2.9)):
        start = base + 0.6 + index * 1.6
        model.drum(f"{name}_disc_{index}", (x, 0, CENTER), radius, start, start + 1.2, glaze, axis="y", sides=8)

    model.box(f"{name}_clamp", (x - 1.7, base + 5.4, CENTER - 2.2), (x + 1.7, base + 9.2, CENTER + 2.2), FRAME, share="clamp")
    model.box(f"{name}_jaw", (x - 1.0, base + 6.6, CENTER - 2.9), (x + 1.0, base + 8.4, CENTER + 2.9), COPPER, share="jaw")


def hanging_insulator(model, name, x, top, color):
    """Hangs from the arm. The cable attaches 16 below the top."""
    glaze = m.metal(color, grime=0.05, settle=0.04)
    model.drum(f"{name}_rod", (x, 0, CENTER), 0.9, top - 14.4, top, FRAME, axis="y", sides=8)

    for index, radius in enumerate((3.4, 3.4, 3.4, 3.4)):
        start = top - 4.4 - index * 2.7
        model.drum(f"{name}_disc_{index}", (x, 0, CENTER), radius, start, start + 1.5, glaze, axis="y", sides=8)

    model.box(f"{name}_clamp", (x - 1.8, top - 17.6, CENTER - 2.8), (x + 1.8, top - 14.4, CENTER + 2.8), FRAME, share="clamp")
    model.box(f"{name}_jaw", (x - 1.1, top - 17.0, CENTER - 3.8), (x + 1.1, top - 15.0, CENTER + 3.8), COPPER, share="jaw")


def double_pole(texture):
    model = Model(texture)
    x = z = CENTER

    model.box("plinth", (1, 0, 1), (15, 4, 15), CONCRETE)
    model.box("footing", (3, 4, 3), (13, 7, 13), CONCRETE)
    model.box("flange", (4, 7, 4), (12, 8.2, 12), FRAME)

    for column in (4.6, 10.2):
        for row in (4.6, 10.2):
            model.box(f"bolt_{column}_{row}", (column, 8.2, row), (column + 1.2, 9.2, row + 1.2), FRAME, share="bolt")

    model.box("post", (x - 2.4, 8.2, z - 2.4), (x + 2.4, 90, z + 2.4), STEEL, omit=("up", "down"), share="post")
    model.box("post_cap", (x - 3, 90, z - 3), (x + 3, 91.6, z + 3), FRAME)

    for height in (46.0, 66.0):
        model.box(f"band_{height}", (x - 2.8, height, z - 2.8), (x + 2.8, height + 1.4, z + 2.8), FRAME, share="band")

    model.box("board", (x - 7, 19, z - 3.2), (x + 7, 31, z + 3.2), FRAME)
    plate(model, "plate_red", (x - 6.3, 19.8, z - 3.7), (x - 0.4, 30.2, z + 3.7), RED)
    plate(model, "plate_blue", (x + 0.4, 19.8, z - 3.7), (x + 6.3, 30.2, z + 3.7), BLUE)

    model.box("arm", (x - 19, 80, z - 1.8), (x + 19, 84, z + 1.8), STEEL)
    model.box("arm_clamp", (x - 3.4, 79.2, z - 3.1), (x + 3.4, 84.8, z + 3.1), FRAME)

    for side in (-1, 1):
        foot = (x + side * 2.0, 68.0, z)
        model.box(
            f"strut_{side}", (foot[0] - 0.8, foot[1], z - 0.9), (foot[0] + 0.8, foot[1] + 17.4, z + 0.9), BRACE,
            rotate=("z", -45.0 * side, foot), share="strut"
        )

    upright_insulator(model, "red", x - 16, 84.0, RED)
    upright_insulator(model, "blue", x + 16, 84.0, BLUE)
    return model


def lattice_section(model, name, half, bottom, top, cells, crossed):
    """Four legs with braces at 45 degrees between them. A cell is as tall as the legs are apart."""
    leg = 1.1
    inner = half - leg
    pitch = (top - bottom) / cells
    pieces = 1 + int((top - bottom) // 60)
    length = (top - bottom) / pieces

    for x in (-1, 1):
        for z in (-1, 1):
            center = (CENTER + x * inner, CENTER + z * inner)

            for piece in range(pieces):
                start = bottom + piece * length
                model.box(
                    f"{name}_leg_{x}_{z}_{piece}", (center[0] - leg, start, center[1] - leg), (center[0] + leg, start + length, center[1] + leg),
                    LATTICE, omit=("up", "down"), share=f"{name}_leg"
                )

    for cell in range(cells):
        low = bottom + cell * pitch
        middle = low + pitch / 2
        reach = pitch / 2 * 1.38

        for side in (-1, 1):
            for order, angle in enumerate((45.0, -45.0) if crossed else ((45.0, -45.0)[(cell + (side > 0)) % 2],)):
                depth = CENTER + side * (half - 0.9 + 0.35 * order)
                model.box(
                    f"{name}_brace_x_{side}_{cell}_{order}",
                    (CENTER - 0.7, middle - reach, depth - 0.3), (CENTER + 0.7, middle + reach, depth + 0.3), BRACE,
                    rotate=("z", angle, (CENTER, middle, depth)), omit=("up", "down"), share=f"{name}_brace_x"
                )
                model.box(
                    f"{name}_brace_z_{side}_{cell}_{order}",
                    (depth - 0.3, middle - reach, CENTER - 0.7), (depth + 0.3, middle + reach, CENTER + 0.7), BRACE,
                    rotate=("x", angle, (depth, middle, CENTER)), omit=("up", "down"), share=f"{name}_brace_z"
                )

        if cell % 2 == 0 and cell > 0:
            for side in (-1, 1):
                edge = CENTER + side * (half - 0.7)
                model.box(
                    f"{name}_ring_x_{side}_{cell}", (CENTER - half + 2.2, low - 0.7, edge - 0.5), (CENTER + half - 2.2, low + 0.7, edge + 0.5),
                    BRACE, omit=("east", "west"), share=f"{name}_ring_x"
                )
                model.box(
                    f"{name}_ring_z_{side}_{cell}", (edge - 0.5, low - 0.7, CENTER - half + 2.2), (edge + 0.5, low + 0.7, CENTER + half - 2.2),
                    BRACE, omit=("north", "south"), share=f"{name}_ring_z"
                )


def buttresses(model, half):
    """Struts that lean against the mast from all four sides, on concrete feet."""
    spread = 14.6
    length = spread / 0.38268
    inner = half - 1.1

    for side in (-1, 1):
        foot = CENTER + side * (half - 1.1 + spread)

        for other in (-1, 1):
            line = CENTER + other * inner
            model.box(
                f"strut_x_{side}_{other}", (foot - 1.0, 2.0, line - 0.9), (foot + 1.0, 2.0 + length, line + 0.9), LATTICE,
                rotate=("z", 22.5 * side, (foot, 2.0, line)), share="strut_x"
            )
            model.box(
                f"strut_z_{side}_{other}", (line - 0.9, 2.0, foot - 1.0), (line + 0.9, 2.0 + length, foot + 1.0), LATTICE,
                rotate=("x", -22.5 * side, (line, 2.0, foot)), share="strut_z"
            )

        for level, height in enumerate((10.0, 33.0)):
            lean = foot - side * (height - 2.0) * 0.41421
            model.box(
                f"tie_x_{side}_{level}", (lean - 0.6, height - 0.6, CENTER - inner), (lean + 0.6, height + 0.6, CENTER + inner), BRACE,
                share="tie_x"
            )
            model.box(
                f"tie_z_{side}_{level}", (CENTER - inner, height - 0.6, lean - 0.6), (CENTER + inner, height + 0.6, lean + 0.6), BRACE,
                share="tie_z"
            )

        model.box(f"foot_x_{side}", (foot - 3.4, 0, CENTER - 8), (foot + 3.4, 3.4, CENTER + 8), CONCRETE, share="foot_x")
        model.box(f"foot_z_{side}", (CENTER - 8, 0, foot - 3.4), (CENTER + 8, 3.4, foot + 3.4), CONCRETE, share="foot_z")


def arm(model, name, half, base, reach, colors):
    """A pair of brackets. The insulators hang 2 before the ends."""
    for side, color in zip((-1, 1), colors):
        root, tip = CENTER + side * half, CENTER + side * reach
        run = reach - half
        slope = run / 0.92388

        for other in (-1, 1):
            line = CENTER + other * 2.6
            model.box(
                f"{name}_chord_{side}_{other}", (min(root, tip), base, line - 0.9), (max(root, tip), base + 1.8, line + 0.9), LATTICE,
                share=f"{name}_chord"
            )
            low, high = sorted((tip, tip - side * slope))
            model.box(
                f"{name}_stay_{side}_{other}", (low, base + 1.4, line - 0.8), (high, base + 2.8, line + 0.8), LATTICE,
                rotate=("z", -22.5 * side, (tip, base + 1.4, line)), share=f"{name}_stay"
            )

            for step in range(1, int(run // 11) + 1):
                place = tip - side * step * 11
                model.box(
                    f"{name}_post_{side}_{other}_{step}", (place - 0.6, base + 1.8, line - 0.5), (place + 0.6, base + 1.8 + step * 11 * 0.41421, line + 0.5),
                    BRACE, omit=("up", "down"), share=f"{name}_post"
                )

        for step in range(int(run // 11) + 1):
            place = tip - side * (1.2 + step * 11)
            model.box(
                f"{name}_rung_{side}_{step}", (place - 0.9, base + 0.3, CENTER - 1.7), (place + 0.9, base + 1.5, CENTER + 1.7), BRACE,
                omit=("north", "south"), share=f"{name}_rung"
            )

        x = CENTER + side * (reach - 2)
        model.box(f"{name}_hanger_{side}", (x - 1.6, base - 1.0, CENTER - 3.8), (x + 1.6, base + 0.2, CENTER + 3.8), FRAME, share="hanger")
        hanging_insulator(model, f"{name}_{side}", x, base - 1.0, color)


def tower(texture):
    model = Model(texture)
    lower, upper = 7.0, 5.4

    model.box("slab", (0, 0, 0), (16, 4, 16), CONCRETE)
    lattice_section(model, "lower", lower, 4.0, 131.4, 10, crossed=True)
    model.box("collar", (CENTER - lower, 131.4, CENTER - lower), (CENTER + lower, 133.4, CENTER + lower), FRAME)
    lattice_section(model, "upper", upper, 133.4, 184.0, 6, crossed=False)
    model.box("crown", (CENTER - upper, 184.0, CENTER - upper), (CENTER + upper, 185.6, CENTER + upper), FRAME)
    model.box("spike", (CENTER - 0.8, 185.6, CENTER - 0.8), (CENTER + 0.8, 192, CENTER + 0.8), COPPER)
    buttresses(model, lower)

    for name, near, far in (("front", -9.4, -8.2), ("back", 24.2, 25.4)):
        model.box(f"board_{name}", (1.0, 18.0, near), (15.0, 32.0, far), FRAME, share="board")

        for x in (1.6, 12.8):
            model.box(f"bracket_{name}_{x}", (x, 29.4, min(far, 18)), (x + 1.6, 31.0, max(near, -2)), BRACE, share="bracket")

    plates = ((CENTER - 6.4, 25.4, RED), (CENTER + 0.4, 25.4, BLUE), (CENTER - 6.4, 18.6, YELLOW), (CENTER + 0.4, 18.6, GREEN))

    for index, (x, y, color) in enumerate(plates):
        for name, near, far in (("front", -10.0, -9.4), ("back", 25.4, 26.0)):
            plate(model, f"plate_{index}_{name}", (x, y, near), (x + 6.0, y + 6.0, far), color)

    arm(model, "lower_arm", upper, 137.0, 50.0, (YELLOW, GREEN))
    arm(model, "upper_arm", upper, 173.0, 34.0, (RED, BLUE))
    return model


def save(name, build, size, density, scale, gui):
    texture = Texture(f"block/{name}", size=size, density=density)
    model = Model(texture).extend(build(texture), scale=1.0 / scale)
    texture.reserve(model)
    print(model.save(name, {**DISPLAY, **gui}, {"scale": scale, "origin": "corner"}))
    print(texture.save())
    item_model(name, name)

    rotations = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {
        f"facing={facing}": {"model": f"eln2:block/{name}", **({"y": angle} if angle else {})}
        for facing, angle in rotations.items()
    }
    target = ASSETS / f"eln2/blockstates/{name}.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")


def main():
    save("double_grid_pole", double_pole, 256, 1.5, DOUBLE_POLE_SCALE, {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -5.4, 0], "scale": [0.19] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [0.12] * 3},
        "fixed": {"translation": [0, -6, 0], "scale": [0.17] * 3},
    })
    save("lattice_tower", tower, 256, 1.5, TOWER_SCALE, {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -5.8, 0], "scale": [0.095] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [0.08] * 3},
        "fixed": {"translation": [0, -6, 0], "scale": [0.09] * 3},
    })


if __name__ == "__main__":
    main()
