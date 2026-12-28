"""The silicone cable: the standard electrical cable with red insulation."""

import json

from PIL import Image

from iconstudio import ASSETS

STANDARD_FOLDER = "block/wire/electrical/standard/insulated"
SILICONE_FOLDER = "block/wire/electrical/standard/silicone"
STANDARD_TEXTURE = f"{STANDARD_FOLDER}/standard_insulated_copper_electrical_wire"
SILICONE_TEXTURE = f"{SILICONE_FOLDER}/silicone_insulated_copper_electrical_wire"

BLOCK_INSULATION = {
    (27, 27, 27): (104, 28, 16),
    (38, 38, 38): (132, 38, 21),
    (53, 52, 52): (172, 56, 31),
    (61, 61, 61): (184, 64, 36),
    (66, 66, 66): (204, 80, 46),
}

ITEM_INSULATION = {
    (29, 30, 37): (78, 18, 10),
    (43, 43, 54): (120, 34, 19),
    (49, 50, 63): (140, 44, 25),
    (63, 64, 80): (178, 60, 34),
    (65, 66, 83): (186, 64, 36),
    (85, 87, 109): (224, 104, 66),
}


def recolor(source, destination, colors):
    image = Image.open(ASSETS / f"textures/{source}.png").convert("RGBA")
    pixels = image.load()

    for y in range(image.height):
        for x in range(image.width):
            red, green, blue, alpha = pixels[x, y]
            pixels[x, y] = (*colors.get((red, green, blue), (red, green, blue)), alpha)

    path = ASSETS / f"textures/{destination}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)


def save_model(name, model):
    path = ASSETS / f"models/{name}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    recolor(STANDARD_TEXTURE, SILICONE_TEXTURE, BLOCK_INSULATION)
    recolor("item/cables/copper/black_insulation_l", "item/cables/copper/red_insulation_l", ITEM_INSULATION)

    texture = f"eln2:{SILICONE_TEXTURE}"

    for part in ("hub", "connection_hub", "connection_full"):
        save_model(f"{SILICONE_FOLDER}/{part}", {
            "parent": f"eln2:{STANDARD_FOLDER}/{part}",
            "textures": {"3": texture, "particle": texture},
        })

    save_model("item/silicone_insulated_copper_electrical_wire", {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": "eln2:item/cables/copper/red_insulation_l"},
    })


if __name__ == "__main__":
    main()
