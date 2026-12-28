"""Parts that several big electric machines share: thyratrons, power terminals, a signal socket and pipe nozzles."""

import numpy as np

import materials as m

FRAME = m.metal(m.DARK_IRON, grime=0.2)
COPPER = m.metal(m.COPPER, grime=0.2, edges=False)
BRASS = m.metal(m.BRASS, grime=0.1, edges=False)
BAKELITE = m.metal((58, 36, 28), grime=0.1, rough=0.03)
PORCELAIN_COLOR = (222, 216, 202)
PORCELAIN = m.metal(PORCELAIN_COLOR, grime=0.08, edges=False, settle=0.0)
ANODE = m.metal((70, 72, 78), grime=0.1, settle=0.0)


def white(surface):
    """For parts that get their color from the game."""
    return np.full((surface.height, surface.width, 3), 255.0)


def plain(color):
    def paint(surface):
        return np.ones((surface.height, surface.width, 1)) * np.array(color, dtype=float)

    return paint


def thyratron(model, name, x, y, z, height=7.0):
    """The parts of a thyratron that are not glass. The tube stands on y, its middle is at x and z."""
    model.box(f"{name}_socket", (x - 1.1, y, z - 1.1), (x + 1.1, y + 0.9, z + 1.1), BAKELITE, share="tube_socket")
    model.box(f"{name}_anode", (x - 0.55, y + height * 0.62, z - 0.55), (x + 0.55, y + height * 0.8, z + 0.55), ANODE, share="tube_anode")
    model.box(f"{name}_cap", (x - 0.4, y + height, z - 0.4), (x + 0.4, y + height + 0.7, z + 0.4), BRASS, share="tube_cap")


def thyratron_glass(model, name, x, y, z, height=7.0, material=m.glass, share="tube_glass"):
    model.box(name, (x - 0.95, y + 0.9, z - 0.95), (x + 0.95, y + height, z + 0.95), material, omit=("down",), share=share)


def thyratron_glow(model, name, x, y, z, height=7.0):
    """The gas that glows between the electrodes, white because the game colors it."""
    model.box(name, (x - 0.5, y + 1.1, z - 0.5), (x + 0.5, y + height * 0.6, z + 0.5), white, share="tube_glow")


def power_terminals(model, floor=0):
    """Plus on the left and minus on the right, on the ground."""
    for name, low, high, color in (("positive", 0, 1.8, m.RED), ("negative", 14.2, 16, m.BLUE)):
        model.box(f"{name}_post", (low, floor + 0.02, 7), (high, floor + 2.4, 9), COPPER, share="contact")
        model.box(f"{name}_insulator", (low + 0.1, floor + 2.4, 6.6), (high - 0.1, floor + 4, 9.4), m.metal(color, settle=0.0))


def signal_socket(model, floor=0):
    """At the side of the player."""
    model.box("signal_terminal", (7, floor + 0.02, 15), (9, floor + 1.5, 16), m.metal(m.ORANGE, edges=False, settle=0.0))


def nozzle(model, name, center, axis, start, end, radius=2.1, band=None, omit=()):
    """A flanged pipe end. The band shows by its color what flows there."""
    rings = [(radius * 0.48, 0.25), (radius * 0.76, 1.0), (radius * 0.86, 0.7), (radius, 1.1)]
    rim = m.metal(m.IRON if band is None else band, grime=0.12, edges=False, settle=0.0)
    model.drum(name, center, radius, start, end, m.radial(center, axis, rings, m.IRON, rim=rim), axis=axis, sides=8, omit=omit)
