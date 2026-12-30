"""Item icons of the newer parts, placed pixel by pixel.

Drawn by icons.py together with the other icons.
"""

from pixel_icons import BRASS as BRASS_PIXELS
from pixel_icons import diagonal, mirrored, pixels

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


@part_icon("ptfe_billet")
def ptfe_billet():
    return pixels([
        "................",
        "....kkkkkkkk....",
        "..kkLHHHHHHLkk..",
        ".kLHHHHHHHHHHLk.",
        ".kHHHHHHHHHHHHk.",
        ".kLLHHHHHHHHLLk.",
        ".kHLLLLLLLLLLDk.",
        ".kHLLLLLLMMMMDk.",
        ".kHLLLLLLMMMMDk.",
        ".kHLLLLLLMMMMDk.",
        ".kHLLLLLLMMMMDk.",
        ".kHLLLLLLMMMMDk.",
        ".kLLLLLLLMMMDDk.",
        "..kkLLLLLMMDkk..",
        "....kkkkkkkk....",
        "................",
    ], k="596069", D="a9b4bd", M="cbd4da", L="e6ecef", H="ffffff")


@part_icon("ptfe_sheet")
def ptfe_sheet():
    return pixels([
        "................",
        "................",
        "................",
        ".......kkkk.....",
        ".....kkHHHLkk...",
        "...kkHHHHHLLLkk.",
        ".kkHHHHHHLLLLLLk",
        "kHHHHHHHLLLLLMMk",
        "kDHHHHHLLLLLMkk.",
        "kLDDHHLLLLMkkDk.",
        ".kkLDDLLMkkDDkk.",
        ".kDkkLDkkDDkk...",
        "..kkDDkDDkk.....",
        "....kkDkk.......",
        "......k.........",
        "................",
    ], k="596069", D="a9b4bd", M="cbd4da", L="e6ecef", H="ffffff")


@part_icon("ion_exchange_membrane")
def ion_exchange_membrane():
    return pixels([
        "................",
        "................",
        "................",
        "....kkkkkkkkkkk.",
        "...kHHLLLLLLLMk.",
        "...kHLLLLLHHLMk.",
        "..kHLLLLLHHLLMk.",
        "..kHLLLLHHLLMk..",
        "..kLLLLHHLLLMk..",
        ".kHLLLLLLLLLMk..",
        ".kHLLLLLLLLMk...",
        ".kkkkLLLLLLMk...",
        ".kwwDkMMMMMMk...",
        "..kwwDkkkkkk....",
        "...kkk..........",
        "................",
    ], k="7a4e1c", D="c08a3c", M="d29a48", L="eab868", H="f9dca0", w="fbecc8")


@part_icon("oil_filled_polyethylene")
def oil_filled_polyethylene():
    return pixels([
        "................",
        "......kkkk......",
        "....kkHHHLkk....",
        "...kHHHLLLLMk...",
        "..kHHLLLLLLMMk..",
        "..kHLLLLLLLMMk..",
        ".kHHLLLLLLMMMDk.",
        ".kHLLLoLLLLMMDk.",
        "kHLLLoooLLLMMMDk",
        "kHLLLowooLMMMMDk",
        "kLLLLoooooMMMDDk",
        "kLLLMMoooMMMMDDk",
        ".kMMMMMMMMMDDDk.",
        "..kkDDDDDDDDkk..",
        "....kkkkkkkk....",
        "................",
    ], k="5c5236", D="b0a270", M="cfc493", L="e8e0ba", H="fbf7e2", o="b87a22", w="f0c468")


def film_roll(**palette):
    return pixels([
        "................",
        ".....kkkkkkkkk..",
        "....kHkkkHLLLMk.",
        "...kHkcckHLLLMMk",
        "...kLkcckLHLLLMk",
        "...kLkcckLHLLLMk",
        "...kLkcckLHLLLMk",
        "...kLkcckLHLLLMk",
        "...kLkcckLHLLLMk",
        "...kLkkkkLLLLMDk",
        "...kMLLLMLLLMMk.",
        "..kHLMMMMkkkkk..",
        ".kHLLLLMMk......",
        "kHLLLLMMk.......",
        "kkkkkkkk........",
        "................",
    ], **palette)


@part_icon("polyethylene_film")
def polyethylene_film():
    return film_roll(k="5c5236", D="b0a270", M="cfc493", L="e8e0ba", H="fbf7e2", c="8a6a3c")


@part_icon("battery_separator")
def battery_separator():
    return pixels([
        "................",
        ".kkkkkkkk.......",
        "kHHHHHHHLk......",
        "kHdHHdHHdLk.....",
        "kHHHHHHHHLkkk...",
        "kHHdHHdHHLkLMk..",
        "kHHHHHHHHLkdLMk.",
        "kHdHHdHHdLkLLMk.",
        "kHHHHHHHHLkLdMk.",
        "kHHdHHdHHLkLLMk.",
        "kHHHHHHHHLkdLMk.",
        "kHdHHdHHdLkLLMk.",
        ".kLLLLLLLLkLdMk.",
        "..kkkkkkkkkLLMk.",
        "...........kkk..",
        "................",
    ], k="596069", M="cbd4da", L="dfe6ea", H="ffffff", d="8fa3b4")


CERAMIC_PLATE = [
    "................",
    "...kkkkkkkkkk...",
    "..kHHHHHHHHHMk..",
    ".kHLLLLjLLLLMDk.",
    ".kHLLLLjLLLLMDk.",
    ".kHLLLLjLLLLMDk.",
    ".kHLLLMjLLLMMDk.",
    ".kjjjjjjjjjjjDk.",
    ".kHLLLLjLLLLMDk.",
    ".kHLLLLjLLLLMDk.",
    ".kHLLLLjLLLMMDk.",
    ".kHLLLMjLLMMMDk.",
    "..kMMMMjMMMMDk..",
    "...kDDDjDDDDk...",
    "....kkkkkkkk....",
    "................",
]


@part_icon("boron_carbide_plate")
def boron_carbide_plate():
    return pixels(CERAMIC_PLATE, k="16171c", j="23252c", D="2d3038", M="3f434e", L="535866", H="7b8294")


@part_icon("silicon_carbide_plate")
def silicon_carbide_plate():
    return pixels(CERAMIC_PLATE, k="161c1a", j="25302c", D="31403a", M="455950", L="5b7268", H="87a396")


@part_icon("alumina_plate")
def alumina_plate():
    return pixels(CERAMIC_PLATE, k="4a4a4c", j="8c8a88", D="a8a5a0", M="c9c6be", L="e4e2dc", H="fbfaf6")


CARBON_BLOCK = [
    "................",
    ".......kk.......",
    ".......kSk......",
    ".......kSk......",
    ".......kRk......",
    ".....kkkRkkkk...",
    "...kkHHHRHHLLk..",
    "..kHHHLLLLLMDk..",
    ".kHHLLLLLLMDDk..",
    ".kkkkkkkkkDDDk..",
    ".kLLMLLMMkDDDk..",
    ".kMLLMMMMkDDDk..",
    ".kLMMMLMMkDDk...",
    ".kMMMMMMDkDk....",
    ".kkkkkkkkkk.....",
    "................",
]


@part_icon("raw_carbon_anode")
def raw_carbon_anode():
    return pixels(CARBON_BLOCK, k="0e0d10", D="1c1a1e", M="2a272b", L="37333a", H="4a454d", S="a9adb2", R="787c82")


@part_icon("carbon_anode")
def carbon_anode():
    return pixels(CARBON_BLOCK, k="151619", D="33353a", M="4a4d54", L="5e626b", H="838893", S="d5d9de", R="969ba3")


@part_icon("cryolite")
def cryolite():
    return pixels([
        "................",
        "................",
        ".......kkkk.....",
        ".....kkHHLLk....",
        "....kHHHLLLMk...",
        "...kHHPLLLMMMk..",
        "..kHHPLLLLMMDk..",
        "..kHLLLLLkkkkkk.",
        ".kkkkkLLkHHLLMk.",
        ".kHHLLkkHHPLMMDk",
        "kHHPLLMkHLLLMMDk",
        "kHLLLMMkLLLMMDDk",
        "kLLLMMDkMMMMDDk.",
        ".kMMMDDkkDDDkk..",
        "..kkkkk..kkk....",
        "................",
    ], k="4c5a68", D="8fa3b4", M="b4c6d2", L="d6e4ea", H="f6fbfc", P="ffffff")


SPONGE = [
    "................",
    "................",
    "......kkkk......",
    "....kkHLLMkk....",
    "...kHLoLLMoMk...",
    "..kHLLLMoMMMDk..",
    "..kLoLLMMMDoDk..",
    ".kHLLMoLMMMDDDk.",
    ".kLLMMLLoMDMDDk.",
    ".kLoMLLMMMMoDDk.",
    ".kMMLoMMDMMDDDk.",
    ".kMMMMMoDDDDoDk.",
    "..kDoMMDDDoDDk..",
    "...kkDDDkkDkk...",
    ".....kkk..k.....",
    "................",
]


@part_icon("crude_titanium_sponge")
def crude_titanium_sponge():
    return pixels(SPONGE, k="3a3634", o="f2ece0", D="6c6662", M="8c8680", L="aca69e", H="cfc9c0")


@part_icon("titanium_sponge")
def titanium_sponge():
    return pixels(SPONGE, k="26262a", o="3a3a40", D="5e5d64", M="84838b", L="a8a7ae", H="d2d1d8")


@part_icon("platinum_sponge")
def platinum_sponge():
    return pixels(SPONGE, k="34363a", o="6c6f74", D="9a9ea2", M="bcc0c2", L="dadddd", H="f8faf8")


@part_icon("platinum_gauze")
def platinum_gauze():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        ".kHHHHHHHHHHHMk.",
        ".kHkLkLkLkLkMDk.",
        ".kHLHLHLHLHLMDk.",
        ".kHkLkLkLkLkMDk.",
        ".kHLHLHLHLHLMDk.",
        ".kHkLkLkLkLkMDk.",
        ".kHLHLHLHLHLMDk.",
        ".kHkLkLkLkLkMDk.",
        ".kHLHLHLHLHLMDk.",
        ".kHkLkLkLkLkMDk.",
        ".kHMMMMMMMMMMDk.",
        ".kMDDDDDDDDDDDk.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="3c4046", D="8b9094", M="b4b9bb", L="dde0df", H="fbfcfa")


@part_icon("cemented_carbide")
def cemented_carbide():
    return pixels([
        "................",
        ".......kk.......",
        "......kHLk......",
        "......kHLk......",
        ".....kHLLMk.....",
        ".....kHLLMk.....",
        "....kHLLLMMk....",
        "....kHLkkMMk....",
        "...kHLkBBkMMk...",
        "...kHLkBBkMMk...",
        "..kHLLLkkMMMDk..",
        ".kHLLLMMMMMMDDk.",
        ".kkkkkkkkkkkkkk.",
        ".kDDDDDDDDDDDDk.",
        "..kkkkkkkkkkkk..",
        "................",
    ], k="14161c", D="363c4c", M="59627a", L="7f8aa6", H="c4cde2", B="0a0b0f")


@part_icon("cemented_carbide_cutting_tool")
def cemented_carbide_cutting_tool():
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
    ], **STEEL_PIXELS, a="dcb27b", b="9a6a3d", c="754b29", o="2a180b", W="d6def2", X="7482a6", Y="3f496a")


@part_icon("coated_cutting_tool")
def coated_cutting_tool():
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
    ], k="3a2408", H="ffe9a0", L="eec052", M="c98f2c", D="8f5f1a", W="fff6cc", X="ffd76a", Y="d08f2a",
        a="dcb27b", b="9a6a3d", c="754b29", o="2a180b")


@part_icon("raw_metal_oxide_electrode")
def raw_metal_oxide_electrode():
    return diagonal(
        (-12, 6, 4, ("c0705a", "96492f", "74331f", "562315")), (7, 13, 1, ("cfccd4", "a6a3ac", "7c7a84")),
        outline="1e1210"
    )


@part_icon("metal_oxide_electrode")
def metal_oxide_electrode():
    return diagonal(
        (
            -12, 6, 4, ("6a6486", "443f5c", "2e2a42", "1c1a2a"),
            lambda along, across: ("b4b1bc", "9b98a4", "827f8c", "6a6774") if (along + across) % 3 == 0 else None
        ),
        (7, 13, 1, ("cfccd4", "a6a3ac", "7c7a84")),
        outline="0e0d14"
    )


@part_icon("nichrome_heating_element")
def nichrome_heating_element():
    return diagonal(
        (
            -8, 8, 3, ("f4f6fb", "d4dae6", "a8b0c0"),
            lambda along, across: ("e0b48a", "b98458", "8a5c38") if (along + 8) % 2 == 0 else None
        ),
        (-13, -8, 4, ("d9dee4", "a5acb5", "7a818b", "565c66")),
        (8, 13, 4, ("d9dee4", "a5acb5", "7a818b", "565c66")),
        outline="23262d"
    )


@part_icon("silicon_carbide")
def silicon_carbide():
    return pixels([
        "................",
        ".......kk.......",
        "......kGCk......",
        ".....kGCCBk.....",
        "..kk.kGCBBk.kk..",
        ".kPVkkGCBBkkYGk.",
        ".kPVVkCCBNkYGGk.",
        "kPVVNkCBBNkYGCNk",
        "kPVNNkCBNkYGCCNk",
        "kVVNkkBBNkYGCNNk",
        "kVNNkPPkNkGCCNk.",
        ".kNkPPVVkkGCNNk.",
        ".kkPPVVVNkCNNk..",
        "..kPVVNNNkkkk...",
        "...kkkkkk.......",
        "................",
    ], k="14141e", N="262a48", B="2f5a9e", C="2f9ab0", G="58c9a2", Y="b9d96c", P="c078d8", V="6a48b4")


@part_icon("synthetic_graphite")
def synthetic_graphite():
    return pixels([
        "................",
        "................",
        "........kkkk....",
        "......kkHHLLkk..",
        "....kkHHLLLLLMk.",
        "..kkHHLLLLLMMMk.",
        ".kHHLLLSLLMMMDk.",
        ".kLLLLLLMMMkkDk.",
        ".kMLLSLMMkkDDDk.",
        ".kMMLLMkkDDDDDk.",
        ".kMMMMkMDDDDDk..",
        ".kDMMMkDDDDkk...",
        "..kDDMkDDkk.....",
        "...kkDkkk.......",
        ".....kk.........",
        "................",
    ], k="121215", D="2a2b30", M="3a3c42", L="4e5058", H="6c6f79", S="8b8f9b")


@part_icon("graphite_mold")
def graphite_mold():
    return pixels([
        "................",
        ".....kkkkkk.....",
        "...kkHHHHLLkk...",
        "..kHHkkkkkkLLk..",
        ".kHLkddddddkLMk.",
        ".kHLkddddddkLMk.",
        ".kHHLkkkkkkLMMk.",
        ".kHLLLLLLLMMMDk.",
        ".kHLLLLLLLMMMDk.",
        ".kHLLLLLLMMMDDk.",
        ".kHLLLLLLMMMDDk.",
        ".kLLLLLLMMMMDDk.",
        "..kLLLLMMMMDDk..",
        "...kkMMMMDDkk...",
        ".....kkkkkk.....",
        "................",
    ], k="121215", d="1a1a1f", D="2a2b30", M="3a3c42", L="4e5058", H="6c6f79")


@part_icon("ptfe_separator")
def ptfe_separator():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        ".kHHHHHHHHHHHLk.",
        ".kHkkkkkkkkkkDk.",
        ".kHkLpLpLpLpkDk.",
        ".kHkpLpLpLpLkDk.",
        ".kHkLpLpLpLpkDk.",
        ".kHkpLpLpLpLkDk.",
        ".kHkLpLpLpLpkDk.",
        ".kHkpLpLpLpLkDk.",
        ".kHkLpLpLpLpkDk.",
        ".kHkpLpLpLpLkDk.",
        ".kHkkkkkkkkkkDk.",
        ".kLDDDDDDDDDDDk.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], p="b4cfe2", k="596069", D="a9b4bd", M="cbd4da", L="e6ecef", H="ffffff")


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


SILICON_PIXELS = dict(k="14161d", D="2f3441", M="4d5566", L="778296", H="bcc8d8")
BLACK_PLASTIC = dict(g="33353c", G="686b75", d="202126", w="b9bcc4")


@part_icon("silicon")
def silicon():
    return pixels([
        "................",
        "................",
        "......kkkk......",
        "....kkHLLMkk....",
        "...kHHLLMMMDk...",
        "..kHLLkMLLMDDk..",
        "..kLLMMkHLLMDk..",
        ".kHLMMDkLLMMDDk.",
        ".kLLMDDkMLMDDDk.",
        ".kLMMDkHLkMMDDk.",
        ".kMMDkHLLMkDDk..",
        "..kMDkLLMMDkDk..",
        "..kkDkMMMDDkk...",
        "....kkkMDDkk....",
        "......kkkk......",
        "................",
    ], **SILICON_PIXELS)


@part_icon("polysilicon")
def polysilicon():
    return pixels([
        "................",
        "......kkkk......",
        ".....kHHLMk.....",
        "....kHLLMMDk....",
        "....kLLMMDDk....",
        "...kkkMMDDkkkk..",
        "..kHHLkkkkHHLMk.",
        ".kHLLMMkkHLLMMDk",
        ".kLLMMDkkLLMMDDk",
        ".kLMMDDkkLMMDDk.",
        ".kMMDDkHkMMDDkk.",
        "..kkkkHLLkkkkkk.",
        "....kHLLMMDk....",
        "....kLMMDDk.....",
        ".....kkkkk......",
        "................",
    ], k="1c2029", D="4c566a", M="74819a", L="a6b4ca", H="eaf2fb")


@part_icon("silicon_boule")
def silicon_boule():
    return pixels([
        ".......kk.......",
        ".......kMk......",
        "......kkMk......",
        ".....kHLMDk.....",
        "....kHLLMMDk....",
        "...kHLLMMMMDk...",
        "...kHLLMMMMDk...",
        "...kHLLMMMMDk...",
        "...kHLLMMMMDk...",
        "...kHLLMMMMDk...",
        "...kHLLMMMMDk...",
        "...kHLLMMMMDk...",
        "...kLLMMMMDDk...",
        "....kLMMMDDk....",
        ".....kkMDkk.....",
        ".......kk.......",
    ], **SILICON_PIXELS)


@part_icon("diamond_saw_blade")
def diamond_saw_blade():
    return pixels(mirrored([
        "......cwwc......",
        "...wckkkkkkcw...",
        "..ckkMMMMMMkkc..",
        ".wkMMMMMMMMMMkw.",
        ".ckMMMMMMMMMMkc.",
        ".kMMMMMkkMMMMMk.",
        "ckMMMMk..kMMMMkc",
        "wkMMMMk..kMMMMkw",
    ]), bevel=STEEL_BEVEL, **STEEL_PIXELS, c="35b8b4", w="a9f5ee")


WAFER = [
    "................",
    ".....kkkkkk.....",
    "...kkMMMMMMkk...",
    "..kMMMMMMMMMMk..",
    "..kMMMMMMMMMMk..",
    ".kMMMMMMMMMMMMk.",
    ".kMMMMMMMMMMMMk.",
    ".kMMMMMMMMMMMMk.",
    ".kMMMMMMMMMMMMk.",
    ".kMMMMMMMMMMMMk.",
    ".kMMMMMMMMMMMMk.",
    "..kMMMMMMMMMMk..",
    "..kMMMMMMMMMMk..",
    "...kMMMMMMMMk...",
    "....kkkkkkkk....",
    "................",
]


def wafer(paint, **colors):
    rows = ["".join(paint(x, y) if cell == "M" else cell for x, cell in enumerate(row)) for y, row in enumerate(WAFER)]
    return pixels(rows, **colors)


def sheen(x, y):
    band = x + y
    return "H" if band in (11, 12) else "L" if band in (10, 13, 14, 17) else "M" if band < 21 else "D"


def chips(x, y, chip="M"):
    if (x - 2) % 4 == 3 or (y - 3) % 4 == 3:
        return "g"

    return "L" if (x - 2) % 4 == 0 and (y - 3) % 4 == 0 else chip


@part_icon("rough_silicon_wafer")
def rough_silicon_wafer():
    return wafer(lambda x, y: "MDLMMDML"[(x + 3 * y) % 8], k="1f2126", D="555960", M="6a6f78", L="858b95")


@part_icon("silicon_wafer")
def silicon_wafer():
    return wafer(sheen, k="1a1d26", D="4a5468", M="66738c", L="93a3bd", H="e3ecf8")


@part_icon("junction_wafer")
def junction_wafer():
    return wafer(sheen, k="0c1230", D="1c2f78", M="2a49a6", L="4a74d4", H="a4c6ff")


@part_icon("oxidized_wafer")
def oxidized_wafer():
    return wafer(sheen, k="2a0d33", D="6a2a86", M="9440a8", L="c668c0", H="f7c4e4")


@part_icon("patterned_wafer")
def patterned_wafer():
    return wafer(chips, k="2a0d33", g="d9a24a", M="8a3a9e", L="d07ccc")


@part_icon("etched_wafer")
def etched_wafer():
    return wafer(chips, k="1a1d26", g="93a3bd", M="8a3a9e", L="d07ccc")


@part_icon("doped_wafer")
def doped_wafer():
    return wafer(chips, k="0b2a2c", g="1b5a58", M="2f9a8c", L="8fe6cf")


@part_icon("mosfet_wafer")
def mosfet_wafer():
    return wafer(chips, k="2b2010", g="4b5468", M="d3a03a", L="ffe89a")


def pyramids(x, y):
    """The tiny pyramids that lye etches into silicon."""
    return "LMDM"[(x + 2 * (y % 2)) % 4] if y % 2 else "MDDM"[(x + y) % 4]


@part_icon("coated_wafer")
def coated_wafer():
    return wafer(sheen, k="0b0a34", D="1c1a72", M="2f2ca6", L="5a50d6", H="b6a8ff")


@part_icon("textured_wafer")
def textured_wafer():
    return wafer(pyramids, k="16181e", D="343842", M="4b505c", L="737a88")


@part_icon("textured_junction_wafer")
def textured_junction_wafer():
    return wafer(pyramids, k="0a0f26", D="17265e", M="223a86", L="3f63bc")


@part_icon("passivated_wafer")
def passivated_wafer():
    return wafer(sheen, k="05060d", D="0d1020", M="171b34", L="2c3560", H="6f7fc0")


@part_icon("diode_die")
def diode_die():
    return pixels([
        "................",
        "................",
        "..kkkkkk........",
        "..kHLLLk........",
        "..kLbbMk........",
        "..kLbbMk.kkkkkk.",
        "..kLMMMk.kHLLLk.",
        "..kkkkkk.kLbbMk.",
        ".........kLbbMk.",
        "....kkkkkkLMMMk.",
        "....kHLLLkkkkkk.",
        "....kLbbMk......",
        "....kLbbMk......",
        "....kLMMMk......",
        "....kkkkkk......",
        "................",
    ], **STEEL_PIXELS, b="2f57bd")


@part_icon("mosfet_die")
def mosfet_die():
    return pixels([
        "................",
        "................",
        "...kkkkkkkkkk...",
        "...kHLLLLLLMk...",
        "...kLzyLLLLMk...",
        "...kLyxLaaLMk...",
        "...kLLLaaLLMk...",
        "...kLaaaaaaMk...",
        "...kLLLaaLLMk...",
        "...kLaaaaaaMk...",
        "...kLzyyyyxMk...",
        "...kLyyyyxxMk...",
        "...kMMMMMMMDk...",
        "...kkkkkkkkkk...",
        "................",
        "................",
    ], k="12242a", D="1f4a50", M="2c6a6c", L="3f8d88", H="86cfc0", a="1a3b48", x="9a7124", y="cf9f3c", z="f7dd86")


@part_icon("silicon_diode")
def silicon_diode():
    return pixels([
        "..............LL",
        ".............LMM",
        "............LM..",
        "..........kkM...",
        ".........kGgk...",
        "........kwggdk..",
        ".......kwwggdk..",
        "......kGgwwdk...",
        ".....kGgggwk....",
        "....kGggggk.....",
        "...kGggggk......",
        "...kggddk.......",
        "....kkkk........",
        "...LM...........",
        "..LM............",
        "LMM.............",
    ], k="121318", **BLACK_PLASTIC, L="d6dbe1", M="8b929c")


@part_icon("photovoltaic_cell")
def photovoltaic_cell():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        ".kcccHccccHccck.",
        ".kbbbHbbbbHbbbk.",
        ".kbbbHbbbbHbbbk.",
        ".kaaaHaaaaHaaak.",
        ".kbbbHbbbbHbbbk.",
        ".kbbbHbbbbHbbbk.",
        ".kaaaHaaaaHaaak.",
        ".kbbbHbbbbHbbbk.",
        ".kbbbHbbbbHbbbk.",
        ".kaaaHaaaaHaaak.",
        ".kbbbHbbbbHbbbk.",
        ".kbbbHbbbbHbbbk.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="0c1230", a="172a6c", b="274a9e", c="4a78c8", H="c3cfdd")


@part_icon("coated_photovoltaic_cell")
def coated_photovoltaic_cell():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        ".kbbcHccbbHbaak.",
        ".kbccHcbbbHaaak.",
        ".kcccHbbaaHaabk.",
        ".kHHHHHHHHHHHHk.",
        ".kccbHbaaaHabbk.",
        ".kbbbHaaabHbbbk.",
        ".kbbaHaabbHbcck.",
        ".kbaaHabbcHccck.",
        ".kHHHHHHHHHHHHk.",
        ".kaabHbbccHccbk.",
        ".kabbHbcccHcbbk.",
        ".kbbbHbccbHbbak.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="0e0c3a", a="1f1d7c", b="2f2ca6", c="4a43c8", H="dde3ee")


@part_icon("passivated_photovoltaic_cell")
def passivated_photovoltaic_cell():
    return pixels([
        "................",
        "...kkkkkkkkkk...",
        "..kaHaabHbaHak..",
        ".kaaHabbHaaHaak.",
        ".kaaHbbaHaaHaak.",
        ".kaaHbaaHaaHabk.",
        ".kabHaaaHaaHbbk.",
        ".kbbHaaaHaaHbak.",
        ".kbaHaaaHabHaak.",
        ".kaaHaaaHbbHaak.",
        ".kaaHaabHbaHaak.",
        ".kaaHabbHaaHaak.",
        ".kaaHbbaHaaHaak.",
        "..kaHbaaHaaHak..",
        "...kkkkkkkkkk...",
        "................",
    ], k="04050a", a="10132a", b="28305a", H="8b97b8")


@part_icon("laser_diode")
def laser_diode():
    return pixels([
        "................",
        ".....kkkkkk.....",
        "....kHLLLMMk....",
        "....kLkkkkMk....",
        "....kLkrrkMk....",
        "....kLkRrkMk....",
        "....kLkkkkMk....",
        "....kLLLLMMk....",
        "..kkkkkkkkkkkk..",
        "..kHLLLLLLMMDk..",
        "..kkkkkkkkkkkk..",
        "....zx.zx.zx....",
        "....zx.zx.zx....",
        "....zx.zx.zx....",
        "....yx.yx.yx....",
        "................",
    ], **STEEL_PIXELS, r="e0202c", R="ffb0a8", x="9a7124", y="cf9f3c", z="f7dd86")


@part_icon("photoresist")
def photoresist():
    return pixels([
        "................",
        "......kkkk......",
        "......kWWk......",
        "......kkkk......",
        ".....kkabkk.....",
        "....kHabbbck....",
        "...kHabbbbbck...",
        "...kabbbbbbck...",
        "...kaWWWWWWck...",
        "...kaWoooWWck...",
        "...kaWWWWWWck...",
        "...kabbbbbbck...",
        "...kabbbbbbck...",
        "....kbbbbcck....",
        ".....kkkkkk.....",
        "................",
    ], k="2b0f08", H="ffd9a0", a="d8702c", b="a8431c", c="742a14", W="ece4d2", o="5a4a3a")


@part_icon("photomask")
def photomask():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        ".kLLLLLLLLLLLMk.",
        ".kLggggggggggMk.",
        ".kLgDDgDDgDDgMk.",
        ".kLgDDgDDgDDgMk.",
        ".kLggggggggggMk.",
        ".kLgDDDDDgDDgMk.",
        ".kLgDDDDDgDDgMk.",
        ".kLggggggDDDgMk.",
        ".kLgDDgDggggwMk.",
        ".kLgDDgDDDgwwMk.",
        ".kLgggggggwwgMk.",
        ".kLMMMMMMMMMMMk.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="2a2116", L="e2b95a", M="a47a2c", g="bcdde2", w="f2fcff", D="2c343c")


@part_icon("power_mosfet")
def power_mosfet():
    return pixels([
        "................",
        "....kkkkkkkk....",
        "....kHLLLLMk....",
        "....kLLkkLMk....",
        "....kLLkkLMk....",
        "....kLLLLMMk....",
        "...kkkkkkkkkk...",
        "...kGggggggdk...",
        "...kggwwwggdk...",
        "...kggggggddk...",
        "...kgggggdddk...",
        "...kkkkkkkkkk...",
        "....HM.HM.HM....",
        "....HM.HM.HM....",
        "....LD.LD.LD....",
        "....LD.LD.LD....",
    ], **STEEL_PIXELS, **BLACK_PLASTIC)


@part_icon("transistor")
def transistor():
    return pixels([
        "................",
        ".....kkkkk......",
        "....kGgggdk.....",
        "....kgggddk.....",
        "....kgwwgdk.....",
        "....kggggdk.....",
        "....kgggddk.....",
        "....kkkkkkk.....",
        ".....H.H.H......",
        ".....H.H.H......",
        ".....L.L.L......",
        ".....L.L.L......",
        "....LL.L.LL.....",
        "....M..M..M.....",
        "....M..M..M.....",
        "................",
    ], k="121318", **BLACK_PLASTIC, M="5a606b", L="b3bac2", H="e3e8ec")


@part_icon("solid_state_circuit")
def solid_state_circuit():
    return pixels([
        "................",
        "................",
        ".kkkkkkkkkkkkkk.",
        ".khhhhhhhhhhhgk.",
        ".khkkkkkkgkkkgk.",
        ".khkGdddkckGkgk.",
        ".khkddddkgkdkgk.",
        ".khkdwwdkckkkgk.",
        ".khkddddkgggcgk.",
        ".khkkkkkkgkkkgk.",
        ".khgcgcggkGkggk.",
        ".khgcgccckkkggk.",
        ".khzxzxzxzxzxgk.",
        ".kkkkkkkkkkkkkk.",
        "................",
        "................",
    ], k="0c1a14", g="1f6a44", h="3f9c68", c="d2a044", G="6a6d78", d="2a2c34", x="9a7124", z="f7dd86", w="b9bcc4")


@part_icon("heat_sink")
def heat_sink():
    return pixels([
        "................",
        ".kk..kk..kk..kk.",
        "khckkhckkhckkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "khcdkhcdkhcdkhck",
        "kwhhhhhhhhhhhhck",
        "kcccccccccccccdk",
        "kddddddddddddddk",
        "kkkkkkkkkkkkkkkk",
        "................",
    ], k="3d160c", d="8e3c20", c="c4673a", h="ee9c64", w="ffcf9e")


@part_icon("power_module")
def power_module():
    return pixels([
        "................",
        "..kkkkkkkkkkkk..",
        ".kzykGggggdkzyk.",
        ".kyxkgggggdkyxk.",
        ".kkkkgggggdkkkk.",
        ".kWWWWWWWWWWWVk.",
        ".kWwwwwwwwwwwVk.",
        ".kWwrrrrrrrwwVk.",
        ".kWwwwwwwwwwwVk.",
        ".kWwgggggwwwwVk.",
        ".kWwwwwwwwwwwVk.",
        ".kVVVVVVVVVVVVk.",
        ".kkkkkkkkkkkkkk.",
        "..zx..zyyx..zx..",
        "..zx..zyyx..zx..",
        "................",
    ], k="17181d", g="33353c", G="686b75", d="202126", W="f2f0e8", w="d2cfc4", V="9b978a", r="c23a2c", x="9a7124", y="cf9f3c", z="f7dd86")


@part_icon("pulse_capacitor")
def pulse_capacitor():
    return pixels([
        ".....zy..zy.....",
        ".....yx..yx.....",
        "...kkkkkkkkkk...",
        "..kHLLLLLLLMMk..",
        "..kkkkkkkkkkkk..",
        "..kcbbbbbbbaak..",
        "..kcbbbbbbbaak..",
        "..kcwwwwwwwvvk..",
        "..kcbbbzbbbaak..",
        "..kcbbzzzbbaak..",
        "..kcbbbzzbbaak..",
        "..kcbbbzbbbaak..",
        "..kcwwwwwwwvvk..",
        "..kcbbbbbbbaak..",
        "...kkkkkkkkkk...",
        "................",
    ], k="10162a", L="b3bac2", M="7c8490", H="e3e8ec", a="1c3763", b="2f5690", c="5c8ccc", w="e8e4d6", v="a8a494", x="9a7124", y="cf9f3c", z="f7dd86")


THYRATRON = dict(k="1b1826", W="f4f8ff", G="b9c6d8", S="7f8ca6", M="8b929c", D="5a606b", B="a5633c", b="74402a", z="f7dd86")


@part_icon("unsealed_thyratron")
def unsealed_thyratron():
    return pixels([
        "................",
        ".......zz.......",
        "....kkk..kkk....",
        "....kWGGGGGk....",
        "...kWGGGGGGSk...",
        "...kWGkkkkGSk...",
        "...kGGMDDDGSk...",
        "...kGGGGGGGSk...",
        "...kGGGzzGGSk...",
        "...kGGzGGzGSk...",
        "...kGGzGGzGSk...",
        "...kGGGGGGGSk...",
        "....kkkkkkkk....",
        "....kBBBBbbk....",
        "....kkkkkkkk....",
        ".....z.zz.z.....",
    ], **THYRATRON)


@part_icon("thyratron")
def thyratron():
    return pixels([
        ".......kk.......",
        "......kMDk......",
        ".....kkMDkk.....",
        "....kWGGGGGk....",
        "...kWGGGGGGSk...",
        "...kWGkkkkGSk...",
        "...kGGMDDDGSk...",
        "...kGPPPPPPSk...",
        "...kGPQQQQPSk...",
        "...kGPQwwQPSk...",
        "...kGPQQQQPSk...",
        "...kGGPPPPGSk...",
        "....kkkkkkkk....",
        "....kBBBBbbk....",
        "....kkkkkkkk....",
        ".....z.zz.z.....",
    ], P="a65ad6", Q="dc8cf4", w="ffe6ff", **THYRATRON)


@part_icon("tube_inverter")
def tube_inverter():
    return pixels([
        "................",
        "..kkkk..kkkk....",
        ".kWGGSkkWGGSk...",
        ".kGPPSkkGPPSkkk.",
        ".kGQQSkkGQQSkck.",
        ".kGQQSkkGQQSkck.",
        ".kGPPSkkGPPSkck.",
        ".kkkkkkkkkkkkck.",
        "..kBbk..kBbk.kk.",
        ".kkkkkkkkkkkkkk.",
        ".kLMMMMMMMMMMDk.",
        ".kMzDDzDDzDDMDk.",
        ".kMMMMMMMMMMMDk.",
        ".kDDDDDDDDDDDDk.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], L="b3bac2", P="a65ad6", Q="dc8cf4", c="4a78b8", **THYRATRON)


@part_icon("iron_catalyst")
def iron_catalyst():
    return pixels([
        "................",
        "................",
        "......kkkk......",
        ".....kHLMDk.....",
        "..kkkkLMMDkkk...",
        ".kHLMkMMDDkHMk..",
        ".kLMMDkkkkLMMDk.",
        ".kMMDDkHLMkMDDk.",
        "..kkkkHLMMDkkk..",
        ".kHLMkLMMDDkHLk.",
        ".kLMMDkMDDkLMMDk",
        ".kMMDkkkkkkMMDDk",
        "..kkkHLkHLMkkkk.",
        "...kLMDkLMDk....",
        "....kkkkkkk.....",
        "................",
    ], k="121216", D="2c2a30", M="4a464e", L="6f6a74", H="9d97a2")


@part_icon("pvc")
def pvc():
    return pixels([
        "................",
        "...kkkkkkkkkk...",
        "..kWkHHHHHHHMk..",
        ".kWoWkLLLLLLMDk.",
        ".kLoLkMMMMMMMDk.",
        "..kLkDDDDDDDDk..",
        ".kkkkkkkkkkkkkk.",
        "..kWkHHHHHHHMk..",
        ".kWoWkLLLLLLMDk.",
        ".kLoLkMMMMMMMDk.",
        "..kLkDDDDDDDDk..",
        ".kkkkkkkkkkkkkk.",
        "..kWkHHHHHHHMk..",
        ".kWoWkLLLLLLMDk.",
        ".kLoLkMMMMMMMDk.",
        "..kkkkkkkkkkkk..",
    ], k="2c333e", o="171b22", D="67748a", M="8996aa", L="aab5c5", H="cdd6e1", W="edf2f7")


@part_icon("nylon")
def nylon():
    return pixels([
        "................",
        "...bbbbbbbbbb...",
        "..bRRRRRRRRSSb..",
        "...bbbbbbbbbb...",
        "....kHWHLLMk....",
        "...kHWWHLLMMk...",
        "...kLMMMMDDDk...",
        "...kHWWHLLMMk...",
        "...kLMMMMDDDkkk.",
        "...kHWWHLLMMkWHk",
        "...kLMMMMDDDk.kH",
        "...kHWWHLLMMk.kH",
        "....kLMMMDDk..kH",
        "...bbbbbbbbbbkHk",
        "..bRRRRRRRRSSbk.",
        "...bbbbbbbbbb...",
    ], k="5a5648", D="b3ac94", M="cdc7b0", L="e2ddca", H="f3f0e2", W="ffffff", b="1d3a4a", R="4f93ad", S="336c84")


@part_icon("epoxy_resin")
def epoxy_resin():
    return pixels([
        "................",
        "....gggggggg....",
        "...gGGGGGGFFg...",
        "...gFFFFFFEEg...",
        "....gggggggg....",
        "...kWqqqqqqqk...",
        "..kWqqqqqqqqqk..",
        "..kWkkkkkkkkqk..",
        "..kHHLLLLLLMMk..",
        "..kHWHLLLLLMDk..",
        "..kHWLLLWLLMDk..",
        "..kHLLLLLLMMDk..",
        "..kLLWLLLLMMDk..",
        "..kLLLLLLMMDDk..",
        "..kkMMMMMDDDkk..",
        "....kkkkkkkk....",
    ], k="4b3a14", D="b98524", M="d9a838", L="efc957", H="fbe48f", W="fffbe0", q="c9dcdf",
        g="24272d", G="a3a9b1", F="7a818b", E="565c66")


@part_icon("platinum_bushing")
def platinum_bushing():
    return pixels([
        "................",
        "................",
        "kkkkkkkkkkkkkkkk",
        "kHHHHHHHHHHHHHMk",
        "kLooaaaaaaaooMDk",
        ".kLoaabbbaaoMDk.",
        ".kHLLLLLLLLMMDk.",
        "..kLLMMMMMMMDk..",
        "..kMMDDDDDDDDk..",
        "..kkkkkkkkkkkk..",
        "...kMk.kMk.kMk..",
        "...kDk.kDk.kDk..",
        "....a...a...a...",
        "....w...w...w...",
        "....w...w...w...",
        "....w...w...w...",
    ], k="3c4046", D="8b9094", M="b4b9bb", L="dde0df", H="fbfcfa", o="6a2208", a="ff9a32", b="ffd98a", w="e4f4ee")


@part_icon("superalloy_blade")
def superalloy_blade():
    return pixels([
        "................",
        ".........kkkk...",
        "........kHHLMk..",
        ".......kHHLLMk..",
        ".......kHLoLMDk.",
        "......kHLLLMMDk.",
        "......kHLoLMDk..",
        "......kHLLMMDk..",
        ".....kHLoMMDk...",
        ".....kHLLMMDk...",
        ".....kHLLMDk....",
        "..kkkkkkkkkkkk..",
        "..kHLLMMMMMDDk..",
        "...kkLMMMDDkk...",
        "....kLMMMDDk....",
        "....kkkkkkkk....",
    ], k="2f333c", D="6b7280", M="949cab", L="b7bfcc", H="e6ebf2", o="4a4f5b")


@part_icon("gas_turbine_wheel")
def gas_turbine_wheel():
    return pixels([
        "......kkkk......",
        "...kkkHkLkkkk...",
        "..kHkHLkLLkHLk..",
        "..kLHkLkLkHLMk..",
        ".kkkLLkkkkLLkkk.",
        ".kHHkkHHLLkkLLk.",
        "kkkLkHoooLLkLkkk",
        "kHLLkHoSsoLkLLMk",
        "kLLMkLosgoMkLMMk",
        "kkkMkLLoooMkMkkk",
        ".kLLkkLMMMkkMMk.",
        ".kkkLLkkkkMMkkk.",
        "..kLLkMkMkLMDk..",
        "..kLMkMLkMMkDk..",
        "...kkkkMkMkkk...",
        "......kkkk......",
    ], k="2f333c", D="6b7280", M="949cab", L="b7bfcc", H="e6ebf2", o="7a5a34", S="f2f2ee", s="c2c4c6", g="8d9094")


@part_icon("compressor_rotor")
def compressor_rotor():
    return pixels([
        "................",
        "...kk...........",
        "..kHLk.kk.......",
        "..kHLkkHLk.kk...",
        "..kLLkkHLkkHLk..",
        "..kLMkkLLkkLLk..",
        "kkkLMkkLMkkLMkkk",
        "kSsLMSsLMSsLMSsk",
        "ksgLMsgLMsgLMsgk",
        "kkkLMkkLMkkLMkkk",
        "..kLMkkLMkkLMk..",
        "..kMMkkMMkkMDk..",
        "..kMDkkMDk.kk...",
        "..kMDk.kk.......",
        "...kk...........",
        "................",
    ], k="33363d", D="7c7f88", M="a3a6b0", L="c6c9d2", H="f0f1f6", S="b89a5a", s="94783e", g="6d5628")


@part_icon("glass_fiber")
def glass_fiber():
    return pixels([
        "................",
        "................",
        "....kkkkkkkkkk..",
        "..kkWHWHWHWHWHk.",
        ".kHkHLHLHLHLHLMk",
        "kHkkkWHWHWHWHWMk",
        "kLkokLHLHLHLHLDk",
        "kLkokHLHLHLHLMDk",
        "kMLkLMLMLMLMLMDk",
        ".kMMkLMLMLMLMDk.",
        "..kkkMDMDMDMDkk.",
        "kWHWHWHWHWHWk...",
        "kHLHLHLHLHLHLk..",
        ".kLMLMLMLMLMLMk.",
        "..kkkkkkkkkkkkk.",
        "................",
    ], k="3f5450", o="22302d", D="93ada6", M="b2c8c1", L="cfe0da", H="e6f1ed", W="ffffff")


@part_icon("silicone_rubber")
def silicone_rubber():
    return pixels([
        "................",
        "................",
        "...kkkk.........",
        "..kHWHHkkkk.....",
        ".kHLkkLHHHHkkk..",
        "kHLkMMkLLHHHHHkk",
        "kLkMkkMkLLLLHHHk",
        "kLkMkLMkLLLLLLMk",
        "kLMkkMLkLLLLLMMk",
        "kMLMMMkLLLLLMMDk",
        ".kMLLkMMLLMMMDk.",
        "..kkkMMMMMMDDkk.",
        "....kkkDDDDkk...",
        ".......kkkk.....",
        "................",
        "................",
    ], k="4a120a", D="8f2a18", M="b43c22", L="d65a34", H="ee8658", W="ffc3a0")


@part_icon("nickel_catalyst")
def nickel_catalyst():
    return pixels([
        "................",
        "................",
        "................",
        "......kkk.......",
        ".....kHLMk......",
        "...kkLMkMDkk....",
        "..kHLkMMDkHLk...",
        ".kHkMMkkkHLkMk..",
        ".kLMMDkHkLMMDkk.",
        "kkkMDkHLMkMDkHLk",
        "kHLkkHLkMMkkHkMk",
        "kLkMMLMMMDkLLMDk",
        "kMMMDkMkDDkMMkDk",
        ".kDDDkkDDkkkDDk.",
        "..kkk..kk...kk..",
        "................",
    ], k="1b1912", D="45402f", M="6a634a", L="918a6c", H="c4bd9c")


@part_icon("gold_catalyst")
def gold_catalyst():
    return pixels([
        "................",
        "................",
        "......kkkk......",
        "....kkLLMMkk....",
        "...kLLyMMMMDk...",
        "..kLyYMMkMyMDk..",
        "..kLMyMMMyYMDkk.",
        ".kLMMMkMMMyMMDDk",
        ".kLyMMMMyMMMkMDk",
        ".kMYyMMMYyMMMyDk",
        ".kMyMMkMyMMMyYDk",
        ".kMMMMMMMMkMMyDk",
        "..kDMyMMDDMMDDk.",
        "...kkDDDDDDDkk..",
        ".....kkkkkkk....",
        "................",
    ], k="0e0d10", D="1f1d22", M="302d34", L="4c4852", y="c98f1e", Y="ffdc5e")


CATALYST_POWDER = [
    "................",
    "................",
    "................",
    "................",
    ".......kk.......",
    "......kLMk......",
    ".....kLyMMk.....",
    "....kLMMMyMk....",
    "...kLMyMMMMMk...",
    "...kMMMMYMMyDk..",
    "..kLMYMMMMMMMDk.",
    ".kLMMMMyMMYMMDk.",
    ".kMyMMMMMMMMyDDk",
    ".kDMMDyDDMMDDDDk",
    "..kkkkkkkkkkkkk.",
    "................",
]


@part_icon("platinum_catalyst")
def platinum_catalyst():
    return pixels(CATALYST_POWDER, k="0c0c0f", D="1c1c21", M="2c2c33", L="4a4a54", y="9fb0bd", Y="eef6fa")


@part_icon("platinum_ruthenium_catalyst")
def platinum_ruthenium_catalyst():
    return pixels(CATALYST_POWDER, k="0c0c0f", D="1c1c21", M="2c2c33", L="4a4a54", y="b0673c", Y="eef6fa")


def cell_membrane(**colors):
    """A black electrode in the middle of a clear film with a colored seal around it."""
    return pixels([
        "................",
        "................",
        "....kkkkkkkkkkk.",
        "...kSSSSSSSSSsk.",
        "...kSwwwwwwwWsk.",
        "...kSwBBBBBbWsk.",
        "..kSwBBgBBBbWsk.",
        "..kSwBBBBgBbWsk.",
        "..kSwBgBBBBbWk..",
        "..kSwBBBBBgbWk..",
        ".kSwBBBgBBBbWk..",
        ".kSwbbbbbbbbWk..",
        ".kSwWWWWWWWWsk..",
        ".ksssssssssssk..",
        "..kkkkkkkkkkk...",
        "................",
    ], k="24201c", w="fbecc8", W="eab868", B="2c2c33", b="17171b", g="565661", **colors)


@part_icon("hydrogen_cell_membrane")
def hydrogen_cell_membrane():
    return cell_membrane(S="cf5a50", s="8c2f2a")


@part_icon("methanol_cell_membrane")
def methanol_cell_membrane():
    return cell_membrane(S="5fae6a", s="2f6f42")


@part_icon("graphite_flow_plate")
def graphite_flow_plate():
    return pixels([
        "................",
        "..kkkkkkkkkkkk..",
        ".kHLLLLLLLLLLMk.",
        ".kLoMMMMMMMMoDk.",
        ".kLMccccccccMDk.",
        ".kLMMMMMMMMcMDk.",
        ".kLMccccccccMDk.",
        ".kLMcMMMMMMMMDk.",
        ".kLMccccccccMDk.",
        ".kLMMMMMMMMcMDk.",
        ".kLMccccccccMDk.",
        ".kLMcMMMMMMMMDk.",
        ".kLoccccccccoDk.",
        ".kMDDDDDDDDDDDk.",
        "..kkkkkkkkkkkk..",
        "................",
    ], k="0f0f12", D="2a2b31", M="44464e", L="666973", H="8b8f9a", c="1b1b20", o="c9cdd4")


COBALT_WRAP = dict(Q="8f7bd6", q="6a55b4", p="4b3a8c", P="33265f")
IRON_WRAP = dict(G="5fae6a", g="3f8650", j="2a5f3a")


@part_icon("lithium_cobalt_battery_cell")
def lithium_cobalt_battery_cell():
    return pixels([
        "......kkkk......",
        "......kHLk......",
        "....kkkkkkkk....",
        "...kHHLLMMMDk...",
        "...kkkkkkkkkk...",
        "...kQQqqqqppk...",
        "...kQQqqqqppk...",
        "...kQQqqqqppk...",
        "...kwwyyyyxxk...",
        "...kwwyyyyxxk...",
        "...kQQqqqqppk...",
        "...kQQqqqqppk...",
        "...kQQqqqqppk...",
        "...kqqppppPPk...",
        "...kLLMMMMDDk...",
        "....kkkkkkkk....",
    ], w="fff0a8", y="f0c23c", x="b5831f", **COBALT_WRAP, **STEEL_PIXELS)


@part_icon("lithium_iron_phosphate_battery_cell")
def lithium_iron_phosphate_battery_cell():
    return pixels([
        "................",
        "..kkkk....kkkk..",
        "..kRrk....kHMk..",
        ".kkkkkkkkkkkkkk.",
        ".kHLLLLLLLLLLMk.",
        ".kLMMMMMMMMMMDk.",
        ".kkkkkkkkkkkkkk.",
        ".kGGGGGGGGGGGgk.",
        ".kGGGGGGGGGGGgk.",
        ".kwwwwwwwwwwwWk.",
        ".kGGGGGGGGGGGgk.",
        ".kGGGGGGGGGGGgk.",
        ".kGGGGGGGGGGGgk.",
        ".kGgggggggggjjk.",
        ".kgjjjjjjjjjjjk.",
        ".kkkkkkkkkkkkkk.",
    ], R="ee9c64", r="c4673a", w="eef2e8", W="b9c4b2", **IRON_WRAP, **STEEL_PIXELS)


@part_icon("lithium_cobalt_power_cell")
def lithium_cobalt_power_cell():
    return pixels([
        "....kkkkkkkk....",
        "...kHLLLLLLMk...",
        "...kLkkkkkkMk...",
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        "kLMMMMMMMMMMMMDk",
        "kkkkkkkkkkkkkkkk",
        "kHMkHMkHMkHMkHMk",
        "kQqkQqkQqkQqkQqk",
        "kQqkQqkQqkQqkQqk",
        "kwyywyywyywyyyxk",
        "kQqkQqkQqkQqkQqk",
        "kQqkQqkQqkQqkQqk",
        "kqpkqpkqpkqpkqpk",
        "kLMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
    ], w="fff0a8", y="f0c23c", x="b5831f", **COBALT_WRAP, **STEEL_PIXELS)


@part_icon("lithium_iron_phosphate_power_cell")
def lithium_iron_phosphate_power_cell():
    return pixels([
        ".kkkkk....kkkkk.",
        ".kwRRk....kwRRk.",
        ".kRrrk....kRrrk.",
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        "kLMMMMMMMMMMMMDk",
        "kkkkkkkkkkkkkkkk",
        "kGGGGyyGGGyyGGgk",
        "kGGGyyGGGyyGGGgk",
        "kGGyyyyGyyyyGGgk",
        "kGGGyyGGGyyGGGgk",
        "kGGyyGGGyyGGGGgk",
        "kGGyGGGGyGGGGGgk",
        "kggggggggggggjjk",
        "kLMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
    ], w="ffcf9e", R="ee9c64", r="a04c2a", y="ffe45c", **IRON_WRAP, **STEEL_PIXELS)


@part_icon("uncured_epoxy_circuit_board")
def uncured_epoxy_circuit_board():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kPQPQPQPQPQPQPQk",
        "kQcccccccccQPQPk",
        "kPcbbbbbbacPQPQk",
        "kQcbccccbacQPQPk",
        "kPcbcPQcbacccPQk",
        "kQcbcQPcbbbacQPk",
        "kPcbcPQcccbacPQk",
        "kQcbccccccbacQPk",
        "kPcbbbbbbbbacPQk",
        "kQcaaaaaaaaacQPk",
        "kPcccccccccccPQk",
        "kQPQPQPQPQPQPQPk",
        "kqqqqqqqqqqqqqqk",
        ".kkkkkkkkkkkkkk.",
    ], k="2e4a34", P="c9dfb4", Q="b4d0a0", q="7fa274", c="a04c2a", a="c4673a", b="ee9c64")


@part_icon("epoxy_circuit_board")
def epoxy_circuit_board():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kGGGGGGGGGGGGGgk",
        "kGwhhhhwGwhhwGgk",
        "kGGGGGGhGhGGhGgk",
        "kGwhhwGhGhGGwGgk",
        "kGhGGhGwGwGGGGgk",
        "kGhGGhGGGGGGwGgk",
        "kGwGGwhhhwGGhGgk",
        "kGGGGGGGGhGGhGgk",
        "kGwhhhhwGhGGhGgk",
        "kGGGGGGhGwhhwGgk",
        "kGwhhhhwGGGGGGgk",
        "kggggggggggggggk",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="0c2a1a", g="1f5c37", G="2f8450", h="e0b04a", w="ffe9a4")


@part_icon("gun_receiver")
def gun_receiver():
    return pixels([
        "................",
        "................",
        "................",
        ".kkkkkkkkkkkkk..",
        ".kHLLLLLLLLLMk..",
        ".kLMMkkkkMMMDkk.",
        ".kLMMkBBkMMMDMk.",
        ".kLMMkkkkMMMDkk.",
        ".kMMMMMMMMMDDk..",
        ".kkkkkDDDkkkkk..",
        ".kxykk.k..k.....",
        ".kxyk..kkk......",
        "kxykk...........",
        "kxyk............",
        "kkkk............",
        "................",
    ], **STEEL_PIXELS, B="0c0d11", x="8a4a26", y="5e2f18")


@part_icon("gun_barrel")
def gun_barrel():
    return pixels([
        ".............kk.",
        "............kHMk",
        "...........kHMkk",
        "..........kHMDk.",
        ".........kHMDk..",
        "........kHMDk...",
        ".......kHMDk....",
        "......kHMDk.....",
        ".....kHMDk......",
        "...kkHMDk.......",
        "..kHLkDk........",
        ".kHLLMkk........",
        ".kLLMMDk........",
        ".kkMMDk.........",
        "..kkkk..........",
        "................",
    ], **STEEL_PIXELS)


@part_icon("railgun_rail")
def railgun_rail():
    copper = ("ffcf9e", "ee9c64", "c4673a", "a04c2a", "8e3c20")
    carbide = ("ee9c64", "ee9c64", "565a66", "3e414b", "2a2c34")

    return diagonal(
        (-12, 12, 2, copper, lambda along, across: carbide if (along + 12) % 7 < 4 else None),
        outline="2a120a"
    )


@part_icon("exoskeleton_frame")
def exoskeleton_frame():
    return pixels([
        ".....kkkkkk.....",
        ".....kHLLMk.....",
        ".....kkLMkk.....",
        "..kkkkkLMkkkkk..",
        "..kHLLLLLMMMDk..",
        "..kLkkkLMkkkMk..",
        "..kLk.kLMk.kMk..",
        "..kyk.kLMk.kyk..",
        "..kLk.kLMk.kMk..",
        "..kk.kkLMkk.kk..",
        "....kHLLMMDk....",
        "....kyk..kyk....",
        "....kLk..kMk....",
        "....kLk..kMk....",
        "...kkLk..kMkk...",
        "...kHLk..kMDk...",
    ], **STEEL_PIXELS, y="cf9f3c")
