"""Structure templates of the workshop, one for each type of village. The open front looks toward positive z.

python agent-tools/structures/village_workshop.py
"""

import gzip
import pathlib
import struct

DATA_VERSION = 3465
WIDTH = 9
LEFT, RIGHT, BACK, FRONT, YARD = 1, 7, 0, 6, 7
CENTER = 4
WALL_HEIGHT = 3
OUTPUT = pathlib.Path(__file__).resolve().parents[2] / "src/main/resources/data/eln2/structures/village"
AIR = ("minecraft:air", {})


def tag_string(text):
    data = text.encode("utf-8")
    return struct.pack(">H", len(data)) + data


def payload(value):
    if isinstance(value, int):
        return 3, struct.pack(">i", value)
    if isinstance(value, str):
        return 8, tag_string(value)
    if isinstance(value, dict):
        parts = []
        for key, child in value.items():
            kind, data = payload(child)
            parts.append(bytes([kind]) + tag_string(key) + data)
        return 10, b"".join(parts) + b"\0"
    children = [payload(child) for child in value]
    kind = children[0][0] if children else 0
    return 9, bytes([kind]) + struct.pack(">i", len(children)) + b"".join(data for _, data in children)


def block(name, **properties):
    return "minecraft:" + name, properties


def log(name, axis="y"):
    return block(name, axis=axis)


def slab(name, half):
    return block(name, type=half, waterlogged="false")


def stairs(name, facing):
    return block(name, facing=facing, half="bottom", shape="straight", waterlogged="false")


def pane(name, axis):
    along_x, along_z = str(axis == "x").lower(), str(axis == "z").lower()
    return block(name, east=along_x, west=along_x, north=along_z, south=along_z, waterlogged="false")


class Building:
    def __init__(self):
        self.blocks = {}

    def set(self, x, y, z, state, data=None):
        self.blocks[x, y, z] = (state, data)

    def fill(self, xs, ys, zs, state):
        for x in xs:
            for y in ys:
                for z in zs:
                    self.set(x, y, z, state)

    def save(self, path):
        palette, blocks = [], []
        first = [min(position[axis] for position in self.blocks) for axis in range(3)]
        size = [max(position[axis] for position in self.blocks) - first[axis] + 1 for axis in range(3)]
        for position, (state, data) in sorted(self.blocks.items(), key=lambda entry: (entry[1][1] is not None, entry[0])):
            if state not in palette:
                palette.append(state)
            entry = {"state": palette.index(state), "pos": [position[axis] - first[axis] for axis in range(3)]}
            if data is not None:
                entry["nbt"] = data
            blocks.append(entry)
        root = {
            "DataVersion": DATA_VERSION,
            "size": size,
            "palette": [{"Name": name, **({"Properties": properties} if properties else {})}
                        for name, properties in palette],
            "blocks": blocks,
            "entities": [],
        }
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(gzip.compress(b"\x0a\0\0" + payload(root)[1], mtime=0))


def span(first, last):
    return range(first, last + 1)


def shell(floor, base, wall, corner, beam, yard, window):
    building = Building()
    inside_x, inside_z = span(LEFT + 1, RIGHT - 1), span(BACK + 1, FRONT - 1)

    building.fill(span(LEFT, RIGHT), [0], span(BACK, FRONT), floor)
    building.fill(span(LEFT, RIGHT), span(1, WALL_HEIGHT), span(BACK, YARD), AIR)

    for y in span(1, WALL_HEIGHT):
        material = base if y == 1 else wall
        building.fill([LEFT, RIGHT], [y], inside_z, material)
        building.fill(inside_x, [y], [BACK], material)
        building.fill([LEFT + 1, RIGHT - 1], [y], [FRONT], material)
        building.fill([LEFT, RIGHT], [y], [BACK, FRONT], corner)

    building.fill([LEFT, RIGHT], [2], [3], window("z"))
    building.fill([CENTER, CENTER + 1], [2], [BACK], window("x"))

    building.fill(span(3, 5), [0], [YARD], yard)
    building.fill([2, 6], [0], [YARD], floor)
    building.fill(inside_x, [WALL_HEIGHT + 1], [FRONT], beam)
    return building


def furnish(building, counter):
    building.set(CENTER, WALL_HEIGHT, 3, block("lantern", hanging="true", waterlogged="false"))
    building.set(6, 1, 1, block("chest", facing="west", type="single", waterlogged="false"),
                 {"id": "minecraft:chest", "LootTable": "eln2:chests/village_workshop"})
    building.set(6, 1, 2, block("crafting_table"))
    building.fill([6], [1], [3, 4], counter)
    building.set(CENTER, 1, 3, ("eln2:village_workshop_staging", {"facing": "south"}))
    building.set(CENTER, 1, YARD, block("jigsaw", orientation="south_up"), {
        "id": "minecraft:jigsaw", "name": "minecraft:building_entrance", "target": "minecraft:building_entrance",
        "pool": "minecraft:empty", "joint": "aligned", "final_state": "minecraft:structure_void"})


def steep_roof(building, stair, ridge, gable, beam):
    for step in range(4):
        y = WALL_HEIGHT + step
        building.fill([step], [y], span(BACK, FRONT), stairs(stair, "east"))
        building.fill([WIDTH - 1 - step], [y], span(BACK, FRONT), stairs(stair, "west"))
        if step > 0:
            inner = span(step + 1, WIDTH - 2 - step)
            building.fill(inner, [y], span(BACK + 1, FRONT - 1), AIR)
            building.fill(inner, [y], [BACK, FRONT], gable)
    building.fill([CENTER], [WALL_HEIGHT + 4], span(BACK, FRONT), slab(ridge, "bottom"))
    building.fill(span(2, 6), [WALL_HEIGHT + 1], [3], beam)


def shallow_roof(building, cover, gable, beam):
    first = WALL_HEIGHT + 1
    building.fill(span(2, 6), [first], span(BACK + 1, FRONT - 1), AIR)
    building.fill(span(3, 5), [first + 1], span(BACK + 1, FRONT - 1), AIR)
    for left, y, half in ((0, first - 1, "top"), (1, first, "bottom"), (2, first, "top"), (3, first + 1, "bottom")):
        building.fill([left, WIDTH - 1 - left], [y], span(BACK, FRONT), slab(cover, half))
    building.fill([CENTER], [first + 1], span(BACK, FRONT), slab(cover, "top"))
    building.fill(span(2, 6), [first], [BACK, FRONT], gable)
    building.fill([CENTER], [first + 1], [BACK, FRONT], gable)
    building.fill(span(2, 6), [first], [3], beam)


def plains():
    building = shell(block("smooth_stone"), block("cobblestone"), block("oak_planks"), log("oak_log"),
                     log("stripped_oak_log", "x"), block("gravel"), lambda axis: pane("glass_pane", axis))
    steep_roof(building, "oak_stairs", "oak_slab", block("oak_planks"), log("stripped_oak_log", "x"))
    building.fill(span(2, 6), [WALL_HEIGHT + 1], [FRONT], log("stripped_oak_log", "x"))
    furnish(building, slab("oak_slab", "top"))
    return building


def taiga():
    building = shell(block("cobblestone"), block("mossy_cobblestone"), block("cobblestone"), log("spruce_log"),
                     log("stripped_spruce_log", "x"), block("coarse_dirt"), lambda axis: pane("glass_pane", axis))
    steep_roof(building, "spruce_stairs", "spruce_slab", block("spruce_planks"), log("stripped_spruce_log", "x"))
    building.fill(span(2, 6), [WALL_HEIGHT + 1], [FRONT], log("stripped_spruce_log", "x"))
    furnish(building, slab("spruce_slab", "top"))
    return building


def savanna():
    building = shell(block("smooth_stone"), block("orange_terracotta"), block("yellow_terracotta"),
                     log("acacia_log"), log("stripped_acacia_log", "x"), block("coarse_dirt"),
                     lambda axis: pane("glass_pane", axis))
    shallow_roof(building, "acacia_slab", block("acacia_planks"), log("stripped_acacia_log", "x"))
    furnish(building, slab("acacia_slab", "top"))
    return building


def snowy():
    building = shell(block("spruce_planks"), log("stripped_spruce_log", "y"), block("snow_block"),
                     log("spruce_log"), log("stripped_spruce_log", "x"), block("gravel"),
                     lambda axis: pane("glass_pane", axis))
    shallow_roof(building, "spruce_slab", block("spruce_planks"), log("stripped_spruce_log", "x"))
    furnish(building, slab("spruce_slab", "top"))
    return building


def desert():
    building = shell(block("smooth_sandstone"), block("cut_sandstone"), block("smooth_sandstone"),
                     block("cut_sandstone"), block("chiseled_sandstone"), block("sandstone"), lambda axis: AIR)
    top = WALL_HEIGHT + 1
    building.fill(span(LEFT, RIGHT), [top], span(BACK, FRONT), block("smooth_sandstone"))
    building.fill(span(LEFT + 1, RIGHT - 1), [top], [FRONT], block("chiseled_sandstone"))
    edge = slab("smooth_sandstone_slab", "bottom")
    building.fill(span(LEFT, RIGHT), [top + 1], [BACK, FRONT], edge)
    building.fill([LEFT, RIGHT], [top + 1], span(BACK, FRONT), edge)
    furnish(building, slab("smooth_sandstone_slab", "top"))
    return building


def main():
    for village in (plains, desert, savanna, snowy, taiga):
        path = OUTPUT / village.__name__ / "workshop.nbt"
        village().save(path)
        print(path)


if __name__ == "__main__":
    main()
