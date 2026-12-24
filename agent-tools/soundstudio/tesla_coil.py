"""Synthesizes three variants of the discharge of a tesla coil.

A sharp crack is followed by a buzz of small sparks at twice the mains frequency, which gets quieter and sparser.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/tesla_coil.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy.signal import butter, sosfilt

RATE = 44100
LENGTH = 0.62
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/tesla_coil"


def filtered(signal, low, high):
    return sosfilt(butter(2, (low, high), btype="bandpass", fs=RATE, output="sos"), signal)


def add(target, start, pulse):
    end = min(len(target), start + len(pulse))
    target[start:end] += pulse[: end - start]


def spark(random, length, decay, low, high):
    count = int(length * RATE)
    time = np.arange(count) / RATE
    noise = filtered(random.standard_normal(count), low, high)
    return noise / np.abs(noise).max() * np.exp(-time / decay)


def discharge(seed, pitch):
    random = np.random.default_rng(seed)
    count = int(LENGTH * RATE)
    signal = np.zeros(count)

    add(signal, 0, 1.0 * spark(random, 0.05, 0.006, 1800, 12000))
    add(signal, int(0.002 * RATE), 0.8 * spark(random, 0.12, 0.022, 500, 5000))

    time = np.arange(count) / RATE
    thump = np.sin(2.0 * np.pi * (70 * time + 1.2 * (1.0 - np.exp(-time / 0.02)))) * np.exp(-time / 0.05)
    signal += 0.45 * thump

    moment = 0.012
    while moment < 0.42:
        fade = np.exp(-moment / 0.16)
        strength = fade * random.uniform(0.35, 1.0)
        add(signal, int(moment * RATE), 0.62 * strength * spark(random, 0.02, 0.0022, 1500 * pitch, 9000))
        moment += (1.0 / (100.0 * pitch)) * random.uniform(0.75, 1.3) * (1.0 + 1.5 * (moment / 0.42) ** 2)

    signal = np.tanh(1.6 * signal / np.abs(signal).max())
    fade_out = np.clip((LENGTH - time) / 0.08, 0.0, 1.0)
    signal = signal * fade_out
    return 0.8 * signal / np.abs(signal).max()


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)

    for index, (seed, pitch) in enumerate(((3, 1.0), (11, 1.12), (29, 0.9))):
        path = folder / f"strike{index}.ogg"
        soundfile.write(str(path), discharge(seed, pitch), RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
              f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
