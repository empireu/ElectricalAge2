"""Models of the fractionating column: a base, a tray and a condenser, stacked into a tower.

The sight glass of the tray and the condenser has one model for each level.

python agent-tools/modelstudio/fractionator.py
"""

import json

import materials as m
from render import ASSETS
from studio import Model, Texture, item_model

LEVELS = 5
RADIUS = 6.6
MIDDLE = (8, 8, 8)

CLADDING = m.metal((178, 182, 184), grime=0.16, edges=False, settle=0.08)
RING = m.metal(m.DARK_IRON, grime=0.2, edges=False, settle=0.0)
FRAME = m.metal(m.DARK_IRON, grime=0.18)
COPPER = m.metal(m.COPPER, grime=0.18)
FLOW = {"west": ("x", 0.0, 1.8), "east": ("x", 14.2, 16.0), "north": ("z", 0.0, 1.8)}


def shell(model, name, start, end, radius=RADIUS, material=CLADDING):
    cap = m.radial(MIDDLE, "y", [(radius - 1, 0.7), (radius + 1, 1.0)], m.IRON, rim=material)
    model.drum(name, MIDDLE, radius, start, end, cap, axis="y", sides=16)


def ring(model, name, start, end):
    bolts = m.radial(MIDDLE, "y", [(3, 0.55), (6.4, 0.75), (7.6, 1.05)], m.DARK_IRON, rim=RING)
    model.drum(name, MIDDLE, 7.4, start, end, bolts, axis="y", sides=16)


def nozzles(model, color=m.IRON):
    for side, (axis, start, end) in FLOW.items():
        center = {"west": (0.9, 8, 8), "east": (15.1, 8, 8), "north": (8, 8, 0.9)}[side]
        face = m.radial(center, axis, [(1.0, 0.25), (1.6, 1.0), (1.8, 0.7), (2.4, 1.1)], color)
        model.drum(f"nozzle_{side}", center, 2.1, start, end, face, axis=axis, sides=8)


def heat_lugs(model, sides=("west", "east", "north", "south")):
    boxes = {
        "west": ((0, 0.4, 5.5), (2.2, 3.4, 10.5)), "east": ((13.8, 0.4, 5.5), (16, 3.4, 10.5)),
        "north": ((5.5, 0.4, 0), (10.5, 3.4, 2.2)), "south": ((5.5, 0.4, 13.8), (10.5, 3.4, 16)),
    }

    for side in sides:
        model.box(f"lug_{side}", *boxes[side], COPPER)


def sight_glass(model, level, bottom, top):
    model.box("glass_frame", (6.3, bottom - 0.8, 14), (9.7, top + 0.8, 15.1), FRAME)
    height = (top - bottom) / (LEVELS - 1)

    for index in range(LEVELS - 1):
        lit = index < level
        material = m.tinted() if lit else m.metal((30, 34, 36), edges=False, settle=0.0)
        low = bottom + index * height
        model.box(f"glass_{index}", (7.2, low, 15.1), (8.8, low + height, 15.3), material, share=f"glass_{lit}")


def base(texture):
    model = Model(texture)
    model.box("plinth", (1.2, 0, 1.2), (14.8, 2, 14.8), FRAME)
    heat_lugs(model)
    shell(model, "jacket", 2, 5.4, 7.1, m.fins(m.COPPER, 2))
    shell(model, "shell", 5.4, 14.8)
    ring(model, "flange", 14.8, 16)
    nozzles(model)

    dial = (8, 10.4, 15)
    face = m.radial(dial, "z", [(0.35, 0.2), (1.5, 1.25), (1.8, 0.5), (2.4, 1.0)], m.PALE, rim=m.metal(m.BRASS))
    model.box("dial_mount", (7, 9.4, 14), (9, 11.4, 14.75), FRAME)
    model.drum("dial", dial, 2, 14.75, 15.4, face, axis="z", sides=8)
    model.box("plate", (6, 6, 14.5), (10, 7.6, 14.7), m.hazard(width=3), omit=("north",))
    return model


def tray(texture, level):
    model = Model(texture)
    ring(model, "flange_low", 0, 1.2)
    shell(model, "shell", 1.2, 14.8)
    shell(model, "band_low", 3.6, 4.2, 6.8, RING)
    shell(model, "band_high", 11.8, 12.4, 6.8, RING)
    ring(model, "flange_high", 14.8, 16)
    nozzles(model)
    sight_glass(model, level, 3.2, 12.8)
    return model


def condenser(texture, level):
    model = Model(texture)
    ring(model, "flange_low", 0, 1.2)
    shell(model, "shell", 1.2, 10.4)
    shell(model, "dome", 10.4, 11.4, 5.2)
    heat_lugs(model, ("west", "east", "north"))
    nozzles(model)
    sight_glass(model, level, 2.6, 9.4)

    fins = m.by_face(m.fins(m.COPPER, 2, horizontal=False), up=FRAME, down=FRAME)
    model.box("cooler", (1.4, 11.4, 1.4), (14.6, 14.8, 14.6), fins)

    for x in (0.9, 13.9):
        for z in (0.9, 13.9):
            model.box(f"post_{x}_{z}", (x, 11, z), (x + 1.2, 15.2, z + 1.2), FRAME, share="post")

    fan = m.radial(MIDDLE, "y", [(1.2, 1.3), (4.8, 0.35), (5.4, 1.0)], m.DARK_IRON,
                   spokes=6, spoke_color=m.STEEL, spoke_range=(1.2, 4.8), rim=RING)
    model.drum("fan", MIDDLE, 5.4, 14.8, 15.8, fan, axis="y", sides=16)
    outlet = m.radial(MIDDLE, "y", [(1.0, 0.25), (1.6, 1.0), (1.8, 0.7), (2.4, 1.1)], m.IRON)
    model.drum("gas_outlet", MIDDLE, 2.1, 15.8, 16, outlet, axis="y", sides=8)
    return model


def blockstate(name, has_levels):
    rotations = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {}

    for facing, angle in rotations.items():
        for level in range(LEVELS if has_levels else 1):
            key = f"facing={facing}" + (f",level={level}" if has_levels else "")
            entry = {"model": f"eln2:block/fractionator/{name}" + (f"_{level}" if has_levels else "")}

            if angle:
                entry["y"] = angle

            variants[key] = entry

    target = ASSETS / f"eln2/blockstates/fractionating_{name}.json"
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")


def main():
    texture = Texture("block/fractionator/fractionator", size=256, density=2)
    models = {"base": base(texture)}

    for level in range(LEVELS):
        models[f"tray_{level}"] = tray(texture, level)
        models[f"condenser_{level}"] = condenser(texture, level)

    texture.reserve(models["base"], models["tray_2"], models["condenser_2"])

    for name, model in models.items():
        print(model.save(f"fractionator/{name}"))

    print(texture.save())
    item_model("fractionating_base", "fractionator/base")
    item_model("fractionating_tray", "fractionator/tray_0")
    item_model("fractionating_condenser", "fractionator/condenser_0")
    blockstate("base", False)
    blockstate("tray", True)
    blockstate("condenser", True)


if __name__ == "__main__":
    main()
