"""Model of the industrial DC motor, one block with the shaft at z = 0. The grid on top is its starting resistor.

python agent-tools/modelstudio/industrial_dc_motor.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 8, 8)

PAINT = (72, 98, 84)
TRIM = (52, 70, 62)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(TRIM, grime=0.2)
SHELL = m.metal(PAINT, grime=0.18, edges=False, settle=0.05)
RIM = m.metal(TRIM, grime=0.18, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BRASS = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
CARBON = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)
SEGMENTS = m.metal((206, 120, 72), grime=0.1, rough=0.02, settle=0.0)
GRID = m.fins((150, 138, 128), 2, horizontal=False)
SHAFT_STEEL = m.brushed(m.STEEL, "z")


def body(texture):
    model = Model(texture)
    model.box("base", (1.4, 0, 1.4), (14.6, 1.2, 14.6), FRAME)

    for name, x in (("left", 2.2), ("right", 10.8)):
        model.box(f"foot_{name}", (x, 1.2, 3.2), (x + 3, 4.8, 12.2), CASTING, share="foot")

        for end, z in (("front", 1.9), ("back", 12.7)):
            model.box(f"anchor_{name}_{end}", (x + 1, 1.2, z), (x + 2, 1.7, z + 1), BOLT, share="anchor")

    shell = m.radial(AXIS, "z", [(5.6, 0.8), (6, 1.0)], PAINT, rim=SHELL)
    model.drum("yoke", AXIS, 5.5, 2.6, 9.8, shell, sides=16)
    model.ring("yoke_band_front", AXIS, 5.3, 5.9, 2.8, 3.8, RIM, axis="z", share="yoke_band")
    model.ring("yoke_band_back", AXIS, 5.3, 5.9, 8.6, 9.6, RIM, axis="z", share="yoke_band")

    # The field poles are bolted to the yoke from outside:
    for name, x in (("left", 2.1), ("right", 13.3)):
        for index, z in enumerate((4.6, 7)):
            model.box(f"pole_bolt_{name}_{index}", (x, 7.5, z), (x + 0.6, 8.5, z + 1), BOLT, share="pole_bolt")

    bell = [(1.8, 0.45), (2.6, 1.05), (3.2, 0.7), (4.6, 0.95), (5.4, 0.7)]
    model.drum("front_bell", AXIS, 4.9, 1.6, 2.6, m.radial(AXIS, "z", bell, PAINT, rim=SHELL), sides=16)

    # The back is open between four ribs, so that the brushes can be reached:
    model.drum("back_bracket", AXIS, 4.9, 13.2, 14.4, m.radial(AXIS, "z", bell, PAINT, rim=SHELL), sides=16)
    model.drum("back_bearing", AXIS, 1.9, 14.4, 15, m.radial(AXIS, "z", [(1.2, 0.6), (2.2, 1.0)], m.BRASS, rim=BRASS),
               sides=8)

    for name, x, y in (("a", 3.9, 3.9), ("b", 10.7, 3.9), ("c", 3.9, 10.7), ("d", 10.7, 10.7)):
        model.box(f"rib_{name}", (x, y, 9.8), (x + 1.4, y + 1.4, 13.2), CASTING, share="rib")

    for name, x, holder_x in (("left", 4.6, 3.4), ("right", 10.4, 11.2)):
        model.box(f"brush_{name}", (x, 7.2, 10.7), (x + 1, 8.8, 12.3), CARBON, share="brush")
        model.box(f"holder_{name}", (holder_x, 6.9, 10.4), (holder_x + 1.4, 9.1, 12.6), BRASS, share="holder")

    model.box("resistor_foot", (4.2, 12.6, 3.6), (11.8, 13.5, 9.6), CASTING)
    model.box("resistor_grid", (3.8, 13.5, 3.4), (12.2, 15.2, 9.8), GRID)
    model.box("resistor_lid", (3.4, 15.2, 3), (12.6, 15.9, 10.2), CASTING)

    for name, low, high, color in (("positive", 0, 1.6, m.RED), ("negative", 14.4, 16, m.BLUE)):
        model.box(f"{name}_post", (low, 0, 7), (high, 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, 2.4, 6.6), (high - 0.1, 4, 9.4), m.metal(color, settle=0.0))
        model.box(f"{name}_bar", (low + 0.5, 4, 7.4), (high - 0.5, 14, 8.6), COPPER, share="bar")
        first, second = (0.4, 3.8) if name == "positive" else (12.2, 15.6)
        model.box(f"{name}_bend", (first, 13.4, 7.3), (second, 14.5, 8.7), COPPER, share="bend")

    return model


def rotor(texture):
    model = Model(texture)
    model.box("shaft", (7.1, 7.1, 0), (8.9, 8.9, 1.8), SHAFT_STEEL)
    hub = m.radial(AXIS, "z", [(0.9, 1.1), (1.7, 0.7)], m.STEEL, rim=m.metal(m.STEEL, edges=False, settle=0.0))
    model.drum("collar", AXIS, 1.6, 0.7, 1.5, hub, sides=8)
    commutator = m.radial(AXIS, "z", [(2.4, 0.85)], (206, 120, 72), rim=SEGMENTS)
    model.drum("commutator", AXIS, 2.2, 10.2, 12.8, commutator, sides=8)
    winding = m.radial(AXIS, "z", [(1.6, 0.5), (3.2, 1.0)], (178, 88, 44), spokes=12,
                       spoke_color=(112, 50, 26), spoke_range=(1.6, 3.2), rim=COPPER)
    model.drum("winding", AXIS, 3.1, 9.4, 10.2, winding, sides=8)
    return model


def main():
    texture = Texture("block/industrial_dc_motor/industrial_dc_motor", size=256)
    parts = {"body": body(texture), "rotor": rotor(texture)}

    for name, model in parts.items():
        print(model.save(f"industrial_dc_motor/{name}"))

    print(Model(texture).extend(*parts.values()).save("industrial_dc_motor/inventory"))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("industrial_dc_motor", "industrial_dc_motor/inventory")
