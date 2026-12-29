"""Models for the drivetrain parts: gearboxes, flywheel, clutch, brake and hand crank.

python agent-tools/modelstudio/drivetrain.py
"""

import materials as m
from studio import Model, Texture, item_model

AXIS = (8, 8, 8)
SHAFT = 0.7

SHAFT_STEEL = m.brushed(m.STEEL, "z")
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2, rivets=9)
FLANGE = m.metal(m.PALE, grime=0.12)
STEEL_FRAME = m.metal((62, 70, 84), grime=0.18)
STEEL_CASTING = m.metal((104, 122, 152), grime=0.16, rivets=9)

DIGITS = {
    "2": ["###", "..#", "###", "#..", "###"],
    "4": ["#.#", "#.#", "###", "..#", "..#"],
}


def plate(digit):
    rows = ["yyyyyyyyyyy", "y.........y"]
    rows += ["y.k..." + line.replace("#", "k") + ".y" for line in DIGITS[digit]]
    rows += ["y.........y", "yyyyyyyyyyy"]
    rows[4] = "y.k.k." + rows[4][6:]
    return rows


def pedestal(model, name, z0, z1, width=2.0):
    model.box(f"{name}_post", (8 - width, 1, z0), (8 + width, 10, z1), FRAME, share="post")


def gearbox(name, digit, big_radius, casting=CASTING, frame=FRAME):
    texture = Texture(f"block/gearbox/{name}")
    body = Model(texture)
    label = m.decal(casting, plate(digit), {"y": m.YELLOW, ".": (188, 182, 166), "k": (28, 28, 30)}, ("east", "west"))

    body.box("base", (2, 0, 1), (14, 1, 15), frame)
    body.box("housing", (3, 1, 4), (13, 12, 12), label)
    body.box("lid", (2.5, 12, 3.5), (13.5, 13, 12.5), frame)
    body.box("lid_ribs_a", (4, 13, 4.5), (12, 13.5, 5.5), casting, share="rib")
    body.box("lid_ribs_b", (4, 13, 7.5), (12, 13.5, 8.5), casting, share="rib")
    body.box("lid_ribs_c", (4, 13, 10.5), (12, 13.5, 11.5), casting, share="rib")
    body.box("foot_front", (3, 1, 2.5), (13, 2.5, 4), frame, share="foot")
    body.box("foot_back", (3, 1, 12), (13, 2.5, 13.5), frame, share="foot")

    def bearing(radius, bright):
        return m.radial(AXIS, "z", [(1.1, 0.35), (radius * 0.55, 0.7), (radius * 0.8, bright), (radius + 1, 0.8)], m.PALE)

    # The fast end is the small bearing at the front, the slow end is the big one at the back:
    body.drum("bearing_fast", AXIS, 2.2, 2.6, 4, bearing(2.2, 1.0), sides=8)
    body.drum("bearing_slow", AXIS, big_radius, 12, 13.4, bearing(big_radius, 1.05))

    fast = Model(texture).box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 4), SHAFT_STEEL, share="shaft")
    slow = Model(texture).box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 4), SHAFT_STEEL, share="shaft")
    slow.box("collar", (6.8, 6.8, 0.8), (9.2, 9.2, 2.2), m.metal(m.BRASS, edges=False), share="collar")

    inventory = Model(texture).extend(body, fast)
    inventory.box("shaft_back", (8 - SHAFT, 8 - SHAFT, 13.4), (8 + SHAFT, 8 + SHAFT, 16), SHAFT_STEEL)

    print(body.save(f"gearbox/{name}/body"))
    print(fast.save(f"gearbox/{name}/shaft_fast"))
    print(slow.save(f"gearbox/{name}/shaft_slow"))
    print(inventory.save(f"gearbox/{name}/inventory"))
    print(texture.save())


def flywheel_stand(texture):
    body = Model(texture)

    body.box("base", (1, 0, 1), (15, 1, 15), FRAME)

    for name, z0 in (("front", 1.5), ("back", 12.5)):
        body.box(f"{name}_foot", (3, 1, z0 - 0.5), (13, 2.5, z0 + 2.5), FRAME, share="foot")
        body.box(f"{name}_post", (5.5, 2.5, z0), (10.5, 10.5, z0 + 2), CASTING, share="post")
        body.box(f"{name}_cap", (6, 10.5, z0 + 0.25), (10, 11.25, z0 + 1.75), m.metal(m.BRASS), share="cap")

    return body


def flywheel():
    texture = Texture("block/flywheel/iron_flywheel")
    body = flywheel_stand(texture)

    wheel_faces = m.radial(
        AXIS, "z",
        [(1.4, 1.2), (2.4, 0.75), (5.1, 0.34), (5.4, 0.7), (6.5, 1.12), (6.8, 0.85), (7.2, 1.2)],
        m.IRON, spokes=6, spoke_color=m.IRON, spoke_range=(2.0, 5.2),
        rim=m.metal(m.STEEL, grime=0.12, edges=False, settle=0.0),
    )

    rotor = Model(texture)
    rotor.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 16), SHAFT_STEEL)
    rotor.drum("wheel", AXIS, 6.9, 4.25, 11.75, wheel_faces)

    inventory = Model(texture).extend(body, rotor)

    print(body.save("flywheel/body"))
    print(rotor.save("flywheel/rotor"))
    print(inventory.save("flywheel/inventory"))
    print(texture.save())


def steel_flywheel():
    """The rotor of the steel flywheel, a solid disc that gets thinner towards its rim. It uses the stand of the iron one."""
    texture = Texture("block/flywheel/steel_flywheel", size=256)
    blue_steel = (116, 130, 152)
    polished = m.metal((150, 164, 184), grime=0.08, edges=False, settle=0.0)

    disc_faces = m.radial(
        AXIS, "z",
        [(1.4, 1.2), (2.2, 0.62), (3.4, 1.14), (3.7, 0.7), (4.7, 0.98), (5.0, 0.72), (6.3, 1.1), (6.6, 0.8), (7.2, 1.25)],
        blue_steel, rim=polished,
    )

    rotor = Model(texture)
    rotor.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 16), SHAFT_STEEL)
    rotor.drum("disc", AXIS, 6.9, 5.25, 10.75, disc_faces)
    rotor.drum("web", AXIS, 4.8, 4.25, 11.75, disc_faces)
    rotor.drum("band", AXIS, 7.05, 7.2, 8.8, m.radial(AXIS, "z", [(7.2, 0.9)], m.BRASS, rim=m.metal(m.BRASS, edges=False, settle=0.0)))

    inventory = Model(texture).extend(flywheel_stand(texture), rotor)

    print(rotor.save("flywheel/steel_rotor"))
    print(inventory.save("flywheel/steel_inventory"))
    print(texture.save())


def clutch():
    texture = Texture("block/clutch/friction_clutch")
    body = Model(texture)

    body.box("base", (3, 0, 0.5), (13, 1, 15.5), FRAME)
    body.box("front_post", (6, 1, 1), (10, 10, 2.5), FRAME, share="post")
    body.box("back_post", (6, 1, 13.5), (10, 10, 15), FRAME, share="post")
    body.box("rail_left", (4, 1, 3), (5, 2, 13), CASTING, share="rail")
    body.box("rail_right", (11, 1, 3), (12, 2, 13), CASTING, share="rail")
    body.box("solenoid", (10.5, 2, 9.5), (13, 6, 12.5), m.by_face(m.metal(m.DARK_IRON), up=m.metal(m.ORANGE)))
    body.box("solenoid_coil", (10.75, 2.75, 9.25), (12.75, 5.25, 12.75), m.fins(m.COPPER, 2))
    body.box("terminal", (13, 2.5, 10.5), (13.75, 3.5, 11.5), m.metal(m.ORANGE, edges=False))

    cable = m.metal(m.RUBBER, edges=False, settle=0.0)
    body.box("cable_down", (13, 0.6, 10.6), (13.6, 2.5, 11.4), cable)
    body.box("cable_along", (13, 0, 8.4), (13.8, 0.6, 11.4), cable)
    body.box("cable_out", (13, 0, 7.6), (16, 0.6, 8.4), cable)

    lining = m.radial(AXIS, "z", [(1.3, 1.1), (2.6, 0.7), (4.6, 1.0), (4.9, 0.7), (6, 1.05)], m.IRON,
                      rim=m.metal(m.STEEL, edges=False, settle=0.0))
    friction = m.radial(AXIS, "z", [(1.3, 0.8), (2.6, 0.6), (6, 1.0)], (108, 74, 52),
                        rim=m.metal((108, 74, 52), edges=False, settle=0.0))

    driven = Model(texture)
    driven.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 5), SHAFT_STEEL, share="shaft")
    driven.drum("plate", AXIS, 5.0, 5, 6.5, lining, sides=8)
    driven.drum("lining", AXIS, 4.6, 6.5, 7.25, friction, sides=8)

    output = Model(texture)
    output.box("shaft", (8 - SHAFT, 8 - SHAFT, 8.5), (8 + SHAFT, 8 + SHAFT, 16), SHAFT_STEEL)

    pressing = Model(texture)
    pressing.drum("plate", AXIS, 5.0, 8, 9.5, lining, sides=8)
    pressing.box("sleeve", (6.75, 6.75, 9.5), (9.25, 9.25, 12), m.metal(m.BRASS))

    inventory = Model(texture).extend(body, driven, output, pressing)

    print(body.save("clutch/body"))
    print(driven.save("clutch/front_shaft"))
    print(output.save("clutch/back_shaft"))
    print(pressing.save("clutch/pressure_plate"))
    print(inventory.save("clutch/inventory"))
    print(texture.save())


def brake():
    """A disc on the shaft, and a caliper with two pads that hold it. The heat leaves on the left and the signal comes from the right."""
    texture = Texture("block/brake/shaft_brake")
    copper = m.metal(m.COPPER, grime=0.2)
    body = Model(texture)

    body.box("base", (3, 0, 0.5), (13, 1, 15.5), FRAME)
    body.box("front_post", (6, 1, 1), (10, 10, 2.5), FRAME, share="post")
    body.box("back_post", (6, 1, 13.5), (10, 10, 15), FRAME, share="post")

    body.box("caliper_bridge", (1, 4.5, 5), (2.2, 11.5, 11), m.painted(m.RED, rivets=3))
    body.box("caliper_front", (2.2, 4.5, 5), (6, 11.5, 6), m.painted(m.RED), share="caliper")
    body.box("caliper_back", (2.2, 4.5, 10), (6, 11.5, 11), m.painted(m.RED), share="caliper")
    body.box("piston_front", (3, 6.5, 3.8), (5.4, 9.5, 5), m.metal(m.BRASS), share="piston")
    body.box("piston_back", (3, 6.5, 11), (5.4, 9.5, 12.2), m.metal(m.BRASS), share="piston")
    body.box("caliper_foot", (1.2, 1, 6.3), (4.2, 4.5, 9.7), m.fins(m.COPPER, 2, horizontal=False))
    body.box("heat_port", (0, 0.02, 6), (3, 2.4, 10), copper)

    body.box("solenoid", (10.8, 1, 11.4), (13, 3.6, 13.4), m.by_face(m.metal(m.DARK_IRON), up=m.metal(m.ORANGE)))
    cable = m.metal(m.RUBBER, edges=False, settle=0.0)
    body.box("cable_along", (13, 0, 8.4), (13.8, 0.6, 12.8), cable)
    body.box("cable_out", (13, 0, 7.6), (16, 0.6, 8.4), cable)

    face = m.radial(AXIS, "z", [(1.3, 1.1), (2.4, 0.7), (3.0, 0.9), (5.4, 1.12), (5.9, 0.8)], m.STEEL,
                    rim=m.fins(m.STEEL, 2, horizontal=False))
    disc = Model(texture)
    disc.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 16), SHAFT_STEEL)
    disc.drum("hub", AXIS, 1.8, 5.2, 10.8, m.radial(AXIS, "z", [(0.9, 0.8), (1.8, 1.1)], m.BRASS), sides=8)
    disc.drum("disc", AXIS, 5.6, 7.25, 8.75, face, sides=16)

    lining = m.metal((108, 74, 52), edges=False, settle=0.0)
    pads = []

    for name, low, high in (("front_pad", 6.02, 6.75), ("back_pad", 9.25, 9.98)):
        pad = Model(texture)
        pad.box(name, (2.6, 5.4, low), (5.6, 10.6, high), lining, share="pad")
        pads.append(pad)

    inventory = Model(texture).extend(body, disc, *pads)

    print(body.save("brake/body"))
    print(disc.save("brake/disc"))
    print(pads[0].save("brake/front_pad"))
    print(pads[1].save("brake/back_pad"))
    print(inventory.save("brake/inventory"))
    print(texture.save())


def hand_crank():
    texture = Texture("block/hand_crank/hand_crank")
    body = Model(texture)
    timber = m.wood()

    body.box("base", (4, 0, 2), (12, 1, 12), timber)
    body.box("front_post", (6, 1, 2.5), (10, 10, 4.5), timber, share="post")
    body.box("back_post", (6, 1, 9.5), (10, 10, 11.5), timber, share="post")
    body.box("brace", (7, 1, 4.5), (9, 3, 9.5), timber)
    body.box("front_band", (5.75, 8.75, 2.25), (10.25, 9.5, 4.75), FRAME, share="band")
    body.box("back_band", (5.75, 8.75, 9.25), (10.25, 9.5, 11.75), FRAME, share="band")

    crank = Model(texture)
    crank.box("shaft", (8 - SHAFT, 8 - SHAFT, 0), (8 + SHAFT, 8 + SHAFT, 12), SHAFT_STEEL)
    crank.box("arm", (7.25, 7, 11.75), (8.75, 14, 12.75), m.metal(m.IRON))
    crank.box("grip_pin", (7.6, 12.6, 12.75), (8.4, 13.4, 13.25), m.metal(m.STEEL, edges=False))
    crank.box("grip", (7.25, 12.25, 13.25), (8.75, 13.75, 16), m.wood((150, 104, 58)))

    inventory = Model(texture).extend(body, crank)

    print(body.save("hand_crank/body"))
    print(crank.save("hand_crank/crank"))
    print(inventory.save("hand_crank/inventory"))
    print(texture.save())


if __name__ == "__main__":
    gearbox("iron_gearbox_2", "2", 3.4)
    gearbox("iron_gearbox_4", "4", 4.6)
    gearbox("steel_gearbox_2", "2", 3.4, STEEL_CASTING, STEEL_FRAME)
    gearbox("steel_gearbox_4", "4", 4.6, STEEL_CASTING, STEEL_FRAME)
    flywheel()
    steel_flywheel()
    clutch()
    brake()
    hand_crank()
    item_model("iron_gearbox_2", "gearbox/iron_gearbox_2/inventory")
    item_model("steel_gearbox_2", "gearbox/steel_gearbox_2/inventory")
    item_model("steel_gearbox_4", "gearbox/steel_gearbox_4/inventory")
    item_model("iron_gearbox_4", "gearbox/iron_gearbox_4/inventory")
    item_model("iron_flywheel", "flywheel/inventory")
    item_model("steel_flywheel", "flywheel/steel_inventory")
    item_model("friction_clutch", "clutch/inventory")
    item_model("shaft_brake", "brake/inventory")
    item_model("hand_crank", "hand_crank/inventory")
