"""Model of the basic DC motor, one block with the shaft at z = 0. The brushes and the commutator are open at the back.

python agent-tools/modelstudio/basic_dc_motor.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 8, 8)
PAINT = (150, 62, 40)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2)
SHELL = m.metal(PAINT, grime=0.18, edges=False, settle=0.05)
BRACKET = m.metal(m.IRON, grime=0.2, edges=False, settle=0.0)
BRASS = m.metal(m.BRASS, grime=0.12)
BRASS_RIM = m.metal(m.BRASS, grime=0.12, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
CONTACT = m.metal(m.COPPER, grime=0.2, edges=False)
CARBON = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)
SHAFT = m.brushed(m.STEEL, "z")
SEGMENTS = m.metal((206, 120, 72), grime=0.1, rough=0.02, settle=0.0)
WINDING = m.fins((178, 88, 44), 2, horizontal=False, gap=0.3)

WARNING = [
    ".....k.....",
    "....kyk....",
    "...kykyk...",
    "...kykyk...",
    "..kyykyyk..",
    ".kyyyyyyyk.",
    ".kyyykyyyk.",
    "kkkkkkkkkkk",
]

WARNING_COLORS = {"k": (34, 32, 28), "y": (222, 178, 40)}


def body(texture):
    model = Model(texture)
    model.box("base", (2.2, 0, 1.6), (13.8, 1, 13.8), FRAME)

    for name, x in (("left", 3.2), ("right", 10.6)):
        model.box(f"foot_{name}", (x, 1, 3.6), (x + 2.2, 4.4, 9), CASTING, share="foot")

    for name, x in (("left", 2.4), ("right", 12.8)):
        for end, z in (("front", 2.2), ("back", 12.2)):
            model.box(f"anchor_{name}_{end}", (x, 1, z), (x + 0.8, 1.5, z + 0.8), BOLT, share="anchor")

    shell = m.radial(AXIS, "z", [(5.2, 0.9)], PAINT, rim=SHELL)
    model.drum("yoke", AXIS, 4.7, 3, 9.4, shell, joined=("north", "south"))
    model.box("lifting_foot", (7.2, 12.5, 5.4), (8.8, 12.9, 7), CASTING)
    model.box("lifting_eye", (7.6, 12.9, 5.8), (8.4, 13.4, 6.6), BOLT)

    bell = m.radial(AXIS, "z", [(1.9, 0.75), (3.4, 1.0), (3.8, 0.7), (4.6, 1.05)], m.IRON, rim=BRACKET)
    model.drum("front_bell", AXIS, 4.3, 2.2, 3.1, bell)
    bearing = m.radial(AXIS, "z", [(1.1, 0.45), (1.5, 1.1), (2.0, 0.85)], m.BRASS, rim=BRASS_RIM)
    model.drum("front_bearing", AXIS, 1.8, 1.4, 2.3, bearing, sides=8)

    for name, x, y in (("a", -1, -1), ("b", 1, -1), ("c", -1, 1), ("d", 1, 1)):
        low = (8 + x * 2.5 - 0.3, 8 + y * 2.5 - 0.3, 1.9)
        model.box(f"bell_bolt_{name}", low, (low[0] + 0.6, low[1] + 0.6, 2.2), BOLT, share="bell_bolt")

    plate = m.decal(m.metal(m.PALE, grime=0.08, edges=False, settle=0.0), WARNING, WARNING_COLORS, ("north",))
    model.box("warning_plate", (5.25, 1, 1.7), (10.75, 5.4, 1.95), plate)

    end_bell = m.radial(AXIS, "z", [(1.9, 0.75), (3.6, 1.0), (4.6, 0.8)], m.IRON, rim=BRACKET)
    model.drum("back_bracket", AXIS, 4.3, 12.8, 13.7, end_bell)
    model.drum("back_bearing", AXIS, 1.7, 13.6, 14.4, m.radial(AXIS, "z", [(2.0, 1.0)], m.BRASS, rim=BRASS_RIM), sides=8)
    model.box("tie_top", (7.2, 11.2, 9.3), (8.8, 12, 12.9), CASTING, share="tie")
    model.box("tie_bottom", (7.2, 4, 9.3), (8.8, 4.8, 12.9), CASTING, share="tie")

    sides = (("positive", 1, m.RED), ("negative", -1, m.BLUE))

    for name, side, color in sides:
        def across(near, far):
            """The box between two distances from the middle, on the side of this pole."""
            first, second = 8 - side * near, 8 - side * far
            return min(first, second), max(first, second)

        insulation = m.metal(color, grime=0.1, edges=False, settle=0.0)
        low, high = across(3.6, 4.2)
        model.box(f"tie_{name}", (low, 7.2, 9.3), (high, 8.8, 12.9), CASTING, share="tie_side")
        low, high = across(2.7, 3.7)
        model.box(f"holder_{name}", (low, 7, 10.3), (high, 9, 12.1), BRASS, share="holder")
        low, high = across(2.1, 2.7)
        model.box(f"brush_{name}", (low, 7.4, 10.6), (high, 8.6, 11.8), CARBON, share="brush")

        low, high = across(6.4, 8)
        model.box(f"contact_{name}", (low, 0, 7), (high, 1.6, 9), CONTACT, share="contact")
        low, high = across(5, 6.5)
        model.box(f"terminal_{name}", (low, 1, 6.6), (high, 2.8, 9.4), insulation)
        low, high = across(5.4, 6)
        model.box(f"cable_up_{name}", (low, 2.8, 8.6), (high, 8.3, 9.2), insulation, share=f"cable_{name}")
        model.box(f"cable_along_{name}", (low, 7.7, 9.2), (high, 8.3, 11.5), insulation, share=f"cable_{name}")
        low, high = across(4.2, 5.4)
        model.box(f"cable_in_{name}", (low, 7.7, 10.9), (high, 8.3, 11.5), insulation, share=f"cable_{name}")

    return model


def rotor(texture):
    model = Model(texture)
    steel = m.radial(AXIS, "z", [(1.0, 1.0)], m.STEEL, rim=SHAFT)
    model.drum("shaft", AXIS, 0.8, 0, 13.6, steel, sides=8, joined=("north",))
    model.box("key", (7.7, 8.7, 0.1), (8.3, 9.05, 1.5), m.metal(m.DARK_IRON, edges=False, settle=0.0))
    winding = m.radial(AXIS, "z", [(1.6, 0.5), (3.2, 1.0)], (178, 88, 44), spokes=12, spoke_color=(112, 50, 26),
                       spoke_range=(1.6, 3.2), rim=WINDING)
    model.drum("winding", AXIS, 3.1, 9, 10, winding)
    model.drum("commutator", AXIS, 2.1, 9.9, 12.3, m.radial(AXIS, "z", [(2.2, 0.85)], (206, 120, 72), rim=SEGMENTS))
    return model


def main():
    texture = Texture("block/basic_dc_motor/basic_dc_motor", size=256)
    parts = {"body": body(texture), "rotor": rotor(texture)}

    for name, model in parts.items():
        print(model.save(f"basic_dc_motor/{name}"))

    print(Model(texture).extend(*parts.values()).save("basic_dc_motor/inventory"))
    print(texture.save())


if __name__ == "__main__":
    main()
    item_model("basic_dc_motor", "basic_dc_motor/inventory")
