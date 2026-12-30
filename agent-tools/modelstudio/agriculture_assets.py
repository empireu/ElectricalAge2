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


def save_image(path: Path, image: Image.Image):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)


def write_json(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=4) + "\n", encoding="utf-8")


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


def build_item_icons():
    icons = {}

    icons["coffee_beans"] = pixels(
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

    icons["ephedra_seeds"] = pixels(
        [
            "................",
            "................",
            ".....kkk........",
            "....khyyk.......",
            "...khybbk.......",
            "....kbbk...kkk..",
            ".....kk...khyyk.",
            ".........khybbk.",
            "...kkk....kbbk..",
            "..khyyk....kk...",
            "..khybbk........",
            "...kbbk...kkk...",
            "....kk...khyyk..",
            ".........kbbbk..",
            "..........kkk...",
            "................",
        ],
        k="3d3320",
        h="d9c79a",
        y="b89f68",
        b="856c3c",
    )

    icons["ephedra_herb"] = pixels(
        [
            "...........k....",
            "......k...kGk...",
            ".....kGk.kGg....",
            "..k..kGk.kGk....",
            ".kGk.kGgkGk..k..",
            "..kGk.kGGk..kGk.",
            "...kGkkGGkkGGk..",
            "....kGGGGGGgk...",
            "....kggyyggk....",
            "....kkyyykk.....",
            ".....kGGGk......",
            "....kGGggGk.....",
            "...kGg.kG.gk....",
            "..kGk..kG..k....",
            "..kk...kk.......",
            "................",
        ],
        k="21381d",
        G="5d964b",
        g="3d6b32",
        y="c4a35a",
    )

    icons["flax_seeds"] = pixels(
        [
            "................",
            "................",
            "......kk........",
            ".....khhk.......",
            "....khbbk.......",
            "....kbbk...kk...",
            ".....kk...khhk..",
            ".........khbbk..",
            "...kk.....kbbk..",
            "..khhk.....kk...",
            ".khbbk....kk....",
            ".kbbk....khhk...",
            "..kk....khbbk...",
            "........kbbk....",
            ".........kk.....",
            "................",
        ],
        k="3b2412",
        h="cf9a5a",
        b="915e2a",
    )

    icons["flax_fiber"] = pixels(
        [
            "...........kk...",
            ".........kkLLk..",
            ".......kkLLyyk..",
            "......kLLyyLLk..",
            ".....kLyyLLyk...",
            "....kLyyLyyk....",
            "...kLybbbyk.....",
            "..kLybbbyk......",
            "..kLyyyLLk......",
            ".kLLyyLyk.......",
            ".kLyyLyk........",
            ".kLyykk.........",
            "..kkk...........",
            "................",
            "................",
            "................",
        ],
        k="473924",
        L="e6d7b0",
        y="c4b07e",
        b="8c6a3e",
    )

    icons["flax_cloth"] = pixels(
        [
            "................",
            "................",
            "..kkkkkkkkkkkk..",
            ".kHHHHHHHHHHHHk.",
            ".kHLLMLMLMLMLLk.",
            ".kHMMLMLMLMLMMk.",
            ".kHLLMLMLMLMLLk.",
            ".kHMMLMLMLMLMMk.",
            ".kHLLMLMLMLMLLk.",
            ".kHMMLMLMLMLMMk.",
            ".kHLLMLMLMLMLLk.",
            ".kHDDDDDDDDDDDk.",
            "..kkkkkkkkkkkk..",
            "................",
            "................",
            "................",
        ],
        k="474033",
        H="f2ebdc",
        L="dfd5be",
        M="c7ba9d",
        D="a39475",
    )

    icons["rapeseed"] = pixels(
        [
            "................",
            ".......yy.......",
            "......yyyy......",
            ".......yy.......",
            "....kk....kk....",
            "...kddk..kddk...",
            "...kddk..kddk...",
            "....kk....kk....",
            "..kk...kk...kk..",
            ".kddk.kddk.kddk.",
            ".kddk.kddk.kddk.",
            "..kk...kk...kk..",
            ".....kk..kk.....",
            "....kddkkddk....",
            ".....kkkkkk.....",
            "................",
        ],
        k="1c1a16",
        d="453f34",
        y="e6c229",
    )

    icons["soybean"] = pixels(
        [
            "................",
            ".........kkk....",
            ".......kkGGGk...",
            "......kGLLLGk...",
            ".....kGLhhLGk...",
            "....kGLLGLLGk...",
            "...kGLhhLGk.....",
            "..kGLLGLLGk.....",
            "..kGLhhLGk......",
            "..kGLLLGk.......",
            "...kGGGk........",
            "....kkk.........",
            "................",
            "................",
            "................",
            "................",
        ],
        k="273d1c",
        G="669943",
        L="9ec466",
        h="e8e6b5",
    )

    icons["press_cake"] = pixels(
        [
            "................",
            "................",
            "................",
            "...kkkkkkkkkk...",
            "..kHHHHHHHHHHk..",
            ".kHyybyyHyybyHk.",
            ".kHbyyybHbyyyHk.",
            ".kHyybyybyybyHk.",
            ".kDbbbbbbbbbbDk.",
            ".kDddbbddbbddDk.",
            ".kDbbddbbddbbDk.",
            "..kkkkkkkkkkkk..",
            "................",
            "................",
            "................",
            "................",
        ],
        k="362412",
        H="cfa35b",
        y="b88940",
        b="8f6528",
        D="6e4b1c",
        d="573a14",
    )

    icons["quicklime"] = pixels(
        [
            "................",
            "................",
            "................",
            "......kkkk......",
            "....kkHHHHkk....",
            "...kHHLLLLHHk...",
            "..kHHLLMMLLHHk..",
            "..kHLLMMMMLLHk..",
            ".kHLLMMHHMMLLHk.",
            ".kLLMMLMMLLMLLk.",
            ".kDDDDDDDDDDDDk.",
            "..kkkkkkkkkkkk..",
            "................",
            "................",
            "................",
            "................",
        ],
        k="595c61",
        H="f7f8fa",
        L="e1e4e8",
        M="c7ccd2",
        D="9ea5ad",
    )

    def make_thermos(band_light, band_mid, band_dark, steam=False):
        rows = [
            "......kkkk......" if not steam else ".....s..s.s.....",
            ".....kHLLDk....." if not steam else "....s.kkkk.s....",
            ".....kDDDDk.....",
            "....kkHLLDkk....",
            "....kHMMMMDk....",
            "....kHMMMMDk....",
            "....kHllllDk....",
            "....kHmmmmDk....",
            "....kHmmmmDk....",
            "....kHddddDk....",
            "....kHMMMMDk....",
            "....kHMMMMDk....",
            "....kHMMMMDk....",
            "....kDDDDDDk....",
            ".....kkkkkk.....",
            "................",
        ]
        if steam:
            rows[1] = ".....skkkk.s...."
            rows[2] = ".....kHLLDk....."
        return pixels(
            rows,
            k="24272e",
            H="dce1e8",
            L="b4bcc7",
            M="8a929e",
            D="58606b",
            l=band_light,
            m=band_mid,
            d=band_dark,
            s="e8edf2",
        )

    icons["thermos"] = make_thermos("d9d2c5", "bfb5a4", "968b7a", steam=False)
    icons["water_thermos"] = make_thermos("72b6f0", "3d85d6", "245b9e", steam=False)
    icons["unbrewed_coffee_thermos"] = make_thermos("9e7b56", "735539", "4d3824", steam=False)
    icons["unbrewed_ephedra_thermos"] = make_thermos("8cad7b", "638553", "425c36", steam=False)
    icons["coffee_thermos"] = make_thermos("ba7a43", "874f24", "573014", steam=True)
    icons["ephedra_thermos"] = make_thermos("8cd169", "5ca33e", "3a6e25", steam=True)

    icons["dynamite"] = pixels(
        [
            "..........ff....",
            ".........fyyk...",
            "........k..k....",
            ".......k........",
            ".....kkkkkk.....",
            "....kRrRrRrk....",
            "....kRrRrRrk....",
            "....kDDDDDDk....",
            "....kRrRrRrk....",
            "....kRrRrRrk....",
            "....kRrRrRrk....",
            "....kDDDDDDk....",
            "....kRrRrRrk....",
            "....krrrrrrk....",
            ".....kkkkkk.....",
            "................",
        ],
        k="2b1210",
        R="e04236",
        r="b0271e",
        D="3e4147",
        f="ff9e2b",
        y="fff082",
    )

    for name, image in icons.items():
        save_image(ITEM_TEXTURES / f"{name}.png", image)
        write_generated_item(name)


def build_crop_and_wild_textures():
    def crop_image(kind, stage):
        img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))

        def dot(x, y, hex_color):
            if 0 <= x < 16 and 0 <= y < 16:
                img.putpixel((x, y), parse(hex_color))

        if kind == "coffee":
            wood, dark_leaf, leaf, cherry, bright = "4f3822", "254d21", "3d7332", "bf241e", "eb4a3b"
            heights = (4, 8, 12, 15)[stage]
            for sx in (4, 11):
                for y in range(15, 15 - heights, -1):
                    dot(sx, y, wood if y > 11 else dark_leaf)
                    if stage >= 1 and y < 14:
                        for dx in (-2, -1, 1, 2):
                            if abs(dx) == 1 or (y + sx) % 2 == 0:
                                dot(sx + dx, y, leaf if (y + dx) % 2 == 0 else dark_leaf)
                if stage == 3:
                    for cx, cy in ((sx - 1, 4), (sx + 1, 6), (sx - 2, 8), (sx + 1, 10)):
                        dot(cx, cy, cherry)
                        dot(cx, cy - 1, bright)

        elif kind == "ephedra":
            stem, joint, pale, cone = "4d6e3e", "85774b", "7ca362", "d97343"
            heights = (4, 7, 11, 14)[stage]
            for sx, lean in ((3, -1), (6, 0), (9, 0), (12, 1)):
                for step in range(heights):
                    y = 15 - step
                    x = sx + (lean if step > 5 else 0)
                    dot(x, y, joint if step % 3 == 0 else (pale if step > 8 else stem))
                    if stage >= 2 and step > 4 and step % 4 == 1:
                        dot(x + (1 if sx < 8 else -1), y - 1, pale)
                if stage == 3:
                    top_x = sx + lean
                    top_y = 15 - heights
                    dot(top_x, top_y, cone)
                    dot(top_x, top_y + 2, cone)

        elif kind == "flax":
            stem, leaf, blue, light_blue = "4a7538", "6c9952", "599be6", "9ecaff"
            heights = (4, 8, 13, 15)[stage]
            for sx in (2, 6, 10, 13):
                for y in range(15, 15 - heights, -1):
                    dot(sx, y, stem)
                    if stage >= 1 and y % 3 == 0 and y < 14:
                        dot(sx + (1 if y % 2 == 0 else -1), y, leaf)
                if stage >= 2:
                    ty = max(1, 15 - heights)
                    dot(sx, ty, blue if stage == 3 else leaf)
                    if stage == 3:
                        dot(sx - 1, ty, light_blue)
                        dot(sx + 1, ty, blue)
                        dot(sx, ty + 1, light_blue)

        elif kind == "rapeseed":
            stem, leaf, yellow, gold = "3b662b", "588c3e", "f5d42c", "d49e19"
            heights = (4, 8, 12, 15)[stage]
            for sx in (4, 8, 12):
                for y in range(15, 15 - heights, -1):
                    dot(sx, y, stem)
                    if stage >= 1 and y >= 9 and y % 2 == 0:
                        dot(sx - 1, y, leaf)
                        dot(sx + 1, y, leaf)
                if stage >= 2:
                    ty = max(1, 15 - heights)
                    spread = 2 if stage == 3 else 1
                    for dy in range(0, 4 if stage == 3 else 2):
                        for dx in range(-spread, spread + 1):
                            if abs(dx) + dy <= spread + 2:
                                dot(sx + dx, ty + dy, yellow if (dx + dy) % 2 == 0 else gold)

        else:
            stem, leaf, dark, pod, pod_hi = "386328", "5c9440", "2d4f20", "b8c96b", "e3eb9b"
            heights = (3, 6, 9, 11)[stage]
            for sx in (3, 8, 12):
                for y in range(15, 15 - heights, -1):
                    dot(sx, y, stem)
                    if stage >= 1 and y < 14:
                        dot(sx - 1, y, leaf)
                        dot(sx + 1, y, dark)
                        if stage >= 2 and y < 12:
                            dot(sx - 2, y, dark)
                            dot(sx + 2, y, leaf)
                if stage == 3:
                    for px, py in ((sx - 1, 10), (sx + 1, 12), (sx, 8)):
                        dot(px, py, pod)
                        dot(px + 1, py, pod_hi)

        return img

    crops = ("coffee", "ephedra", "flax", "rapeseed", "soybean")

    for name in crops:
        for stage in range(4):
            tex_name = f"{name}_crop_stage{stage}"
            save_image(BLOCK_TEXTURES / f"{tex_name}.png", crop_image(name, stage))
            write_json(
                BLOCK_MODELS / f"{tex_name}.json",
                {
                    "parent": "minecraft:block/crop",
                    "textures": {"crop": f"eln2:block/crops/{tex_name}"},
                },
            )

        variants = {}
        for age in range(8):
            stage = min(3, age // 2)
            variants[f"age={age}"] = {"model": f"eln2:block/crops/{name}_crop_stage{stage}"}

        write_json(BLOCKSTATES / f"{name}_crop.json", {"variants": variants})

        wild_name = f"wild_{name}"
        save_image(BLOCK_TEXTURES / f"{wild_name}.png", crop_image(name, 3))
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
            "......s....s......",
            ".....s....s.......",
            "......s....s......",
            "..................",
            "...kkkkkkkkkkk....",
            "..kLLLLLLLLLLLk...",
            "..kLbbbbbbbbbLkk..",
            "..kLbbhbbbbbbL.k..",
            "..kLbbbbbbbbbL.k..",
            "..kLbbbbbbbbbLkk..",
            "..kLbbbbbbbbbLk...",
            "...kLLLLLLLLLk....",
            "....kkkkkkkkk.....",
            "..kDDDDDDDDDDDk...",
            "...kkkkkkkkkkk....",
            "..................",
            "..................",
        ],
        {
            "k": "241914",
            "L": "e3e7ed",
            "D": "9ca4b0",
            "b": "7a4522",
            "h": "ad6a3b",
            "s": "edf2f7",
        },
    )

    ephedra_icon = render_grid(
        [
            "..................",
            "...........yy.....",
            "..........yy......",
            "....k....yyy......",
            "...kGk..yyyyy.....",
            "...kGgk...yy......",
            "..kGggk..yy.......",
            "..kGGgkk.y........",
            "...kGGGk..........",
            "....kGGgk..k......",
            "....kGggkkGk......",
            ".....kGGggk.......",
            ".....kGGGk........",
            "....kGGggk........",
            "....kG.kGk........",
            "....kk..kk........",
            "..................",
            "..................",
        ],
        {
            "k": "1c3318",
            "G": "6ab851",
            "g": "427d31",
            "y": "f5d442",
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
