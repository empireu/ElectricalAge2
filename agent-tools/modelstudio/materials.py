"""Materials for studio.py. Each one is built by a function and paints a Surface."""

import numpy as np

DARK_IRON = (58, 59, 60)
IRON = (92, 94, 95)
STEEL = (176, 174, 176)
PALE = (196, 200, 201)
BRASS = (171, 132, 62)
COPPER = (184, 100, 60)
ORANGE = (214, 108, 24)
YELLOW = (206, 160, 30)
RED = (142, 40, 34)
GREEN = (62, 88, 66)
BLUE = (54, 80, 104)
RUBBER = (34, 34, 37)
WOOD = (122, 92, 58)


def smooth_noise(surface, cell, stretch=(1.0, 1.0)):
    """Low frequency noise in [-1, 1], cell is the blob size in pixels."""
    random = surface.random
    columns = int(np.ceil(surface.width / (cell * stretch[0]))) + 2
    rows = int(np.ceil(surface.height / (cell * stretch[1]))) + 2
    lattice = random.uniform(-1.0, 1.0, (rows, columns))
    x = surface.column / (cell * stretch[0])
    y = surface.row / (cell * stretch[1])
    x0, y0 = x.astype(int), y.astype(int)
    fx, fy = x - x0, y - y0
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    top = lattice[y0, x0] * (1 - fx) + lattice[y0, x0 + 1] * fx
    bottom = lattice[y0 + 1, x0] * (1 - fx) + lattice[y0 + 1, x0 + 1] * fx
    return top * (1 - fy) + bottom * fy


def grain(surface, amount):
    return np.random.default_rng(surface.seed + 1).uniform(-amount, amount, (surface.height, surface.width))


def tint(color, brightness):
    return np.array(color, dtype=float)[None, None, :] * brightness[..., None]


def bevel(surface, light=0.16, dark=0.2):
    """Lightens the top and left edge pixels and darkens the bottom and right ones."""
    result = np.zeros((surface.height, surface.width))

    if surface.width >= 4 and surface.height >= 4:
        result[0, :] += light
        result[:, 0] += light * 0.6
        result[-1, :] -= dark
        result[:, -1] -= dark * 0.6

    return result


def steps(brightness, size=0.045):
    """Quantizes brightness, which keeps the look of pixel art."""
    return np.round(brightness / size) * size


def metal(color=IRON, grime=0.16, rough=0.035, edges=True, rivets=0, settle=0.12):
    """Worn plate. rivets is the spacing in pixels, settle darkens the lower part of sides."""

    def paint(surface):
        brightness = 1.0 + grime * smooth_noise(surface, 7) + grain(surface, rough)

        if surface.face not in ("up", "down"):
            brightness -= settle * (surface.row / max(1, surface.height - 1)) ** 2

        if edges:
            brightness += bevel(surface)

        colors = tint(color, steps(brightness))

        if rivets:
            place_rivets(surface, colors, color, rivets)

        return colors

    return paint


def place_rivets(surface, colors, color, spacing):
    if surface.width < 8 or surface.height < 8:
        return

    base = np.array(color, dtype=float)
    columns = max(2, round((surface.width - 4) / spacing) + 1)
    rows = max(2, round((surface.height - 4) / spacing) + 1)

    for x in np.round(np.linspace(2, surface.width - 3, columns)).astype(int):
        for y in np.round(np.linspace(2, surface.height - 3, rows)).astype(int):
            if x in (2, surface.width - 3) or y in (2, surface.height - 3):
                colors[y, x] = base * 1.45

                if y + 1 < surface.height - 1:
                    colors[y + 1, x] = base * 0.6


def brushed(color=STEEL, axis="z"):
    """Machined metal with streaks along an axis, for shafts."""

    def paint(surface):
        along = {"north": "xy", "south": "xy", "west": "zy", "east": "zy", "up": "xz", "down": "xz"}[surface.face]
        random = surface.random

        if along[0] == axis:
            streaks = random.uniform(-0.13, 0.1, surface.height)[:, None] * np.ones(surface.width)[None, :]
            position = surface.row / max(1, surface.height - 1)
        elif along[1] == axis:
            streaks = random.uniform(-0.13, 0.1, surface.width)[None, :] * np.ones(surface.height)[:, None]
            position = surface.column / max(1, surface.width - 1)
        else:
            return tint(color, steps(0.86 + grain(surface, 0.05) + bevel(surface, 0.1, 0.1)))

        rounding = 0.1 - 0.5 * (position - 0.35) ** 2
        return tint(color, steps(1.0 + streaks + rounding + grain(surface, 0.025)))

    return paint


def radial(center, axis, rings, color=IRON, grime=0.1, spokes=0, spoke_color=None, spoke_range=(0, 0), rim=None,
           swirl=0.05):
    """Lathe turned face. rings is a list of (outer radius, brightness), painted by distance from the axis.

    The faces around the rim use the rim material, or a plain metal.
    """
    index = "xyz".index(axis)
    across = [i for i in range(3) if i != index]
    caps = {"x": ("east", "west"), "y": ("up", "down"), "z": ("north", "south")}[axis]
    side = rim or metal(color, grime=grime, edges=False, settle=0.0)

    def paint(surface):
        if surface.face not in caps:
            return side(surface)

        dx = surface.position[..., across[0]] - center[across[0]]
        dy = surface.position[..., across[1]] - center[across[1]]
        distance = np.hypot(dx, dy)
        angle = np.arctan2(dy, dx)
        brightness = np.full(distance.shape, rings[-1][1], dtype=float)

        for outer, value in reversed(rings):
            brightness[distance <= outer] = value

        # The noise is a function of position, so that crossed boxes agree where they overlap:
        ripple = np.sin(distance * 9.0) * 0.02 + np.sin(angle * 3.0 + distance * 1.7) * swirl
        colors = tint(color, steps(brightness * (1.0 + ripple)))

        if spokes:
            phase = (angle * spokes / (2 * np.pi)) % 1.0
            width = 0.75 / np.maximum(distance, 0.1) * spokes / (2 * np.pi)
            on = (np.minimum(phase, 1.0 - phase) < width) & (distance > spoke_range[0]) & (distance < spoke_range[1])
            colors[on] = np.array(spoke_color or color, dtype=float) * 1.08

        return colors

    return paint


def hazard(first=YELLOW, second=(32, 32, 34), width=4):
    """Diagonal warning stripes."""

    def paint(surface):
        stripe = ((surface.column + surface.row) // width) % 2 == 0
        colors = np.where(stripe[..., None], np.array(first, dtype=float), np.array(second, dtype=float))
        return colors * (1.0 + 0.1 * smooth_noise(surface, 6) + grain(surface, 0.03))[..., None]

    return paint


def fins(color=DARK_IRON, period=3, horizontal=True, gap=0.45):
    """Cooling fins or a grille."""

    def paint(surface):
        line = surface.row if horizontal else surface.column
        brightness = np.where(line % period == 0, 1.25, np.where(line % period == period - 1, gap, 1.0))
        return tint(color, steps(brightness + 0.08 * smooth_noise(surface, 7) + grain(surface, 0.03)))

    return paint


def tinted(index=0, brightness=0.95):
    """A pale liquid behind glass that the game colors with the given tint index."""

    def paint(surface):
        shine = np.where(surface.column <= surface.width // 4, 1.12, 1.0)
        return tint((236, 236, 236), brightness * shine + 0.05 * smooth_noise(surface, 4))

    paint.tint = index
    return paint


def wood(color=WOOD):
    def paint(surface):
        stretch = (4.0, 0.6) if surface.width >= surface.height else (0.6, 4.0)
        brightness = 1.0 + 0.2 * smooth_noise(surface, 4, stretch) + grain(surface, 0.04) + bevel(surface, 0.08, 0.14)
        return tint(color, steps(brightness))

    return paint


BRICK_COLORS = np.array([(150, 74, 54), (162, 84, 60), (138, 66, 50), (156, 88, 68)], dtype=float)
MORTAR = (104, 92, 84)


def bricks(surface):
    """Courses of 2 pixels with mortar between them, which continue around the corners."""
    across = surface.position[..., 0] if surface.face in ("north", "south", "up", "down") else surface.position[..., 2]
    along = surface.position[..., 2] if surface.face in ("up", "down") else surface.position[..., 1]
    course = np.floor(along / 2.0)
    shifted = across + 2.0 * (course % 2)
    brick = np.floor(shifted / 4.0)
    pick = ((course * 7 + brick * 13 + 3) % len(BRICK_COLORS)).astype(int)
    colors = BRICK_COLORS[pick] * (1.0 + grain(surface, 0.07))[..., None]
    mortar = (along - course * 2.0 < 0.5) | (shifted - brick * 4.0 < 0.5)
    colors[mortar] = np.array(MORTAR, dtype=float)
    return colors


def painted(color, chips=0.06, **options):
    """Paint over iron, worn through at the edges."""
    base = metal(color, **options)

    def paint(surface):
        colors = base(surface)
        random = np.random.default_rng(surface.seed + 2)
        near_edge = surface.edge_distance() <= 1
        chipped = random.uniform(0, 1, colors.shape[:2]) < np.where(near_edge, chips * 3, chips * 0.2)

        if surface.width >= 6 and surface.height >= 6:
            colors[chipped] = np.array(IRON, dtype=float) * 0.85

        return colors

    return paint


def decal(base, grid, legend, faces, offset=None):
    """Draws a character grid over a base material on the listed faces, centered unless offset is given."""

    def paint(surface):
        colors = base(surface)

        if surface.face not in faces:
            return colors

        height, width = len(grid), max(len(line) for line in grid)
        x0, y0 = offset or ((surface.width - width) // 2, (surface.height - height) // 2)

        for y, line in enumerate(grid):
            for x, symbol in enumerate(line):
                if symbol in legend and 0 <= y0 + y < surface.height and 0 <= x0 + x < surface.width:
                    colors[y0 + y, x0 + x, :3] = legend[symbol]

        return colors

    return paint


def by_face(default, **faces):
    """Uses another material on some faces, for example by_face(iron, up=fins())."""

    def paint(surface):
        return faces.get(surface.face, default)(surface)

    return paint


def glass(surface):
    colors = np.zeros((surface.height, surface.width, 4))
    colors[...] = (214, 226, 226, 60)
    edge = surface.edge_distance() == 0
    colors[edge] = (232, 240, 240, 130)
    colors[(surface.column == 1) & ~edge] = (250, 252, 252, 150)
    return colors


def glass_outline(surface):
    """For the item, where the glass can't be translucent."""
    colors = glass(surface)
    colors[..., 3] = np.where(colors[..., 3] > 100, 255, 0)
    return colors


glass.transparent = glass_outline.transparent = True
