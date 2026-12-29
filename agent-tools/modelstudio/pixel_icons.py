"""Item icons placed pixel by pixel, for shapes whose lines break when a solid is scaled down to 16 pixels.

Drawn by icons.py together with the rendered icons.
"""

from PIL import Image

PIXEL_ICONS = {}

METAL = dict(k="23262d", D="5a606b", M="8b929c", L="b3bac2", H="e3e8ec")
DARK_METAL = dict(k="121318", D="2a2c34", M="3e414b", L="565a66", H="7f8492")
GRAY = dict(k="4a4a4a", D="8e8e8e", M="b4b4b4", L="d6d6d6", H="ffffff")
COPPER = dict(k="3d160c", d="8e3c20", c="c4673a", h="ee9c64", w="ffcf9e")
BRASS = dict(o="5a3d10", x="9a7124", y="cf9f3c", z="f7dd86")
BLUE = dict(c="4a78b8", b="2f5690", a="1c3763")


def pixel_icon(name, texture=None, base=False):
    def register(function):
        PIXEL_ICONS[name] = (function, texture, base)
        return function

    return register


def parse(color):
    return tuple(int(color[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def pixels(rows, bevel=None, **colors):
    """The bevel gives a fill a light color below and right of an outline, and a dark one above and left of it."""
    assert len(rows) == 16 and all(len(row) == 16 for row in rows), [(i, len(row)) for i, row in enumerate(rows)]
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))

    def is_edge(x, y):
        return not (0 <= x < 16 and 0 <= y < 16) or rows[y][x] in "k."

    for y, row in enumerate(rows):
        for x, character in enumerate(row):
            if character == ".":
                continue

            if bevel and character in bevel:
                light, dark = bevel[character]

                if is_edge(x - 1, y) or is_edge(x, y - 1):
                    character = light
                elif is_edge(x + 1, y) or is_edge(x, y + 1):
                    character = dark

            image.putpixel((x, y), parse(colors[character]))

    return image


def mirrored(top):
    return top + top[::-1]


def diagonal(*parts, outline):
    """Parts are (start, end, half width, colors from the lit to the dark side, optional pattern) along the diagonal."""
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    filled = set()

    for start, end, half, colors, *pattern in parts:
        for y in range(16):
            for x in range(16):
                along, across = x - y, x + y - 15

                if start <= along <= end and abs(across) <= half:
                    chosen = pattern[0](along, across) if pattern else None
                    ramp = chosen or colors
                    index = min(len(ramp) - 1, (across + half) * len(ramp) // (2 * half + 1))
                    image.putpixel((x, y), parse(ramp[index]))
                    filled.add((x, y))

    for x, y in list(filled):
        for neighbor in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
            if neighbor not in filled and 0 <= neighbor[0] < 16 and 0 <= neighbor[1] < 16:
                image.putpixel(neighbor, parse(outline))

    return image


METAL_BEVEL = {"M": ("H", "D")}
SHAFT = ("e3e8ec", "b3bac2", "6d747f")


# Tinted bases

def sheet(k, top, light, side):
    return pixels([
        "................",
        "................",
        "................",
        ".......kk.......",
        ".....kkHHkk.....",
        "...kkHHLLLLkk...",
        ".kkHHLLLLLLLLkk.",
        "kHHLLLLLLLLLLLLk",
        "kkkLLLLLLLLLLkkk",
        "kDDkkLLLLLLkkDDk",
        ".kkDDkkLLkkDDkk.",
        "...kkDDkkDDkk...",
        ".....kkDDkk.....",
        ".......kk.......",
        "................",
        "................",
    ], k=k, L=top, H=light, D=side)


@pixel_icon("plate_base", base=True)
def plate_base():
    return sheet("4a4a4a", "d6d6d6", "ffffff", "8e8e8e")


@pixel_icon("hot_plate_base", base=True)
def hot_plate_base():
    return sheet("6e6e6e", "f0f0f0", "ffffff", "b4b4b4")


@pixel_icon("capacitor_separator")
def capacitor_separator():
    return sheet("17151a", "38353d", "5c5863", "cbb992")


@pixel_icon("rubber_wood_panel")
def rubber_wood_panel():
    return sheet("17151a", "38383d", "5e5e66", "b98550")


@pixel_icon("wire_base", base=True)
def wire_base():
    return pixels([
        "................",
        ".....kkkkkk.....",
        "...kkHHHHHHkk...",
        "..kHHkkkkkkLLk..",
        ".kHkkHHHHHHkkLk.",
        ".kHkHkkkkkkLkLk.",
        "kHkHk......kLkLk",
        "kHkHk......kMkMk",
        "kLkLk......kMkMk",
        "kLkLk......kMkDk",
        ".kLkLkkkkkkMkDk.",
        ".kLkkLLMMMMkkDk.",
        "..kLLkkkkkkMDkk.",
        "...kkLLMMMMkkMDk",
        ".....kkkkkk..kMk",
        "..............k.",
    ], **GRAY)


# Round metal parts

@pixel_icon("iron_gear")
def iron_gear():
    return pixels(mirrored([
        "......kkkk......",
        "..kkk.kMMk.kkk..",
        ".kMMMkkMMkkMMMk.",
        ".kMMMMMMMMMMMMk.",
        ".kMMMMMMMMMMMMk.",
        "..kMMMMkkMMMMk..",
        "kkkMMMk..kMMMkkk",
        "kMMMMk....kMMMMk",
    ]), bevel=METAL_BEVEL, **METAL)


@pixel_icon("hardwood_gear")
def hardwood_gear():
    return pixels(mirrored([
        "......kkkk......",
        "..kk..kPPk..kk..",
        ".kPPkkkMMkkkPPk.",
        ".kPPMMMMMMMMPPk.",
        "..kMMMMMMMMMMk..",
        "..kMMkkMMkkMMk..",
        "kkkMMk.MM.kMMkkk",
        "kPPMMMMkkMMMMPPk",
    ]), bevel=METAL_BEVEL, k="2a180b", D="754b29", M="9a6a3d", H="bd8b56", P="dcb27b")


@pixel_icon("iron_axle_mount")
def iron_axle_mount():
    return pixels([
        "................",
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMMkkkkMMMk..",
        "..kMMkzzyykMMk..",
        ".kMMkzk..kykMMk.",
        ".kMMkz....xkMMk.",
        ".kMMky....xkMMk.",
        ".kMMkyk..kxkMMk.",
        ".kMMMkyyxxkMMMk.",
        ".kMMMMkkkkMMMMk.",
        "kkkMMMMMMMMMMkkk",
        "kLLLLLLLLLLLLLMk",
        "kMyxMMMMMMMMyxDk",
        "kDDDDDDDDDDDDDDk",
        "kkkkkkkkkkkkkkkk",
    ], bevel=METAL_BEVEL, **METAL, **BRASS)


@pixel_icon("bearing_assembly")
def bearing_assembly():
    return pixels(mirrored([
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMMMMMMMMMk..",
        ".kMMMkkzykkMMMk.",
        ".kMMzykyxkzyMMk.",
        "kMMkyxMMMMyxkMMk",
        "kMMkkMMkkMMkkMMk",
        "kMMzyMk..kMzyMMk",
    ]), bevel=METAL_BEVEL, **METAL, **BRASS)


@pixel_icon("extruding_port")
def extruding_port():
    return pixels(mirrored([
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMMMMMMMMMk..",
        ".kMMyxMMMMyxMMk.",
        ".kMMMkkkkkkMMMk.",
        "kMMMkDDDDDDkMMMk",
        "kMMMkDkkkkDkMMMk",
        "kMMMkDk..kDkMMMk",
    ]), bevel=METAL_BEVEL, **METAL, **BRASS)


@pixel_icon("crude_motor_stator")
def crude_motor_stator():
    return pixels(mirrored([
        ".....kkkkkk.....",
        "...kkMMMMMMkk...",
        "..kMMMMMMMMMMk..",
        ".kMMMkkkkkkMMMk.",
        ".kMkk......kkMk.",
        "kMMrk......kbMMk",
        "kMrrrk....kbbbMk",
        "kMrRrk....kbBbMk",
    ]), bevel=METAL_BEVEL, r="b8352e", R="ea6a55", b="2f6cad", B="69aee6", **METAL)


@pixel_icon("crude_magnet")
def crude_magnet():
    return pixels([
        "................",
        "...kkkkkkkkkk...",
        "..kMMMMMMMMMMk..",
        ".kMMMMMMMMMMMMk.",
        ".kMMMMkkkkMMMMk.",
        ".kMMMk....kMMMk.",
        ".kMMMk....kMMMk.",
        ".kMMMk....kMMMk.",
        ".kMMMk....kMMMk.",
        ".kMMMk....kMMMk.",
        ".kkkkk....kkkkk.",
        ".kwwsk....kwwsk.",
        ".kwwsk....kwwsk.",
        ".kwssk....kwssk.",
        ".kkkkk....kkkkk.",
        "................",
    ], bevel={"M": ("H", "D")}, w="dfe4e8", s="a9b0b9", **DARK_METAL)


# Coils and motors

@pixel_icon("copper_coil")
def copper_coil():
    return pixels([
        "................",
        "..kkkkkkkkkkkk..",
        ".kwhcwhcwhcwhck.",
        ".khcdhcdhcdhcdk.",
        ".khcdhcdhcdhcdk.",
        ".khcdhcdhcdhcdk.",
        ".khcdhcdhcdhcdk.",
        ".khcdhcdhcdhcdk.",
        ".kcddcddcddcddk.",
        "..kkkkkkkkkkkk..",
        "..kck......kck..",
        "..kck......kck..",
        "..kck......kck..",
        "..kdk......kdk..",
        "...k........k...",
        "................",
    ], **COPPER)


@pixel_icon("inductor", texture="inductor_1")
def inductor():
    return pixels([
        "................",
        "................",
        "...kkkkkkkkkk...",
        "kkkwhcwhcwhcwkkk",
        "kGghcdhcdhcdhGgk",
        "kGghcdhcdhcdhGgk",
        "kGghcdhcdhcdhGgk",
        "kgghcdhcdhcdhggk",
        "kkkcddcddcddckkk",
        "...kkkkkkkkkk...",
        "....kck..kck....",
        "....kck..kck....",
        "....kck..kck....",
        "....kdk..kdk....",
        ".....k....k.....",
        "................",
    ], G="6b6f7a", g="434650", **COPPER)


COPPER_RAMP = ("ffcf9e", "ee9c64", "c4673a", "8e3c20")
BRASS_RAMP = ("f7dd86", "cf9f3c", "9a7124", "6b4a16")
CORE_RAMP = ("9aa1ab", "737984", "555b66", "3c414a")


def windings(along, across):
    return CORE_RAMP if across in (-2, -1, 2, 3) else None


@pixel_icon("rotor_coil_assembly")
def rotor_coil_assembly():
    return diagonal((-13, 13, 1, SHAFT), (-8, 8, 5, COPPER_RAMP, windings), outline="23262d")


@pixel_icon("copper_rotor")
def copper_rotor():
    return diagonal(
        (-13, 13, 1, SHAFT), (-10, 3, 5, COPPER_RAMP, windings), (5, 9, 3, BRASS_RAMP), outline="23262d"
    )


@pixel_icon("rotor_commutator")
def rotor_commutator():
    segments = ("6b4a16", "55390f", "3f2a0a", "2e1e07")
    return diagonal(
        (-13, 13, 1, SHAFT),
        (-6, 4, 5, BRASS_RAMP, lambda along, across: segments if across in (-2, 2) else None),
        (5, 7, 3, CORE_RAMP),
        outline="23262d"
    )


@pixel_icon("brushed_dc_motor", texture="engine_brushed")
def brushed_dc_motor():
    return pixels([
        "................",
        "................",
        ".kkkkkkkkkkkk...",
        "kHHkHHHHHHkHLk..",
        "kLLkLLLLLLkLMk..",
        "kLLkLLLLLLkLMkkk",
        "kMMkMMMMMMkMMkHM",
        "kMMkMMMMMMkMMkMD",
        "kMMkMMMMMMkMMkkk",
        "kDDkDDDDDDkDDk..",
        ".kkkkkkkkkkkk...",
        "...kr....kb.....",
        "...kr....kb.....",
        "...krr...kbb....",
        "....kr....kb....",
        "................",
    ], r="d2443a", b="3f86cc", **METAL)


@pixel_icon("industrial_dc_motor")
def industrial_dc_motor():
    return pixels([
        "......kkkk......",
        ".....kbHLbk.....",
        ".kkkkkkkkkkkk...",
        "kHHkHHHHHHkHLk..",
        "kLLkbbbbbbkLMk..",
        "kLLkccccccktMkkk",
        "kccktttttthkccHM",
        "kttkccccccktcMMD",
        "kccktttttthkccMD",
        "kLLkccccccktMkkk",
        "kMMkaaaaaakMMk..",
        "kDDkDDDDDDkDDk..",
        ".kkkkkkkkkkkk...",
        "..kDk....kDk....",
        ".kMMMk..kMMMk...",
        ".kkkkk..kkkkk...",
    ], b="5f7ea8", a="34496a", c="c4673a", t="8e3c20", h="ee9c64",
        k="1b1e26", D="3f4858", M="6b788c", L="96a3b6", H="d3dae2")


# Diagonal tools and rods

@pixel_icon("graphite_electrode")
def graphite_electrode():
    return diagonal(
        (-12, 6, 4, ("7c808c", "4d505a", "35373f", "202127")), (7, 13, 1, COPPER_RAMP[1:]), outline="0c0c10"
    )


@pixel_icon("raw_graphite_electrode")
def raw_graphite_electrode():
    return diagonal(
        (-12, 6, 4, ("dccabf", "bba397", "9c8176", "7a625a")), (7, 13, 1, COPPER_RAMP[1:]), outline="2e2523"
    )


@pixel_icon("screwdriver")
def screwdriver():
    return diagonal(
        (-1, 13, 1, SHAFT), (-4, -1, 2, BRASS_RAMP), (-13, -5, 3, ("f08a72", "d2443a", "a52a28", "731a1c")),
        outline="2a1416"
    )


def heating_element(ceramic, coil, cap, outline):
    return diagonal(
        (-8, 8, 3, ceramic, lambda along, across: coil if (along + 9) // 2 % 3 == 0 else None),
        (-13, -8, 4, cap), (8, 13, 4, cap),
        outline=outline
    )


@pixel_icon("low_voltage_iron_heating_element")
def low_voltage_iron_heating_element():
    return heating_element(("fffdf0", "efe8cc", "cdc29c"), ("8b929c", "6d747f", "4b515c"), CORE_RAMP, "23262d")


@pixel_icon("burnt_heating_element")
def burnt_heating_element():
    return heating_element(("77695f", "5b4f48", "403733"), ("2b2624", "211d1b", "171413"), CORE_RAMP[1:], "121110")


@pixel_icon("wrench")
def wrench():
    return pixels([
        "..........kkk...",
        ".........kHLk...",
        "........kHLk....",
        "........kLLk..k.",
        "........kLLkkkLk",
        "........kLLLLLMk",
        ".......kHLLLMMk.",
        "......kHLMkkkk..",
        ".....kHLMk......",
        "....kHLMk.......",
        ".kkkHLMk........",
        "kHLLLMk.........",
        "kLkkLMk.........",
        "kLkkMMk.........",
        "kMMMMDk.........",
        ".kkkkk..........",
    ], **METAL)


# Piles

def drop(k, d, m, l, h):
    return pixels([
        "................",
        ".......kk.......",
        "......kllk......",
        "......kllk......",
        ".....khllmk.....",
        ".....khllmk.....",
        "....khhllmmk....",
        "...khhlllmmmk...",
        "...khlllllmmk...",
        "..khhlllllmmdk..",
        "..khlllllmmmdk..",
        "..kllllllmmmdk..",
        "..klllllmmmddk..",
        "...kmmmmmmddk...",
        "....kkddddkk....",
        "......kkkk......",
    ], k=k, d=d, m=m, l=l, h=h)


@pixel_icon("raw_resin")
def raw_resin():
    return drop("4a2205", "bf7212", "e79d24", "fbc74e", "fff2a8")


@pixel_icon("raw_latex")
def raw_latex():
    return drop("5e5a4c", "b5af9b", "d6d1be", "f1eee2", "ffffff")


# Boards, frames and boxes

@pixel_icon("raw_circuit_board")
def raw_circuit_board():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kBBBBBBBBBBBBBbk",
        "kBwhhhhhBBBwBBbk",
        "kBhBBBBhBBBhBBbk",
        "kBhBBBBhBBBhBBbk",
        "kBwBwBBhhhhwBBbk",
        "kBBBhBBBBBBBBBbk",
        "kBBBhBBBBwhhwBbk",
        "kBwhhBBBBhBBBBbk",
        "kBBBBBBBBhBBBBbk",
        "kBwhhhhhhhBBwBbk",
        "kBBBBBBBBBBBBBbk",
        "kbbbbbbbbbbbbbbk",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="17233d", b="35548c", B="4c74b8", h="d97f4c", w="ffc394")


@pixel_icon("machine_frame")
def machine_frame():
    return pixels([
        "kkkkkkkkkkkkkkkk",
        "kHHHHHHHHHHHHHLk",
        "kHkLLLLLLLLLLkMk",
        "kHLMMMkkkkMMMMDk",
        "kHLMMk....kMMMDk",
        "kHLMk......kMMDk",
        "kHLk........kMDk",
        "kHLk........kMDk",
        "kHLk........kMDk",
        "kHLk........kMDk",
        "kHLMk......kMMDk",
        "kHLMMk....kMMMDk",
        "kHLMMMkkkkMMMMDk",
        "kLkMMMMMMMMMMkDk",
        "kMDDDDDDDDDDDDDk",
        "kkkkkkkkkkkkkkkk",
    ], **METAL)


CASE = [
    "kHHHHHHHHHHHHHLk",
    "kLMMLMMLMMLMMMDk",
    "kLMMLMMLMMLMMMDk",
    "kLMMLMMLMMLMMMDk",
    "kLMMLMMLMMLMMMDk",
    "kMDDDDDDDDDDDDDk",
    ".kkkkkkkkkkkkkk.",
]


@pixel_icon("lead_acid_battery_chassis")
def lead_acid_battery_chassis():
    return pixels([
        "................",
        "................",
        "................",
        ".kkkkkkkkkkkkkk.",
        "kHLLLLLLLLLLLLMk",
        "kLkkkLkkkkLkkkMk",
        "kLkkkLkkkkLkkkMk",
        "kLkkkLkkkkLkkkMk",
        "kMMMMMMMMMMMMMMk",
        *CASE
    ], **DARK_METAL)


@pixel_icon("lead_acid_battery_base_12v")
def lead_acid_battery_base_12v():
    return pixels([
        "................",
        "..kkkk....kkkk..",
        "..krRk....kbBk..",
        ".kkrrkkkkkkbbkk.",
        "kHLLLLLLLLLLLLMk",
        "kLlplLplplLlplMk",
        "kLlplLplplLlplMk",
        "kLlplLplplLlplMk",
        "kMMMMMMMMMMMMMMk",
        *CASE
    ], r="b8352e", R="ea6a55", b="2f6cad", B="69aee6", l="b9bec6", p="7a5b50", **DARK_METAL)


@pixel_icon("lead_acid_power_cell", texture="12v_battery")
def lead_acid_power_cell():
    return pixels([
        "................",
        "..kkkk....kkkk..",
        "..krRk....kLHk..",
        ".kkrrkkkkkkMMkk.",
        "kHHHHHHHHHHHHHLk",
        "kLMMMMMMMMMMMMDk",
        "kkkkkkkkkkkkkkkk",
        "kccccccyycccccbk",
        "kcccccyyccccccbk",
        "kccccyyyyyccccbk",
        "kcccccccyyccccbk",
        "kccccccyycccccbk",
        "kccccccyccccccbk",
        "kbbbbbbbbbbbbbak",
        "kLMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
    ], r="b8352e", R="ea6a55", y="ffe45c", **BLUE, **METAL)


@pixel_icon("lead_acid_battery_cell")
def lead_acid_battery_cell():
    return pixels([
        "................",
        "...kkk....kkk...",
        "...kHk....kHk...",
        "...kMk....kMk...",
        "..kkkkkkkkkkkk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kHLwPpwHLwPk..",
        "..kMMwppwMMwpk..",
        "..kkkkkkkkkkkk..",
        "................",
    ], w="f3efe0", P="94705f", p="6e4f43", **METAL)


@pixel_icon("burner_fuel_hopper")
def burner_fuel_hopper():
    return pixels([
        "................",
        "...kk..kkk..kk..",
        "..kggkkgGgkkGgk.",
        "kkkkkkkkkkkkkkkk",
        "kHHHHHHHHHHHHHLk",
        "kLMMMMMMMMMMMMDk",
        "kkkkkkkkkkkkkkkk",
        ".kHLMMMMMMMMMDk.",
        "..kHLMMMMMMMDk..",
        "...kHLMMMMMDk...",
        "....kHLMMMDk....",
        ".....kHLMDk.....",
        "....kkkkkkkk....",
        "....kHLMMMDk....",
        "....kkkkkkkk....",
        "................",
    ], g="3b3d46", G="5a5d69", **METAL)


# Pipes and machine parts

@pixel_icon("condenser_unit")
def condenser_unit():
    fin = ".kHLLLLLLLLLLMk."
    pipes = "..khdkkhdkkhdk.."
    return pixels([
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        "kMMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
        pipes, pipes, fin, pipes, pipes, fin, pipes, pipes,
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        "kMMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
    ], h="ee9c64", d="a34a28", **METAL)


@pixel_icon("autoclave_radiator")
def autoclave_radiator():
    pipes = "khdkhdkhdkhdkhdk"
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        "kMMMMMMMMMMMMMDk",
        "kkkkkkkkkkkkkkkk",
        pipes, pipes, pipes, pipes, pipes, pipes,
        "kkkkkkkkkkkkkkkk",
        "kHHHHHHHHHHHHHLk",
        "kMMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], h="ee9c64", d="a34a28", **METAL)


@pixel_icon("pipe_heat_exchange_assembly")
def pipe_heat_exchange_assembly():
    return pixels([
        "kkkkkkkkkkkkkkk.",
        "whhhhhhhhhhhhhhk",
        "cccccccccccccchk",
        "kkkkkkkkkkkkkhck",
        "............khck",
        "............khck",
        ".kkkkkkkkkkkkhck",
        "kwhhhhhhhhhhhhck",
        "khcccccccccccck.",
        "khckkkkkkkkkkk..",
        "khck............",
        "khck............",
        "khckkkkkkkkkkkkk",
        "khhhhhhhhhhhhhhh",
        ".kcccccccccccccc",
        "..kkkkkkkkkkkkkk",
    ], **COPPER)


@pixel_icon("extruding_assembly")
def extruding_assembly():
    return pixels([
        "................",
        ".kkkkkkkk.......",
        ".kzyyyyxk.......",
        "..kzyyxk........",
        "...kzxk.........",
        "kkkkkkkkkkkkk...",
        "kHHrHHrHHrHLkkk.",
        "kLLrLLrLLrLMkzyk",
        "kMMrMMrMMrMMkyxk",
        "kDDRDDRDDRDDkkk.",
        "kkkkkkkkkkkkk...",
        "..kMDk..kMDk....",
        ".kkkkkkkkkkkk...",
        ".kLMMMMMMMMDk...",
        ".kkkkkkkkkkkk...",
        "................",
    ], r="ee8a35", R="a3500f", **METAL, **BRASS)


@pixel_icon("turbine_controller")
def turbine_controller():
    return pixels([
        "..........kkkk..",
        "..........kRrk..",
        ".kkkkkkkkkkrrkk.",
        "kGGGGGGGGGGGGGgk",
        "kGgkkkkggggggggk",
        "kGkwwwwkgkkkkkgk",
        "kGkwwwrkgktttkgk",
        "kGkwwrwkgktttkgk",
        "kGkwwwwkgkkkkkgk",
        "kGgkkkkggggggggk",
        "kGgggggggggggggk",
        "kGgyygrrgbbggggk",
        "kGgyygrrgbbggggk",
        "kGgggggggggggggk",
        "kddddddddddddddk",
        ".kkkkkkkkkkkkkk.",
    ], k="14251b", d="2d5a3a", g="4c8a5c", G="86c08f", w="f6f1dc", t="7fe0c0", r="c93a30", R="f08a72", y="f3cf3f", b="4f93d2")


@pixel_icon("tungsten_trioxide_paste")
def tungsten_trioxide_paste():
    return pixels([
        "................",
        "................",
        "................",
        ".....kkkkkk.....",
        "...kkhyyyyykk...",
        "..khhyyyyyyyok..",
        ".kkkkkkkkkkkkkk.",
        "kHHHHHHHHHHHHHLk",
        ".kLLLLLLLLLLLMk.",
        ".kLLLLLLLLLLMMk.",
        "..kLLLLLLLLMMk..",
        "...kLLLLLMMMk...",
        "....kkkkkkkk....",
        "....kLLLMMDk....",
        "....kkkkkkkk....",
        "................",
    ], k="3b2f33", H="fffaf2", L="e4d8d0", M="bda9a2", D="93807b", h="fff08a", y="f0cd2e", o="bf9717")


@pixel_icon("carbon_putty")
def carbon_putty():
    return pixels([
        "................",
        "................",
        "................",
        ".....kkkkk......",
        "...kkccbbbkk....",
        "..kccddccbbbk...",
        ".kccddccbbkkbk..",
        ".kbcccbbbkaabbk.",
        "kbbcbbbbbkabbcbk",
        "kbbbbbbbbbbbcbak",
        "kabbbbbbbbbbbbak",
        ".kabbbbbbbbbbak.",
        "..kaaabbbbaaak..",
        "...kkkaaaakkk...",
        "......kkkk......",
        "................",
    ], k="0e0e12", a="1e1f25", b="30323a", c="4a4d58", d="7d818f")


@pixel_icon("wind_turbine_core")
def wind_turbine_core():
    return pixels([
        "......oooo......",
        "......oxwo......",
        "......owvo......",
        "......owvo......",
        "......owvo......",
        "......oxvo......",
        "......owvo......",
        "......owvo......",
        "..kkkkowvokkkk..",
        ".kHHHHowvoHHHHk.",
        ".kHLLLowvoLLLLk.",
        "kkkkkkkkkkkkkkkk",
        "kLLMMMMMMMMMMMDk",
        "kLDMMMMMMMMMMDDk",
        "kMMMMMMMMMMMMMDk",
        ".kkkkkkkkkkkkkk.",
    ], o="3a2212", w="a8743f", v="7c5029", x="c99657", **METAL)


@pixel_icon("crusher_drum")
def crusher_drum():
    colors = dict(**BLUE, **METAL)
    rows = [["."] * 16 for _ in range(16)]

    for y in range(16):
        for x in range(16):
            across, along_axis = x + y - 15, x - y

            if abs(along_axis) <= 8 and abs(across) <= 5:
                is_edge = abs(across) == 5 or abs(along_axis) >= 7
                rows[y][x] = "k" if is_edge else "c" if across < -1 else "b" if across < 2 else "a"
            elif abs(along_axis) <= 13 and abs(across) <= 2:
                rows[y][x] = "k" if abs(across) == 2 or abs(along_axis) >= 12 else "H" if across < 0 else "M"

    for along_axis, across in ((-5, -2), (0, -3), (5, -2), (-3, 2), (3, 2)):
        x = (along_axis + across + 15) // 2
        y = across + 15 - x
        rows[y][x] = "H"
        rows[y][x + 1] = "k"

    return pixels(["".join(row) for row in rows], **colors)


@pixel_icon("crusher_assembly")
def crusher_assembly():
    return pixels([
        "...kk......kk...",
        "..kHMk....kHMk..",
        "kkkkkkkkkkkkkkkk",
        "kHHLLLLLLLLLLMMk",
        "kkkkkkkkkkkkkkkk",
        ".kcbbak..kcbbak.",
        "HkcbbakHHkcbbakH",
        ".kcHbak..kcHbak.",
        ".kcbbakHHkcbbak.",
        "HkcbbakHHkcbbakH",
        ".kcHbak..kcHbak.",
        "kkkkkkkkkkkkkkkk",
        "kHHLLLLLLLLLLMMk",
        "kkkkkkkkkkkkkkkk",
        "..kMDk....kMDk..",
        "...kk......kk...",
    ], **BLUE, **METAL)


def carbon_block(k, a, b, c, d):
    return pixels([
        "....kkk.........",
        "...kdcck........",
        "..kdcccbk.......",
        ".kdcccbbbk......",
        "kdcccbbbbak.....",
        "kccccbbbbaak....",
        ".kbccbbbbaaak...",
        "..kbbbbbbaaaak..",
        "...kbbbbbaaaak..",
        "....kbbbbaaak...",
        ".....kbbbaakoo..",
        "......kbbakopqo.",
        ".......kkkoqpoo.",
        "..........oopqo.",
        "............oqpo",
        ".............oo.",
    ], o="5a2410", p="c4683a", q="f0a267", k=k, a=a, b=b, c=c, d=d)


@pixel_icon("raw_carbon_brush")
def raw_carbon_brush():
    return carbon_block("29211f", "4d413d", "6b5b55", "897770", "a99790")


@pixel_icon("carbon_brush")
def carbon_brush():
    return carbon_block("0c0c10", "1c1d22", "2b2d34", "3f424b", "686c78")


BOX = [
    ".kkkkkkkkkkkkkk.",
    "kHLLLLLLLLLLLLMk",
    "kLMMMMMMMMMMMMDk",
    "kbbbbbbbbbbbbbak",
    "kbbbbbbbbbbbbbak",
    "kLMMMMMMMMMMMMDk",
    "kMDDDDDDDDDDDDDk",
    ".kkkkkkkkkkkkkk.",
]


@pixel_icon("primitive_kinetic_work_box")
def primitive_kinetic_work_box():
    return pixels([
        "......kkkk......",
        "......kHMk......",
        "......kLDk......",
        ".oooooooooooooo.",
        "oyzoyzoyzoyzoyzo",
        "oxyoxyoxyoxyoxyo",
        ".oooooooooooooo.",
        "......kLDk......",
        *BOX
    ], o="4a3010", x="9a7124", y="c79b38", z="f4d878", b="c79b38", a="8a651f", **METAL)


@pixel_icon("brushed_dc_motor_work_box")
def brushed_dc_motor_work_box():
    return pixels([
        "................",
        "..kkkkkkkkkk....",
        ".kHkHLkLLkLMk...",
        ".kLkLLkLMkMMkkkk",
        ".kLkLMkMMkMDkHMk",
        ".kMkMMkMDkDDkkkk",
        ".kDkDDkDDkDDk...",
        "..kkkkkkkkkkrr..",
        *BOX[:3],
        "kbbbbbbyybbbbbak",
        "kbbbbbyybbbbbbak",
        *BOX[5:]
    ], r="b93a30", b="3576b5", a="215089", y="f8e15c", **METAL)


STEEL_BOX = dict(k="1b1e26", D="3f4858", M="6b788c", L="96a3b6", H="d3dae2")


@pixel_icon("steel_kinetic_work_box")
def steel_kinetic_work_box():
    return pixels([
        "......kkkk......",
        "......kHMk......",
        "......kLDk......",
        ".oooooooooooooo.",
        "oyzoyzoyzoyzoyzo",
        "oxyoxyoxyoxyoxyo",
        ".oooooooooooooo.",
        "......kLDk......",
        *BOX
    ], o="1b2740", x="4a6592", y="7f9cc8", z="c6d8f0", b="7f9cc8", a="4a6592", **STEEL_BOX)


@pixel_icon("industrial_dc_motor_work_box")
def industrial_dc_motor_work_box():
    return pixels([
        "................",
        ".kkkkkkkkkkkk...",
        "kHkccctccctkLk..",
        "kLktccctccckMkkk",
        "kLkctccctcckMkHM",
        "kMkcctccctckMkMD",
        "kMkccctccctkDkkk",
        ".kkkkkkkkkkkrr..",
        *BOX[:3],
        "kbbbbbbyybbbbbak",
        "kbbbbbyybbbbbbak",
        *BOX[5:]
    ], c="c4673a", t="8e3c20", r="b93a30", b="e0a030", a="9a6a18", y="2a2c34", **STEEL_BOX)


@pixel_icon("dust_base", base=True)
def dust_base():
    return pixels([
        "................",
        "................",
        "................",
        ".......kk.......",
        "......kHLk......",
        ".....kHLLMk.....",
        ".....kLHLMk.....",
        "....kHLLMLDk....",
        "...kHLHLLMMDk...",
        "...kLMLLHLMDk...",
        "..kHLLLMLLMMDk..",
        "..kLHLLLLMLMDk..",
        ".kHLLMLHLLMMDDk.",
        ".kLMLLLLMLMDMDk.",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], **GRAY)


@pixel_icon("iron_shaft")
def iron_shaft():
    return pixels([
        ".............kk.",
        "............kHMk",
        "...........kHMDk",
        "........kkkHMDk.",
        ".......kHLkMDk..",
        "......kHLLMkk...",
        ".....kHLLMDk....",
        "....kHLLMDk.....",
        "...kHLLMDk......",
        "..kHLLMDk.......",
        "..kkLMDk........",
        "..kHkDk.........",
        ".kHMDkk.........",
        "kHMDk...........",
        "kMDk............",
        ".kk.............",
    ], **METAL)


@pixel_icon("rolling_assembly")
def rolling_assembly():
    return pixels([
        "................",
        "kkkk........kkkk",
        "kzyk........kzyk",
        "kzykkkkkkkkkkzyk",
        "kzykHHHHHHHHkzyk",
        "kzykLLLLLLLLkzyk",
        "kzykMMMMMMMMkzyk",
        "kzykDDDDDDDDkzyk",
        "kzykwwwwwwwwkzyk",
        "kzykhhhhhhhhkzyk",
        "kzykHHHHHHHHkzyk",
        "kzykLLLLLLLLkzyk",
        "kzykMMMMMMMMkzyk",
        "kzykDDDDDDDDkzyk",
        "kkkkkkkkkkkkkkkk",
        "kyk..........kyk",
    ], **METAL, y="c08a1c", z="f2c53c", w="ffd27a", h="e0702a")


BRUSH = [
    "..........kkkk..",
    ".........kpPPqk.",
    "........kpPPPPqk",
    ".......kpPPPPqqk",
    ".......kPPPPPqqk",
    "......kcPPPPqqk.",
    "......kccPPqqk..",
    ".....khccccCk...",
    ".....kshhcCk....",
    "......kshhk.....",
    ".....kwkshk.....",
    "....kwWkkk......",
    "...kwWvk........",
    "..kwWvk.........",
    ".kWWvk..........",
    ".kvkk...........",
]
BRUSH_COLORS = dict(k="23180f", w="dcb27b", W="9a6a3d", v="754b29", s="e3e8ec", h="9aa1ab", c="f0e6c8", C="b8aa82")


@pixel_icon("creosote_brush")
def creosote_brush():
    return pixels(BRUSH, **BRUSH_COLORS, p="ded675", P="a89d34", q="71681a")


@pixel_icon("enamel_brush")
def enamel_brush():
    return pixels(BRUSH, **BRUSH_COLORS, p="dc966a", P="a4532f", q="672d18")


@pixel_icon("capacitor", texture="capacitor_1")
def capacitor():
    return pixels([
        "................",
        ".....kkkkkk.....",
        "....kHLLLLMk....",
        "....kkkkkkkk....",
        "....kcbbbwak....",
        "....kcbbbwak....",
        "....kcbbbkak....",
        "....kcbbbwak....",
        "....kcbbbwak....",
        "....kcbbbkak....",
        "....kcbbbwak....",
        "....kkkkkkkk....",
        "....kHDkkHDk....",
        "....kHDkkHDk....",
        "....kHDk.kk.....",
        ".....kk.........",
    ], **METAL, **BLUE, w="e3e8ec")


VALVE_PIPE = [
    "......kzyk......",
    ".kkk..kzyk..kkk.",
    ".kHkkkkkkkkkkHk.",
    ".kLkHHHHHHHHkLk.",
    ".kLkLLLLLLLLkLk.",
    ".kMkMMMMMMMMkMk.",
    ".kDkkkkkkkkkkDk.",
    ".kkk........kkk.",
]


@pixel_icon("fluid_pipe_extraction_valve")
def fluid_pipe_extraction_valve():
    return pixels([
        "......kkkk......",
        "......kcbk......",
        "......kcbk......",
        "....kkkcbkkk....",
        "....kccbbbak....",
        ".....kcbbak.....",
        "......kbak......",
        ".......kk.......",
        *VALVE_PIPE,
    ], **METAL, y="9a7124", z="f7dd86", c="6db4f0", b="3478c0", a="1c4a86")


@pixel_icon("fluid_pipe_insertion_valve")
def fluid_pipe_insertion_valve():
    return pixels([
        ".......kk.......",
        "......kcbk......",
        ".....kccbak.....",
        "....kccbbbak....",
        "....kkkcbkkk....",
        "......kcbk......",
        "......kcbk......",
        "......kkkk......",
        *VALVE_PIPE,
    ], **METAL, y="9a7124", z="f7dd86", c="f5a65c", b="ce7022", a="8a4614")


# Raw materials

@pixel_icon("burnt_rubber")
def burnt_rubber():
    return pixels([
        "................",
        "................",
        "......kkk.......",
        ".....kHLLk.kk...",
        "...kkkLMMkkHLk..",
        "..kHLkMDMLLLMDk.",
        ".kHLLMkkeMMkMDk.",
        ".kLMMDeekMkkDDk.",
        ".kLMkMDkMLLkkDk.",
        "kHLMDkkMLMMDekk.",
        "kLMMDDkLMMDkeDk.",
        "kMDkeekMMDDDkDDk",
        ".kDDkDkkDDkDDDDk",
        "..kkDDDkkDDDkkk.",
        "....kkk..kkk....",
        "................",
    ], k="0b0908", D="1f1a17", M="342c26", L="51473d", H="85776a", e="b8501c")


@pixel_icon("coke")
def coke():
    return pixels([
        "................",
        ".......kkkk.....",
        ".....kkHHLLk....",
        "....kHHLLMLMk...",
        "..kkHLLkMLLMDkk.",
        ".kHHLMLLLkMMDDDk",
        ".kHLLLLLMMMkDDDk",
        "kHLLkMLLMMMDDDk.",
        "kLLMLLMMkMDDkDk.",
        "kLMMLMMMMDDDDDDk",
        ".kMMMkMDDDkDDDDk",
        ".kMDMMDDDDDDDDk.",
        "..kDDDDkDDDkkk..",
        "...kkkDDDDk.....",
        "......kkkk......",
        "................",
    ], k="0f1013", D="2d2f36", M="444750", L="666a75", H="a4a9b4")


@pixel_icon("calcium_carbide")
def calcium_carbide():
    return pixels([
        "................",
        "......kkkk......",
        "....kkHHLLk.....",
        "...kHHLLLMMk....",
        "...kHLLMMMDk....",
        "...kLLMMMDDk....",
        "...kMMMDDDkkk...",
        ".kkkkDDDkkHHLk..",
        "kHHLLkkkHHLLLMk.",
        "kHLLLMkHHLLMMMDk",
        "kLLLMMkHLLMMMDDk",
        "kLLMMDkLLMMMDDDk",
        "kMMMDDkLMMMDDDDk",
        ".kDDDkkkMDDDDkk.",
        "..kkk...kkkkk...",
        "................",
    ], k="2c2a30", D="6a6670", M="928e96", L="bcb8bc", H="ece8e6")


@pixel_icon("asbestos_fiber")
def asbestos_fiber():
    return pixels(mirrored([
        ".k..kk.kk..kk.k.",
        "kHkkHLkHLkkHLkHk",
        "kLHkHLkLHkHLkkLk",
        ".kLHLHLLHLHLkLk.",
        ".kMLHMHLMHMLHMk.",
        "..kMHLMHLMHLMk..",
        "..kkkkkkkkkkkk..",
        "..kxxxyyyyyyzk..",
    ]), k="2e4160", M="8fa6cc", L="bccbe6", H="f2f6fe", x="d8a868", y="a8743f", z="7c5029")


# Filaments

FILAMENT = [
    "................",
    "................",
    "..kk.kk.kk.kk...",
    ".kHLkHLkHLkHLkk.",
    ".kHkLkHLkHLkHLLk",
    ".kLkLkLLkLLkLkMk",
    ".kLkMkLMkLMkMkMk",
    ".kLkMkMMkMMkMkMk",
    ".kMMkMMkMMkMMkDk",
    ".kMkkkkkkkkkkkDk",
    ".kMk.........kDk",
    ".kMk.........kDk",
    ".kMk.........kDk",
    ".kDk.........kDk",
    "..k...........k.",
    "................",
]


@pixel_icon("tungsten_filament")
def tungsten_filament():
    return pixels(FILAMENT, k="151a28", D="5b6782", M="7f8dab", L="b2bed6", H="eaf0fc")


@pixel_icon("filament_shaped_tungsten_trioxide_paste")
def filament_shaped_tungsten_trioxide_paste():
    return pixels(FILAMENT, k="6a4a26", D="c09a60", M="d9b87c", L="f0d8a4", H="fff4d2")


# Turbines and machine parts

@pixel_icon("turbine_casing")
def turbine_casing():
    return pixels([
        "................",
        "....kkkkkkkk....",
        "..kkHHHHHHHHkk..",
        ".kHHLLLLLLLLLMk.",
        ".kHkkkkkkkkkkMk.",
        "kHLkaaaaaaaakLMk",
        "kHLkabbbbbbakLMk",
        "kkkkkkkkkkkkkkkk",
        "kHwLkHwLLwLkLwDk",
        "kkkkkkkkkkkkkkkk",
        "kLMkcbbbbbbckMDk",
        "kLMkccccccccMMDk",
        ".kMMkkkkkkkkMDk.",
        ".kMDMMMMMMMDDDk.",
        "..kkDDDDDDDDkk..",
        "....kkkkkkkk....",
    ], **METAL, w="ffffff", a="2e3138", b="434752", c="383c45")


@pixel_icon("insulated_combustion_chamber")
def insulated_combustion_chamber():
    return pixels([
        "................",
        ".kkkkkkkkkkkkkk.",
        "kHHLLLLLLLLLLLMk",
        "kHkkkkkkkkkkkkMk",
        "kLkwwvwwwvwwvkMk",
        "kLkwvvwvvvwvukMk",
        "kLkwkkkkkkkkukMk",
        "kLkwkrrssrrkukMk",
        "kLkwkrsyysrkukMk",
        "kMkvksyzzyskukDk",
        "kMkwksyzzyskukDk",
        "kMkwkkkkkkkkukDk",
        "kMkvuvuuvuuvukDk",
        "kDkkkkkkkkkkkkDk",
        "kDDDDDDDDDDDDDDk",
        ".kkkkkkkkkkkkkk.",
    ], **METAL, w="f2e6c8", v="d8c69c", u="b09c70", r="8e2c12", s="e0641c", y="ffb638", z="fff0a0")


DIE = [
    ".kkkkkkkkkkkkkk.",
    "kHHHHHHHHHHHHHMk",
    "kHkLMMMMMMMMkLDk",
    "kHLMMMMMMMMMLMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHMMMMMMMMMMMMDk",
    "kHkLMMMMMMMMkLDk",
    "kMDDDDDDDDDDDDDk",
    ".kkkkkkkkkkkkkk.",
]


def die(opening):
    """The opening is a square of characters in the center of the plate, in which a space keeps the plate."""
    rows = [list(row) for row in DIE]
    start = (16 - len(opening)) // 2

    for y, line in enumerate(opening):
        for x, character in enumerate(line):
            if character != " ":
                rows[start + y][start + x] = character

    return pixels(["".join(row) for row in rows], k="17181d", D="4a4f5a", M="6e7581", L="99a1ad", H="ccd2da", o="050507")


@pixel_icon("extruder_wire_die")
def extruder_wire_die():
    return die([
        "  DDDD  ",
        " DDDDDD ",
        "DDDDDDDD",
        "DDDooDDL",
        "DDDooDLL",
        "DDDDDLLL",
        " DDLLLL ",
        "  LLLL  ",
    ])


@pixel_icon("extruder_rod_die")
def extruder_rod_die():
    return die([
        "  DDDD  ",
        " DooooD ",
        "DooooooL",
        "DooooooL",
        "DooooooL",
        "DooooooL",
        " DooooL ",
        "  LLLL  ",
    ])


@pixel_icon("extruder_shaft_die")
def extruder_shaft_die():
    return die([
        "DDDDDDDD",
        "DooooooL",
        "DooooooL",
        "DooooooL",
        "DooooooL",
        "DooooooL",
        "DooooooL",
        "LLLLLLLL",
    ])


@pixel_icon("extruder_tube_die")
def extruder_tube_die():
    return die([
        "   DDDD   ",
        "  DooooD  ",
        " DooooooL ",
        "DooHLLMooL",
        "DooLMMDooL",
        "DooLMMDooL",
        "DooMDDDooL",
        " DooooooL ",
        "  DooooL  ",
        "   LLLL   ",
    ])


# Cartridges

CARTRIDGE_CASE = {"k": "3a2614", "H": "f6d98c", "M": "d8a94e", "D": "9a6a2c"}
COPPER_TIP = {"T": "f0b088", "t": "c87848", "d": "84452a"}
LEAD_TIP = {"T": "c6cbd6", "t": "8f95a3", "d": "5a5f6c"}
CARBIDE_TIP = {"T": "7d828c", "t": "3f434b", "d": "1f2126"}
URANIUM_TIP = {"T": "b4c47c", "t": "6f8044", "d": "3b4624"}


def cartridges(point, jacket):
    """Two rounds. The point is the color of the tip, the jacket the color of the bullet below it."""
    point = {"P": point["T"], "p": point["t"], "q": point["d"]}

    return pixels([
        "...kk......kk...",
        "..kPpk....kPpk..",
        "..kPpk....kPpk..",
        ".kPppqk..kPppqk.",
        ".kTttdk..kTttdk.",
        ".kTttdk..kTttdk.",
        ".kkkkkk..kkkkkk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kkkkkk..kkkkkk.",
        ".kMDDDk..kMDDDk.",
        ".kkkkkk..kkkkkk.",
    ], **CARTRIDGE_CASE, **jacket, **point)


def heavy_cartridge_icon(point, jacket):
    point = {"P": point["T"], "p": point["t"], "q": point["d"]}

    return pixels([
        ".......kk.......",
        "......kPpk......",
        "......kPpk......",
        ".....kPppqk.....",
        ".....kTttdk.....",
        ".....kTttdk.....",
        ".....kkkkkk.....",
        ".....kHMMDk.....",
        "....kHHMMDDk....",
        "....kHMMMMDk....",
        "....kHMMMMDk....",
        "....kHMMMMDk....",
        "....kHMMMMDk....",
        "....kkkkkkkk....",
        "....kMMDDDDk....",
        "....kkkkkkkk....",
    ], **CARTRIDGE_CASE, **jacket, **point)


@pixel_icon("rifle_cartridge")
def rifle_cartridge():
    return cartridges(COPPER_TIP, COPPER_TIP)


@pixel_icon("subsonic_rifle_cartridge")
def subsonic_rifle_cartridge():
    return cartridges(LEAD_TIP, LEAD_TIP)


@pixel_icon("armor_piercing_rifle_cartridge")
def armor_piercing_rifle_cartridge():
    return cartridges(CARBIDE_TIP, COPPER_TIP)


@pixel_icon("heavy_cartridge")
def heavy_cartridge():
    return heavy_cartridge_icon(COPPER_TIP, COPPER_TIP)


@pixel_icon("armor_piercing_heavy_cartridge")
def armor_piercing_heavy_cartridge():
    return heavy_cartridge_icon(CARBIDE_TIP, COPPER_TIP)


@pixel_icon("depleted_uranium_cartridge")
def depleted_uranium_cartridge():
    return heavy_cartridge_icon(URANIUM_TIP, LEAD_TIP)


@pixel_icon("cartridge_case")
def cartridge_case():
    return pixels([
        "................",
        "................",
        "................",
        "..kkkk....kkkk..",
        ".koooDk..koooDk.",
        ".kHkkDk..kHkkDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kHMMDk..kHMMDk.",
        ".kkkkkk..kkkkkk.",
        ".kMDDDk..kMDDDk.",
        ".kkkkkk..kkkkkk.",
        "................",
    ], o="5c3d1c", **CARTRIDGE_CASE)


@pixel_icon("smokeless_powder")
def smokeless_powder():
    return pixels([
        "................",
        "................",
        "................",
        "................",
        "......kkk.......",
        ".....kLHMk......",
        "....kMDLHMkk....",
        "...kHLMDMLHLk...",
        "...kMDHLMDMHMk..",
        "..kLHMDMLHLDMk..",
        ".kMDLHLMDMHLMDk.",
        ".kHLMDMHLMDMLHk.",
        "kMDMHLMDLHMDMLDk",
        "kDkDDMDkDDMDkDDk",
        ".kkkkkkkkkkkkkk.",
        "................",
    ], k="23251c", D="4c5040", M="747a62", L="9aa184", H="c3c9ac")


@pixel_icon("voltaic_pile")
def voltaic_pile():
    return pixels([
        "................",
        "....kkkkkkkk....",
        "..kkHHHHHLLLkk..",
        "..kHHHHLLLLMMk..",
        "..kLMMMMMDDDDk..",
        "..kPPPPPPQQQQk..",
        "..kwhhhcccccdk..",
        "..khccccccdddk..",
        "..kPPPPPPQQQQk..",
        "..kHLLLMMMMDDk..",
        "..kLMMMMMDDDDk..",
        "..kPPPPPPQQQQk..",
        "..kwhhhcccccdk..",
        "..khccccccdddk..",
        "..kkkkkkkkkkkk..",
        "................",
    ], P="efe6cf", Q="c0b28f", **{**COPPER, **METAL})


@pixel_icon("metal_detector", base=True)
def metal_detector():
    return pixels([
        "............kkk.",
        "...........kgggk",
        "..........kkkgek",
        ".........kLBBkk.",
        "........kLMBbBk.",
        ".......kLMkBrBk.",
        "......kLMk.kkk..",
        ".....kLMk.......",
        "..kkkLMkkk......",
        ".khhkLMkhhk.....",
        "khckkkkkkcdk....",
        "kck......kdk....",
        "kcck....kcdk....",
        ".kccccccccdk....",
        "..kkddddddk.....",
        "....kkkkkk......",
    ], g="4b4f5a", e="2c2f38", B="6b7a4a", b="8fa164", r="e2523c", **{**COPPER, **METAL})
