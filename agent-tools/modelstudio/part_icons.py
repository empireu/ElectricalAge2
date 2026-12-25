"""Item icons of the steel parts and what is built from them.

Drawn by icons.py together with the other icons.
"""

import numpy as np
from PIL import Image

from iconstudio import *
from pixel_icons import BRASS as BRASS_PIXELS
from pixel_icons import pixels, mirrored

PART_ICONS = {}

SHAFT_START, SHAFT_END = np.array((-6.6, -6.6, -3.0)), np.array((6.6, 6.6, 3.0))
STEEL_PIXELS = dict(k="1b1e26", D="3f4858", M="6b788c", L="96a3b6", H="d3dae2")
STEEL_BEVEL = {"M": ("L", "D")}
BORE = ramp("07080a", "0c0d11", "14161b", "1c1f26", "262a33", "333843")


def part_icon(name, texture=None, base=False):
    def register(function):
        PART_ICONS[name] = (function, texture, base)
        return function

    return register


def piece(start, end, radius, *ramps, **options):
    """A round piece on the diagonal of the icon, from the lower left to the upper right."""
    along_shaft = SHAFT_END - SHAFT_START
    return rod(SHAFT_START + along_shaft * start, SHAFT_START + along_shaft * end, radius, *ramps, **options)


def front_bore(half, radius):
    return lambda points: ((points[..., 2] > half - 0.35) & (np.hypot(points[..., 0], points[..., 1]) < radius)).astype(int)


@part_icon("steel_shaft")
def steel_shaft():
    return render(
        piece(0.0, 0.16, 1.3, STEEL, round_=0.3, gloss=0.6), piece(0.14, 0.42, 2.0, STEEL, gloss=0.6),
        piece(0.4, 0.62, 2.7, STEEL, gloss=0.7), piece(0.6, 0.86, 2.0, STEEL, gloss=0.6),
        piece(0.84, 1.0, 1.3, STEEL, round_=0.3, gloss=0.6)
    )


@part_icon("steel_tube")
def steel_tube():
    half = np.linalg.norm(SHAFT_END - SHAFT_START) * 0.94 / 2
    return render(piece(0.03, 0.97, 2.9, STEEL, BORE, marks=front_bore(half, 1.9), gloss=0.6))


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
    webs = [
        Solid(box((1.15, half, 1.9), 0.3), STEEL, center=(x, y, 0), gloss=0.4, level=-0.05)
        for x, y, half in ((-3.9, 1.7, 4.2), (0.0, 0.0, 5.9), (3.9, -1.7, 4.2))
    ]
    return render(
        rod((-7.6, 0, 0), (-4.0, 0, 0), 2.0, STEEL, gloss=0.6), rod((4.0, 0, 0), (7.6, 0, 0), 2.0, STEEL, gloss=0.6),
        rod((-4.0, 4.0, 0), (0.0, 4.0, 0), 1.8, IRON, gloss=0.8, level=0.06),
        rod((0.0, -4.0, 0), (4.0, -4.0, 0), 1.8, IRON, gloss=0.8, level=0.06), *webs
    )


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
    def vanes(points):
        radius = np.hypot(points[..., 0], points[..., 1])
        turn = np.arctan2(points[..., 1], points[..., 0]) / (2 * np.pi) * 6 + radius * 0.13
        return np.where((radius > 2.2) & (turn % 1.0 < 0.42), -0.42, 0.05)

    return render(
        Solid(disc(7.0, 1.0, 0.3), BRONZE, shade=vanes, gloss=0.2),
        Solid(disc(2.1, 1.2, 0.3), BRONZE, BORE, center=(0, 0, 1.4), marks=front_bore(1.2, 0.9), gloss=0.5)
    )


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
    def intake(points):
        radius = np.hypot(points[..., 0], points[..., 1])
        return ((radius < 2.9) & (points[..., 2] > 1.8)).astype(int)

    return render(
        Solid(disc(5.4, 2.2, 0.4), GREEN, BORE, center=(-1.4, -1.4, 0), marks=intake, gloss=0.25),
        Solid(box((2.9, 1.9, 1.9), 0.3), GREEN, center=(3.9, 2.9, -0.2), gloss=0.2),
        Solid(box((0.7, 2.7, 2.5), 0.2), IRON, center=(6.9, 2.9, -0.2), gloss=0.4),
        Solid(disc(1.2, 0.7, 0.2), BRASS, center=(-1.4, -1.4, 2.6), gloss=0.5)
    )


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
    grains = [((-3.4, -2.6, 0), (3.2, 2.6, 3.0)), ((3.0, -2.8, 1.0), (3.4, 2.4, 2.8)), ((0.2, 1.4, 0), (3.6, 3.0, 3.0)),
              ((-4.6, 1.6, -1), (1.7, 1.5, 1.6)), ((4.6, 2.2, -1), (1.8, 1.6, 1.6))]
    return render(*(Solid(ball(radii), AMBER, center=center, gloss=0.7, shade=speckle(index, 0.12)) for index, (center, radii) in enumerate(grains)))


@part_icon("bakelite")
def bakelite():
    brown = ramp("120504", "27100a", "3f1a10", "5a2818", "7c3c26", "c98c6c")
    return render(
        Solid(box((6.4, 1.5, 4.4), 0.5), brown, frame=ISO, center=(0, -2.2, 0), gloss=0.8),
        Solid(box((6.4, 1.5, 4.4), 0.5), brown, frame=ISO, center=(0, 1.6, 0), gloss=0.8)
    )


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
    def stick(offset):
        start, end = np.array((-6.8, -6.8, -2.0)) + offset, np.array((5.4, 5.4, 2.0)) + offset
        middle = start + (end - start) * 0.24
        return [rod(start, middle, 0.75, IRON, gloss=0.7), rod(middle, end, 1.35, CREAM, round_=0.2, gloss=0.05)]

    return render(*stick(np.array((-1.6, 2.2, -1.0))), *stick(np.array((2.0, -1.4, 1.0))))


@part_icon("welding_head")
def welding_head():
    frame = along((-0.5, -1.0, 0.25))
    return render(
        Solid(box((2.5, 2.2, 3.0), 0.4), BLUE, frame=frame, center=(2.6, 4.2, 0), gloss=0.3),
        Solid(box((1.7, 1.5, 1.5), 0.2), DARK, frame=frame, center=(0.6, 0.2, 0.6), gloss=0.2),
        rod((-0.2, -1.4, 0.9), (-1.9, -4.8, 1.7), 1.5, COPPER, taper=0.35, gloss=0.6),
        rod((-1.9, -4.8, 1.7), (-3.0, -7.0, 2.2), 0.55, BRASS, gloss=0.6),
        tube([(4.0, 6.6, 0), (6.4, 6.6, 0), (6.9, 3.0, 0), (6.4, -1.4, 0)], 0.8, RUBBER)
    )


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
    return render(
        rod((-6.6, -1.4, 0), (6.6, -1.4, 0), 4.6, STEEL, round_=3.4, gloss=0.5),
        rod((-3.6, -1.4, 0), (-2.6, -1.4, 0), 4.95, DARK, gloss=0.3),
        rod((2.6, -1.4, 0), (3.6, -1.4, 0), 4.95, DARK, gloss=0.3),
        rod((0, 2.6, 0), (0, 5.0, 0), 1.5, STEEL, gloss=0.4),
        rod((0, 4.8, 0), (0, 6.2, 0), 2.6, BRASS, gloss=0.5)
    )


@part_icon("steel_cutting_tool")
def steel_cutting_tool():
    frame = along((1.0, 1.0, 0.35))
    return render(
        Solid(box((1.7, 1.7, 6.0), 0.2), STEEL, frame=frame, center=(-2.0, -2.0, 0), gloss=0.35),
        Solid(box((1.1, 1.5, 2.6), 0.2), BRASS, frame=frame, center=(4.6, 4.6, 1.4), gloss=0.5, level=0.05)
    )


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
