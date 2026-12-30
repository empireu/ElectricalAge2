"""Models of the steel barrel and of the gas cylinders, standing and lying on wood.

The band has the color of the fluid. The filling station draws it separately, a little larger than the band of the block.

python agent-tools/modelstudio/fluid_containers.py
"""

import json

import materials as m
from studio import ASSETS, DISPLAY, Model, Texture, item_model

CENTER = (8, 8, 8)
BARREL_COLOR = (52, 78, 104)
STEEL_COLOR = (70, 84, 74)
ALUMINIUM_COLOR = (186, 192, 198)
RIM = m.metal((84, 90, 98), grime=0.18, edges=False, settle=0.0)
VALVE = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
GUARD = m.metal((96, 100, 106), grime=0.16, edges=False, settle=0.0)
CRADLE = m.wood()
BAND = m.tinted(0, 0.86)
BAND_GROWTH = 0.08


class Upright:
    """Places parts along the axis of a container, which stands or lies with its top in the south."""

    def __init__(self, model, is_lying):
        self.model = model
        self.is_lying = is_lying

    def drum(self, name, radius, start, end, material, **options):
        self.model.drum(name, CENTER, radius, start, end, material, axis="z" if self.is_lying else "y", **options)

    def ring(self, name, inner, outer, start, end, material):
        self.model.ring(name, CENTER, inner, outer, start, end, material, axis="z" if self.is_lying else "y")

    def cap(self, rings, color, rim):
        return m.radial(CENTER, "z" if self.is_lying else "y", rings, color, rim=rim)

    def box(self, name, low, high, material):
        if self.is_lying:
            low, high = (low[0], 16 - high[2], low[1]), (high[0], 16 - low[2], high[1])

        self.model.box(name, low, high, material)


def cradle(model, radius):
    top = 8 - radius + 1.5

    for name, z in (("front", 3.0), ("back", 11.0)):
        model.box(f"cradle_{name}", (1, 0, z), (15, 8 - radius, z + 2), CRADLE, share="cradle")
        model.box(f"wedge_left_{name}", (1.6, 8 - radius, z), (8 - 0.62 * radius, top, z + 2), CRADLE, share="wedge")
        model.box(f"wedge_right_{name}", (8 + 0.62 * radius, 8 - radius, z), (14.4, top, z + 2), CRADLE, share="wedge")


def barrel(texture, is_lying=False):
    model = Model(texture)
    parts = Upright(model, is_lying)
    shell = m.painted(BARREL_COLOR, chips=0.05, grime=0.18)
    lid = parts.cap([(4.6, 0.92), (5.2, 0.7), (6.2, 1.0)], BARREL_COLOR, m.painted(BARREL_COLOR, chips=0.05))

    parts.drum("shell_low", 6.2, 0.5, 6.0, lid, omit=() if is_lying else ("up",))
    parts.drum("shell_high", 6.2, 9.9, 15.4, lid)
    parts.drum("band", 6.25, 5.8, 10.1, BAND, omit=("north", "south") if is_lying else ("up", "down"))
    parts.ring("rim_low", 5.9, 6.6, 0, 0.9, RIM)
    parts.ring("rim_high", 5.9, 6.6, 15.1, 16, RIM)
    parts.drum("rib_low", 6.6, 5.0, 5.8, RIM)
    parts.drum("rib_high", 6.6, 10.1, 10.9, RIM)
    parts.box("bung", (10.2, 15.4, 7.2), (11.8, 15.85, 8.8), VALVE)
    parts.box("vent", (3.6, 15.4, 7.5), (4.6, 15.75, 8.5), GUARD)

    if is_lying:
        cradle(model, 6.6)

    return model


def cylinder(texture, color, chips, is_lying=False):
    model = Model(texture)
    parts = Upright(model, is_lying)
    shell = m.painted(color, chips=chips, grime=0.12)

    parts.ring("foot", 3.4, 4.1, 0, 1.0, GUARD)
    parts.drum("shell", 4.4, 0.6, 8.6, shell)
    parts.drum("band", 4.45, 8.6, 10.8, BAND, omit=("north", "south") if is_lying else ("up", "down"))
    parts.drum("neck_shell", 4.4, 10.8, 11.4, shell)
    parts.drum("shoulder_low", 3.8, 11.4, 12.1, shell)
    parts.drum("shoulder_high", 2.7, 12.1, 12.7, shell)
    parts.drum("neck", 1.2, 12.7, 13.6, GUARD, sides=8)
    parts.box("valve", (7.2, 13.6, 7.2), (8.8, 15.2, 8.8), VALVE)
    parts.box("outlet", (8.8, 14.0, 7.5), (10.0, 14.9, 8.5), VALVE)
    parts.box("handwheel", (6.9, 15.2, 6.9), (9.1, 15.8, 9.1), m.metal(m.RED, grime=0.1, edges=False, settle=0.0))

    if is_lying:
        cradle(model, 4.4)

    return model


def band(texture, radius, start, end):
    model = Model(texture)
    white = m.tinted(None, 0.86)
    model.drum("band", CENTER, radius + BAND_GROWTH, start, end, white, axis="y", omit=("up", "down"))
    return model


def axis_blockstate(name, standing, lying):
    variants = {
        "axis=y": {"model": f"eln2:block/{standing}"},
        "axis=z": {"model": f"eln2:block/{lying}"},
        "axis=x": {"model": f"eln2:block/{lying}", "y": 90},
    }

    target = ASSETS / "eln2/blockstates" / (name + ".json")
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")


def main():
    texture = Texture("block/fluid_container/fluid_container", size=256, density=2)

    blocks = {
        "steel_barrel": barrel(texture),
        "steel_barrel_lying": barrel(texture, True),
        "steel_gas_cylinder": cylinder(texture, STEEL_COLOR, 0.04),
        "steel_gas_cylinder_lying": cylinder(texture, STEEL_COLOR, 0.04, True),
        "aluminium_gas_cylinder": cylinder(texture, ALUMINIUM_COLOR, 0.0),
        "aluminium_gas_cylinder_lying": cylinder(texture, ALUMINIUM_COLOR, 0.0, True),
    }

    bands = {"barrel_band": band(texture, 6.25, 5.8, 10.1), "cylinder_band": band(texture, 4.45, 8.6, 10.8)}
    texture.reserve(*blocks.values(), *bands.values())

    for name, model in blocks.items():
        print(model.save(f"fluid_container/{name}", DISPLAY))

    for name, model in bands.items():
        print(model.save(f"fluid_container/{name}"))

    for name in ("steel_barrel", "steel_gas_cylinder", "aluminium_gas_cylinder"):
        item_model(name, f"fluid_container/{name}")
        axis_blockstate(name, f"fluid_container/{name}", f"fluid_container/{name}_lying")

    print(texture.save())


if __name__ == "__main__":
    main()
