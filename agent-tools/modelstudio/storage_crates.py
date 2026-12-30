"""Models of the Bronze Crate and Steel Cabinet storage blocks.

python agent-tools/modelstudio/storage_crates.py
"""

import json

import materials as m
from studio import ASSETS, Model, Texture, item_model

BRONZE_COLOR = (182, 132, 74)
STEEL_COLOR = (144, 150, 158)

BRONZE_FRAME = m.metal(BRONZE_COLOR, grime=0.16, rivets=6)
BRONZE_PANEL = m.metal((156, 108, 60), grime=0.22, edges=True)
BRONZE_DARK = m.metal((104, 72, 42), grime=0.14, edges=False, settle=0.0)
BRASS_LATCH = m.metal(m.BRASS, grime=0.08, settle=0.0)
LABEL_PLATE = m.metal((214, 206, 188), grime=0.08, edges=True, settle=0.0)

STEEL_FRAME = m.metal(m.DARK_IRON, grime=0.16, rivets=7)
STEEL_BODY = m.metal(STEEL_COLOR, grime=0.16, edges=True)
STEEL_DRAWER = m.metal((112, 118, 126), grime=0.14, edges=True)
STEEL_RECESS = m.metal((46, 50, 56), grime=0.06, edges=False, settle=0.0)
CHROME_HANDLE = m.metal((200, 206, 214), grime=0.06, settle=0.0)


def write_horizontal_blockstate(name, model_path):
    state = {
        "variants": {
            "facing=north": {"model": f"eln2:block/{model_path}"},
            "facing=east": {"model": f"eln2:block/{model_path}", "y": 90},
            "facing=south": {"model": f"eln2:block/{model_path}", "y": 180},
            "facing=west": {"model": f"eln2:block/{model_path}", "y": 270},
        }
    }
    path = ASSETS / "eln2/blockstates" / f"{name}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(state, indent=4) + "\n", encoding="utf-8")
    return path


def build_bronze_crate(texture):
    model = Model(texture)
    model.box("core", (0.75, 0.75, 0.75), (15.25, 15.25, 15.25), BRONZE_PANEL)

    for ix, x0 in enumerate((0.0, 14.0)):
        for iz, z0 in enumerate((0.0, 14.0)):
            model.box(f"post_{ix}_{iz}", (x0, 0.0, z0), (x0 + 2.0, 16.0, z0 + 2.0), BRONZE_FRAME, share="post")

    for iy, y0 in enumerate((0.0, 14.0)):
        model.box(f"rail_n_{iy}", (2.0, y0, 0.0), (14.0, y0 + 2.0, 1.5), BRONZE_FRAME, share="rail_x")
        model.box(f"rail_s_{iy}", (2.0, y0, 14.5), (14.0, y0 + 2.0, 16.0), BRONZE_FRAME, share="rail_x")
        model.box(f"rail_w_{iy}", (0.0, y0, 2.0), (1.5, y0 + 2.0, 14.0), BRONZE_FRAME, share="rail_z")
        model.box(f"rail_e_{iy}", (14.5, y0, 2.0), (16.0, y0 + 2.0, 14.0), BRONZE_FRAME, share="rail_z")

    model.box("band_n", (2.0, 7.2, 0.25), (14.0, 8.8, 0.75), BRONZE_DARK, share="band_x")
    model.box("band_s", (2.0, 7.2, 15.25), (14.0, 8.8, 15.75), BRONZE_DARK, share="band_x")
    model.box("band_w", (0.25, 7.2, 2.0), (0.75, 8.8, 14.0), BRONZE_DARK, share="band_z")
    model.box("band_e", (15.25, 7.2, 2.0), (15.75, 8.8, 14.0), BRONZE_DARK, share="band_z")

    model.box("lid_slat_a", (2.5, 15.25, 3.0), (13.5, 15.85, 6.2), BRONZE_DARK, share="slat")
    model.box("lid_slat_b", (2.5, 15.25, 9.8), (13.5, 15.85, 13.0), BRONZE_DARK, share="slat")

    model.box("latch_plate", (6.2, 11.2, 0.25), (9.8, 13.8, 0.75), BRASS_LATCH)
    model.box("latch_hasp", (7.1, 11.6, 0.02), (8.9, 13.95, 0.25), BRASS_LATCH)
    model.box("label", (5.0, 9.4, 0.45), (11.0, 10.9, 0.75), LABEL_PLATE)
    return model


def build_steel_cabinet(texture):
    model = Model(texture)
    model.box("shell", (0.0, 0.0, 1.0), (16.0, 16.0, 16.0), STEEL_BODY)
    model.box("front_recess", (1.2, 1.2, 0.6), (14.8, 14.8, 1.0), STEEL_RECESS)

    model.box("bezel_top", (0.0, 14.8, 0.0), (16.0, 16.0, 1.0), STEEL_FRAME)
    model.box("bezel_bottom", (0.0, 0.0, 0.0), (16.0, 1.2, 1.0), STEEL_FRAME)
    model.box("bezel_left", (0.0, 1.2, 0.0), (1.2, 14.8, 1.0), STEEL_FRAME, share="bezel_side")
    model.box("bezel_right", (14.8, 1.2, 0.0), (16.0, 14.8, 1.0), STEEL_FRAME, share="bezel_side")

    drawer_bands = ((1.5, 5.5), (6.0, 10.0), (10.5, 14.5))
    for index, (y0, y1) in enumerate(drawer_bands):
        model.box(f"drawer_{index}", (1.5, y0, 0.25), (14.5, y1, 0.6), STEEL_DRAWER, share="drawer")
        mid_y = (y0 + y1) / 2.0
        model.box(
            f"handle_bar_{index}",
            (4.8, mid_y + 0.2, 0.0),
            (11.2, mid_y + 0.9, 0.25),
            CHROME_HANDLE,
            share="handle",
        )
        model.box(
            f"label_{index}",
            (6.2, y0 + 0.5, 0.12),
            (9.8, y0 + 1.5, 0.25),
            LABEL_PLATE,
            share="label",
        )

    return model


def main():
    bronze_texture = Texture("block/storage/bronze_crate", size=128, density=2)
    bronze = build_bronze_crate(bronze_texture)
    bronze_texture.reserve(bronze)
    print(bronze.save("storage/bronze_crate"))
    print(bronze_texture.save())
    print(write_horizontal_blockstate("bronze_crate", "storage/bronze_crate"))
    item_model("bronze_crate", "storage/bronze_crate")

    steel_texture = Texture("block/storage/steel_cabinet", size=128, density=2)
    steel = build_steel_cabinet(steel_texture)
    steel_texture.reserve(steel)
    print(steel.save("storage/steel_cabinet"))
    print(steel_texture.save())
    print(write_horizontal_blockstate("steel_cabinet", "storage/steel_cabinet"))
    item_model("steel_cabinet", "storage/steel_cabinet")


if __name__ == "__main__":
    main()
