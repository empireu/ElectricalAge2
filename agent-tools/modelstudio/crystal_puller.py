"""Model and menu of the crystal puller, two blocks high. The front faces south.

The crystal grows out of the melt in the lower chamber and rises into the column. The game turns and stretches it.

python agent-tools/modelstudio/crystal_puller.py
"""

import materials as m
from menu import SLOT, Menu
from studio import Model, Texture, item_model

AXIS = (8, 0, 8)
SHELL_COLOR = (188, 194, 198)
FRAME = m.metal(m.DARK_IRON, grime=0.2)
CASTING = m.metal(m.IRON, grime=0.2)
SHELL = m.metal(SHELL_COLOR, grime=0.1, settle=0.05)
SHELL_RIM = m.metal(SHELL_COLOR, grime=0.1, edges=False, settle=0.0)
GRAPHITE = m.metal((44, 44, 48), grime=0.12, edges=False, settle=0.0)
QUARTZ = m.metal((196, 200, 196), grime=0.06, rough=0.03, edges=False, settle=0.0)
COPPER = m.metal(m.COPPER, grime=0.16, edges=False)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
DRIVE = m.metal((44, 74, 128), grime=0.14, settle=0.05)
HOT = m.metal((255, 255, 255), grime=0.04, rough=0.04, edges=False, settle=0.0)
STEEL = m.brushed(m.STEEL, "y")

SCREEN = [
    "kkkkkkkk",
    "k......k",
    "k....g.k",
    "k..gg.gk",
    "k.g....k",
    "kkkkkkkk",
]

SCREEN_COLORS = {"k": (24, 26, 28), ".": (20, 48, 38), "g": (120, 226, 132)}


def silicon(surface):
    """Dark metal that still glows where it left the melt."""
    height = (surface.position[..., 1] / 13.0).clip(0, 1)[..., None]
    streaks = 1.0 + surface.random.uniform(-0.08, 0.08, surface.width)[None, :, None]
    cold, hot = m.np.array((112, 120, 140.0)), m.np.array((255, 140, 50.0))
    glow = (1.0 - height * 2.6).clip(0, 1)
    colors = (cold * (1 - glow) + hot * glow) * streaks
    alpha = m.np.full((*colors.shape[:2], 1), 255.0)
    return m.np.concatenate([colors.clip(0, 255), alpha], axis=2)


def body(texture):
    model = Model(texture)
    model.box("plinth", (1, 0, 1.4), (15, 1.4, 14.8), FRAME)

    model.box("chamber_back", (2.4, 1.4, 2.4), (13.6, 13, 4), SHELL)
    model.box("chamber_left", (2.4, 1.4, 4), (4, 13, 13.6), SHELL, share="chamber_side")
    model.box("chamber_right", (12, 1.4, 4), (13.6, 13, 13.6), SHELL, share="chamber_side")
    model.box("chamber_bottom", (4, 1.4, 4), (12, 3, 13.6), SHELL)
    model.box("chamber_top", (4, 11.6, 4), (12, 13, 13.6), SHELL)
    model.box("lining_back", (4, 3, 4), (12, 11.6, 4.5), GRAPHITE, omit=("north",))
    model.box("lining_left", (4, 3, 4.5), (4.5, 11.6, 12.4), GRAPHITE, omit=("west",), share="lining")
    model.box("lining_right", (11.5, 3, 4.5), (12, 11.6, 12.4), GRAPHITE, omit=("east",), share="lining")
    model.box("lining_bottom", (4.5, 3, 4.5), (11.5, 3.4, 12.4), GRAPHITE, omit=("down",))

    for name, low, high in (
        ("low", (4, 3, 12.6), (12, 4, 13.8)), ("high", (4, 10.6, 12.6), (12, 11.6, 13.8)),
        ("left", (4, 4, 12.6), (4.9, 10.6, 13.8)), ("right", (11.1, 4, 12.6), (12, 10.6, 13.8)),
    ):
        model.box(f"window_{name}", low, high, CASTING, share=f"window_{name[0] in 'lr' and name in ('left', 'right')}")

    for name, x, y in (("a", 4.15, 3.2), ("b", 11.25, 3.2), ("c", 4.15, 10.8), ("d", 11.25, 10.8)):
        model.box(f"window_bolt_{name}", (x, y, 13.8), (x + 0.6, y + 0.6, 14.1), BOLT, omit=("north",), share="window_bolt")

    model.box("pedestal", (6.8, 3.4, 6.8), (9.2, 4.2, 9.2), GRAPHITE)
    crucible = m.radial(AXIS, "y", [(2.8, 0.3), (3.3, 1.0)], (196, 200, 196), rim=QUARTZ)
    model.drum("crucible", (8, 0, 8), 3.1, 4.2, 7.6, crucible, axis="y", sides=8)

    for index, y in enumerate((4.6, 7.2, 9.8)):
        model.box(f"cooling_left_{index}", (1.8, y, 3.4), (2.4, y + 0.7, 12.6), COPPER, omit=("east",), share="cooling")
        model.box(f"cooling_right_{index}", (13.6, y, 3.4), (14.2, y + 0.7, 12.6), COPPER, omit=("west",), share="cooling")

    model.box("cooling_riser_left", (1.6, 3.6, 3), (2.4, 11.4, 3.8), COPPER, share="riser")
    model.box("cooling_riser_right", (13.6, 3.6, 3), (14.4, 11.4, 3.8), COPPER, share="riser")

    flange = m.radial(AXIS, "y", [(4.6, 1.0)], SHELL_COLOR, rim=SHELL_RIM)
    model.drum("flange", (8, 0, 8), 4.6, 13, 14, flange, axis="y")

    for name, x, z in (("a", 5.2, 5.2), ("b", 10.1, 5.2), ("c", 5.2, 10.1), ("d", 10.1, 10.1)):
        model.box(f"flange_bolt_{name}", (x, 13.9, z), (x + 0.7, 14.4, z + 0.7), BOLT, share="flange_bolt")

    model.box("column_back", (5, 14, 5), (11, 26.6, 5.7), SHELL)
    model.box("column_left", (5, 14, 5.7), (5.7, 26.6, 11), SHELL, share="column_side")
    model.box("column_right", (10.3, 14, 5.7), (11, 26.6, 11), SHELL, share="column_side")
    model.box("column_sill", (5.7, 14, 10.3), (10.3, 15, 11), SHELL)
    model.box("column_head", (5.7, 25.6, 10.3), (10.3, 26.6, 11), SHELL)
    model.box("column_band", (4.7, 19.8, 4.7), (11.3, 20.6, 5.7), CASTING, omit=("south",))
    model.box("column_band_left", (4.7, 19.8, 5.7), (5.7, 20.6, 11.3), CASTING, omit=("east",), share="band")
    model.box("column_band_right", (10.3, 19.8, 5.7), (11.3, 20.6, 11.3), CASTING, omit=("west",), share="band")

    model.drum("cap", (8, 0, 8), 3.9, 26.6, 27.6, m.radial(AXIS, "y", [(4.0, 1.0)], SHELL_COLOR, rim=SHELL_RIM), axis="y")
    model.box("drive", (5.6, 27.6, 5.2), (10.4, 30.6, 10.8), DRIVE)
    model.box("drive_vents", (6, 28.1, 10.8), (10, 30.1, 11), m.fins(m.DARK_IRON, 2), omit=("north",))
    model.drum("drive_wheel", (8, 0, 8), 1.6, 30.6, 31.4, m.radial(AXIS, "y", [(0.6, 0.6), (1.8, 1.0)], m.BRASS), axis="y", sides=8)

    model.box("conduit_low", (12.4, 13, 5), (13.2, 28.6, 5.8), FRAME)
    model.box("conduit_high", (10.4, 28.6, 5), (13.2, 29.4, 5.8), FRAME)
    screen = m.decal(m.metal((206, 208, 200), grime=0.06, settle=0.0), SCREEN, SCREEN_COLORS, ("south",), offset=(1, 1))
    model.box("panel_arm", (11, 16.4, 8), (12.4, 17.2, 8.8), FRAME)
    model.box("panel", (11.4, 14.8, 8.8), (15.6, 18.8, 10), m.by_face(m.metal((206, 208, 200), grime=0.06, settle=0.0), south=screen))

    for name, x in (("left", 0), ("right", 14.6)):
        model.box(f"contact_{name}", (x, 0, 7), (x + 1.4, 1.6, 9), COPPER, omit=("down",), share="contact")

    model.box("signal_terminal", (7, 0, 0), (9, 1.6, 1), m.metal(m.ORANGE, edges=False, settle=0.0))
    model.box("signal_conduit", (7.4, 0.4, 0.9), (8.6, 1.2, 1.9), FRAME)
    return model


def melt(texture):
    """Glows with the temperature of the melt."""
    model = Model(texture)
    surface = m.radial(AXIS, "y", [(1.4, 0.92), (2.0, 1.0), (2.8, 0.94)], (255, 255, 255), grime=0.0, rim=HOT)
    model.drum("melt", (8, 0, 8), 2.7, 7.5, 7.8, surface, axis="y", sides=8)

    for index, (x, z) in enumerate(((4.7, 5.4), (4.7, 8.2), (10.7, 5.4), (10.7, 8.2), (6.4, 4.6), (8.6, 4.6))):
        model.box(f"heater_{index}", (x, 3.6, z), (x + 0.6, 8.8, z + 0.6), HOT, share="heater")

    return model


def crystal(texture):
    model = Model(texture)
    model.drum("crystal", (8, 0, 8), 1.9, 0, 13, silicon, axis="y", omit=("down",))
    return model


def shoulder(texture):
    model = Model(texture)
    face = m.radial(AXIS, "y", [(2.0, 1.0)], (112, 120, 140))
    model.drum("shoulder_low", (8, 0, 8), 1.4, 0, 0.5, face, axis="y", sides=8)
    model.drum("shoulder_high", (8, 0, 8), 0.8, 0.5, 1.0, face, axis="y", sides=8)
    return model


def rod(texture):
    """One block high in the game, because it is stretched up to the head."""
    model = Model(texture)
    model.box("rod", (7.7, 0, 7.7), (8.3, 16, 8.3), STEEL)
    return model


def draw_menu():
    menu = Menu()
    menu.recess(9, 16, 10, 42)
    menu.slots(62, 18, 1, 1)
    menu.slots(62, 38, 1, 1)
    menu.slots(152, 28, 1, 1)
    menu.recess(83, 44, 30, 5)
    menu.arrow(84, 28, SLOT, length=28)
    menu.arrow(176, 42, (255, 150, 60, 255), length=28)
    menu.player_slots()

    for y in range(40):
        blend = 1 - y / 39
        red = int(110 + 145 * min(1, blend * 1.6))
        green = int(24 + 190 * max(0, blend - 0.25))
        menu.draw.rectangle((176, y, 183, y), fill=(red, green, int(20 + 80 * max(0, blend - 0.5)), 255))

    menu.save("crystal_puller")


def main():
    texture = Texture("block/crystal_puller/crystal_puller", size=256)
    parts = {"body": body(texture), "melt": melt(texture), "crystal": crystal(texture), "shoulder": shoulder(texture), "rod": rod(texture)}

    for name, model in parts.items():
        print(model.save(f"crystal_puller/{name}"))

    inventory = Model(texture)
    inventory.extend(parts["body"], parts["melt"], scale=0.55, offset=(3.6, 0, 3.6))
    print(inventory.save("crystal_puller/inventory"))
    print(texture.save())
    draw_menu()


if __name__ == "__main__":
    main()
    item_model("crystal_puller", "crystal_puller/inventory")
