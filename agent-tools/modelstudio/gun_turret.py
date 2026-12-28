"""Models of the gun turret: a pedestal, a yoke that turns around and a cradle that tilts the gun.

python agent-tools/modelstudio/gun_turret.py
"""

import materials as m
from studio import Model, Texture, facing_blockstate, item_model

PAINT = m.painted((74, 82, 74), grime=0.2, chips=0.04)
DARK = m.metal(m.DARK_IRON, grime=0.2)
STEEL = m.metal((132, 136, 142), grime=0.1)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
CABLE = m.metal(m.RUBBER, grime=0.1, edges=False, settle=0.0)
AMMUNITION = m.painted((88, 92, 60), grime=0.18, chips=0.05)
STRIPE = m.metal(m.YELLOW, grime=0.14, edges=False)
PIVOT = 18.0


def glow(color):
    def paint(surface):
        distance = ((surface.position[..., 0] - 13.8) ** 2 + (surface.position[..., 1] - 18.2) ** 2) ** 0.5
        colors = surface.position * 0.0
        colors[:] = color
        colors[distance < 0.55] = (255, 214, 190)
        return colors

    return paint


def pedestal(texture):
    model = Model(texture)
    model.box("plate", (1.5, 0, 1.5), (14.5, 1.5, 14.5), DARK)

    for index, (x, z) in enumerate(((2.1, 2.1), (12.5, 2.1), (2.1, 12.5), (12.5, 12.5))):
        model.box(f"bolt_{index}", (x, 1.5, z), (x + 1.4, 2.1, z + 1.4), BOLT, share="bolt")

    model.box("foot", (3.4, 1.5, 3.4), (12.6, 3.0, 12.6), PAINT)
    model.box("column", (4.4, 3.0, 4.4), (11.6, 8.2, 11.6), PAINT)
    model.box("stripe", (4.3, 6.6, 4.3), (11.7, 7.4, 11.7), STRIPE)
    model.box("cabinet", (5.4, 3.4, 11.6), (10.6, 6.4, 12.8), DARK)
    model.box("cable", (7.4, 1.5, 12.8), (8.6, 4.6, 13.8), CABLE)
    model.drum("bearing", (8, 0, 8), 4.3, 8.2, 9.4, STEEL, axis="y", sides=16)
    return model


def yoke(texture):
    model = Model(texture)
    model.drum("turntable", (8, 0, 8), 3.8, 9.4, 10.4, DARK, axis="y", sides=16)
    model.box("crossbar", (3.4, 10.4, 5.6), (12.6, 11.8, 10.4), PAINT)

    for index, x in enumerate((3.4, 11.2)):
        model.box(f"arm_{index}", (x, 11.8, 6.2), (x + 1.4, PIVOT + 1.6, 9.8), PAINT, share="arm")
        cap = x - 0.4 if index == 0 else x + 1.4
        model.box(f"cap_{index}", (cap, PIVOT - 0.9, 7.1), (cap + 0.4, PIVOT + 0.9, 8.9), BOLT, share="cap")

    model.box("ammunition", (0.2, 11.4, 4.6), (3.4, 16.0, 11.4), AMMUNITION)
    model.box("lid", (0.0, 16.0, 4.4), (3.4, 16.6, 11.6), AMMUNITION)
    model.box("latch", (1.2, 14.6, 4.3), (2.2, 16.0, 4.6), BOLT)
    model.box("sensor_foot", (12.6, 13.4, 6.8), (13.6, 16.4, 9.2), DARK)
    model.box("sensor", (12.4, 16.4, 5.0), (15.2, 20.0, 10.6), DARK)
    model.box("sensor_hood", (12.2, 20.0, 3.8), (15.4, 20.4, 10.8), PAINT)
    model.box("lens", (12.9, 17.3, 4.7), (14.7, 19.1, 5.0), glow((212, 34, 22)))
    return model


def cradle(texture):
    model = Model(texture)

    for index, x in enumerate((4.8, 10.0)):
        model.box(f"rail_{index}", (x, PIVOT - 2.0, 3.4), (x + 1.2, PIVOT - 0.4, 12.4), STEEL, share="rail")
        trunnion = 4.6 if index == 0 else 10.8
        model.box(f"trunnion_{index}", (trunnion, PIVOT - 0.7, 7.3), (trunnion + 0.6, PIVOT + 0.7, 8.7), BOLT, share="trunnion")

    model.box("clamp", (4.8, PIVOT - 2.4, 2.4), (11.2, PIVOT - 0.8, 3.4), DARK)
    return model


def main():
    texture = Texture("block/gun/gun_turret", size=128, density=2)
    base, turning, tilting = pedestal(texture), yoke(texture), cradle(texture)
    texture.reserve(base, turning, tilting)
    print(base.save("gun/gun_turret"))
    print(turning.save("gun/gun_turret_yoke"))
    print(tilting.save("gun/gun_turret_cradle"))

    inventory = Model(texture)
    inventory.extend(base, turning, tilting)
    print(inventory.save("gun/gun_turret_inventory"))
    print(texture.save())
    facing_blockstate("gun_turret", "gun/gun_turret", faces_player=False)
    item_model("gun_turret", "gun/gun_turret_inventory")


if __name__ == "__main__":
    main()
