"""Synthesizes a seamless loop of a small Stirling engine at 300 revolutions per minute.

Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/stirling_engine.py [output.ogg]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

from diesel_engine import RATE, add_wrapped, band_noise, thump

TURN = 0.2
TURNS = 24
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/stirling_engine/stirling_engine.ogg"


def main():
    output = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    random = np.random.default_rng(11)
    count = int(round(TURN * TURNS * RATE))
    time = np.arange(count) / RATE
    phase = 2.0 * np.pi * time / TURN

    air = band_noise(random, count, 180, 1100)
    rush = np.maximum(0.0, np.sin(phase)) ** 3 + 0.55 * np.maximum(0.0, -np.sin(phase)) ** 3
    tick_noise = band_noise(random, count, 1800, 5200)
    body, ticks = np.zeros(count), np.zeros(count)

    for turn in range(TURNS):
        for offset, strength, pitch in ((0.0, 1.0, 1.0), (0.5, 0.6, 1.18)):
            start = int((turn + offset + random.normal(0.0, 0.004)) * TURN * RATE)
            power = strength * random.uniform(0.92, 1.06)

            add_wrapped(body, start, power * thump(74 * pitch, 0.03, 0.16))
            add_wrapped(body, start, 0.35 * power * thump(172 * pitch, 0.016, 0.09))

            length = int(0.02 * RATE)
            envelope = np.exp(-np.arange(length) / (0.0022 * RATE))
            tick = start + int(0.012 * RATE)
            grain = tick_noise[(tick + np.arange(length)) % count]
            add_wrapped(ticks, tick, power * envelope * grain)

    signal = body + 0.4 * air * rush + 0.16 * ticks
    signal = np.tanh(1.1 * signal / np.abs(signal).max())
    signal *= 0.7 / np.abs(signal).max()

    output.parent.mkdir(parents=True, exist_ok=True)
    soundfile.write(str(output), signal, RATE, format="OGG", subtype="VORBIS")

    decoded, rate = soundfile.read(str(output))
    jump = abs(decoded[0] - decoded[-1])
    step = np.abs(np.diff(decoded)).max()
    print(f"{output.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
          f"loop jump {jump:.3f}, largest step {step:.3f}, {output.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
