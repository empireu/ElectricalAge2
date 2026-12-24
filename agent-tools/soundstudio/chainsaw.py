"""Synthesizes two variants of an electric chainsaw that cuts through a log.

The motor whines and slows down under load, while the teeth rasp through the wood.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/chainsaw.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy.signal import butter, sosfilt

RATE = 44100
LENGTH = 0.95
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/chainsaw"


def filtered(signal, low, high):
    return sosfilt(butter(2, (low, high), btype="bandpass", fs=RATE, output="sos"), signal)


def cut(seed, pitch):
    random = np.random.default_rng(seed)
    time = np.arange(int(LENGTH * RATE)) / RATE

    spin = np.clip(time / 0.06, 0.0, 1.0) * np.clip((LENGTH - time) / 0.25, 0.0, 1.0)
    load = np.exp(-((time - 0.42) / 0.22) ** 2)
    wobble = 0.012 * np.sin(2.0 * np.pi * 11.0 * time + random.uniform(0.0, 6.0))
    speed = pitch * (0.45 + 0.55 * spin) * (1.0 - 0.17 * load + wobble)
    phase = 2.0 * np.pi * np.cumsum(speed) / RATE

    motor = sum(
        strength * np.sin(phase * tone + shift)
        for tone, strength, shift in ((210.0, 0.8, 0.0), (420.0, 0.6, 0.7), (1260.0, 0.35, 1.9), (2520.0, 0.16, 0.3))
    )

    teeth = 0.35 + 0.65 * np.clip(np.sin(phase * 95.0), 0.0, 1.0) ** 2
    rasp = filtered(random.standard_normal(len(time)), 500, 5200)
    rasp = rasp / np.abs(rasp).max() * teeth * (0.25 + 0.75 * load)
    hiss = filtered(random.standard_normal(len(time)), 4000, 12000)
    hiss = hiss / np.abs(hiss).max() * teeth * load

    signal = np.tanh(1.4 * (0.32 * motor + 1.1 * rasp + 0.35 * hiss)) * spin
    return 0.75 * signal / np.abs(signal).max()


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)

    for index, (seed, pitch) in enumerate(((7, 1.0), (19, 1.06))):
        path = folder / f"cut{index}.ogg"
        soundfile.write(str(path), cut(seed, pitch), RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
              f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
