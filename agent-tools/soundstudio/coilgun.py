"""Synthesizes two variants of the shot of a coilgun.

The coils fire one after another, which is heard as a short rising buzz. A crack and a dull thump follow, and the
frame rings for a moment.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/coilgun.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy.signal import butter, sosfilt

RATE = 44100
LENGTH = 0.55
CRACK = 0.028
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/coilgun"


def filtered(signal, low, high):
    return sosfilt(butter(2, (low, high), btype="bandpass", fs=RATE, output="sos"), signal)


def shot(seed, pitch):
    random = np.random.default_rng(seed)
    time = np.arange(int(LENGTH * RATE)) / RATE
    after = np.maximum(time - CRACK, 0.0)
    fired = time >= CRACK

    rise = np.clip(time / CRACK, 0.0, 1.0)
    frequency = pitch * (180.0 + 1500.0 * rise ** 2)
    phase = 2.0 * np.pi * np.cumsum(frequency) / RATE
    coils = np.tanh(3.0 * np.sin(phase)) * rise * np.where(fired, np.exp(-after / 0.012), 1.0)

    noise = random.standard_normal(len(time))
    crack = filtered(noise, 1500, 11000) * fired * np.exp(-after / 0.011)
    rush = filtered(random.standard_normal(len(time)), 300, 2600) * fired * np.exp(-after / 0.07)
    thump = np.sin(2.0 * np.pi * (58.0 * after + 1.6 * (1.0 - np.exp(-after / 0.018)))) * fired * np.exp(-after / 0.07)

    ringing = sum(
        strength * np.sin(2.0 * np.pi * pitch * tone * after) * np.exp(-after / decay)
        for tone, strength, decay in ((742.0, 1.0, 0.13), (1893.0, 0.5, 0.08), (3310.0, 0.25, 0.05))
    ) * fired

    signal = (
        0.35 * coils + 1.0 * crack / np.abs(crack).max() + 0.5 * rush / np.abs(rush).max() + 0.75 * thump
        + 0.13 * ringing
    )

    signal = np.tanh(1.5 * signal / np.abs(signal).max()) * np.clip((LENGTH - time) / 0.1, 0.0, 1.0)
    return 0.8 * signal / np.abs(signal).max()


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)

    for index, (seed, pitch) in enumerate(((5, 1.0), (17, 1.07))):
        path = folder / f"shot{index}.ogg"
        soundfile.write(str(path), shot(seed, pitch), RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
              f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
