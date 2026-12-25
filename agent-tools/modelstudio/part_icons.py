"""Item icons of the newer parts, placed pixel by pixel.

Drawn by icons.py together with the other icons.
"""

import numpy as np
from PIL import Image

from iconstudio import ASSETS
from pixel_icons import BRASS as BRASS_PIXELS
from pixel_icons import pixels, mirrored

PART_ICONS = {}

STEEL_PIXELS = dict(k="1b1e26", D="3f4858", M="6b788c", L="96a3b6", H="d3dae2")
STEEL_BEVEL = {"M": ("L", "D")}


def part_icon(name, texture=None, base=False):
    def register(function):
        PART_ICONS[name] = (function, texture, base)
        return function

    return register


@part_icon("steel_shaft")
def steel_shaft():
    return pixels([
        "................",
        "............kkk.",
        "...........kHLMk",
        "..........kHLMDk",
        ".........kHLMDk.",
        "........kHLMDk..",
        ".......kHLMDk...",
        "......kHLMDk....",
        ".....kHLMDk.....",
        "....kHLMDk......",
        "...kHLMDk.......",
        "..kHLMDk........",
        ".kkLMDk.........",
        "kLMkDk..........",
        "kMDkk...........",
        ".kkk............",
    ], **STEEL_PIXELS)


@part_icon("steel_tube")
def steel_tube():
    return pixels([
        "...........kkkk.",
        "..........kHLLMk",
        ".........kHLLMDk",
        "........kHLLMMDk",
        ".......kHLLMMDk.",
        "......kHLLMMDk..",
        ".....kHLLMMDk...",
        "....kHLLMMDk....",
        "...kHLLMMDk.....",
        "..kkkLMMDk......",
        ".kHLMkMDk.......",
        "kHkkkMkk........",
        "kLkBBkDk........",
        "kMkBBkDk........",
        ".kMkkDk.........",
        "..kkkk..........",
    ], **STEEL_PIXELS, B="0c0d11")


@part_icon("steel_gear")
def steel_gear():
    return pixels(mirrored([
        "......kkkk......",
        "..kkk.kMMk.kkk..",
        ".kMMMkkMMkkMMMk.",
        ".kMMMMMMMMMMMMk.",
        ".kMMMDDDDDDMMMk.",
        "..kMDMMMMMMDMk..",
        "kkkMDMMkkMMDMkkk",
        "kMMMDMk..kMDMMMk",
    ]), bevel=STEEL_BEVEL, **STEEL_PIXELS)


@part_icon("bearing_race")
def bearing_race():
    return pixels(mirrored([
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMMMMMMMMMk..",
        ".kMMMDkkkkDMMMk.",
        ".kMMDk....kDMMk.",
        "kMMDk......kDMMk",
        "kMMk........kMMk",
        "kMMk........kMMk",
    ]), bevel=STEEL_BEVEL, **STEEL_PIXELS)


@part_icon("ball_bearing")
def ball_bearing():
    return pixels([
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMkkkkkkMMk..",
        ".kMkkzykkzykkMk.",
        ".kMkkyxkkyxkkMk.",
        "kMkkkkMMMMkkkkMk",
        "kMkzykMkkMkzykMk",
        "kMkyxkk..kkyxkMk",
        "kMkkkkk..kkkkkMk",
        "kMkzykMkkMkzykMk",
        "kMkyxkMMMMkyxkMk",
        ".kMkkzykkzykkMk.",
        ".kMkkyxkkyxkkMk.",
        "..kMMkkkkkkMMk..",
        "...kkMMMMMMkk...",
        ".....kkkkkk.....",
    ], bevel=STEEL_BEVEL, **STEEL_PIXELS, **BRASS_PIXELS)


@part_icon("steel_blade")
def steel_blade():
    return pixels([
        "................",
        "...........kkkk.",
        "..........kHMMk.",
        ".........kHLMDk.",
        "........kHLMDDk.",
        ".......kHLMDDk..",
        "......kHLMDDk...",
        ".....kHLMDDk....",
        "....kHLMDDk.....",
        "...kHLMDDk......",
        "..kHLMDDk.......",
        ".kHLMDDk........",
        ".kLMDkk.........",
        ".kMDk.D.........",
        ".kkk............",
        "................",
    ], **STEEL_PIXELS)


@part_icon("crankshaft")
def crankshaft():
    return pixels([
        "................",
        "................",
        "..kkkkkkkk......",
        "..kHkHHkHk......",
        "..kLkLLkLk......",
        "..kLkMMkLk......",
        "kkkLkkkkLkkkkkk.",
        "HHkLk..kLk..kHkH",
        "LLkLk..kLk..kLkL",
        "MMkMk..kLk..kLkM",
        "kkkMk..kLkkkkLkk",
        "..kDk..kLkHHkLk.",
        "..kkk..kMkLLkMk.",
        ".......kMkMMkMk.",
        ".......kkkkkkkk.",
        "................",
    ], **STEEL_PIXELS)


@part_icon("engine_cylinder")
def engine_cylinder():
    return pixels([
        "....kkkkkkkk....",
        "..kkHHHLLLLLkk..",
        "..kHkkkkkkkkMk..",
        "..kLkBBBBBBkDk..",
        "..kkLkkkkkkDkk..",
        "...kHLLMMMDDk...",
        ".kkkkkkkkkkkkkk.",
        ".kHHLLLMMMMDDDk.",
        ".kkkkkkkkkkkkkk.",
        "...kHLLMMMDDk...",
        ".kkkkkkkkkkkkkk.",
        ".kHHLLLMMMMDDDk.",
        ".kkkkkkkkkkkkkk.",
        "...kHLLMMMDDk...",
        "...kLLMMMDDDk...",
        "...kkkkkkkkkk...",
    ], **STEEL_PIXELS, B="0c0d11")


@part_icon("impeller")
def impeller():
    blade = [
        "....kkkk",
        "..kkHHLk",
        ".kHHLLMk",
        ".kHLLLMk",
        "kHLLLMDk",
        "kLLMMDko",
        "kMMDDkoy",
        ".kkkkoyz",
    ]
    quarters = [blade]

    for _ in range(3):
        last = quarters[-1]
        quarters.append(["".join(last[7 - x][y] for x in range(8)) for y in range(8)])

    top = [left + right for left, right in zip(quarters[0], quarters[1])]
    bottom = [left + right for left, right in zip(quarters[3], quarters[2])]
    return pixels(top + bottom, **STEEL_PIXELS, **BRASS_PIXELS)


@part_icon("lens")
def lens():
    return pixels([
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMbbbbbbMMk..",
        ".kMbbccccccbbMk.",
        ".kMbcwwccccabMk.",
        "kMbcwwccccaacbMk",
        "kMbcwccccaaccbMk",
        "kMbccccccaccccMk",
        "kMbcccccccccccMk",
        "kMbccccccccccbMk",
        "kMbcccccccccwbMk",
        ".kMbcccccccwbMk.",
        ".kMbbcccccwbbMk.",
        "..kMMbbbbbbMMk..",
        "...kkMMMMMMkk...",
        ".....kkkkkk.....",
    ], bevel=STEEL_BEVEL, **STEEL_PIXELS, a="c6e6ee", b="5f93a8", c="96c4d2", w="ffffff")


@part_icon("blower")
def blower():
    return pixels([
        ".........kkkkkk.",
        "....kkkkkkHLLMk.",
        "..kkHHLLLLLLLMk.",
        ".kHHLLMMMMLLMMk.",
        ".kHLMkkkkkkLMDk.",
        "kHLMkBBLkBBkMDk.",
        "kHLkBLkMkMkBkDk.",
        "kLLkkkMkkkMLkDk.",
        "kLLkLMkzykkkkDk.",
        "kLMkkkkyxkMLkDk.",
        "kLMkLMkkkMkkkDk.",
        "kMMkBkMkMkMBkDk.",
        "kMMMkBBkMBBkDDk.",
        ".kMDDkkkkkkDDk..",
        "..kkDDDDDDDkk...",
        "....kkkkkkk.....",
    ], **STEEL_PIXELS, **BRASS_PIXELS, B="0c0d11")


@part_icon("carbide_lamp")
def carbide_lamp():
    return pixels([
        ".....kkkkkk.....",
        "...kkHHHHLLkk...",
        "..kHLLLLLLLMMk..",
        "..kHLLMffMLMMk..",
        ".kHLLMfwwfMLMDk.",
        ".kHLLMfwwfMLMDk.",
        "..kLLLMffMLMDk..",
        "..kLLMMMMMMDDk..",
        "...kkMMDDDDkk...",
        ".....kkkkkk.....",
        ".....kzyyxk.....",
        "...kkkkkkkkkk...",
        "...kzzyyyyxxk...",
        "...kzyyyyyxxk...",
        "...kyyyyyxxxk...",
        "...kkkkkkkkkk...",
    ], **STEEL_PIXELS, **BRASS_PIXELS, f="fca32a", w="fff6c4")


@part_icon("phenolic_resin")
def phenolic_resin():
    return pixels([
        "................",
        "................",
        ".....kkkk.......",
        "....kWHLMk......",
        "...kWHLLMMk.....",
        "...kHLLMMDk.....",
        "..kkHLMMDDkkk...",
        ".kWHkMDDDkHLMk..",
        "kWHLLkkkkWHLLMk.",
        "kHLLMMk.kHLLMMDk",
        "kLLMMDk.kLLMMDDk",
        "kLMMDDk.kMMMDDk.",
        ".kMDDkkkkkMDDk..",
        "..kkkkWHLkkkk...",
        ".....kHLMk......",
        "......kkk.......",
    ], k="4a2205", D="87460a", M="bf7212", L="e79d24", H="fbc74e", W="fff2a8")


@part_icon("bakelite")
def bakelite():
    return pixels([
        "................",
        "................",
        "................",
        "......kkkkkkk...",
        "....kkWHLLLLLk..",
        "..kkWHHLLLLLLLk.",
        ".kWHLLLLLLLLLkMk",
        "kHLLLLLLLLLkkMMk",
        "kkkLLLLLLkkMMMDk",
        "kMMkkLLkkMMMMDDk",
        "kMMMMkkMMMMMDDk.",
        "kDMMMMMMMMDDkk..",
        ".kkDDMMMDDkk....",
        "...kkDDDkk......",
        ".....kkk........",
        "................",
    ], k="120504", D="35150c", M="532416", L="74382a", H="a35f45", W="d29a7c")


@part_icon("polyethylene")
def polyethylene():
    return pixels([
        "................",
        "......kkk.......",
        ".....kHHLk......",
        ".....kHLLMk.....",
        "......kLMMkkkk..",
        "..kkkk.kkkHHLLk.",
        ".kHHLLk..kHLLLMk",
        "kHHLLLMk.kLLLMMk",
        "kHLLLMMk..kkkkk.",
        "kLLLMMkkkkk.....",
        ".kkkkkHHHLLk.kk.",
        "....kHHLLLLMkHLk",
        ".kkkkHLLLLMMkLMk",
        "kHLMkLLLMMMkkkk.",
        "kLMMkkMMMkk.....",
        ".kkk..kkk.......",
    ], k="4a4a4a", D="8e8e8e", M="b4b4b4", L="dcdcdc", H="ffffff")


@part_icon("synthetic_rubber")
def synthetic_rubber():
    return pixels([
        "................",
        "................",
        "...kkkkkkkkkkkk.",
        "..kHHsHHHHsHHLk.",
        ".kHHsHHHHsHHLkMk",
        "kkkkkkkkkkkkkMMk",
        "kHLSLLLLSLLLkMDk",
        "kLLSLLMLSLLMkMDk",
        "kLLSMLLLSLLMkMDk",
        "kLLSLLLLSMLMkMDk",
        "kLMSLLMLSLLMkDDk",
        "kLLSLLLLSLMMkDk.",
        "kMMSMMMMSMMMkk..",
        "kkkkkkkkkkkkk...",
        "................",
        "................",
    ], k="2b2114", D="86704a", M="ab9566", L="d3c090", H="f3e6bd", S="2f323b", s="4a4e5a")


@part_icon("bubble_cap")
def bubble_cap():
    return pixels([
        "......kkkk......",
        "......kHMk......",
        ".....kkkkkk.....",
        "...kkWHHLLMkk...",
        "..kWHHLLLLMMDk..",
        ".kWHHLLLLLMMMDk.",
        ".kHHLLLLLLMMMDk.",
        ".kHHLLLLLLMMMDk.",
        ".kHLLLLLLLMMDDk.",
        ".kHkHLkLLkLMkDk.",
        ".kHkHLkLLkLMkDk.",
        ".kHkHLkLLkLMkDk.",
        ".kkkkkkkkkkkkkk.",
        "kWHHLLLLLLMMMDDk",
        "kkkkkkkkkkkkkkkk",
        "................",
    ], k="33190a", D="5f3414", M="8c5423", L="b47a37", H="d8a457", W="f6d592")


TIRE = [
    ".....kkkkkk.....",
    "...kkHLLMMDkk...",
    "..kLHLLMMMMDDk..",
    ".kHLLMkkkkMMDDk.",
    ".kLLMk....kMMDk.",
    "kHLMk......kMDDk",
    "kLMk........kMDk",
    "kLMk........kMDk",
    "kLMk........kMDk",
    "kLMk........kMDk",
    "kLMMk......kMDDk",
    ".kMMMk....kMDDk.",
    ".kMMMMkkkkMDDDk.",
    "..kDMMMMMMDDDk..",
    "...kkDDDDDDkk...",
    ".....kkkkkk.....",
]
TREAD = {(0, 5), (0, 10), (2, 2), (2, 13), (5, 0), (5, 15), (8, 0), (8, 15), (11, 1), (11, 14), (13, 3), (13, 12), (15, 5), (15, 10)}


@part_icon("raw_tire")
def raw_tire():
    return pixels(TIRE, k="201c1a", D="4a423d", M="655b54", L="81776e", H="a0968c")


@part_icon("tire")
def tire():
    rows = ["".join("." if (y, x) in TREAD else color for x, color in enumerate(row)) for y, row in enumerate(TIRE)]
    return pixels(rows, k="0a0a0b", D="1a1a1c", M="29292c", L="3d3d42", H="5a5a60")


@part_icon("fuel_injector")
def fuel_injector():
    return pixels([
        "......kkkk......",
        "......kHMk......",
        ".....kkkkkk.....",
        ".....kHLMDk.....",
        ".....kHLMDkkkk..",
        ".....kHLMDkHMk..",
        ".....kHLMDkkkk..",
        "....kkkkkkkk....",
        "....kzyyyxok....",
        "....kzyyyxok....",
        "....kkkkkkkk....",
        "......kzxk......",
        "......kzxk......",
        "......kyok......",
        ".......kk.......",
        ".......kk.......",
    ], **STEEL_PIXELS, **BRASS_PIXELS)


@part_icon("engine_block")
def engine_block():
    return pixels([
        "................",
        "...kkkkkkkkkkkk.",
        "..kHkkHkkHkkHMk.",
        ".kHkBBkBBkBBkkMk",
        "kHLkkLkkLkkLLkMk",
        "kkkkkkkkkkkkkMDk",
        "kHLkHLkHLkHLkMDk",
        "kLLkLLkLLkLMkMDk",
        "kLLkLLkLMkLMkMDk",
        "kLMkLMkMMkMMkMDk",
        "kLMkMMkMMkMDkDDk",
        "kkkkkkkkkkkkkDk.",
        ".kDDDDDDDDDDkk..",
        ".kkkkkkkkkkkk...",
        "................",
        "................",
    ], **STEEL_PIXELS, B="0c0d11")


@part_icon("vehicle_chassis")
def vehicle_chassis():
    return pixels([
        "................",
        ".kkk........kkk.",
        ".kBk........kBk.",
        ".kBkkkkkkkkkkBk.",
        ".kBkHHLLLLMMkBk.",
        ".kkkkkkkkkkkkkk.",
        "....kLk..kMk....",
        "....kHk..kLk....",
        "....kLkkkkMk....",
        "....kHLLLMMk....",
        "....kLkkkkMk....",
        "....kLk..kMk....",
        ".kkkkkkkkkkkkkk.",
        ".kBkHHLLLLMMkBk.",
        ".kBkkkkkkkkkkBk.",
        ".kkk........kkk.",
    ], **STEEL_PIXELS, B="2f323b")


@part_icon("armor_plate")
def armor_plate():
    return pixels([
        ".kkkkkkkkkkkk...",
        "kHHHHHHHHHHHLkk.",
        "kHkkLLLLLLkkMkRk",
        "kHkHLLLLLLkHMkRk",
        "kHLLLLLLLLLLMkRk",
        "kHLLLLLLLLLMMkRk",
        "kHLLLLLLLLMMMkRk",
        "kHLLLLLLLMMMMkRk",
        "kHLLLLLLMMMMMkRk",
        "kHLLLLLMMMMMMkRk",
        "kHkkLLMMMMkkMkRk",
        "kHkHLMMMMMkHMkRk",
        "kLMMMMMMMMMMDkRk",
        ".kkkkkkkkkkkkkRk",
        "..krrrrrrrrrrRRk",
        "...kkkkkkkkkkkk.",
    ], **STEEL_PIXELS, R="2a2a2d", r="4a4a50")


@part_icon("uncured_circuit_board")
def uncured_circuit_board():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kPPPPPPPPPPPPPPk",
        "kPbaaPPPbaPPbaPk",
        "kPaPPPPPPaPPPaPk",
        "kPaPbaPPPaaaPaPk",
        "kPPPPaPPPPPaPPPk",
        "kPbaPaaaaPPaaaPk",
        "kPPaPPPPaPPPPPPk",
        "kPPaaaPPaaaPbaPk",
        "kPPPPaPPPPaPaPPk",
        "kPbPPaaaPPaaaPPk",
        "kPaaPPPaPPPPPPPk",
        "kPPPPPPPPPPPPPPk",
        "kQQQQQQQQQQQQQQk",
        ".kkkkkkkkkkkkkk.",
    ], k="4a2f10", P="dcb673", Q="a87c3c", a="c4673a", b="ee9c64")


@part_icon("solder")
def solder():
    return pixels([
        "................",
        "...kkkkkkkkkk...",
        "..kppqqqqqqrrk..",
        "..kkkkkkkkkkkk..",
        "....kHHLLMMk....",
        "....kDDkDDDk....",
        "....kHHLLMMk....",
        "....kDDDkDDk....",
        "....kHHLLMMk....",
        "....kDDkDDDk....",
        "....kHHLLMMkk...",
        "..kkkkkkkkkkkHk.",
        "..kppqqqqqqrrkLk",
        "...kkkkkkkkkkkLk",
        ".............kk.",
        "................",
    ], k="1f2430", D="6f757e", M="979da5", L="c0c6cb", H="f4f6f7", p="7fa8dc", q="4a78b8", r="2f5690")


@part_icon("control_unit")
def control_unit():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        "kHkkkkkkkkLLLLMk",
        "kHkgggGggkLRrLMk",
        "kHkgGGgGgkLLLLMk",
        "kHkGggggGkLYyLMk",
        "kHkggggggkLLLLMk",
        "kHkkkkkkkkLkkLMk",
        "kHLLLLLLLLLkkLMk",
        "kLkkLkkLkkLLLLMk",
        "kLkkLkkLkkLLLMDk",
        "kMMMMMMMMMMMMDDk",
        ".kkkkkkkkkkkkkk.",
        "..kYk.kYk.kYk...",
        "..kkk.kkk.kkk...",
    ], **STEEL_PIXELS, g="0f3a22", G="5fe08a", r="8c1f1a", R="f0604a", y="9a7124", Y="f7dd86")


@part_icon("servo_actuator")
def servo_actuator():
    return pixels([
        ".....kkkkkk.....",
        "....kHkLLkMk....",
        "....kkkMMkkk....",
        ".....kHLMDk.....",
        "......kLMk......",
        "..kkkkkkkkkkkk..",
        ".khhccccccccbbk.",
        ".khcccccccccbak.",
        "kkkkkkkkkkkkkkkk",
        "kHkLLLLLLLLLLkMk",
        "kkkkkkkkkkkkkkkk",
        ".khcbbbbbbbbbak.",
        ".kcbbbbbbbbbaak.",
        ".kkkkkkkkkkkkkk.",
        "....r..y..w.....",
        "....r..y..w.....",
    ], **STEEL_PIXELS, a="1c3763", b="2f5690", c="4a78b8", h="8fb6e6", r="c93a30", y="e8c45c", w="d8d8d8")


@part_icon("tungsten_carbide")
def tungsten_carbide():
    return pixels([
        "................",
        ".......kk.......",
        "......kHHk......",
        ".....kHLLMk.....",
        "....kHLLLLMk....",
        "...kHLLLLLLMk...",
        "..kHLLkkkkLLMk..",
        ".kHLLkBBBBkLLMk.",
        ".kLLLkBBBBkMMDk.",
        ".kkLLLkkkkMMDkk.",
        ".kDkLLLLMMMDkDk.",
        "..kDkLLMMMDkDk..",
        "...kDkLMMDkDk...",
        "....kDkMDkDk....",
        ".....kDkkDk.....",
        "......kkkk......",
    ], k="131418", D="34353c", M="565861", L="7b7e89", H="b9bcc6", B="0a0b0d")


@part_icon("carbide_cutting_tool")
def carbide_cutting_tool():
    return pixels([
        "...........kkkk.",
        "..........kWXXYk",
        ".........kkXXYYk",
        "........kHLkYYk.",
        ".......kHLLMkk..",
        "......kHLLMDk...",
        ".....kkLLMDk....",
        "....oakkMDk.....",
        "...oabckkk......",
        "..oabco.........",
        ".oabco..........",
        "oabco...........",
        "obco............",
        "ooo.............",
        "................",
        "................",
    ], **STEEL_PIXELS, a="dcb27b", b="9a6a3d", c="754b29", o="2a180b", W="fff0a6", X="e8c45c", Y="9a7124")


@part_icon("drill_bit")
def drill_bit():
    return pixels([
        ".......kk.......",
        "......kHMk......",
        ".....kHLkMk.....",
        ".....kLkHMk.....",
        ".....kkHLMk.....",
        ".....kHLkDk.....",
        ".....kLkHMk.....",
        ".....kkHLMk.....",
        ".....kHLkDk.....",
        ".....kLkHMk.....",
        ".....kkHLMk.....",
        ".....kkkkkk.....",
        ".....kHLMDk.....",
        ".....kHLMDk.....",
        ".....kHLMDk.....",
        ".....kkkkkk.....",
    ], **STEEL_PIXELS)


@part_icon("drill_head")
def drill_head():
    return pixels([
        ".....kkkkkk.....",
        ".....kHLMDk.....",
        "....kkkkkkkk....",
        "...kHLLLLMMDk...",
        "..kHLLLLLLMMDk..",
        ".kkkkkkkkkkkkkk.",
        ".kHLMkkHLMkHLDk.",
        "kdLLMkdLLMkdLMDk",
        "kHLLMkHLLMkHLMDk",
        "kdLMMkdLMMkdMMDk",
        "kHLMDkHLMDkHMDDk",
        "kdMMDkdMMDkdMDDk",
        ".kLDkkkLDkkkLDk.",
        "..kdk..kdk..kdk.",
        "...k....k....k..",
        "................",
    ], **STEEL_PIXELS, d="8fe8e0")


@part_icon("cathode_ray_tube")
def cathode_ray_tube():
    return pixels([
        "................",
        "..........kkkk..",
        ".........khsGFk.",
        "........khgsGFk.",
        ".......khggsGFk.",
        ".kkkkkkhgggsGGk.",
        "kCckhhhggggsGGk.",
        "kCckgyyygggsGGk.",
        "kCckgyyygggsGGk.",
        "kCckggggggssGGk.",
        ".kkkkkkggggsGGk.",
        ".......kggssGGk.",
        "........kgssGGk.",
        ".........kssGGk.",
        "..........kkkk..",
        "................",
    ], k="223038", g="95b4c2", h="daebf0", s="6d8b9b", G="3fbf68", F="a6f7b6", c="9a7124", C="e8c45c", y="ffb347")


@part_icon("unsealed_cathode_ray_tube")
def unsealed_cathode_ray_tube():
    return pixels([
        "................",
        "..........kkkk..",
        ".........khsGFk.",
        "........khgsGFk.",
        ".......khggsGFk.",
        ".kkkkkkhgggsGGk.",
        "kCckhhhggggsGGk.",
        "kCckgyyygggsGGk.",
        "kCckgyyygggsGGk.",
        "kCckggggggssGGk.",
        ".kkkkkkggggsGGk.",
        "......kkggssGGk.",
        "......kskgssGGk.",
        "......kskkssGGk.",
        "......kk..kkkk..",
        "................",
    ], k="223038", g="95b4c2", h="daebf0", s="6d8b9b", G="7f9488", F="aebfb4", c="9a7124", C="e8c45c", y="5f5148")


@part_icon("nixie_tube")
def nixie_tube():
    return pixels([
        ".......kk.......",
        ".....kkwgkk.....",
        "....kwggggGk....",
        "...kwgggggGGk...",
        "...kwgOOOOgGk...",
        "...kwgOggggGk...",
        "...kwgOOOggGk...",
        "...kwggggOgGk...",
        "...kwggggOgGk...",
        "...kwgOOOggGk...",
        "...kwgggggGGk...",
        "...kkkkkkkkkk...",
        "...kHLLLLMMDk...",
        "...kkkkkkkkkk...",
        "....y..yy..y....",
        "....y..yy..y....",
    ], **STEEL_PIXELS, w="daebf0", g="5c4a48", G="7d6a66", O="ff8a2a", o="c94f10", y="e8c45c")


@part_icon("unsealed_nixie_tube")
def unsealed_nixie_tube():
    return pixels([
        "......k..k......",
        ".....kkwgkk.....",
        "....kwggggGk....",
        "...kwgggggGGk...",
        "...kwgOOOOgGk...",
        "...kwgOggggGk...",
        "...kwgOOOggGk...",
        "...kwggggOgGk...",
        "...kwggggOgGk...",
        "...kwgOOOggGk...",
        "...kwgggggGGk...",
        "...kkkkkkkkkk...",
        "...kHLLLLMMDk...",
        "...kkkkkkkkkk...",
        "....y..yy..y....",
        "....y..yy..y....",
    ], **STEEL_PIXELS, w="daebf0", g="95b4c2", G="6d8b9b", O="5f5a58", o="7f8c90", y="e8c45c")


@part_icon("high_voltage_coil")
def high_voltage_coil():
    return pixels([
        "......kkkk......",
        "......khdk......",
        "...kkkkkkkkkk...",
        "...kBbbbbbbak...",
        "....kkkkkkkk....",
        "....kwhccddk....",
        "....kddddddk....",
        "....kwhccddk....",
        "....kddddddk....",
        "....kwhccddk....",
        "....kddddddk....",
        "....kwhccddk....",
        "....kkkkkkkk....",
        "...kBbbbbbbak...",
        "...kkkkkkkkkk...",
        "................",
    ], k="2a0f08", d="8e3c20", c="c4673a", h="ee9c64", w="ffcf9e", a="35150c", b="532416", B="a35f45")


@part_icon("laminated_core")
def laminated_core():
    return pixels([
        "................",
        "kkkkk.kkkk.kkkkk",
        "kHHLk.kHLk.kHLLk",
        "kDDDk.kDDk.kDDDk",
        "kHHLk.kHLk.kHLLk",
        "kDDDk.kDDk.kDDDk",
        "kHHLk.kHLk.kHLLk",
        "kDDDk.kDDk.kDDDk",
        "kHHLkkkHLkkkHLLk",
        "kDDDDDDDDDDDDDDk",
        "kHHHLLLLLLMMMMMk",
        "kDDDDDDDDDDDDDDk",
        "kHHHLLLLLLMMMMMk",
        "kDDDDDDDDDDDDDDk",
        "kkkkkkkkkkkkkkkk",
        "................",
    ], **STEEL_PIXELS)


@part_icon("stator_winding")
def stator_winding():
    return pixels(mirrored([
        "...kkkkkkkkkk...",
        "..kMMMkzzkMMMk..",
        ".kMMkkkyykkkMMk.",
        "kMMkzykyykzykMMk",
        "kMkzyykkkkyyzkMk",
        "kMkyyk....kyykMk",
        "kkkkk......kkkkk",
        "kzyyk......kyyzk",
    ]), bevel=STEEL_BEVEL, **STEEL_PIXELS, z="e8935c", y="c96a3d")


@part_icon("welding_rod")
def welding_rod():
    return pixels([
        "................",
        ".............kk.",
        "............kHMk",
        "...........kHMk.",
        "..........kkMk..",
        ".........kabk...",
        "........kabck...",
        ".......kabck....",
        "......kabck.....",
        ".....kabck......",
        "....kabck.......",
        "...kabck........",
        "..kabck.........",
        ".kabck..........",
        ".kbck...........",
        "..kk............",
    ], **STEEL_PIXELS, a="d8ccb0", b="b8a888", c="8f8064")


@part_icon("welding_head")
def welding_head():
    return pixels([
        "................",
        "....kkkkkkkk....",
        "...kHLLLLMMDk...",
        "...kkkkkkkkkk...",
        "..kzzyyyyyxxok..",
        "..kkkkkkkkkkkk..",
        "...kHLLLLMMDk...",
        "...kHLkkkkMDk...",
        "...kHLkrRkMDk...",
        "...kHLkkkkMDk...",
        "...kkkkkkkkkk...",
        "....kzyyyxok....",
        ".....kzyxok.....",
        "......kyxk......",
        "......kHMk......",
        ".......kk.......",
    ], **STEEL_PIXELS, **BRASS_PIXELS, R="c93a30", r="ff8a70")


@part_icon("steel_frame")
def steel_frame():
    return pixels([
        "kkkkkkkkkkkkkkkk",
        "kHHLLLLLLLLLLMMk",
        "kHMkkkkkkkkkkMDk",
        "kLkMk......kMkDk",
        "kLkkMk....kMkkDk",
        "kLk.kMk..kMk.kDk",
        "kLk..kMkkMk..kDk",
        "kLk...kLLk...kDk",
        "kLk...kLLk...kDk",
        "kLk..kMkkMk..kDk",
        "kLk.kMk..kMk.kDk",
        "kLkkMk....kMkkDk",
        "kLkMk......kMkDk",
        "kMLkkkkkkkkkkMDk",
        "kMMDDDDDDDDDDDDk",
        "kkkkkkkkkkkkkkkk",
    ], **STEEL_PIXELS)


@part_icon("pressure_vessel")
def pressure_vessel():
    return pixels([
        ".....kkkkkk.....",
        ".....kzyyxk.....",
        ".....kkkkkk.....",
        "......kHMk......",
        "..kkkkkkkkkkkk..",
        ".kHHkHHHHHHkHLk.",
        "kHLLkLLLLLLkLLMk",
        "kHLLkLLLLLLkLLMk",
        "kLLLkLLLLLLkLLMk",
        "kLLLkLLLLLLkLMMk",
        "kLMMkMMMMMMkMMDk",
        "kMMMkMMMMMMkMMDk",
        ".kMDkDDDDDDkDDk.",
        "..kkkkkkkkkkkk..",
        "...kDk....kDk...",
        "...kkk....kkk...",
    ], **STEEL_PIXELS, **BRASS_PIXELS)


@part_icon("steel_cutting_tool")
def steel_cutting_tool():
    return pixels([
        "............kkk.",
        "...........kHHLk",
        "..........kHLLMk",
        ".........kHLLMk.",
        "........kHLLMk..",
        ".......kkLMDk...",
        "......oakkDk....",
        ".....oabckk.....",
        "....oabco.......",
        "...oabco........",
        "..oabco.........",
        ".oabco..........",
        "oabco...........",
        "obco............",
        "ooo.............",
        "................",
    ], **STEEL_PIXELS, a="dcb27b", b="9a6a3d", c="754b29", o="2a180b")


@part_icon("extruder_tube_die")
def extruder_tube_die():
    plate = Image.open(ASSETS / "textures/item/extruder_wire_die.png").convert("RGBA")
    image = Image.open(ASSETS / "textures/item/extruder_rod_die.png").convert("RGBA")
    center = (image.width - 1) / 2

    for y in range(image.height):
        for x in range(image.width):
            distance = np.hypot(x - center, y - center)
            is_bridge = min(abs(x - center), abs(y - center)) < 1.0 and distance < 14.0

            if distance < 8.5 or is_bridge:
                source = plate.getpixel((x, y))
                image.putpixel((x, y), source if source[3] else plate.getpixel((5, 5)))

    return image
