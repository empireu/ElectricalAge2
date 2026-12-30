"""Pixel-art icons, crop/wild plant block textures, blockstates, and HUD effect icons for Eln2Agriculture.

python agent-tools/modelstudio/agriculture_assets.py
"""

import json
from pathlib import Path

from PIL import Image

from pixel_icons import parse, pixels
from studio import ASSETS

ITEM_TEXTURES = ASSETS / "eln2/textures/item"
BLOCK_TEXTURES = ASSETS / "eln2/textures/block/crops"
EFFECT_TEXTURES = ASSETS / "eln2/textures/mob_effect"
ITEM_MODELS = ASSETS / "eln2/models/item"
BLOCK_MODELS = ASSETS / "eln2/models/block/crops"
BLOCKSTATES = ASSETS / "eln2/blockstates"

STAGE_BY_AGE = (0, 0, 1, 1, 2, 2, 2, 3)


def save_image(path: Path, image: Image.Image):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)


def write_json(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=4) + "\n", encoding="utf-8", newline="\n")


def write_generated_item(name: str):
    write_json(
        ITEM_MODELS / f"{name}.json",
        {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": f"eln2:item/{name}"},
        },
    )


def render_grid(rows, colors):
    height = len(rows)
    width = len(rows[0])
    image = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        assert len(row) == width, f"Row {y} width {len(row)} != {width}"
        for x, ch in enumerate(row):
            if ch == ".":
                continue
            image.putpixel((x, y), parse(colors[ch]))
    return image


def stamp(image, rows, x, y, colors):
    for row, line in enumerate(rows):
        for column, character in enumerate(line):
            if character != ".":
                image.putpixel((x + column, y + row), parse(colors[character]))


def outlined(image, color):
    result = image.copy()
    for y in range(image.height):
        for x in range(image.width):
            if image.getpixel((x, y))[3] == 0:
                neighbors = ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))
                if any(
                    0 <= a < image.width and 0 <= b < image.height and image.getpixel((a, b))[3] for a, b in neighbors
                ):
                    result.putpixel((x, y), parse(color))
    return result


SEED_SHAPES = {
    "rising": ("..kkk", ".kHLk", "kHLMk", "kLMk.", ".kk.."),
    "falling": ("kkk..", "kHLk.", "kLLMk", ".kMMk", "..kk."),
    "flat": (".kkk.", "kHLLk", "kLMMk", ".kkk."),
    "round": (".kk.", "kHLk", "kLMk", ".kk."),
}


def scattered_seeds(places, **colors):
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for shape, x, y in places:
        stamp(image, SEED_SHAPES[shape], x, y, colors)
    return image


def draw_coffee_beans():
    return pixels(
        [
            "................",
            "......kkkk......",
            "....kkBBbbkk....",
            "...kBBhBkBbbk...",
            "...kBhBBkbbbk...",
            "...kBBBkBbbk....",
            "....kBBkbbk.....",
            ".....kkkk..kkk..",
            ".........kkBBbk.",
            "..kkkk..kBBhBbk.",
            ".kBBhbk.kBBkBbk.",
            ".kBBkbk.kBBkbbk.",
            ".kBkbkk..kBkbk..",
            "..kkkk....kkk...",
            "................",
            "................",
        ],
        k="2b170b",
        B="6e3f20",
        b="4c2a14",
        h="9c6138",
    )


LONG_SEED_PLACES = (
    ("rising", 1, 1), ("falling", 8, 0), ("flat", 5, 6), ("rising", 11, 6), ("falling", 0, 9), ("flat", 8, 11),
)


def draw_flax_seeds():
    return scattered_seeds(LONG_SEED_PLACES, k="43210e", H="f0c083", L="bd7b3b", M="8c5325")


def draw_ephedra_seeds():
    return scattered_seeds(LONG_SEED_PLACES, k="231c17", H="a8906a", L="5f4c37", M="b5402c")


def draw_rapeseed():
    image = scattered_seeds(
        (
            ("round", 1, 3), ("round", 5, 6), ("round", 0, 8), ("round", 10, 8), ("round", 4, 11), ("round", 8, 12),
            ("round", 12, 12), ("round", 5, 1),
        ),
        k="17100f", H="b59a94", L="5d4746", M="38292c",
    )
    stamp(
        image,
        ("..oo...", ".oYYo..", "oYYoYYo", "oYyGyYo", ".oyoyo.", "..oYo..", "...o..."),
        9, 0,
        dict(o="9c6a0c", Y="ffe95c", y="f2bf22", G="7f9f2f"),
    )
    return image


def draw_ephedra_herb():
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    stems = (
        ((7, 12), (2, 4)), ((7, 12), (4, 2)), ((8, 12), (7, 1)), ((8, 12), (9, 3)), ((8, 12), (11, 1)),
        ((9, 12), (13, 4)), ((7, 12), (5, 15)), ((8, 12), (8, 15)), ((9, 12), (11, 15)),
    )
    for index, ((start_x, start_y), (end_x, end_y)) in enumerate(stems):
        steps = max(abs(end_x - start_x), abs(end_y - start_y))
        for step in range(steps + 1):
            x = round(start_x + (end_x - start_x) * step / steps)
            y = round(start_y + (end_y - start_y) * step / steps)
            color = "d3cf7c" if step % 4 == 3 else ("5f9e46" if index % 2 else "8bc463")
            image.putpixel((x, y), parse(color))
    for x, y in ((2, 4), (7, 1), (13, 4), (10, 5), (5, 5)):
        image.putpixel((x, y), parse("e2553a"))
        image.putpixel((x, y + 1), parse("a8321f"))
    for x in range(6, 11):
        image.putpixel((x, 11), parse("e4d3a4"))
        image.putpixel((x, 12), parse("a98b56"))
    return outlined(image, "1f3318")


def draw_flax_fiber():
    return pixels(
        [
            ".............kk.",
            "...........kkHLk",
            "..........kHLHMk",
            ".........kLHLMk.",
            ".......kkHLMDk..",
            "......kttMLMk...",
            ".....kHLttDk....",
            "....kHLHLttk....",
            "...kHLMLHMDk....",
            "..kHLHLMLMDk....",
            "..kLHLMLHMDk....",
            ".kHLMLHLMDk.....",
            ".kLMLHMLMDk.....",
            ".kMLkLMkMk......",
            "..kk.kk.k.......",
            "................",
        ],
        k="54431f",
        H="fbf0c6",
        L="e5cf92",
        M="c4a865",
        D="967a42",
        t="8a4f2c",
    )


def draw_flax_cloth():
    return pixels(
        [
            "................",
            "................",
            ".......kk.......",
            ".....kkHHkk.....",
            "...kkHHLLLLkk...",
            ".kkHLLwLLwLLLkk.",
            "kHHLwLLwLLwLLLLk",
            "kkkLLwLLwLLLLkkk",
            "kMDkkLLwLLLkkDdk",
            "kkMMDkkLLkkDDdkk",
            "kMkkMMDkkDDdkkdk",
            "kMMMkkMDDdkkDDdk",
            ".kkMMMkkkkDDdkk.",
            "...kkMMDDdDkk...",
            ".....kkMdkk.....",
            ".......kk.......",
        ],
        k="4d412b",
        H="fffaeb",
        L="ece1c6",
        w="d9caa4",
        M="d2c19a",
        D="b09c70",
        d="8f7b52",
    )


def draw_soybean():
    return pixels(
        [
            "................",
            "...........kkk..",
            ".........kkGgGk.",
            "........kGyygGk.",
            ".......kGyhyGk..",
            "......kGGyyGGk..",
            ".....kGyygGGk...",
            "....kGyhyGGk....",
            "...kGGyyGGk.....",
            "..kGyygGGk.kkk..",
            ".kGyhyGGk.khyyk.",
            ".kGyyGGk..kyyYk.",
            ".kgGGGk...kyYYk.",
            "..kkkk.....kkk..",
            "................",
            "................",
        ],
        k="24380f",
        g="4f7f2a",
        G="7fb545",
        y="e5cf86",
        h="fff3c4",
        Y="b99a4f",
    )


def draw_press_cake():
    return pixels(
        [
            "................",
            "................",
            ".....kkkkkk.....",
            "...kkHHHHHHkk...",
            "..kHHybHyybHHk..",
            ".kHyybyyybyyyLk.",
            ".kHbyyyHbyyybLk.",
            ".kLyybyyyyHyyLk.",
            ".kDLyyybyyybLDk.",
            ".kdDLLLLLLLLDdk.",
            ".kDddDDDDDDddDk.",
            ".kdDDddDddDDDdk.",
            "..kkDdDDdDDdkk..",
            "....kkkkkkkk....",
            "................",
            "................",
        ],
        k="33220d",
        H="f0cd83",
        y="d0a050",
        b="a3732f",
        L="b98a42",
        D="82591f",
        d="634214",
    )


def draw_quicklime():
    return pixels(
        [
            "................",
            "................",
            "......kkkk......",
            ".....kHHLLkk....",
            "....kHHLLMMDk...",
            "....kHLLMMDDk...",
            "..kkkLLMMDDkkk..",
            ".kHHLkkMDkkHLLk.",
            "kHHLLMDkkHHLLMDk",
            "kHLLMMDkHHLLMMDk",
            "kLLMMDDkHLLMMDDk",
            ".kkMDDkkkLMMDkk.",
            ".wHkkkwHwkkkkHw.",
            "wHwwHwwwHwwHwwwH",
            "..www.wwwww.ww..",
            "................",
        ],
        k="5b5d66",
        H="ffffff",
        L="eceff2",
        M="cfd4da",
        D="a7aeb8",
        w="dfe2e6",
    )


def draw_thermos(light, middle, dark, drink=None):
    if drink is None:
        top = [
            ".....kkkkk......",
            "....koNNnnk.....",
            "....koNNnnk.....",
            "....kNNnnnk.....",
            "...kkkkkkkkk....",
        ]
        drink_colors = {}
    else:
        top = [
            "......s...s.....",
            ".....s...s......",
            "......s...s.....",
            "....kkkkkkk.....",
            "...kHtttTTDk....",
        ]
        drink_colors = dict(t=drink[0], T=drink[1])

    return pixels(
        top + [
            "...kHLLMMMDk....",
            "...kHLLMMMDkkk..",
            "...kaabbbcckNnk.",
            "...kaabbbcckknk.",
            "...kaabbbcck.nk.",
            "...kaabbbcckknk.",
            "...kHLLMMMDkNnk.",
            "...kHLLMMMDkkk..",
            "...kHLLMMMDk....",
            "...kLMMMMDDk....",
            "....kkkkkkk.....",
        ],
        k="1d2129",
        H="f4f7fa",
        L="c5ccd5",
        M="929ba7",
        D="5d6571",
        n="343943",
        N="4d5462",
        o="6f7888",
        s="f0f3f6",
        a=light,
        b=middle,
        c=dark,
        **drink_colors,
    )


def draw_dynamite():
    return pixels(
        [
            "...........o....",
            "..........oWo...",
            ".........f.o....",
            ".......ff.......",
            "......f.........",
            "..kkk.fkk.kkk...",
            ".kpqqkpqqkpqqk..",
            ".kHRdkHRdkHRdk..",
            ".kHRdkHRdkHRdk..",
            ".kttttttttttTk..",
            ".kTTTTTTTTTTSk..",
            ".kHRdkHRdkHRdk..",
            ".kHRdkHRdkHRdk..",
            ".kHRdkHRdkHRdk..",
            ".kpqqkpqqkpqqk..",
            "..kkk.kkk.kkk...",
        ],
        k="2b0d0a",
        H="ff7a5c",
        R="d8342a",
        d="96201c",
        p="fff0c9",
        q="cfae72",
        t="6d6558",
        T="4c463d",
        S="332e28",
        f="8d8068",
        o="ff9e2b",
        W="fff7b0",
    )


def build_item_icons():
    icons = {
        "coffee_beans": draw_coffee_beans(),
        "ephedra_seeds": draw_ephedra_seeds(),
        "ephedra_herb": draw_ephedra_herb(),
        "flax_seeds": draw_flax_seeds(),
        "flax_fiber": draw_flax_fiber(),
        "flax_cloth": draw_flax_cloth(),
        "rapeseed": draw_rapeseed(),
        "soybean": draw_soybean(),
        "press_cake": draw_press_cake(),
        "quicklime": draw_quicklime(),
        "thermos": draw_thermos("dfe4ea", "a9b1bc", "6f7783"),
        "water_thermos": draw_thermos("8fd0ff", "3f8fe0", "245d9f"),
        "unbrewed_coffee_thermos": draw_thermos("a98a68", "7c5f45", "54402e"),
        "unbrewed_ephedra_thermos": draw_thermos("a3b58f", "728a5f", "4c5f3f"),
        "coffee_thermos": draw_thermos("d18a4c", "94531f", "5e3210", ("8a5128", "4c2810")),
        "ephedra_thermos": draw_thermos("a6e36f", "5fae3a", "3a7522", ("b9d95c", "7fa336")),
        "dynamite": draw_dynamite(),
    }

    for name, image in icons.items():
        save_image(ITEM_TEXTURES / f"{name}.png", image)
        write_generated_item(name)


class Plant:
    def __init__(self):
        self.image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))

    def dot(self, x, y, color, covers=True):
        if 0 <= x < 16 and 0 <= y < 16 and (covers or self.image.getpixel((x, y))[3] == 0):
            self.image.putpixel((x, y), parse(color))

    def stem(self, base, top, height, colors):
        points = []
        for step in range(height):
            share = step / max(1, height - 1)
            x = round(base + (top - base) * share ** 1.6)
            y = 15 - step
            self.dot(x, y, colors[step % len(colors)])
            points.append((x, y))
        return points

    def stamp(self, x, y, rows, colors):
        for row, line in enumerate(rows):
            for column, character in enumerate(line):
                if character != ".":
                    self.dot(x + column - len(line) // 2, y + row - len(rows) + 1, colors[character])


def draw_flax_plant(stage):
    plant = Plant()
    light, middle, dark = "7fae5a", "5b8c42", "3f6b31"
    stems = ((1, 1, 11), (3, 4, 14), (5, 5, 10), (7, 6, 15), (9, 10, 12), (11, 11, 15), (13, 13, 11), (14, 15, 13))
    for index, (base, top, full_height) in enumerate(stems):
        height = max(2, round(full_height * (0.28, 0.55, 0.85, 1.0)[stage]) - index % 2 * (stage == 0))
        points = plant.stem(base, top, height, (dark, middle, middle))
        for step, (x, y) in enumerate(points):
            if stage and step % 3 == index % 3 and 1 < step < height - 2:
                side = 1 if (step + index) % 2 else -1
                plant.dot(x + side, y - 1, light, covers=False)
        x, y = points[-1]
        if stage == 2:
            plant.dot(x, y - 1, "6d9fe0" if index % 3 == 0 else light)
        if stage == 3 and index % 4 != 2:
            plant.dot(x, y, "f4efb8")
            for offset_x, offset_y, color in ((0, -1, "b9d6ff"), (-1, 0, "8bb8f5"), (1, 0, "6b9ae6"), (0, 1, "5684d2")):
                plant.dot(x + offset_x, y + offset_y, color)
        elif stage == 3:
            plant.dot(x, y, "b58f4a")
            plant.dot(x, y - 1, "d3b06a")
    return plant.image


def draw_rapeseed_plant(stage):
    plant = Plant()
    stem, leaf = ("3f7336", "4f8a42"), dict(a="8fbf6b", b="629d4c", c="3f7739")
    if stage == 0:
        for x in (2, 7, 12):
            plant.stamp(x, 15, ("a.b", ".c."), leaf)
        return plant.image
    if stage == 1:
        for x in (3, 8, 12):
            plant.stamp(x, 15, ("a...b", "ab.bc", ".bcc.", "..c.."), leaf)
        plant.stamp(6, 12, ("ab", ".c"), leaf)
        return plant.image
    stems = ((2, 1, 12), (5, 6, 15), (8, 8, 13), (11, 10, 15), (13, 14, 12))
    for index, (base, top, full_height) in enumerate(stems):
        height = full_height - (3 if stage == 2 else 1)
        points = plant.stem(base, top, height, stem)
        plant.stamp(base, 14 - index % 2, ("ab.", "bcb", ".c."), leaf)
        x, y = points[height * 3 // 5]
        plant.dot(x + (1 if index % 2 else -1), y, leaf["a"])
        x, y = points[-1]
        if stage == 2:
            plant.stamp(x, y, (".g.", "aYb"), dict(g="d9d24a", Y="b7c043", **leaf))
        else:
            plant.stamp(
                x, y + 2, (".Y.", "YyO", ".Oy", "Y.o"), dict(Y="ffe95c", y="f7cf2e", O="e0a51c", o="bf8414")
            )
            plant.dot(x + 1, y + 4, "9dbb55", covers=False)
            plant.dot(x - 1, y + 4, "9dbb55", covers=False)
    return plant.image


def draw_coffee_plant(stage):
    plant = Plant()
    leaf = dict(a="74b058", b="3f8040", c="285a30", k="183a22", w="6f4d2e")
    if stage == 0:
        for x in (4, 11):
            plant.stamp(x, 15, ("a.b", "bwb", ".w."), leaf)
        return plant.image
    wide = ("ab...ab", "bbc.abc", ".ckwbk.")
    narrow = (".ab.ab.", ".bcwbc.")
    crown = ("..ab...", ".abbab.", "..cwbc.")
    height = (0, 6, 10, 13)[stage]
    for index, x in enumerate((4, 11)):
        shift = index * (stage > 1)
        plant.stem(x, x, height - shift, ("5a3d24", "7a5534"))
        for step, y in enumerate(range(13 - shift, 15 - height, -3)):
            plant.stamp(x, y, narrow if (step + index) % 2 == 0 and stage > 1 else wide, leaf)
        plant.stamp(x, 15 - height + shift, crown, leaf)
        if stage == 3:
            for side, y in ((-1, 12), (1, 9), (-2, 7), (2, 12), (1, 5)):
                plant.dot(x + side, y - shift, "e8402f")
                plant.dot(x + side, y - shift + 1, "a3201f")
            plant.dot(x - 2, 12 - shift, "ff8068")
            plant.dot(x, 9 - shift, "ff8068")
    return plant.image


def draw_ephedra_plant(stage):
    plant = Plant()
    light, dark = ("8fbc5e", "79a851", "d0c27e"), ("5f8f48", "4f7d3f", "a89a5c")
    stems = (
        (6, 0, 10), (9, 15, 9), (6, 2, 12), (9, 13, 13), (7, 4, 14), (8, 11, 15), (7, 6, 15), (8, 9, 12), (4, 1, 6),
        (11, 14, 7),
    )
    tips = []
    for index, (base, top, full_height) in enumerate(stems):
        height = max(2, round(full_height * (0.3, 0.55, 0.8, 1.0)[stage]))
        tip = base + round((top - base) * (0.5, 0.7, 0.85, 1.0)[stage])
        body, shade, joint = dark if index % 2 else light
        points = plant.stem(base, tip, height, (body,))
        for step, (x, y) in enumerate(points):
            if (step + index * 2) % 5 == 4:
                plant.dot(x, y, joint)
            elif step < 3:
                plant.dot(x, y, shade)
        tips.append(points[-1])
    if stage == 3:
        for index, (x, y) in enumerate(tips[:7]):
            if index % 3 != 1:
                plant.dot(x, y, "ff9466")
                plant.dot(x, y + 1, "d2452c")
        for x, y in ((5, 9), (10, 8), (12, 11)):
            plant.dot(x, y, "d2452c")
    return plant.image


def draw_soybean_plant(stage):
    plant = Plant()
    green = dict(a="9acb62", b="6ba548", c="467c37", d="2f5a2b")
    if stage == 0:
        for x in (3, 8, 13):
            plant.stamp(x, 15, ("ab.bb", "..c.."), green)
        return plant.image
    colors = dict(a="b9cf6a", b="86ab4a", c="567f38", d="38602c") if stage == 3 else green
    height = (0, 6, 9, 12)[stage]
    trefoil = (".ab.", "abbc", ".cc.") if stage == 1 else (".aab.", "abbbc", "bbcbd", ".cdd.")
    for index, (base, top) in enumerate(((3, 2), (8, 8), (12, 13))):
        points = plant.stem(base, top, height - index % 2, (colors["d"], colors["c"]))
        x, y = points[-1]
        for depth, side in ((0, 0), (3, -2), (5, 1))[:stage]:
            plant.stamp(x + (-side if index % 2 else side), y + 2 + depth, trefoil, colors)
        if stage == 3:
            pods = dict(p="f0dfa0", q="cdb468", r="96803f")
            plant.stamp(base - 1, 15, ("p.", "pq", "qr", ".r"), pods)
            plant.stamp(base + 2, 14, (".p", "pq", "qr", "r."), pods)
    return plant.image


PLANTS = {
    "coffee": draw_coffee_plant,
    "ephedra": draw_ephedra_plant,
    "flax": draw_flax_plant,
    "rapeseed": draw_rapeseed_plant,
    "soybean": draw_soybean_plant,
}


def build_crop_and_wild_textures():
    for name, draw_plant in PLANTS.items():
        for stage in range(4):
            tex_name = f"{name}_crop_stage{stage}"
            save_image(BLOCK_TEXTURES / f"{tex_name}.png", draw_plant(stage))
            write_json(
                BLOCK_MODELS / f"{tex_name}.json",
                {
                    "parent": "minecraft:block/crop",
                    "textures": {"crop": f"eln2:block/crops/{tex_name}"},
                },
            )

        variants = {
            f"age={age}": {"model": f"eln2:block/crops/{name}_crop_stage{stage}"}
            for age, stage in enumerate(STAGE_BY_AGE)
        }

        write_json(BLOCKSTATES / f"{name}_crop.json", {"variants": variants})

        wild_name = f"wild_{name}"
        save_image(BLOCK_TEXTURES / f"{wild_name}.png", draw_plant(3))
        write_json(
            BLOCK_MODELS / f"{wild_name}.json",
            {
                "parent": "minecraft:block/cross",
                "textures": {"cross": f"eln2:block/crops/{wild_name}"},
            },
        )
        write_json(
            BLOCKSTATES / f"{wild_name}.json",
            {"variants": {"": {"model": f"eln2:block/crops/{wild_name}"}}},
        )


def build_effect_icons():
    coffee_icon = render_grid(
        [
            "..................",
            ".....s....s.......",
            "....st...st.......",
            "....s....s........",
            ".....s....s.......",
            ".....ts...ts......",
            "..................",
            "..kkkkkkkkkkkk....",
            ".kHccccccccccDk...",
            ".kHCCCCCCCCCCDkkk.",
            ".kHHLLLLLLMMDDkDMk",
            ".kHHLLLLLLMMDDk.Mk",
            ".kHHLLLLLLMMDDk.Mk",
            ".kHHLLLLLLMMDDkMDk",
            "..kHLLLLLLMMDkkkk.",
            "..kHLLLLLMMMDk....",
            "...kMMMMMMDDk.....",
            "....kkkkkkkk......",
        ],
        {
            "k": "2a1a14",
            "H": "ffffff",
            "L": "e6ebf1",
            "M": "b9c2ce",
            "D": "8d97a6",
            "c": "9a6238",
            "C": "5e3418",
            "s": "f4f7fa",
            "t": "c3ccd6",
        },
    )

    ephedra_icon = render_grid(
        [
            "............rr....",
            "...........kRRk...",
            "....rr.....kGk....",
            "...kRRk...kGgk.rr.",
            "...kGgk...kGgkkRRk",
            "....kGgk..kyyk.kGk",
            "....kGgk.kGgk.kGgk",
            ".....kyykkGgkkGgk.",
            "..rr.kGgkkGgkkGgk.",
            ".kRRk.kGgkGgkyyk..",
            "..kGgk.kGGgkGgk...",
            "...kGgkkGGgGgk....",
            "....kyykGGggk.....",
            ".....kGGGGgk......",
            "......kGGgk.......",
            ".......kyyk.......",
            ".......kGgk.......",
            "........kk........",
        ],
        {
            "k": "1d3318",
            "G": "9bd46a",
            "g": "4f8f3c",
            "y": "e3d58c",
            "r": "ffa27a",
            "R": "e04a30",
        },
    )

    save_image(EFFECT_TEXTURES / "coffee_stimulant.png", coffee_icon)
    save_image(EFFECT_TEXTURES / "ephedra_stimulant.png", ephedra_icon)


def main():
    build_item_icons()
    build_crop_and_wild_textures()
    build_effect_icons()
    print("Generated agriculture icons, crop textures, blockstates, and effect icons.")


if __name__ == "__main__":
    main()
