"""Renders 16x16 item icons from simple solids, with one light, fixed color ramps and dark outlines.

The image plane spans -8 to 8 with x to the right, y up and z towards the viewer.
"""

import json
from pathlib import Path

import numpy as np
from PIL import Image

SIZE = 16
SAMPLES = 5
LIGHT = np.array([-0.5, 0.74, 0.45]) / np.linalg.norm([-0.5, 0.74, 0.45])
ASSETS = Path(__file__).parents[2] / "src/main/resources/assets/eln2"


def ramp(*colors):
    """Colors from the outline to the highlight, as hex strings."""
    return np.array([[int(color[i:i + 2], 16) for i in (0, 2, 4)] for color in colors])


WHITE = ramp("4a4a4a", "7d7d7d", "a3a3a3", "c4c4c4", "e2e2e2", "ffffff")
IRON = ramp("26282d", "4b4f57", "6f757e", "979da5", "c0c6cb", "eef1f2")
STEEL = ramp("1b1e26", "363c49", "525b6b", "758091", "9fa9b7", "d3dae2")
DARK = ramp("0f1014", "1f2128", "2f323b", "434752", "5d6370", "858c99")
GRAPHITE = ramp("0b0b0e", "17171c", "24252b", "35363e", "4d4f59", "7c7f8a")
COPPER = ramp("3d160c", "712d16", "a1482a", "c96a3d", "e8935c", "ffcb97")
BRASS = ramp("38250b", "6b4a16", "9a7124", "c79b38", "e8c45c", "fff0a6")
BRONZE = ramp("33190a", "5f3414", "8c5423", "b47a37", "d8a457", "f6d592")
RED = ramp("3a0b0e", "6d1418", "9e2222", "c93a30", "e8644c", "ffa58a")
ORANGE = ramp("431804", "7d2f07", "b84e0b", "e27414", "f99b35", "ffd07f")
BLUE = ramp("0c1a33", "16335c", "215089", "3576b5", "5ea3da", "a9d8f5")
GREEN = ramp("0b2415", "174527", "26683a", "3d8f50", "68b56f", "a9dd9d")
YELLOW = ramp("453108", "80600f", "b9911a", "e2bf2d", "f8e15c", "fff8b5")
CREAM = ramp("4f4632", "8a7e61", "b8ab88", "d8ceab", "efe8cc", "fffdf0")
RUBBER = ramp("0e0e0f", "1c1c1e", "2a2a2d", "3b3b3f", "525257", "77777d")
WOOD = ramp("2a180b", "50311a", "754b29", "9a6a3d", "bd8b56", "dcb27b")
CLAY = ramp("2e2523", "55443f", "7a625a", "9c8176", "bba397", "dccabf")
AMBER = ramp("4a2205", "87460a", "bf7212", "e79d24", "fbc74e", "fff2a8")
GLASS = ramp("39505e", "6d8b9b", "95b4c2", "b9d3dd", "daebf0", "ffffff")
GLOW = ramp("6a1c04", "b23a06", "ea6a10", "fca32a", "ffd55e", "fff6c4")


def normalized(vector):
    vector = np.asarray(vector, dtype=float)
    return vector / np.linalg.norm(vector)


def rotation(x=0.0, y=0.0, z=0.0):
    """Rotates around y, then x, then z, in degrees."""
    ax, ay, az = np.radians([x, y, z])
    rx = np.array([[1, 0, 0], [0, np.cos(ax), -np.sin(ax)], [0, np.sin(ax), np.cos(ax)]])
    ry = np.array([[np.cos(ay), 0, np.sin(ay)], [0, 1, 0], [-np.sin(ay), 0, np.cos(ay)]])
    rz = np.array([[np.cos(az), -np.sin(az), 0], [np.sin(az), np.cos(az), 0], [0, 0, 1]])
    return rz @ rx @ ry


ISO = rotation(x=30, y=45)
FRONT = rotation(x=18, y=-24)
FACING = np.eye(3)


class Solid:
    """distance maps points in the frame of the solid to signed distances.

    marks maps the same points to an index into the ramps, shade adds to the brightness.
    """

    def __init__(self, distance, *ramps, frame=FACING, center=(0, 0, 0), marks=None, shade=None, gloss=0.25, level=0.0):
        self.local_distance = distance
        self.ramps = ramps
        self.frame = np.asarray(frame)
        self.center = np.asarray(center, dtype=float)
        self.marks = marks
        self.shade = shade
        self.gloss = gloss
        self.level = level

    def local(self, points):
        return (points - self.center) @ self.frame

    def distance(self, points):
        return self.local_distance(self.local(points))

    def cut(self, *others):
        """Removes other solids, which must be in the same icon frame."""
        inner = self.local_distance
        frame, center = self.frame, self.center

        def distance(points):
            result = inner(points)
            world = points @ frame.T + center

            for other in others:
                result = np.maximum(result, -other.distance(world))

            return result

        self.local_distance = distance
        return self


def box(half, round_=0.0):
    half = np.asarray(half, dtype=float) - round_

    def distance(points):
        q = np.abs(points) - half
        return np.linalg.norm(np.maximum(q, 0), axis=-1) + np.minimum(q.max(axis=-1), 0) - round_

    return distance


def ball(radii):
    radii = np.broadcast_to(np.asarray(radii, dtype=float), 3)

    def distance(points):
        scaled = np.linalg.norm(points / radii, axis=-1)
        return (scaled - 1.0) * radii.min()

    return distance


def disc(radius, half, round_=0.0, taper=0.0):
    """A cylinder along the local z axis. taper changes the radius along it, from back to front."""

    def distance(points):
        radial = np.linalg.norm(points[..., :2], axis=-1)
        local_radius = radius + taper * np.clip(points[..., 2] / half, -1, 1)
        dx = radial - local_radius + round_
        dz = np.abs(points[..., 2]) - half + round_
        outside = np.hypot(np.maximum(dx, 0), np.maximum(dz, 0))
        return (outside + np.minimum(np.maximum(dx, dz), 0) - round_) * (0.8 if taper else 1.0)

    return distance


def ring(radius, thickness, squash=1.0):
    def distance(points):
        radial = np.linalg.norm(points[..., :2], axis=-1) - radius
        return np.hypot(radial, points[..., 2] / squash) - thickness

    return distance


def gear(radius, half, teeth, depth):
    def distance(points):
        radial = np.linalg.norm(points[..., :2], axis=-1)
        angle = np.arctan2(points[..., 1], points[..., 0])
        wave = np.clip(np.cos(angle * teeth) * 2.5, -1, 1) * 0.5 + 0.5
        return np.maximum(radial - radius - depth * wave, np.abs(points[..., 2]) - half) * 0.7

    return distance


def path(points_, radius):
    """A tube through points of the local frame."""
    knots = np.asarray(points_, dtype=float)

    def distance(points):
        result = np.full(points.shape[:-1], np.inf)

        for start, end in zip(knots[:-1], knots[1:]):
            along = end - start
            fraction = np.clip((points - start) @ along / max(along @ along, 1e-9), 0, 1)
            result = np.minimum(result, np.linalg.norm(points - start - fraction[..., None] * along, axis=-1))

        return result - radius

    return distance


def helix(radius, half, turns, thickness, steps=14):
    """A coil around the local z axis."""
    count = int(turns * steps)
    angle = np.linspace(0, 2 * np.pi * turns, count + 1)
    return path(np.stack([radius * np.cos(angle), radius * np.sin(angle), np.linspace(-half, half, count + 1)], -1), thickness)


def merged(*distances):
    return lambda points: np.min([distance(points) for distance in distances], axis=0)


def shifted(distance, offset):
    offset = np.asarray(offset, dtype=float)
    return lambda points: distance(points - offset)


def along(direction, up=(0, 1, 0)):
    """A frame whose z axis points along direction."""
    z = normalized(direction)
    x = np.cross(up, z)

    if np.linalg.norm(x) < 1e-6:
        x = np.array([1.0, 0.0, 0.0])

    x = normalized(x)
    return np.stack([x, np.cross(z, x), z], axis=1)


DIAGONAL = along((1.0, 1.0, 0.55))


def rod(start, end, radius, *ramps, round_=0.0, taper=0.0, **options):
    start, end = np.asarray(start, dtype=float), np.asarray(end, dtype=float)
    return Solid(
        disc(radius, np.linalg.norm(end - start) / 2, round_, taper), *ramps,
        frame=along(end - start), center=(start + end) / 2, **options
    )


def tube(points, radius, *ramps, **options):
    return Solid(path(points, radius), *ramps, **options)


def speckle(seed, amount, cell=1.3):
    """Noise that is fixed to the solid."""
    table = np.random.default_rng(seed).uniform(-amount, amount, (32, 32, 32))

    def shade(points):
        index = np.floor(points / cell).astype(int) % 32
        return table[index[..., 0], index[..., 1], index[..., 2]]

    return shade


def render(*solids, zoom=1.0, offset=(0, 0), outline=True):
    count = SIZE * SAMPLES
    axis = (np.arange(count) + 0.5) / SAMPLES - SIZE / 2
    x, y = np.meshgrid((axis - offset[0]) / zoom, (-axis - offset[1]) / zoom)
    origin = np.stack([x, y, np.full_like(x, 16.0)], -1)
    depth = np.zeros((count, count))
    hit = np.zeros((count, count), dtype=bool)

    def nearest(points):
        distances = np.stack([solid.distance(points) for solid in solids])
        return distances.min(axis=0), distances.argmin(axis=0)

    def at(depths):
        return origin - np.array([0.0, 0.0, 1.0]) * depths[..., None]

    for _ in range(90):
        distance, _ = nearest(at(depth))
        hit |= distance < 0.01
        depth = np.where(hit, depth, np.minimum(depth + np.maximum(distance, 0.005) * 0.85, 40.0))

    points = at(depth)
    _, identity = nearest(points)
    normal = np.zeros_like(points)

    for component in range(3):
        step = np.zeros(3)
        step[component] = 0.03
        normal[..., component] = nearest(points + step)[0] - nearest(points - step)[0]

    normal /= np.maximum(np.linalg.norm(normal, axis=-1, keepdims=True), 1e-9)
    half_vector = normalized(LIGHT + np.array([0, 0, 1]))
    brightness = 0.5 + 0.46 * (normal @ LIGHT)
    shine = np.clip(normal @ half_vector, 0, 1) ** 14
    marks = np.zeros((count, count), dtype=int)

    for index, solid in enumerate(solids):
        mask = hit & (identity == index)

        if not mask.any():
            continue

        local = solid.local(points[mask])
        brightness[mask] += solid.level + solid.gloss * shine[mask]

        if solid.shade is not None:
            brightness[mask] += solid.shade(local)

        if solid.marks is not None:
            marks[mask] = solid.marks(local)

    key = np.where(hit, identity * 8 + marks, -1)
    return compose(solids, key, brightness, depth, outline)


def compose(solids, key, brightness, depth, outline):
    image = np.zeros((SIZE, SIZE, 4), dtype=np.uint8)
    chosen = np.full((SIZE, SIZE), -1)
    level = np.zeros((SIZE, SIZE), dtype=int)
    distance = np.full((SIZE, SIZE), np.inf)

    for row in range(SIZE):
        for column in range(SIZE):
            block = np.s_[row * SAMPLES:(row + 1) * SAMPLES, column * SAMPLES:(column + 1) * SAMPLES]
            keys = key[block]

            if (keys >= 0).mean() < 0.45:
                continue

            values, counts = np.unique(keys[keys >= 0], return_counts=True)
            winner = values[counts.argmax()]
            mask = keys == winner
            colors = solids[winner // 8].ramps[winner % 8]
            value = np.clip(brightness[block][mask].mean(), 0.0, 0.999)
            chosen[row, column] = winner
            level[row, column] = 1 + int(value * (len(colors) - 1))
            distance[row, column] = depth[block][mask].mean()

    filled = np.pad(chosen >= 0, 1)
    adjusted = level.copy()

    for row in range(SIZE):
        for column in range(SIZE):
            if chosen[row, column] < 0:
                continue

            if outline:
                below_or_right = not filled[row + 2, column + 1] or not filled[row + 1, column + 2]
                above_or_left = not filled[row, column + 1] or not filled[row + 1, column]

                left_and_right = not filled[row + 1, column] and not filled[row + 1, column + 2]
                above_and_below = not filled[row, column + 1] and not filled[row + 2, column + 1]

                if left_and_right or above_and_below:
                    adjusted[row, column] = max(1, level[row, column] - 1)
                    continue

                if below_or_right:
                    adjusted[row, column] = 0
                    continue

                if above_or_left:
                    adjusted[row, column] = max(0, min(level[row, column] - 3, 1))
                    continue

            for other_row, other_column in ((row - 1, column), (row + 1, column), (row, column - 1), (row, column + 1)):
                if chosen[other_row, other_column] < 0 or chosen[other_row, other_column] // 8 == chosen[row, column] // 8:
                    continue

                if distance[row, column] - distance[other_row, other_column] > 0.8:
                    adjusted[row, column] = min(adjusted[row, column], max(0, level[row, column] - 2))

    for row in range(SIZE):
        for column in range(SIZE):
            winner = chosen[row, column]

            if winner >= 0:
                image[row, column, :3] = solids[winner // 8].ramps[winner % 8][adjusted[row, column]]
                image[row, column, 3] = 255

    return Image.fromarray(image)


def save(name, image, texture=None):
    """Writes the texture and makes the item model a plain flat item."""
    texture = texture or name
    image.save(ASSETS / f"textures/item/{texture}.png")
    model = {"parent": "minecraft:item/generated", "textures": {"layer0": f"eln2:item/{texture}"}}
    (ASSETS / f"models/item/{name}.json").write_text(json.dumps(model, indent=4) + "\n", newline="\n")
