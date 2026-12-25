"""Synthesizes the loop of a cracking furnace.

A low roar under a slow surge, gas rushes through the hot tubes.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/steam_cracker.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 6.0
LOUDNESS = 0.07
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/steam_cracker"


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


def loop():
    random = np.random.default_rng(61)
    time = np.arange(int(LENGTH * RATE)) / RATE

    surge = 1.0 + 0.14 * tone(time, 0.33) + 0.08 * tone(time, 0.83, 2.1)

    roar = looped_noise(random, 35, 260, -0.55) * surge
    gas = looped_noise(random, 420, 1900, -0.5) * (0.85 + 0.15 * tone(time, 1.5, 0.7))
    tubes = 0.07 * tone(time, 58.0) + 0.04 * tone(time, 116.0, 0.9) + 0.02 * tone(time, 174.0, 0.2)

    signal = np.tanh(1.3 * roar + 0.4 * gas + tubes * surge)
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "steam_cracker.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
