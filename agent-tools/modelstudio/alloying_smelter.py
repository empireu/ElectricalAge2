"""Model of the alloying smelter: a brick hearth with its fire door in the south, a crucible on top and a chimney behind it.

python agent-tools/modelstudio/alloying_smelter.py
"""

import numpy as np

import materials as m
from studio import DISPLAY, Model, Texture, facing_blockstate, item_model

CRUCIBLE = (8, 12, 9.4)
FRAME = m.metal(m.DARK_IRON, grime=0.22)
STONE = m.metal((112, 110, 106), grime=0.24, rough=0.06)
CLAY = m.metal((142, 96, 70), grime=0.24, rough=0.05, edges=False, settle=0.2)
SOOT = m.metal((44, 40, 40), grime=0.3, edges=False, settle=0.0)
BOLT = m.metal(m.PALE, edges=False, settle=0.0)
FIRE = (255, 160, 48)
MELT = (255, 186, 74)
COALS = (70, 40, 32)
COLD_MELT = (126, 112, 92)
BRICK_COLORS = np.array([(150, 74, 54), (162, 84, 60), (138, 66, 50), (156, 88, 68)], dtype=float)


def bricks(surface):
    """Courses of 2 pixels with mortar between them, which continue around the corners."""
    across = surface.position[..., 0] if surface.face in ("north", "south", "up", "down") else surface.position[..., 2]
    along = surface.position[..., 2] if surface.face in ("up", "down") else surface.position[..., 1]
    course = np.floor(along / 2.0)
    shifted = across + 2.0 * (course % 2)
    brick = np.floor(shifted / 4.0)
    pick = ((course * 7 + brick * 13 + 3) % len(BRICK_COLORS)).astype(int)
    colors = BRICK_COLORS[pick] * (1.0 + m.grain(surface, 0.07))[..., None]
    mortar = (along - course * 2.0 < 0.5) | (shifted - brick * 4.0 < 0.5)
    colors[mortar] = np.array((104, 92, 84), dtype=float)
    return colors


def smelter(texture, is_lit):
    model = Model(texture)
    glow = "lit" if is_lit else "cold"
    fire = m.metal(FIRE if is_lit else COALS, grime=0.4, rough=0.12, edges=False, settle=0.0)
    melt = m.metal(MELT if is_lit else COLD_MELT, grime=0.2, rough=0.05, edges=False, settle=0.0)
    model.box("plinth", (0.4, 0, 0.4), (15.6, 2, 15.6), STONE)
    model.box("hearth", (1.4, 2, 1.4), (14.6, 9.6, 14), bricks)
    model.box("slab", (0.8, 9.6, 0.8), (15.2, 11, 14.6), STONE)

    for name, x, z in (("a", 1, 1), ("b", 13.4, 1), ("c", 1, 12.8), ("d", 13.4, 12.8)):
        model.box(f"corner_{name}", (x, 2, z), (x + 1.6, 9.6, z + 1.6), FRAME, share="corner")

    model.box("strap", (0.9, 5.6, 0.9), (15.1, 6.5, 14.5), m.metal(m.DARK_IRON, grime=0.2, rivets=5))

    model.box("door_frame", (3.8, 2.4, 14), (12.2, 9, 14.9), FRAME)
    model.box(f"fire_{glow}", (4.8, 3.4, 14.9), (11.2, 7.8, 15.05), fire)

    for index in range(5):
        x = 5.05 + index * 1.32
        model.box(f"bar_{index}", (x, 3.2, 15), (x + 0.6, 8, 15.5), SOOT, share="bar")

    model.box("lintel", (4.2, 7.8, 14.9), (11.8, 8.7, 15.8), FRAME)
    model.box("sill", (4.2, 2.6, 14.9), (11.8, 3.4, 15.9), FRAME)

    model.drum("crucible", CRUCIBLE, 4.4, 11, 13.8, m.radial(CRUCIBLE, "y", [(3.4, 0.5), (4.8, 1.0)], (142, 96, 70), rim=CLAY), axis="y", sides=16)
    model.drum("crucible_lip", CRUCIBLE, 4.8, 13.8, 14.6, m.radial(CRUCIBLE, "y", [(3.5, 0.6), (5.2, 1.05)], (142, 96, 70), rim=CLAY), axis="y", sides=16)
    surface = m.radial(CRUCIBLE, "y", [(1.4, 1.05), (2.6, 0.95), (3.8, 0.82)], MELT if is_lit else COLD_MELT, grime=0.02)
    model.drum(f"melt_{glow}", CRUCIBLE, 3.5, 14.55, 14.72, surface, axis="y", sides=16)
    model.box("spout", (7.1, 13.4, 13.6), (8.9, 14.4, 15.2), CLAY)
    model.box("hook_right", (2.4, 11, 8.6), (3.4, 14, 10.2), FRAME, share="hook")
    model.box("hook_left", (12.6, 11, 8.6), (13.6, 14, 10.2), FRAME, share="hook")

    model.box("chimney", (5, 11, 1), (11, 15, 4.4), bricks)
    model.box("chimney_cap", (4.5, 15, 0.6), (11.5, 16, 4.8), m.by_face(STONE, up=STONE))
    model.box("chimney_hole", (6, 15.98, 1.6), (10, 16.02, 3.8), SOOT)
    return model


def main():
    texture = Texture("block/alloying_smelter/alloying_smelter", size=256, density=2)
    parts = {"alloying_smelter": smelter(texture, False), "alloying_smelter_lit": smelter(texture, True)}
    texture.reserve(*parts.values())

    for name, model in parts.items():
        print(model.save(f"alloying_smelter/{name}", DISPLAY))

    print(texture.save())
    facing_blockstate("alloying_smelter", "alloying_smelter/alloying_smelter", "alloying_smelter/alloying_smelter_lit")
    item_model("alloying_smelter", "alloying_smelter/alloying_smelter")


if __name__ == "__main__":
    main()
