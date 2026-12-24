"""Models of the nixie display, the siren, the level sensor and the signal radio.

python agent-tools/modelstudio/telemetry.py
"""

import numpy as np

import materials as m
from instruments import FRAME, HOUSING, INK, dial, knob, needle, terminal
from studio import Model, Texture, item_model

GLOW = (255, 146, 52)
SIREN_RED = (176, 32, 24)
SCREEN = (24, 18, 18)

FONT = {
    "0": ("###", "#.#", "#.#", "#.#", "###"),
    "1": (".#.", "##.", ".#.", ".#.", "###"),
    "2": ("###", "..#", "###", "#..", "###"),
    "3": ("###", "..#", ".##", "..#", "###"),
    "4": ("#.#", "#.#", "###", "..#", "..#"),
    "5": ("###", "#..", "###", "..#", "###"),
    "6": ("###", "#..", "###", "#.#", "###"),
    "7": ("###", "..#", "..#", ".#.", ".#."),
    "8": ("###", "#.#", "###", "#.#", "###"),
    "9": ("###", "#.#", "###", "..#", "###"),
    "-": ("...", "...", "###", "...", "..."),
}

DIGIT_LEFT = 2.2
DIGIT_TOP = 4.95
PIXEL_WIDTH = 0.62
PIXEL_HEIGHT = 0.78
SCREEN_HEIGHT = 3.0


def flat(color):
    return m.metal(color, grime=0.0, rough=0.0, edges=False, settle=0.0)


def screen(surface):
    """The dark glass behind the tubes, with a faint outline around each of them."""
    colors = HOUSING(surface)

    if surface.face != "up":
        return colors

    x, z = surface.position[..., 0], surface.position[..., 2]
    inside = (x > 1.9) & (x < 14.1) & (z > 4.5) & (z < 9.4)
    colors[inside] = SCREEN
    tube = np.abs((x - 2.0) % 3.0 - 1.5)
    colors[inside & (tube > 1.32)] = (52, 40, 36)
    return colors


def nixie_symbol(texture, name, rows):
    model = Model(texture)

    for row, line in enumerate(rows):
        column = 0

        while column < 3:
            if line[column] != "#":
                column += 1
                continue

            start = column

            while column < 3 and line[column] == "#":
                column += 1

            z = DIGIT_TOP + row * PIXEL_HEIGHT
            model.box(f"{name}_{row}_{start}", (DIGIT_LEFT + start * PIXEL_WIDTH, SCREEN_HEIGHT, z),
                      (DIGIT_LEFT + column * PIXEL_WIDTH, SCREEN_HEIGHT + 0.2, z + PIXEL_HEIGHT), flat(GLOW),
                      omit=("down",), share="glow")

    return model


def nixie_display(texture):
    body = Model(texture)
    body.box("nixie_base", (0.6, 0, 4), (15.4, 1, 12), FRAME)
    body.box("nixie_housing", (1, 1, 4.2), (15, SCREEN_HEIGHT, 11.8), screen)
    body.box("nixie_bezel_far", (1, SCREEN_HEIGHT, 4.2), (15, 3.5, 4.8), FRAME)
    body.box("nixie_bezel_near", (1, SCREEN_HEIGHT, 9.2), (15, 3.5, 11.8), HOUSING)
    body.box("nixie_bezel_left", (1, SCREEN_HEIGHT, 4.8), (2, 3.5, 9.2), FRAME, share="nixie_side")
    body.box("nixie_bezel_right", (14, SCREEN_HEIGHT, 4.8), (15, 3.5, 9.2), FRAME, share="nixie_side")
    terminal(body, (15, 1, 7.5), m.BLUE)

    parts = {
        "body": body,
        "knob_low": knob(texture, "nixie_knob_low", (2.2, 3.5, 10), m.BLUE),
        "knob_high": knob(texture, "nixie_knob_high", (12.3, 3.5, 10), m.RED),
    }

    for character, rows in FONT.items():
        name = "minus" if character == "-" else f"digit_{character}"
        parts[name] = nixie_symbol(texture, f"nixie_{name}", rows)

    point = Model(texture)
    point.box("nixie_point", (4.35, SCREEN_HEIGHT, 8.3), (4.9, SCREEN_HEIGHT + 0.2, 8.85), flat(GLOW), omit=("down",))
    parts["point"] = point
    return parts


def beam_light(surface):
    """Red light that fades with the distance from the lamp and towards the edges of the beam."""
    x, y, z = (surface.position[..., axis] for axis in range(3))
    distance = np.clip((np.abs(z - 8.0) - 0.9) / 23.0, 0.0, 1.0)
    across = np.maximum(np.abs(x - 8.0) / 0.9, np.abs(y - 4.25) / 0.8)
    strength = (1.0 - distance) ** 1.8 * (1.0 - 0.35 * np.clip(across, 0.0, 1.0))

    if surface.face in ("north", "south"):
        strength = strength * 0.0

    return np.array((150, 34, 18), dtype=float)[None, None, :] * strength[..., None]


def siren(texture, beam_texture):
    center = (8, 0, 8)
    red = m.painted(SIREN_RED, grime=0.12, chips=0.03)
    body = Model(texture)
    body.box("siren_base", (4, 0, 4), (12, 1, 12), FRAME)
    body.drum("siren_foot", center, 3.2, 1, 2.2, m.radial(center, "y", [(2.6, 0.9), (3.2, 1.05)], m.DARK_IRON), axis="y")

    for index, (x, z) in enumerate(((5.4, 5.4), (10, 5.4), (5.4, 10), (10, 10))):
        body.box(f"siren_post_{index}", (x, 2.2, z), (x + 0.6, 6.4, z + 0.6), FRAME, share="siren_post")

    cap = m.radial(center, "y", [(1.0, 1.15), (2.4, 1.0), (3.4, 0.85)], SIREN_RED, rim=red)
    body.drum("siren_cap", center, 3.4, 6.4, 7.4, cap, axis="y")
    body.drum("siren_top", center, 2.2, 7.4, 8.1, cap, axis="y")
    terminal(body, (11.5, 1, 7.5), m.BLUE)

    reflector = Model(texture)
    reflector.box("siren_plate", (6, 2.4, 7.75), (10, 6.2, 8.25), m.brushed(m.PALE, axis="y"))
    reflector.box("siren_socket", (7.1, 2.2, 7.1), (8.9, 2.8, 8.9), m.metal(m.BRASS))

    lamp = Model(texture)
    lamp.box("siren_lamp_near", (6.9, 3.1, 8.25), (9.1, 5.5, 9), flat((255, 92, 56)), share="siren_lamp")
    lamp.box("siren_lamp_far", (6.9, 3.1, 7), (9.1, 5.5, 7.75), flat((255, 92, 56)), share="siren_lamp")

    beam = Model(beam_texture)
    beam.box("beam_near", (7.1, 3.45, 9), (8.9, 5.05, 32), beam_light, omit=("north", "south"))
    beam.box("beam_far", (7.1, 3.45, -16), (8.9, 5.05, 7), beam_light, omit=("north", "south"))
    return {"body": body, "reflector": reflector, "lamp": lamp, "beam": beam}


def level_sensor(texture):
    top = 3.5
    center = (8, 8.6)
    body = Model(texture)
    body.box("level_base", (3.5, 0, 5), (12.75, 1, 13.5), FRAME)
    body.box("level_housing", (4.5, 1, 6), (11.5, top, 13), dial(HOUSING, center, 2.3, m.BLUE))

    body.box("level_probe", (7.4, 1.2, 1), (8.6, 2.4, 6), m.brushed(m.BRASS, axis="z"))
    body.box("level_float", (6.6, 0.5, 2.2), (9.4, 3.1, 4.2), m.painted(m.ORANGE, grime=0.1, chips=0.02))
    terminal(body, (11.75, 1, 7.5), m.GREEN)

    return {
        "body": body,
        "needle": needle(texture, "level_needle", center, top, 1.7, m.BLUE),
        "knob_low": knob(texture, "level_knob_low", (5.1, top, 11.2), m.BLUE),
        "knob_high": knob(texture, "level_knob_high", (9.4, top, 11.2), m.RED),
    }


def radio(texture, name, color, accent):
    top = 3.5
    center = (8.9, 7.4)
    body = Model(texture)
    body.box(f"{name}_base", (3.25, 0, 4), (12.75, 1, 12), FRAME)
    body.box(f"{name}_housing", (4.5, 1, 4.5), (11.5, top, 11.5), dial(HOUSING, center, 2.3, accent))
    body.box(f"{name}_label", (7.4, top, 10), (10.9, top + 0.15, 11), m.metal(m.PALE, grime=0.05))
    terminal(body, (11.75, 1, 7.5), color)
    return body, center, top


def radio_transmitter(texture):
    body, center, top = radio(texture, "transmitter", m.BLUE, m.RED)
    steel = m.brushed(m.STEEL, axis="y")
    body.box("transmitter_socket", (4.9, top, 4.8), (6.5, top + 1, 6.4), FRAME)
    body.box("transmitter_mast", (5.45, top + 1, 5.35), (5.95, 14.4, 5.85), steel)

    for index, (height, reach) in enumerate(((7.6, 1.7), (9.8, 1.3), (12, 0.9))):
        body.box(f"transmitter_bar_{index}", (5.7 - reach, height, 5.45), (5.7 + reach, height + 0.35, 5.75), m.metal(m.STEEL))

    body.box("transmitter_tip", (5.3, 14.4, 5.2), (6.1, 15.2, 6), m.metal(m.RED, edges=False, settle=0.0))

    return {
        "body": body,
        "needle": needle(texture, "transmitter_needle", center, top, 1.7, m.RED),
        "knob": knob(texture, "transmitter_knob", (5.1, top, 9.6), INK),
    }


def radio_receiver(texture):
    body, center, top = radio(texture, "receiver", m.GREEN, m.GREEN)
    coil = m.fins(m.COPPER, 1, horizontal=False)
    body.box("receiver_socket", (7.2, top, 4.7), (8.8, top + 0.8, 5.9), FRAME)
    body.box("receiver_stem", (7.7, top + 0.8, 5), (8.3, 5.2, 5.6), m.metal(m.STEEL))
    body.box("receiver_loop_bottom", (4.6, 5.2, 4.8), (11.4, 6, 5.8), coil, share="receiver_loop_flat")
    body.box("receiver_loop_top", (4.6, 11.4, 4.8), (11.4, 12.2, 5.8), coil, share="receiver_loop_flat")
    body.box("receiver_loop_left", (4.6, 6, 4.8), (5.4, 11.4, 5.8), coil, share="receiver_loop_side")
    body.box("receiver_loop_right", (10.6, 6, 4.8), (11.4, 11.4, 5.8), coil, share="receiver_loop_side")

    return {
        "body": body,
        "needle": needle(texture, "receiver_needle", center, top, 1.7, m.GREEN),
        "knob": knob(texture, "receiver_knob", (5.1, top, 9.6), INK),
    }


def inventory(name, texture, parts):
    model = Model(texture)

    if name == "nixie_display":
        model.extend(parts["body"], parts["knob_low"], parts["knob_high"])

        for index, digit in enumerate("2025"):
            model.extend(parts[f"digit_{digit}"], offset=(3 * index, 0, 0))

        return model

    return model.extend(*(part for part in parts.values() if part.texture is texture))


def main():
    texture = Texture("block/instrument/telemetry", size=256, density=4)
    beam_texture = Texture("block/instrument/siren_beam", size=64, density=1)

    devices = {
        "nixie_display": nixie_display(texture),
        "siren": siren(texture, beam_texture),
        "level_sensor": level_sensor(texture),
        "radio_transmitter": radio_transmitter(texture),
        "radio_receiver": radio_receiver(texture),
    }

    for name, parts in devices.items():
        for part, model in parts.items():
            print(model.save(f"instrument/{name}/{part}"))

        print(inventory(name, texture, parts).save(f"instrument/{name}/inventory"))
        item_model(name, f"instrument/{name}/inventory")

    print(texture.save())
    print(beam_texture.save())


if __name__ == "__main__":
    main()
