"""The item icons of ingredients and small tools.

python agent-tools/modelstudio/icons.py                  writes all icons
python agent-tools/modelstudio/icons.py a.png [name...]  only draws a sheet of them
"""

import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from PIL import Image, ImageDraw

from iconstudio import *

ICONS = {}


def icon(name, texture=None, base=False):
    """base marks a texture that the game tints for a family of items, which has no model of its own."""

    def register(function):
        ICONS[name] = (function, texture, base)
        return function

    return register


def stripes(count, ramps=2, phase=0.0, width=0.5):
    """Marks stripes around the local z axis."""

    def marks(points):
        turn = (np.arctan2(points[..., 1], points[..., 0]) / (2 * np.pi) * count + phase) % 1.0
        return (turn < width).astype(int) * (ramps - 1)

    return marks


def bands(period, width=0.5, phase=0.0):
    """Marks bands along the local z axis."""
    return lambda points: ((points[..., 2] / period + phase) % 1.0 < width).astype(int)


def thread(period, amount=0.2, width=0.5):
    return lambda points: np.where((points[..., 2] / period) % 1.0 < width, -amount, 0.0)


def at_frame(frame, offset, center=(0, 0, 0)):
    return frame @ np.asarray(offset, dtype=float) + np.asarray(center, dtype=float)


# Tinted bases

@icon("dust_base", base=True)
def dust_base():
    grains = speckle(4, 0.2, 1.0)
    heap = merged(
        shifted(ball((6.6, 2.6, 4.0)), (0, -4.2, 0)),
        shifted(ball((4.6, 3.6, 3.4)), (-0.2, -2.4, 0)),
        shifted(ball((2.5, 3.2, 2.6)), (0.3, 0.2, 0)),
    )
    crumbs = merged(*(shifted(ball(0.75), at) for at in ((-6.6, -5.9, 2), (6.2, -5.4, 2), (3.9, -0.6, 2))))
    return render(Solid(heap, WHITE, shade=grains, gloss=0.0, level=-0.14), Solid(crumbs, WHITE, gloss=0.0, level=-0.1))


def sheet_of_metal(level):
    frame = rotation(x=40, y=45)

    def shade(points):
        x, y, z = points[..., 0], points[..., 1], points[..., 2]
        top = y > 0.8
        rim = np.maximum(np.abs(x), np.abs(z)) > 4.3
        sheen = np.abs(x - z + 1.6) < 1.5
        return np.where(top & rim, -0.02, np.where(top & sheen, 0.06, np.where(top, -0.16, -0.12)))

    return render(Solid(box((5.4, 1.15, 5.4)), WHITE, frame=frame, shade=shade, gloss=0.0, level=level))


@icon("plate_base", base=True)
def plate_base():
    return sheet_of_metal(-0.04)


@icon("hot_plate_base", base=True)
def hot_plate_base():
    return sheet_of_metal(0.06)


@icon("wire_base", base=True)
def wire_base():
    frame = rotation(x=-18, y=16)

    def strands(points):
        radial = np.hypot(points[..., 0], points[..., 1]) - 4.6
        angle = np.arctan2(points[..., 2], radial)
        return np.where(np.cos(angle * 5.0) < -0.2, -0.3, 0.0)

    return render(
        Solid(ring(4.6, 1.75), WHITE, frame=frame, center=(0.6, 0.8, 0), shade=strands, gloss=0.15),
        Solid(ring(1.75, 0.95), WHITE, frame=rotation(y=80, z=-38), center=(-2.7, -2.4, 0.8), gloss=0.1, level=-0.12),
        tube([(-3.4, -3.4, 2.5), (-5.8, -4.2, 2.5), (-6.8, -6.4, 2.5)], 0.8, WHITE, gloss=0.2)
    )


# Carbon

def electrode(body, tip, cord):
    return render(
        rod((-4.6, -5.2, -1), (3.2, 3.6, 1.6), 2.9, body, round_=0.4, gloss=0.35),
        rod((3.0, 3.4, 1.5), (4.8, 5.4, 2.1), 1.7, tip, shade=thread(1.0), gloss=0.4),
        tube([(4.6, 5.2, 2.0), (6.2, 6.6, 2.0), (6.9, 4.4, 2.0)], 0.6, cord)
    )


@icon("raw_graphite_electrode")
def raw_graphite_electrode():
    return electrode(CLAY, IRON, COPPER)


@icon("graphite_electrode")
def graphite_electrode():
    return electrode(GRAPHITE, BRASS, COPPER)


def brush(body):
    return render(
        Solid(box((2.3, 3.4, 2.3), 0.3), body, frame=ISO, center=(-1.8, -2.0, 0), gloss=0.3, level=0.06),
        tube([(-1.6, 2.0, 1), (0.6, 5.0, 1), (4.0, 4.4, 1), (5.4, 1.0, 1), (5.4, -1.0, 1)], 0.8, COPPER, gloss=0.4, level=0.1),
        Solid(ring(1.0, 0.6), BRASS, center=(5.4, -2.4, 1.2), level=0.1)
    )


# Circuits

@icon("raw_circuit_board")
def raw_circuit_board():
    def marks(points):
        x, y, z = points[..., 0], points[..., 1], points[..., 2]
        lines = (np.abs(x - 3.2) < 0.6) | ((np.abs(y - 3.2) < 0.6) & (x < 3.2)) | ((np.abs(y + 1.0) < 0.6) & (x < 0.2))
        lines |= (np.abs(x + 0.4) < 0.6) & (y < -0.6)
        pads = (np.hypot(x + 3.4, y - 3.2) < 1.3) | (np.hypot(x + 3.4, y + 1.0) < 1.3) | (np.hypot(x + 0.4, y + 4.2) < 1.3)
        pads |= np.hypot(x - 3.2, y + 4.2) < 1.3
        return ((lines | pads) & (z > 0.3)).astype(int)

    board = ramp("131a2c", "202c47", "2f4166", "3f5787", "5773a8", "88a4d4")
    return render(
        Solid(box((5.8, 6.2, 0.8)), board, COPPER, frame=rotation(x=-24, y=-26, z=-8), marks=marks, gloss=0.0, level=-0.16)
    )


# Lamps

@icon("tungsten_trioxide_paste")
def tungsten_trioxide_paste():
    frame = rotation(x=38) @ rotation(x=-90)
    bowl = Solid(disc(5.0, 2.6, 0.4, 1.6), CLAY, frame=frame, center=(0, -2.6, 0), gloss=0.2, level=0.1)
    hollow = Solid(disc(4.4, 2.6, 0.0, 1.6), CLAY, frame=frame, center=at_frame(frame, (0, 0, 1.2), (0, -2.6, 0)))
    paste = Solid(ball((5.2, 5.2, 1.6)), YELLOW, frame=frame, center=at_frame(frame, (0, 0, 1.4), (0, -2.6, 0)), gloss=0.35, level=-0.18)
    peak = Solid(ball((2.4, 1.8, 2.0)), YELLOW, center=(-1.0, 0.8, 4.0), gloss=0.5, level=-0.06)
    return render(bowl.cut(hollow), paste, peak, tube([(1.4, 0.6, 6), (6.0, 6.2, 6)], 0.85, IRON, gloss=0.5))


# Motor

@icon("crude_magnet")
def crude_magnet():
    def marks(points):
        return np.where(points[..., 1] < -2.4, 1, 0)

    slot = Solid(merged(shifted(disc(2.2, 9.0), (0, 1.6, 0)), shifted(box((2.2, 5.0, 9.0)), (0, -3.4, 0))), DARK, frame=rotation(x=14, y=-24))
    body = merged(shifted(disc(5.6, 1.9), (0, 1.0, 0)), shifted(box((5.6, 3.6, 1.9)), (0, -2.6, 0)))
    return render(
        Solid(body, DARK, IRON, frame=rotation(x=14, y=-24), marks=marks, shade=speckle(3, 0.12, 1.5), gloss=0.1, level=0.05).cut(slot)
    )


@icon("copper_coil")
def copper_coil():
    turns = [
        Solid(ring(3.4, 1.0), COPPER, frame=along((1.0, 0.0, 0.7)), center=(x, 1.4, 0), gloss=0.5, level=0.04)
        for x in (-4.0, -1.35, 1.35, 4.0)
    ]
    return render(
        *turns,
        tube([(-4.6, -1.8, 3), (-5.6, -4.2, 3), (-5.6, -6.6, 3)], 0.85, COPPER, gloss=0.5),
        tube([(4.6, -1.8, 3), (5.6, -4.2, 3), (5.6, -6.6, 3)], 0.85, COPPER, gloss=0.5)
    )


SHAFT_START, SHAFT_END = np.array((-6.6, -6.6, -3.0)), np.array((6.6, 6.6, 3.0))


def on_shaft(start, end):
    return SHAFT_START + (SHAFT_END - SHAFT_START) * start, SHAFT_START + (SHAFT_END - SHAFT_START) * end


def shaft_piece(start, end, radius, *ramps, **options):
    return rod(*on_shaft(start, end), radius, *ramps, **options)


def windings(start, end, radius):
    return [
        shaft_piece(start, end, radius, COPPER, DARK, marks=stripes(9, width=0.42), gloss=0.35),
        shaft_piece(start - 0.05, start + 0.02, radius * 0.88, COPPER, round_=0.8),
        shaft_piece(end - 0.02, end + 0.05, radius * 0.88, COPPER, round_=0.8)
    ]


@icon("rotor_coil_assembly")
def rotor_coil_assembly():
    return render(shaft_piece(0, 1, 0.95, IRON, gloss=0.5), *windings(0.26, 0.78, 3.5))


@icon("rotor_commutator")
def rotor_commutator():
    return render(
        shaft_piece(0.06, 0.94, 0.95, IRON, gloss=0.5),
        shaft_piece(0.34, 0.68, 3.5, BRASS, GRAPHITE, marks=stripes(10, width=0.25), gloss=0.5),
        shaft_piece(0.27, 0.36, 4.3, GRAPHITE, round_=0.4)
    )


@icon("copper_rotor")
def copper_rotor():
    return render(
        shaft_piece(0, 1, 0.95, IRON, gloss=0.5), *windings(0.2, 0.58, 3.4),
        shaft_piece(0.69, 0.84, 2.3, BRASS, GRAPHITE, marks=stripes(8, width=0.25), gloss=0.5)
    )


@icon("crude_motor_stator")
def crude_motor_stator():
    frame = along((0.34, 0.24, 1.0))
    middle = Solid(disc(4.6, 9.0), STEEL, frame=frame)

    def poles(points):
        return np.where(points[..., 0] > 0, 1, 0)

    shoes = Solid(disc(4.8, 2.6), RED, BLUE, frame=frame, marks=poles, gloss=0.2)
    shoes.cut(Solid(disc(3.0, 9.0), RED, frame=frame), Solid(box((1.6, 9, 9)), RED, frame=frame))
    return render(Solid(disc(6.4, 2.9, 0.4), STEEL, frame=frame, gloss=0.35).cut(middle), shoes)


@icon("brushed_dc_motor", texture="engine_brushed")
def brushed_dc_motor():
    return render(
        shaft_piece(0.24, 0.72, 3.9, IRON, round_=0.4, gloss=0.4),
        shaft_piece(0.16, 0.3, 4.0, DARK, round_=0.4),
        shaft_piece(0.7, 0.8, 1.9, BRASS, gloss=0.4),
        shaft_piece(0.78, 1.0, 0.95, IRON, gloss=0.6),
        tube([(-5.0, -2.6, 4), (-6.8, -4.0, 4), (-6.4, -6.8, 4)], 0.8, RED, level=0.15),
        tube([(-2.8, -5.0, 4), (-2.6, -6.4, 4), (0.6, -6.8, 4)], 0.8, BLUE, level=0.15)
    )


@icon("iron_shaft")
def iron_shaft():
    return render(
        shaft_piece(0.02, 0.22, 1.5, IRON, round_=0.3, gloss=0.6), shaft_piece(0.2, 0.8, 2.3, IRON, round_=0.2, gloss=0.6),
        shaft_piece(0.78, 0.98, 1.5, IRON, round_=0.3, gloss=0.6)
    )


@icon("copper_rod", texture="rod/copper_rod")
def copper_rod():
    return render(shaft_piece(0.04, 0.96, 1.6, COPPER, round_=0.3, gloss=0.8))


# Machine parts

@icon("iron_axle_mount")
def iron_axle_mount():
    frame = rotation(x=14, y=-22)
    bore = Solid(disc(2.3, 9.0), IRON, frame=frame, center=frame @ np.array((0, 1.4, 0)))
    bolt = [Solid(disc(0.95, 0.7), BRASS, frame=frame @ rotation(x=-90), center=frame @ np.array((x, -3.7, 0.4))) for x in (-5.0, 5.0)]
    return render(
        Solid(merged(shifted(disc(4.7, 1.9, 0.3), (0, 1.4, 0)), shifted(box((4.7, 3.0, 1.9)), (0, -2.0, 0))), STEEL, frame=frame).cut(bore),
        Solid(box((6.8, 1.1, 2.4), 0.2), STEEL, frame=frame, center=frame @ np.array((0, -5.3, 0))),
        Solid(disc(3.2, 2.2), BRASS, frame=frame, center=frame @ np.array((0, 1.4, 0)), gloss=0.5).cut(bore),
        *bolt
    )


@icon("iron_gear")
def iron_gear():
    frame = rotation(x=-16, y=20)
    bore = Solid(disc(1.7, 9.0), IRON, frame=frame)

    def shade(points):
        radial = np.hypot(points[..., 0], points[..., 1])
        return np.where((radial > 2.9) & (radial < 4.3), -0.2, 0.0)

    return render(Solid(gear(5.4, 1.5, 9, 1.7), IRON, frame=frame, shade=shade).cut(bore))


def drum(start, end, radius, body, teeth_ramp, rows=4, count=7, size=0.95):
    pieces = [rod(start, end, radius, body, gloss=0.3)]
    direction = normalized(np.asarray(end, dtype=float) - start)
    frame = along(direction)
    length = np.linalg.norm(np.asarray(end, dtype=float) - start)
    spikes = []

    for row in range(rows):
        for index in range(count):
            angle = 2 * np.pi * (index + 0.5 * (row % 2)) / count
            position = (radius * np.cos(angle), radius * np.sin(angle), length * (row / (rows - 1.0) - 0.5) * 0.76)
            spikes.append(shifted(ball(size), position))

    pieces.append(Solid(merged(*spikes), teeth_ramp, frame=frame, center=(np.asarray(start, dtype=float) + end) / 2, gloss=0.4))
    return pieces


@icon("machine_frame")
def machine_frame():
    outer = 4.6
    beam = 0.95
    beams = []

    for a in (-1, 1):
        for b in (-1, 1):
            beams.append(shifted(box((outer + beam, beam, beam)), (0, a * outer, b * outer)))
            beams.append(shifted(box((beam, outer + beam, beam)), (a * outer, 0, b * outer)))
            beams.append(shifted(box((beam, beam, outer + beam)), (a * outer, b * outer, 0)))

    frame = rotation(x=24, y=-28)
    return render(Solid(merged(*beams), STEEL, frame=frame, gloss=0.1, level=0.04))


@icon("extruding_port")
def extruding_port():
    frame = along((0.5, 0.32, 1.0))
    hole = Solid(disc(1.7, 9.0), STEEL, frame=frame)
    bolts = [
        Solid(disc(0.85, 0.6), BRASS, frame=frame, center=frame @ np.array((4.7 * np.cos(a), 4.7 * np.sin(a), 1.7)))
        for a in np.radians((45, 135, 225, 315))
    ]
    return render(
        Solid(disc(6.4, 1.4, 0.2), STEEL, frame=frame, gloss=0.2).cut(hole),
        Solid(disc(3.2, 1.2), IRON, frame=frame, center=frame @ np.array((0, 0, 2.4)), gloss=0.4).cut(hole),
        Solid(disc(1.75, 0.5), GRAPHITE, frame=frame, center=frame @ np.array((0, 0, 1.4)), level=-0.3),
        *bolts
    )


@icon("extruding_assembly")
def extruding_assembly():
    return render(
        rod((-6.4, -1.8, -1.4), (4.4, -1.8, 1.4), 2.7, STEEL, ORANGE, marks=bands(3.6, 0.3, 0.2), gloss=0.35),
        rod((4.0, -1.8, 1.3), (6.8, -1.8, 2.0), 1.5, BRASS, gloss=0.5),
        Solid(disc(2.9, 2.2, 0.0, 1.2), YELLOW, frame=rotation(x=-66), center=(-2.6, 3.6, 0)).cut(
            Solid(disc(2.8, 2.2, 0.0, 1.2), YELLOW, frame=rotation(x=-66), center=(-2.6, 4.6, 0.4))
        ),
        Solid(box((6.6, 0.8, 2.2)), DARK, center=(-0.4, -5.8, 0))
    )


@icon("rolling_assembly")
def rolling_assembly():
    plates = [Solid(box((0.95, 6.6, 2.6), 0.2), YELLOW, center=(x, 0, 0), gloss=0.2, level=-0.1) for x in (-6.4, 6.4)]
    return render(
        rod((-5.4, 3.5, 0), (5.4, 3.5, 0), 2.35, IRON, gloss=0.4, level=-0.06),
        rod((-5.4, -3.5, 0), (5.4, -3.5, 0), 2.35, IRON, gloss=0.4, level=-0.06),
        *plates, Solid(box((5.4, 0.55, 2.6)), GLOW, level=0.1)
    )


@icon("pipe_heat_exchange_assembly")
def pipe_heat_exchange_assembly():
    pipe = [(-6.0, 5.4, 2)]

    for index, y in enumerate((5.4, 1.8, -1.8, -5.4)):
        side = 5.4 if index % 2 == 0 else -5.4
        pipe.append((side, y, 2))

        if y > -5:
            pipe.append((side, y - 3.6, 2))

    def fins(points):
        return np.where((points[..., 0] / 2.0) % 1.0 < 0.5, -0.32, -0.12)

    return render(tube(pipe, 1.25, COPPER, gloss=0.5), Solid(box((4.0, 6.8, 0.6)), STEEL, shade=fins))


# Rubber

@icon("raw_latex")
def raw_latex():
    drop = merged(
        shifted(ball((5.6, 4.2, 4)), (0, -1.8, 0)), shifted(ball((3.4, 3.2, 3)), (-1.0, 1.8, 0.6)),
        shifted(ball((1.5, 1.6, 1.5)), (-1.8, 5.0, 0.6)), shifted(ball((1.5, 1.1, 1.5)), (5.2, -4.6, 1.5))
    )
    milk = ramp("6f6a5c", "a7a08c", "cbc5b1", "e4dfce", "f5f2e6", "ffffff")
    return render(Solid(drop, milk, gloss=0.4, level=-0.06))


@icon("raw_resin")
def raw_resin():
    def shade(points):
        return np.where(points[..., 1] < -2.4, 0.2, 0.0)

    lump = merged(
        shifted(ball((4.8, 4.6, 4)), (0.2, -1.6, 0)), shifted(ball((2.7, 3.6, 2.6)), (-0.8, 2.2, 0.4)),
        shifted(ball((1.0, 1.8, 1.0)), (-1.4, 5.4, 0.4))
    )
    return render(Solid(lump, AMBER, gloss=0.8, shade=shade, level=-0.06))


# Wind turbine

# Batteries

OPEN_TOP = rotation(x=44, y=45)
CASE_CENTER = (0, -1.2, 0)


def battery_case(divided):
    walls = (-1.95, 1.95) if divided else ()

    def shade(points):
        x, y, z = points[..., 0], points[..., 1], points[..., 2]
        inside = (np.abs(x) < 3.25) & (np.abs(z) < 4.95) & (y < 3.0)
        return np.where(inside, -0.4 + 0.06 * y, 0.0)

    case = Solid(box((4.2, 3.2, 5.9)), DARK, frame=OPEN_TOP, center=CASE_CENTER, level=0.08, gloss=0.0, shade=shade)
    pocket = box((3.2, 2.6, 4.9))

    if divided:
        pocket = merged(*(shifted(box((3.2, 2.6, 1.15)), (0, 0, z)) for z in (-3.75, 0.0, 3.75)))

    return case.cut(Solid(pocket, DARK, frame=OPEN_TOP, center=at_frame(OPEN_TOP, (0, 1.4, 0), CASE_CENTER)))


@icon("lead_acid_battery_cell")
def lead_acid_battery_cell():
    plates = [
        Solid(box((3.6, 4.6, 0.55)), CLAY if index % 2 else STEEL, frame=ISO, center=ISO @ np.array((0, -0.8, z)), gloss=0.1)
        for index, z in enumerate((-3.6, -1.8, 0.0, 1.8, 3.6))
    ]
    bars = [Solid(box((0.7, 0.8, 4.2)), IRON, frame=ISO, center=ISO @ np.array((x, 4.4, 0)), gloss=0.3) for x in (-2.2, 2.2)]
    return render(*plates, *bars, zoom=0.96)


@icon("lead_acid_battery_chassis")
def lead_acid_battery_chassis():
    return render(battery_case(True))


@icon("lead_acid_battery_base_12v")
def lead_acid_battery_base_12v():
    cells = Solid(
        box((3.2, 2.4, 4.9)), IRON, CLAY, frame=OPEN_TOP, center=at_frame(OPEN_TOP, (0, 0.2, 0), CASE_CENTER),
        marks=bands(2.45, 0.45), level=-0.16, gloss=0.0
    )
    links = [
        Solid(disc(1.1, 1.0), color, frame=OPEN_TOP @ rotation(x=-90), center=at_frame(OPEN_TOP, (x, 3.2, z), CASE_CENTER), gloss=0.4)
        for x, z, color in ((-1.6, -3.2, RED), (1.6, 3.2, BLUE))
    ]
    return render(battery_case(False), cells, *links)


@icon("lead_acid_power_cell", texture="12v_battery")
def lead_acid_power_cell():
    def marks(points):
        x, y, z = points[..., 0], points[..., 1], points[..., 2]
        upper = (np.abs(x + 0.55 * y - 1.1) < 0.85) & (y > 0.2) & (y < 2.8)
        lower = (np.abs(x + 0.55 * y + 1.1) < 0.85) & (y > -3.2) & (y < 0.6)
        return np.where((z > 2.2) & (upper | lower), 1, np.where((np.abs(y - 4.1) < 0.55), 2, 0))

    frame = rotation(x=16, y=-24)
    terminals = [
        Solid(disc(1.15, 1.0), color, frame=frame @ rotation(x=-90), center=at_frame(frame, (x, 5.0, 0), (0, -1.4, 0)))
        for x, color in ((-2.4, RED), (2.4, IRON))
    ]
    body = Solid(
        box((4.4, 5.6, 2.6), 0.4), BLUE, YELLOW, DARK, frame=frame, center=(0, -1.4, 0), marks=marks, gloss=0.15, level=-0.1
    )
    return render(body, *terminals)


# Burner

@icon("burner_fuel_hopper")
def burner_fuel_hopper():
    def funnel(points):
        across = np.maximum(np.abs(points[..., 0]), np.abs(points[..., 2]))
        half = np.where(points[..., 1] > 1.2, 5.3, 1.7 + 3.6 * np.clip((points[..., 1] + 4.8) / 6.0, 0, 1))
        return np.maximum(across - half, np.abs(points[..., 1]) - 5.2) * 0.75

    frame = rotation(x=40, y=45)
    inside = Solid(box((4.3, 3.0, 4.3)), STEEL, frame=frame, center=at_frame(frame, (0, 5.2, 0)))
    lumps = [(x, 3.6 + 0.5 * ((x + z) % 2), z) for x in (-2.6, 0.0, 2.6) for z in (-2.6, 0.0, 2.6)]
    coal = Solid(merged(*(shifted(ball(1.6), at) for at in lumps)), GRAPHITE, frame=frame, gloss=0.5, level=-0.1)
    return render(Solid(funnel, STEEL, frame=frame, gloss=0.1).cut(inside), coal, zoom=0.94)


# Small parts

@icon("capacitor_separator")
def capacitor_separator():
    paper = ramp("2e2618", "574a30", "7f6e48", "a69165", "c8b588", "e6d8b0")
    axis = (SHAFT_END - SHAFT_START) / np.linalg.norm(SHAFT_END - SHAFT_START)

    def spiral(points):
        radial = np.hypot(points[..., 0], points[..., 1])
        end = points[..., 2] > 5.0
        return np.where(end & ((radial / 1.35) % 1.0 < 0.45), -0.45, 0.0)

    return render(
        rod(-6.0 * axis, 5.2 * axis, 3.0, paper, gloss=0.2, shade=spiral, level=-0.04),
        Solid(box((1.7, 0.35, 5.2)), paper, frame=along(axis, up=(-0.6, 0.6, 1)), center=(2.6, -3.0, 1.6), level=-0.1, gloss=0.0)
    )


@icon("rubber_wood_panel")
def rubber_wood_panel():
    def shade(points):
        return np.where((points[..., 0] / 2.7) % 1.0 < 0.18, -0.2, 0.0)

    return render(
        Solid(box((5.5, 1.1, 5.5)), WOOD, frame=ISO, center=(0, -1.8, 0), gloss=0.0),
        Solid(box((5.5, 0.6, 5.5)), RUBBER, frame=ISO, center=(0, 0.2, 0), gloss=0.0, shade=shade, level=0.1)
    )


def die(hole):
    frame = along((0.3, 0.22, 1.0))

    def marks(points):
        flat = points.copy()
        flat[..., 2] = 0.0
        return ((hole(flat) < 0.0) & (points[..., 2] > 0.5)).astype(int)

    def shade(points):
        radial = np.hypot(points[..., 0], points[..., 1])
        return np.where(marks(points) == 1, -0.6, np.where(np.abs(radial - 5.0) < 0.5, -0.2, 0.0))

    return render(Solid(disc(6.7, 1.8, 0.3), STEEL, GRAPHITE, frame=frame, gloss=0.2, marks=marks, shade=shade))


# Turbine

@icon("condenser_unit")
def condenser_unit():
    tubes = [rod((x, -3.4, 0.4), (x, 4.6, -0.4), 1.05, COPPER, gloss=0.6) for x in (-4.2, -1.4, 1.4, 4.2)]
    return render(
        *tubes, Solid(box((6.6, 1.3, 2.6), 0.2), STEEL, center=(0, -4.8, 0), gloss=0.2),
        Solid(box((6.6, 1.1, 2.6), 0.2), STEEL, center=(0, 5.4, 0), gloss=0.2),
        Solid(box((6.0, 0.4, 1.6)), IRON, center=(0, 0.6, 0))
    )


@icon("bearing_assembly")
def bearing_assembly():
    frame = along((0.36, 0.28, 1.0))
    balls = merged(*(shifted(ball(1.25), (4.0 * np.cos(a), 4.0 * np.sin(a), 1.0)) for a in np.linspace(0, 2 * np.pi, 8, endpoint=False)))
    return render(
        Solid(disc(6.6, 1.8, 0.2), STEEL, frame=frame, gloss=0.25).cut(Solid(disc(5.0, 9.0), STEEL, frame=frame)),
        Solid(disc(3.1, 1.8, 0.2), STEEL, frame=frame, gloss=0.25).cut(Solid(disc(1.9, 9.0), STEEL, frame=frame)),
        Solid(balls, BRASS, frame=frame, gloss=0.8),
        Solid(disc(5.2, 0.4), DARK, frame=frame, level=-0.2).cut(Solid(disc(1.9, 9), DARK, frame=frame))
    )


@icon("turbine_controller")
def turbine_controller():
    frame = rotation(x=16, y=-24)

    def dial(points):
        needle = (np.abs(points[..., 0] - points[..., 1] * 0.8) < 0.45) & (points[..., 1] > -0.4)
        return needle.astype(int)

    return render(
        Solid(box((5.2, 5.4, 2.4), 0.4), GREEN, frame=frame, center=(0, -1.0, 0), gloss=0.15, level=-0.06),
        Solid(disc(3.0, 0.5), BRASS, frame=frame, center=at_frame(frame, (0, 1.4, 2.6), (0, -1, 0))),
        Solid(disc(2.4, 0.5), CREAM, RED, frame=frame, center=at_frame(frame, (0, 1.4, 2.9), (0, -1, 0)), marks=dial, level=0.1),
        *(Solid(disc(0.9, 0.6), color, frame=frame, center=at_frame(frame, (x, -3.4, 2.6), (0, -1, 0)))
          for x, color in ((-2.6, RED), (0.0, YELLOW), (2.6, GLOW))),
        rod((3.4, 3.0, 0), (3.4, 6.2, 0), 1.0, IRON), Solid(ball(1.5), RED, center=(3.4, 6.2, 0), gloss=0.4)
    )


@icon("autoclave_radiator")
def autoclave_radiator():
    bars = [rod((x, -4.6, 0.6), (x, 4.6, -0.6), 1.05, COPPER, gloss=0.4, level=-0.1) for x in (-4.5, -1.5, 1.5, 4.5)]
    heads = [rod((-6.2, y, 0), (6.2, y, 0), 1.35, IRON, gloss=0.4) for y in (-5.2, 5.2)]
    return render(*bars, *heads)


# Fuel and stones

# Tools

@icon("wrench")
def wrench():
    jaw = Solid(disc(3.3, 0.9, 0.2), IRON, center=(3.9, 3.9, 0), frame=rotation(z=45), gloss=0.35).cut(
        Solid(box((1.35, 3.4, 3)), IRON, center=(5.6, 5.6, 0), frame=rotation(z=-45))
    )
    ring_end = Solid(disc(2.5, 0.9, 0.2), IRON, center=(-5.0, -5.0, 0), gloss=0.35).cut(Solid(disc(1.0, 3), IRON, center=(-5.0, -5.0, 0)))
    handle = Solid(box((1.6, 5.4, 0.9), 0.3), IRON, center=(-0.6, -0.6, 0), frame=rotation(z=-45), gloss=0.3)
    return render(jaw, ring_end, handle)


@icon("screwdriver")
def screwdriver():
    return render(
        shaft_piece(0.02, 0.44, 2.1, RED, YELLOW, marks=bands(2.4, 0.22, 0.35), round_=0.7, gloss=0.5),
        shaft_piece(0.42, 0.5, 1.5, IRON),
        shaft_piece(0.48, 0.96, 0.9, IRON, gloss=0.6)
    )


@icon("grid_cable_pliers")
def grid_cable_pliers():
    grips = [
        tube([(-0.6, 0.6, 1), (-1.4, -3.0, 1), (-5.6, -6.4, 1)], 1.35, ORANGE, gloss=0.4),
        tube([(0.6, -0.6, 0), (-3.0, -0.6, 0), (-6.4, -4.0, 0)], 1.35, ORANGE, gloss=0.4)
    ]
    jaws = [
        tube([(0.0, 1.0, 1), (1.6, 5.0, 1), (5.4, 6.8, 1)], 1.3, IRON, gloss=0.4),
        tube([(1.0, 0.0, 0), (5.0, 1.6, 0), (6.8, 5.4, 0)], 1.3, IRON, gloss=0.4)
    ]
    return render(*grips, *jaws, Solid(disc(1.6, 1.0), STEEL, center=(0.3, 0.3, 2.0), gloss=0.5))


def paint_brush(paint):
    def dipped(points):
        return (points[..., 2] > -0.6).astype(int)

    return render(
        shaft_piece(0.0, 0.42, 1.5, WOOD, round_=0.6), shaft_piece(0.4, 0.56, 2.4, IRON, gloss=0.4),
        shaft_piece(0.54, 0.98, 2.6, CREAM, paint, marks=dipped, taper=0.8, round_=0.3, shade=lambda p: np.where(
            ((p[..., 0] - p[..., 1]) / 1.7) % 1.0 < 0.4, -0.22, 0.0))
    )


@icon("creosote_brush")
def creosote_brush():
    return paint_brush(ramp("2c2708", "4d4610", "71681a", "958b27", "b7ad3e", "ded675"))


@icon("enamel_brush")
def enamel_brush():
    return paint_brush(ramp("240f08", "431d10", "672d18", "8a4223", "b0603a", "dc966a"))


# Heating and fuses

def heating_element(ceramic, wire, terminals, **options):
    def marks(points):
        turn = np.arctan2(points[..., 1], points[..., 0]) / (2 * np.pi)
        return ((points[..., 2] / 2.6 + turn) % 1.0 < 0.42).astype(int)

    return [
        shaft_piece(0.14, 0.86, 2.5, ceramic, wire, marks=marks, gloss=0.2, **options),
        shaft_piece(0.06, 0.18, 3.0, terminals, gloss=0.4), shaft_piece(0.82, 0.94, 3.0, terminals, gloss=0.4),
        shaft_piece(0.0, 1.0, 0.95, terminals, gloss=0.5)
    ]


@icon("low_voltage_iron_heating_element")
def low_voltage_iron_heating_element():
    return render(*heating_element(CREAM, STEEL, IRON))


@icon("burnt_heating_element")
def burnt_heating_element():
    gap = Solid(box((9.0, 9.0, 0.7)), RUBBER, frame=along(SHAFT_END - SHAFT_START, up=(0.3, 1, 0)), center=(0.6, 0.6, 0.3))
    return render(*(piece.cut(gap) for piece in heating_element(ramp("17110e", "2e2521", "473b35", "61534b", "7e6e64", "a39285"), RUBBER, DARK, shade=speckle(6, 0.25, 1.2))))


DIGITS = {
    "0": ("###", "#.#", "#.#", "#.#", "###"), "1": (".#.", "##.", ".#.", ".#.", "###"), "2": ("###", "..#", "###", "#..", "###"),
    "5": ("###", "#..", "###", "..#", "###")
}


def stamp(image, text, colors):
    """Writes a number in the top left corner, with a shadow like the item counts of the game."""
    pixels = np.array(image)

    for offset, color in ((1, colors[0]), (0, colors[4])):
        for index, digit in enumerate(text):
            for row, line in enumerate(DIGITS[digit]):
                for column, character in enumerate(line):
                    if character == "#":
                        pixels[row + offset, index * 4 + column + offset] = (*color, 255)

    return Image.fromarray(pixels)


def cartridge(body, caps, **options):
    return render(
        rod((-4.0, -3.4, 0), (4.0, -3.4, 0), 2.7, body, gloss=0.3, **options),
        rod((-6.8, -3.4, 0), (-3.4, -3.4, 0), 3.3, caps, round_=0.3, gloss=0.4), rod((3.4, -3.4, 0), (6.8, -3.4, 0), 3.3, caps, round_=0.3, gloss=0.4)
    )


@icon("fuses/fuse_base", base=True)
def fuse_base():
    return cartridge(CREAM, IRON)


@icon("burnt_fuse", texture="fuses/burnt_fuse")
def burnt_fuse():
    return cartridge(ramp("17110e", "33271f", "544339", "7a6556", "a28b78", "cbb7a2"), DARK, shade=speckle(12, 0.35, 1.2))


LEAD = ramp("1c1c2c", "33334c", "4d4d6e", "6c6c92", "9292b8", "c2c2de")


def fuse(rating, metal):
    @icon(f"fuses/fuse_{rating}a", base=True)
    def draw_fuse():
        return stamp(cartridge(CREAM, metal), str(rating), metal)


for fuse_rating, fuse_metal in ((1, WHITE), (5, WHITE), (10, LEAD), (25, LEAD), (50, BRONZE), (100, COPPER), (150, COPPER)):
    fuse(fuse_rating, fuse_metal)


# Electronics

@icon("inductor", texture="inductor_1")
def inductor():
    frame = rotation(x=-18, y=20)

    def marks(points):
        turn = np.arctan2(points[..., 1], points[..., 0]) / (2 * np.pi)
        return ((turn * 13) % 1.0 < 0.62).astype(int)

    return render(
        Solid(ring(3.7, 1.95), GRAPHITE, COPPER, frame=frame, center=(0, 1.8, 0), marks=marks, gloss=0.35),
        tube([(-2.0, -2.0, 2.4), (-3.0, -4.4, 2.4), (-3.0, -7.0, 2.4)], 0.8, COPPER, gloss=0.4),
        tube([(2.0, -2.0, 2.4), (3.0, -4.4, 2.4), (3.0, -7.0, 2.4)], 0.8, COPPER, gloss=0.4)
    )


@icon("capacitor", texture="capacitor_1")
def capacitor():
    frame = rotation(x=22) @ rotation(x=-90)

    def marks(points):
        angle = np.degrees(np.arctan2(points[..., 1], points[..., 0]))
        return np.where(points[..., 2] > 4.3, 2, np.where(np.abs(angle + 45) < 17, 1, 0))

    return render(
        Solid(disc(3.9, 4.6, 0.4), BLUE, WHITE, IRON, frame=frame, center=(0, 2.0, 0), marks=marks, gloss=0.25, level=-0.06),
        rod((-1.7, -1.0, 0), (-1.7, -7.4, 0), 0.75, IRON, gloss=0.4), rod((1.7, -1.0, 0), (1.7, -6.0, 0), 0.75, IRON, gloss=0.4)
    )


def zigzag(metal):
    knots = [(-6.6, -5.6, 0), (-6.0, 1.6, 0)]

    for index in range(7):
        knots.append((-4.5 + index * 1.5, 4.6 if index % 2 == 0 else -1.4, 1.0 if index % 2 == 0 else -1.0))

    return render(tube([*knots, (6.0, 1.6, 0), (6.6, -5.6, 0)], 0.72, metal, gloss=0.6, level=0.06))


def glass_bulb(*tips):
    """A glass bulb that is open towards the viewer, so its inside shows."""
    shape = merged(shifted(ball((5.0, 5.2, 5.0)), (0, 1.0, 0)), shifted(box((3.6, 3.4, 3.6), 1.0), (0, -3.4, 0)), *tips)

    def shade(points):
        glint = np.abs(points[..., 0] + points[..., 1] * 0.5 + 1.6) < 0.8
        return np.where(shape(points) < -0.8, np.where(glint, -0.25, -0.6), 0.0)

    return Solid(shape, GLASS, gloss=0.3, level=0.08, shade=shade).cut(
        Solid(lambda points: shape(points) + 1.05, GLASS), Solid(box((9.0, 20.0, 9.0)), GLASS, center=(0, 0, 9.6))
    )


def glass_neck():
    return rod((0, 5.4, 0), (0, 8.4, 0), 1.9, GLASS, gloss=0.3, level=0.1)


def tube_with(*neck, tips=()):
    pins = [rod((x, -6.0, 1), (x, -7.8, 1), 0.65, BRASS) for x in (-2.4, 0.0, 2.4)]
    return render(
        glass_bulb(*tips), *neck, Solid(box((2.0, 3.0, 1.0), 0.2), STEEL, center=(0, 0.6, 0.5), gloss=0.2),
        rod((0, -2.0, 2.0), (0, 3.2, 2.0), 0.8, GLOW, level=0.3), Solid(box((4.2, 1.5, 4.2), 0.3), DARK, center=(0, -5.4, 0)), *pins
    )


# Crushed ores

def crushed_ore(seed, stone, metal):
    random = np.random.default_rng(seed)
    fleck = speckle(seed, 1.0, 1.4)
    lumps = []

    for x, y, z, size in ((-4.6, -4.8, 1, 1.9), (0.0, -4.6, 2, 2.3), (4.5, -4.9, 1, 1.9), (-2.3, -1.4, 0, 2.2), (2.6, -1.2, 0, 2.1), (0.2, 2.4, -1, 2.2)):
        frame = rotation(*random.uniform(-40, 40, 3))
        lumps.append(Solid(
            box((size * 1.15, size, size), 0.4), stone, metal, frame=frame, center=(x, y, z),
            marks=lambda p: (fleck(p) > 0.05).astype(int), gloss=0.15, shade=speckle(seed + 1, 0.1, 1.2)
        ))

    return render(*lumps)


ROCK = ramp("242424", "424243", "616163", "828285", "a5a5a8", "cfcfd2")


@icon("crushed_iron_ore", texture="crushed_ore/crushed_iron_ore")
def crushed_iron_ore():
    return crushed_ore(3, ROCK, ramp("4a3022", "7d5640", "ab7f64", "d3a88a", "eccbb2", "fff0e2"))


@icon("crushed_copper_ore", texture="crushed_ore/crushed_copper_ore")
def crushed_copper_ore():
    return crushed_ore(5, ROCK, COPPER)


@icon("crushed_gold_ore", texture="crushed_ore/crushed_gold_ore")
def crushed_gold_ore():
    return crushed_ore(8, ROCK, YELLOW)


# Valves and boxes

def valve(arrow, points_away):
    direction = 1.0 if points_away else -1.0

    def pointer(points):
        x, y = np.abs(points[..., 0]), points[..., 1] * direction
        head = np.maximum(x - np.clip(3.2 - y, 0, 9), -y)
        stem = np.maximum(x - 1.15, np.abs(y + 1.6) - 1.8)
        return np.maximum(np.minimum(head, stem), np.abs(points[..., 2]) - 0.6) * 0.65

    return render(
        rod((-6.6, -4.4, 0), (6.6, -4.4, 0), 2.1, STEEL, gloss=0.3),
        *(rod((x - 0.9, -4.4, 0), (x + 0.9, -4.4, 0), 3.0, IRON, gloss=0.3) for x in (-5.6, 5.6)),
        rod((0, -3.4, 0.5), (0, -0.8, 0.5), 1.7, BRASS, gloss=0.4),
        Solid(pointer, arrow, center=(0, 3.4 if points_away else 3.6, 2), level=0.0, gloss=0.0)
    )


@icon("fluid_pipe_insertion_valve")
def fluid_pipe_insertion_valve():
    return valve(BLUE, False)


BOX_FRAME = rotation(x=26, y=-32)


def work_box(accent):
    def marks(points):
        return ((np.abs(points[..., 1] - 1.7) < 0.75) | (np.abs(points[..., 1] + 2.5) < 0.6)).astype(int)

    return Solid(
        box((5.0, 3.2, 4.2), 0.2), STEEL, accent, frame=BOX_FRAME, center=(0, -3.0, 0), marks=marks, gloss=0.1, level=-0.06
    )


# Placed pixel by pixel, because these shapes turn to mush when a solid is scaled down

def pixels(rows, **colors):
    assert len(rows) == 16 and all(len(row) == 16 for row in rows), [len(row) for row in rows]
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))

    for y, row in enumerate(rows):
        for x, character in enumerate(row):
            if character != ".":
                value = colors[character]
                image.putpixel((x, y), tuple(int(value[i:i + 2], 16) for i in (0, 2, 4)) + (255,))

    return image


METAL = dict(k="23262d", D="4e545f", M="7b828d", L="a9b0b9", H="dfe4e8")


@icon("carbon_putty")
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


@icon("wind_turbine_core")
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


@icon("crusher_drum")
def crusher_drum():
    colors = dict(c="4a78b8", b="2f5690", a="1c3763", **METAL)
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


@icon("crusher_assembly")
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
    ], c="4a78b8", b="2f5690", a="1c3763", **METAL)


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


@icon("raw_carbon_brush")
def raw_carbon_brush():
    return carbon_block("29211f", "4d413d", "6b5b55", "897770", "a99790")


@icon("carbon_brush")
def carbon_brush():
    return carbon_block("0c0c10", "1c1d22", "2b2d34", "3f424b", "686c78")


@icon("fluid_pipe_extraction_valve")
def fluid_pipe_extraction_valve():
    insertion = ICONS["fluid_pipe_insertion_valve"][0]()
    image = insertion.copy()
    arrow = insertion.crop((0, 0, 16, 8)).transpose(Image.FLIP_TOP_BOTTOM)
    rows = [y for y in range(8) if any(arrow.getpixel((x, y))[3] for x in range(16))]
    top = [y for y in range(8) if any(insertion.getpixel((x, y))[3] for x in range(16))][0]
    image.paste((0, 0, 0, 0), (0, 0, 16, 8))

    for y in rows:
        for x in range(16):
            red, green, blue, alpha = arrow.getpixel((x, y))

            if alpha:
                image.putpixel((x, top + y - rows[0]), (min(255, blue + 20), green // 2, red // 2, 255))

    return image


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


@icon("primitive_kinetic_work_box")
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


@icon("brushed_dc_motor_work_box")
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


def draw(name):
    return ICONS[name][0]()


def draw_all(names):
    with ProcessPoolExecutor(max_workers=6) as pool:
        return dict(zip(names, pool.map(draw, names)))


def draw_sheet(output, names):
    images = draw_all(names)
    cell, columns = 112, 9
    rows = (len(names) + columns - 1) // columns
    picture = Image.new("RGB", (columns * (cell + 8), rows * (cell + 24)), (107, 107, 107))
    canvas = ImageDraw.Draw(picture)

    for index, name in enumerate(names):
        left, top = index % columns * (cell + 8) + 4, index // columns * (cell + 24) + 2
        image = images[name].resize((cell, cell), Image.NEAREST)
        canvas.rectangle((left, top, left + cell, top + cell), fill=(139, 139, 139))
        picture.paste(image, (left, top), image)
        canvas.text((left, top + cell + 3), name.replace("_", " ")[:21], fill=(255, 255, 255))

    picture.save(output)


def main():
    if len(sys.argv) > 1:
        draw_sheet(sys.argv[1], sys.argv[2:] or list(ICONS))
        return

    images = draw_all(list(ICONS))

    for name, (_, texture, base) in ICONS.items():
        if base:
            images[name].save(ASSETS / f"textures/item/{name}.png")
        else:
            save(name, images[name], texture)

    print(f"Wrote {len(ICONS)} icons")


if __name__ == "__main__":
    main()
