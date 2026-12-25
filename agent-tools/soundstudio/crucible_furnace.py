"""Synthesizes the loop of a coke fire under the blast of a blower.

Air rushes through the fire, the fan beats slowly in it and embers crackle.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/crucible_furnace.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 6.0
LOUDNESS = 0.08
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/crucible_furnace"


def looped_noise(random, low, high, slope=0.0):
    """Noise from the spectrum of the whole loop, which makes its end fit its start."""
    count = int(LENGTH * RATE)
    frequencies = np.fft.rfftfreq(count, 1.0 / RATE)
    strength = np.where((frequencies > low) & (frequencies < high), np.maximum(frequencies, 1.0) ** slope, 0.0)
    spectrum = strength * np.exp(2j * np.pi * random.uniform(0.0, 1.0, len(frequencies)))
    signal = np.fft.irfft(spectrum, count)
    return signal / np.abs(signal).max()


def tone(time, frequency, phase=0.0):
    whole = round(frequency * LENGTH) / LENGTH
    return np.sin(2.0 * np.pi * whole * time + phase)


def embers(random, count):
    """Short clicks at random times, which wrap around the end of the loop."""
    length = int(LENGTH * RATE)
    signal = np.zeros(length)

    for start in random.integers(0, length, count):
        size = int(random.uniform(0.004, 0.018) * RATE)
        click = random.normal(0.0, 1.0, size) * np.exp(-np.linspace(0.0, 7.0, size))
        signal[(start + np.arange(size)) % length] += click * random.uniform(0.15, 1.0) ** 2

    return signal / np.abs(signal).max()


def loop():
    random = np.random.default_rng(47)
    time = np.arange(int(LENGTH * RATE)) / RATE

    breath = 1.0 + 0.16 * tone(time, 0.5) + 0.1 * tone(time, 1.17, 1.9)
    beat = 0.82 + 0.18 * tone(time, 7.0, 0.6)

    rush = looped_noise(random, 160, 2400, -0.75) * breath * beat
    roar = looped_noise(random, 40, 220, -0.4) * (0.8 + 0.2 * tone(time, 2.33, 0.3))
    hiss = looped_noise(random, 2400, 7000, -0.6) * breath
    crackle = embers(random, 46)

    signal = np.tanh(1.1 * rush + 0.7 * roar + 0.14 * hiss + 0.55 * crackle)
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "crucible_furnace.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
