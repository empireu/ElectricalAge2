"""Builds Minecraft JSON models out of boxes and paints their textures.

A Texture is shared by the Model objects that use it. Faces are packed into it automatically.
Materials are functions that receive a Surface and return colors, see materials.py.
"""

import json
import math
import zlib
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
from PIL import Image

from render import ASSETS, FACE_CORNERS, rotation_matrix

DISPLAY = {
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
    "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4] * 3},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3},
    "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3},
    "gui": {"rotation": [30, 225, 0], "scale": [0.625] * 3},
    "fixed": {"scale": [0.5] * 3},
}

SIDES = {"north": (2, 0), "south": (2, 1), "west": (0, 0), "east": (0, 1), "up": (1, 1), "down": (1, 0)}
EPSILON = 1e-6

# Embeddium rounds vertices to 1/128 pixel, so neighboring faces of a round part overlap by a bit more:
ROUND_OVERLAP = 0.02

SHARED_TOLERANCE = 2.0


@dataclass
class Surface:
    """What a material gets to paint: one face, sampled at its pixel centers."""

    face: str
    width: int
    height: int
    column: np.ndarray
    row: np.ndarray
    position: np.ndarray
    low: np.ndarray
    high: np.ndarray
    seed: int
    density: float

    @property
    def random(self):
        return np.random.default_rng(self.seed)

    def edge_distance(self):
        return np.minimum.reduce([self.column, self.row, self.width - 1 - self.column, self.height - 1 - self.row])


@dataclass(frozen=True)
class Sprite:
    """A material that shows a texture of the game, laid out by the position in the block like in vanilla models.

    Animated textures keep moving. glow is the light level from which on the faces look lit.
    """

    location: str
    glow: int = 0

    @property
    def variable(self):
        return self.location.rpartition("/")[2]

    def coordinates(self, element, face):
        (x0, y0, z0), (x1, y1, z1) = element.low, element.high
        return {
            "north": (16 - x1, 16 - y1, 16 - x0, 16 - y0),
            "south": (x0, 16 - y1, x1, 16 - y0),
            "west": (z0, 16 - y1, z1, 16 - y0),
            "east": (16 - z1, 16 - y1, 16 - z0, 16 - y0),
            "up": (x0, z0, x1, z1),
            "down": (x0, 16 - z1, x1, 16 - z0),
        }[face]


@dataclass
class Element:
    name: str
    low: np.ndarray
    high: np.ndarray
    material: object
    rotation: tuple = None
    faces: dict = field(default_factory=dict)
    omit: tuple = ()
    share: str = None
    source: tuple = None
    scale: float = 1.0
    hollow: bool = False
    overlap: int = None
    stagger: tuple = (0.0, 0.0)

    def key(self):
        return self.source or (self.name, tuple(self.low), tuple(self.high))

    def moved(self, offset, scale=1.0):
        """A copy that shows the same painted faces, scaled about the origin and then moved.

        The stagger of round parts keeps its size, since it would be too small for the renderer otherwise.
        """
        offset = np.array(offset, dtype=float)
        rotation = self.rotation

        if rotation is not None:
            rotation = (rotation[0], rotation[1], tuple(np.array(rotation[2], dtype=float) * scale + offset))

        low = self.low * scale + offset + np.array(self.stagger[0]) * (1.0 - scale)
        high = self.high * scale + offset - np.array(self.stagger[1]) * (1.0 - scale)

        return Element(
            self.name, low, high, self.material, rotation, dict(self.faces), self.omit, self.share, self.key(),
            self.scale * scale, self.hollow, self.overlap, self.stagger
        )


class Texture:
    def __init__(self, path, size=128, density=2):
        self.path = path
        self.size = size
        self.density = density
        self.image = np.zeros((size, size, 4), dtype=np.uint8)
        self.shelves = []
        self.next_shelf = 0
        self.painted = {}
        self.reserved = {}

    def reserve(self, *models):
        """Places the faces of all models from tall to short, which wastes less room than painting them in order."""
        sizes = {}

        for model in models:
            for element, _, surface, key in model.visible_faces():
                if not isinstance(element.material, Sprite):
                    sizes.setdefault(key, (surface.width, surface.height))

        for key, (width, height) in sorted(sizes.items(), key=lambda entry: (-entry[1][1], -entry[1][0], str(entry[0]))):
            self.reserved[key] = self.allocate(width, height)

    def allocate(self, width, height):
        best = None

        for shelf in self.shelves:
            if height <= shelf["height"] and shelf["used"] + width <= self.size:
                if best is None or shelf["height"] < best["height"]:
                    best = shelf

        if best is None or best["height"] > height * 1.5 + 2:
            if self.next_shelf + height <= self.size:
                best = {"y": self.next_shelf, "height": height, "used": 0}
                self.next_shelf += height
                self.shelves.append(best)

        if best is None:
            raise RuntimeError(f"{self.path}: no room for {width}x{height}, use a larger size")

        x = best["used"]
        best["used"] += width
        return x, best["y"]

    def find_painted(self, material, key):
        """Finds the region of a face with this key that looks the same with this material."""
        for surface, painted, region in self.painted.get(key, ()):
            if painted is material:
                return region

            difference = np.clip(material(surface), 0, 255)[..., :3] - np.clip(painted(surface), 0, 255)[..., :3]

            if np.abs(difference.mean(axis=(0, 1))).max() <= SHARED_TOLERANCE:
                return region

        return None

    def paint(self, surface, material, key):
        region = self.find_painted(material, key)

        if region is not None:
            return region

        colors = np.clip(material(surface), 0, 255)

        if colors.shape[-1] == 3:
            colors = np.concatenate([colors, np.full(colors.shape[:2] + (1,), 255.0)], axis=-1)

        x, y = self.reserved.pop(key, None) or self.allocate(surface.width, surface.height)
        self.image[y:y + surface.height, x:x + surface.width] = colors.astype(np.uint8)
        region = (x, y, surface.width, surface.height)

        if key is not None:
            self.painted.setdefault(key, []).append((surface, material, region))

        return region

    def save(self):
        target = ASSETS / "eln2/textures" / (self.path + ".png")
        target.parent.mkdir(parents=True, exist_ok=True)
        Image.fromarray(self.image, "RGBA").save(target)
        used = sum(shelf["used"] * shelf["height"] for shelf in self.shelves)
        return f"{self.path}.png {self.size}px, {100 * used // self.size ** 2}% used"


class Model:
    def __init__(self, texture):
        self.texture = texture
        self.elements = []

    def box(self, name, low, high, material, rotate=None, omit=(), share=None):
        """rotate is (axis, degrees, origin). Boxes with the same share key, size and look reuse one painted face."""
        low, high = np.array(low, dtype=float), np.array(high, dtype=float)

        if (high <= low).any():
            raise ValueError(f"{name}: empty box {low} {high}")

        self.elements.append(Element(name, low, high, material, rotate, {}, tuple(omit), share))
        return self

    def drum(self, name, center, radius, start, end, material, axis="z", sides=16, omit=(), joined=()):
        """A round solid along an axis, made of crossed boxes. sides is 8 or 16.

        The end faces of the boxes are staggered, so that they don't flicker. joined names the ends that touch another
        part. There the sides reach the end and only the end faces are staggered, otherwise the seam has holes.
        """
        count = sides // 2
        half = radius * math.tan(math.pi / sides)
        index = "xyz".index(axis)
        across = [i for i in range(3) if i != index]
        angles = [0.0, 45.0] if sides == 8 else [0.0, 22.5, 45.0, -22.5]
        order = 0

        for angle in angles:
            for swap in (False, True):
                low, high = np.zeros(3), np.zeros(3)
                first, second = (half, radius) if not swap else (radius, half)
                inset = 0.012 * order
                low[index], high[index] = start + inset, end - inset
                low[across[0]], high[across[0]] = center[across[0]] - first, center[across[0]] + first
                low[across[1]], high[across[1]] = center[across[1]] - second, center[across[1]] + second
                rotation = (axis, angle, tuple(center)) if angle else None
                hidden = [face for face, (i, _) in SIDES.items() if i == across[1 if swap else 0]]
                caps = [face for face in joined if face not in omit]
                stagger = np.zeros((2, 3))
                stagger[:, index] = inset

                if caps and order > 0:
                    others = [face for face in SIDES if face not in caps]
                    self.box(f"{name}_{order}_cap", low, high, material, rotation, others)
                    self.elements[-1].stagger = stagger.copy()

                if order > 0:
                    hidden += caps

                for face in joined:
                    if SIDES[face][1]:
                        high[index] = end
                        stagger[1, index] = 0.0
                    else:
                        low[index] = start
                        stagger[0, index] = 0.0

                self.box(f"{name}_{order}", low, high, material, rotation, (*omit, *hidden))
                self.elements[-1].stagger = stagger
                self.elements[-1].hollow = bool(caps) and order > 0
                self.elements[-1].overlap = across[1 if swap else 0]
                order += 1

        assert order == count
        return self

    def ring(self, name, center, inner, outer, start, end, material, axis="z", omit=(), share=None):
        """A round pipe along an axis, made of 16 boxes around a hole. Its boxes are staggered like those of a drum."""
        half = outer * math.tan(math.pi / 16)
        index = "xyz".index(axis)
        first, second = [i for i in range(3) if i != index]
        order = 0

        for angle in (0.0, 22.5, 45.0, -22.5):
            for across, along in ((first, second), (second, first)):
                for sign in (-1, 1):
                    low, high = np.zeros(3), np.zeros(3)
                    inset = 0.012 * (order // 2)
                    low[index], high[index] = start + inset, end - inset
                    low[along], high[along] = center[along] - half, center[along] + half
                    near, far = sorted((center[across] + sign * inner, center[across] + sign * outer))
                    low[across], high[across] = near, far
                    rotation = (axis, angle, tuple(center)) if angle else None
                    hidden = [face for face, (i, _) in SIDES.items() if i == along]
                    self.box(f"{name}_{order}", low, high, material, rotation, (*omit, *hidden), share)
                    order += 1

        return self

    def extend(self, *others, offset=(0, 0, 0), scale=1.0):
        """Adds the boxes of other models. Save those first, so that their painted faces are reused."""
        for other in others:
            assert other.texture is self.texture
            self.elements.extend(element.moved(offset, scale) for element in other.elements)

        return self

    def covered(self, element, face):
        if element.rotation is not None:
            return False

        axis, side = SIDES[face]
        plane = element.high[axis] if side else element.low[axis]
        across = [i for i in range(3) if i != axis]

        for other in self.elements:
            if other is element or other.hollow or other.rotation is not None or getattr(other.material, "transparent", False):
                continue

            if side:
                outside = other.low[axis] <= plane + EPSILON and other.high[axis] > plane + EPSILON
            else:
                outside = other.high[axis] >= plane - EPSILON and other.low[axis] < plane - EPSILON

            if outside and all(
                other.low[i] <= element.low[i] + EPSILON and other.high[i] >= element.high[i] - EPSILON for i in across
            ):
                return True

        return False

    def fighting(self):
        """Names of box pairs with overlapping faces in the same plane, which flicker in the game."""
        result = []

        for index, first in enumerate(self.elements):
            for second in self.elements[index + 1:]:
                if first.rotation != second.rotation:
                    continue

                for face, (axis, side) in SIDES.items():
                    if face in first.omit or face in second.omit:
                        continue

                    a = first.high[axis] if side else first.low[axis]
                    b = second.high[axis] if side else second.low[axis]
                    across = [i for i in range(3) if i != axis]

                    if abs(a - b) < EPSILON and all(
                        min(first.high[i], second.high[i]) - max(first.low[i], second.low[i]) > EPSILON for i in across
                    ):
                        if not (self.covered(first, face) or self.covered(second, face)):
                            result.append(f"{first.name}/{second.name} {face}")

        return result

    def surface(self, element, face):
        density = self.texture.density
        size = element.high - element.low
        extent = {"north": (0, 1), "south": (0, 1), "west": (2, 1), "east": (2, 1), "up": (0, 2), "down": (0, 2)}[face]
        width = max(1, int(round(size[extent[0]] / element.scale * density)))
        height = max(1, int(round(size[extent[1]] / element.scale * density)))
        row, column = np.mgrid[0:height, 0:width]
        corners = np.array([element.low + size * np.array(corner) for corner in FACE_CORNERS[face]], dtype=float)
        u = ((column + 0.5) / width)[..., None]
        v = ((row + 0.5) / height)[..., None]
        position = corners[0] + (corners[1] - corners[0]) * u + (corners[3] - corners[0]) * v

        if element.rotation is not None:
            axis, angle, origin = element.rotation
            origin = np.array(origin, dtype=float)
            position = (position - origin) @ rotation_matrix(axis, angle).T + origin

        seed = zlib.crc32(f"{self.texture.path}/{element.share or element.name}/{face}".encode())
        return Surface(face, width, height, column, row, position, element.low, element.high, seed, density)

    def visible_faces(self):
        for element in self.elements:
            for face in FACE_CORNERS:
                if face in element.omit or self.covered(element, face):
                    continue

                surface = self.surface(element, face)
                key = (*element.key(), face)

                if element.share is not None:
                    kind = face if face in ("up", "down") else "side"
                    key = (element.share, kind, surface.width, surface.height)

                yield element, face, surface, key

    def to_json(self, display=None):
        elements = []
        scale = 16.0 / self.texture.size
        painted = {}
        sprites = {}

        for element, face, surface, key in self.visible_faces():
            if isinstance(element.material, Sprite):
                sprites[element.material.variable] = element.material.location
                painted.setdefault(id(element), {})[face] = {
                    "uv": [round(float(value), 4) for value in element.material.coordinates(element, face)],
                    "texture": "#" + element.material.variable,
                }
                continue

            x, y, width, height = self.texture.paint(surface, element.material, key)
            painted.setdefault(id(element), {})[face] = {
                "uv": [x * scale, y * scale, (x + width) * scale, (y + height) * scale],
                "texture": "#0",
            }

            if getattr(element.material, "tint", None) is not None:
                painted[id(element)][face]["tintindex"] = element.material.tint

        for element in self.elements:
            faces = painted.get(id(element), {})
            margin = np.zeros(3)

            if element.overlap is not None:
                margin[element.overlap] = ROUND_OVERLAP

            entry = {
                "name": element.name,
                "from": [round(float(value), 4) for value in element.low - margin],
                "to": [round(float(value), 4) for value in element.high + margin],
            }

            if element.rotation is not None:
                axis, angle, origin = element.rotation
                entry["rotation"] = {"angle": angle, "axis": axis, "origin": [round(float(value), 4) for value in origin]}

            if isinstance(element.material, Sprite) and element.material.glow:
                entry["forge_data"] = {"block_light": element.material.glow, "sky_light": element.material.glow}

            entry["faces"] = faces

            if faces:
                elements.append(entry)

        location = "eln2:" + self.texture.path
        return {
            "credit": "Made with modelstudio",
            "texture_size": [self.texture.size, self.texture.size],
            "textures": {"0": location, "particle": location, **sprites},
            "elements": elements,
            "display": display or DISPLAY,
        }

    def save(self, path, display=None, transform=None):
        """transform is the root transform of Forge, which can enlarge a model past the range that boxes may span."""
        for problem in self.fighting():
            print(f"  z-fighting in {path}: {problem}")

        for element in self.elements:
            if (element.low < -16).any() or (element.high > 32).any():
                print(f"  out of bounds in {path}: {element.name}")

        target = ASSETS / "eln2/models/block" / (path + ".json")
        target.parent.mkdir(parents=True, exist_ok=True)
        data = self.to_json(display)

        if transform is not None:
            data["transform"] = transform

        target.write_text(dump(data), encoding="utf-8", newline="\n")
        return f"{path}.json {len(data['elements'])} boxes, {sum(len(e['faces']) for e in data['elements'])} faces"


class ShiftedModel(Model):
    """Adds shift to every coordinate, for machines that are larger than the range a model may span."""

    def __init__(self, texture, shift):
        super().__init__(texture)
        self.shift = shift

    def shifted(self, point):
        return tuple(value + offset for value, offset in zip(point, self.shift))

    def box(self, name, low, high, material, rotate=None, omit=(), share=None):
        if rotate is not None:
            rotate = (rotate[0], rotate[1], self.shifted(rotate[2]))

        return super().box(name, self.shifted(low), self.shifted(high), material, rotate, omit, share)


class LoweredModel(ShiftedModel):
    """Subtracts lift from every height."""

    def __init__(self, texture, lift):
        super().__init__(texture, (0, -lift, 0))


def dump(data):
    """JSON with one line per face, like Blockbench writes it."""
    lines = ["{"]
    keys = [key for key in data if key != "elements"]

    for key in keys[:3]:
        lines.append(f'\t"{key}": {json.dumps(data[key])},')

    lines.append('\t"elements": [')

    for index, element in enumerate(data["elements"]):
        lines.append("\t\t{")
        lines.append(f'\t\t\t"name": {json.dumps(element["name"])},')
        lines.append(f'\t\t\t"from": {json.dumps(element["from"])},')
        lines.append(f'\t\t\t"to": {json.dumps(element["to"])},')

        if "rotation" in element:
            lines.append(f'\t\t\t"rotation": {json.dumps(element["rotation"])},')

        if "forge_data" in element:
            lines.append(f'\t\t\t"forge_data": {json.dumps(element["forge_data"])},')

        lines.append('\t\t\t"faces": {')
        faces = [f'\t\t\t\t"{name}": {json.dumps(face)}' for name, face in element["faces"].items()]
        lines.append(",\n".join(faces))
        lines.append("\t\t\t}")
        lines.append("\t\t}" + ("," if index + 1 < len(data["elements"]) else ""))

    lines.append("\t],")

    if "transform" in data:
        lines.append(f'\t"transform": {json.dumps(data["transform"])},')

    lines.append(f'\t"display": {json.dumps(data["display"])}')
    lines.append("}")
    return "\n".join(lines) + "\n"


def write_item(path, model):
    lines = [f'    "{key}": {json.dumps(value)}' for key, value in model.items() if key != "display"]

    if "display" in model:
        views = ",\n".join(f'        "{view}": {json.dumps(value)}' for view, value in model["display"].items())
        lines.append('    "display": {\n' + views + "\n    }")

    path.write_text("{\n" + ",\n".join(lines) + "\n}\n", encoding="utf-8", newline="\n")


def item_model(name, parent):
    """Writes an item model that shows a block model and keeps the display that item_display.py gave it.

    Run item_display.py again if the size of the block model changes.
    """
    path = ASSETS / "eln2/models/item" / (name + ".json")
    model = {"parent": "eln2:block/" + parent}

    if path.exists():
        display = json.loads(path.read_text(encoding="utf-8")).get("display")

        if display is not None:
            model["display"] = display

    write_item(path, model)


def facing_blockstate(name, model, lit_model=None, faces_player=True):
    """Writes the block states of a machine whose model has its front in the south, with an optional model for lit=true.

    The facing of vanilla machines is their front. Cell blocks store the view of the player instead, which is their back.
    """
    variants = {}
    first = 180 if faces_player else 0

    for index, facing in enumerate(("north", "east", "south", "west")):
        angle = (first + 90 * index) % 360
        turn = {"y": angle} if angle else {}

        if lit_model is None:
            variants[f"facing={facing}"] = {"model": f"eln2:block/{model}", **turn}
            continue

        for lit, path in (("false", model), ("true", lit_model)):
            variants[f"facing={facing},lit={lit}"] = {"model": f"eln2:block/{path}", **turn}

    target = ASSETS / "eln2/blockstates" / (name + ".json")
    target.write_text(json.dumps({"variants": variants}, indent=4) + "\n", encoding="utf-8", newline="\n")
