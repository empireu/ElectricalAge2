"""Renders Minecraft JSON block models to PNG without the game.

python agent-tools/modelstudio/render.py out.png model.json [model.json ...] [--yaw 225] [--pitch 30] [--scale 24]

Several models are drawn in the same space, which shows a machine whose parts are separate files.
Item models with only a layer0 texture are drawn flat.
Set MODELSTUDIO_ASSETS to an assets folder with textures of the game to see those too.
"""

import argparse
import json
import math
import os
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets"
GENERATED = Path(__file__).resolve().parents[2] / "src/generated/resources/assets"
ROOTS = [ASSETS, GENERATED, *(Path(folder) for folder in [os.environ.get("MODELSTUDIO_ASSETS")] if folder)]

FACE_CORNERS = {
    "north": ((1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)),
    "south": ((0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)),
    "west": ((0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)),
    "east": ((1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)),
    "up": ((0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)),
    "down": ((0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0)),
}

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "west": 0.6, "east": 0.6}


def resource_path(location, kind, suffix):
    namespace, _, path = location.partition(":")

    if not path:
        namespace, path = "minecraft", namespace

    for root in ROOTS:
        candidate = root / namespace / kind / (path + suffix)

        if candidate.exists():
            return candidate

    return None


def first_frame(path):
    """Animated textures have their frames below each other."""
    image = Image.open(path).convert("RGBA")
    return image.crop((0, 0, image.width, min(image.width, image.height)))


def load_texture(location, cache={}):
    if location not in cache:
        path = resource_path(location, "textures", ".png")
        cache[location] = None if path is None else np.asarray(first_frame(path), dtype=np.float64)

    return cache[location]


def resolve_texture(model, reference):
    textures = model.get("textures", {})

    while reference.startswith("#"):
        if reference[1:] not in textures:
            return None

        reference = textures[reference[1:]]

    return load_texture(reference)


def rotation_matrix(axis, degrees):
    angle = math.radians(degrees)
    c, s = math.cos(angle), math.sin(angle)

    if axis == "x":
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])

    if axis == "y":
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])

    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def element_quads(model):
    for element in model.get("elements", []):
        low = np.array(element["from"], dtype=float)
        high = np.array(element["to"], dtype=float)
        rotation = element.get("rotation")

        for name, face in element.get("faces", {}).items():
            corners = np.array([low + (high - low) * np.array(corner) for corner in FACE_CORNERS[name]])

            if rotation and rotation.get("angle"):
                origin = np.array(rotation["origin"], dtype=float)
                corners = (corners - origin) @ rotation_matrix(rotation["axis"], rotation["angle"]).T + origin

            u0, v0, u1, v1 = face.get("uv", (0, 0, 16, 16))
            uvs = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            turns = (face.get("rotation", 0) // 90) % 4
            uvs = [uvs[(index - turns) % 4] for index in range(4)]

            yield name, corners, np.array(uvs, dtype=float), resolve_texture(model, face["texture"])


def rasterize(canvas, depth, points, uvs, texture, shade):
    for triangle in ((0, 1, 2), (0, 2, 3)):
        p = points[list(triangle)]
        t = uvs[list(triangle)]
        x_low, y_low = np.floor(p[:, :2].min(axis=0)).astype(int)
        x_high, y_high = np.ceil(p[:, :2].max(axis=0)).astype(int)
        x_low, y_low = max(x_low, 0), max(y_low, 0)
        x_high, y_high = min(x_high, canvas.shape[1] - 1), min(y_high, canvas.shape[0] - 1)

        if x_high < x_low or y_high < y_low:
            continue

        area = (p[1, 0] - p[0, 0]) * (p[2, 1] - p[0, 1]) - (p[2, 0] - p[0, 0]) * (p[1, 1] - p[0, 1])

        if abs(area) < 1e-9:
            continue

        grid_y, grid_x = np.mgrid[y_low:y_high + 1, x_low:x_high + 1]
        sample_x, sample_y = grid_x + 0.5, grid_y + 0.5
        w1 = ((sample_x - p[0, 0]) * (p[2, 1] - p[0, 1]) - (p[2, 0] - p[0, 0]) * (sample_y - p[0, 1])) / area
        w2 = ((p[1, 0] - p[0, 0]) * (sample_y - p[0, 1]) - (sample_x - p[0, 0]) * (p[1, 1] - p[0, 1])) / area
        w0 = 1.0 - w1 - w2
        inside = (w0 >= -1e-6) & (w1 >= -1e-6) & (w2 >= -1e-6)

        if not inside.any():
            continue

        z = w0 * p[0, 2] + w1 * p[1, 2] + w2 * p[2, 2]
        u = w0 * t[0, 0] + w1 * t[1, 0] + w2 * t[2, 0]
        v = w0 * t[0, 1] + w1 * t[1, 1] + w2 * t[2, 1]

        if texture is None:
            colors = np.zeros(u.shape + (4,))
            colors[...] = (255, 0, 255, 255)
        else:
            height, width = texture.shape[:2]
            column = np.clip((u / 16.0 * width).astype(int), 0, width - 1)
            row = np.clip((v / 16.0 * height).astype(int), 0, height - 1)
            colors = texture[row, column]

        window = depth[y_low:y_high + 1, x_low:x_high + 1]
        visible = inside & (z > window + 1e-7) & (colors[..., 3] > 25)
        window[visible] = z[visible]
        target = canvas[y_low:y_high + 1, x_low:x_high + 1]
        target[visible, :3] = colors[visible, :3] * shade
        target[visible, 3] = 255


def render(models, yaw=225.0, pitch=30.0, scale=24, background=(58, 60, 66, 255)):
    view = rotation_matrix("x", pitch) @ rotation_matrix("y", yaw)
    quads = [quad for model in models for quad in element_quads(model)]

    if not quads:
        return None

    transformed = [(name, (corners - 8.0) @ view.T, uvs, texture, corners) for name, corners, uvs, texture in quads]
    everything = np.concatenate([entry[1] for entry in transformed])
    low, high = everything.min(axis=0), everything.max(axis=0)
    margin = 1.0
    width = int(math.ceil((high[0] - low[0] + 2 * margin) * scale))
    height = int(math.ceil((high[1] - low[1] + 2 * margin) * scale))
    canvas = np.zeros((height, width, 4))
    canvas[...] = background
    depth = np.full((height, width), -np.inf)

    for name, corners, uvs, texture, _ in transformed:
        points = np.empty((4, 3))
        points[:, 0] = (corners[:, 0] - low[0] + margin) * scale
        points[:, 1] = (high[1] + margin - corners[:, 1]) * scale
        points[:, 2] = corners[:, 2]
        rasterize(canvas, depth, points, uvs, texture, SHADE[name])

    return Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8), "RGBA")


def load_model(path):
    path = Path(path)
    model = json.loads(path.read_text(encoding="utf-8"))
    parent = model.get("parent")

    if parent and "elements" not in model:
        parent_path = resource_path(parent, "models", ".json")

        if parent_path is not None:
            base = load_model(parent_path)
            merged = dict(base)
            merged["textures"] = {**base.get("textures", {}), **model.get("textures", {})}
            return merged

    return model


def render_flat(model, scale):
    texture = resolve_texture(model, "#layer0")

    if texture is None:
        return None

    image = Image.fromarray(texture.astype(np.uint8), "RGBA")
    image = image.resize((16 * scale, 16 * scale), Image.NEAREST)
    backdrop = Image.new("RGBA", image.size, (139, 139, 139, 255))
    backdrop.alpha_composite(image)
    return backdrop


def sheet(images, columns=4, gap=8):
    images = [image for image in images if image is not None]
    cell_width = max(image.width for image in images)
    cell_height = max(image.height for image in images)
    rows = math.ceil(len(images) / columns)
    columns = min(columns, len(images))
    result = Image.new("RGBA", (columns * (cell_width + gap) + gap, rows * (cell_height + gap) + gap), (30, 30, 34, 255))

    for index, image in enumerate(images):
        x = gap + (index % columns) * (cell_width + gap) + (cell_width - image.width) // 2
        y = gap + (index // columns) * (cell_height + gap) + (cell_height - image.height) // 2
        result.alpha_composite(image, (x, y))

    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("output")
    parser.add_argument("models", nargs="+")
    parser.add_argument("--yaw", type=float, default=225.0)
    parser.add_argument("--pitch", type=float, default=30.0)
    parser.add_argument("--scale", type=int, default=24)
    parser.add_argument("--sheet", action="store_true", help="draw every model in its own cell")
    parser.add_argument("--columns", type=int, default=4)
    arguments = parser.parse_args()
    models = [load_model(path) for path in arguments.models]

    if arguments.sheet:
        images = [
            render([model], arguments.yaw, arguments.pitch, arguments.scale) or render_flat(model, arguments.scale)
            for model in models
        ]
        result = sheet(images, arguments.columns)
    else:
        result = render(models, arguments.yaw, arguments.pitch, arguments.scale)

    if result is None:
        print("nothing to draw")
        return 1

    result.save(arguments.output)
    print(f"{arguments.output} {result.width}x{result.height}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
