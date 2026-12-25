"""Synthesizes the loop of the controlled atmosphere furnace.

The hum of the heater windings under a thin stream of gas.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/controlled_atmosphere_furnace.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 6.0
LOUDNESS = 0.06
TONES = (50.0, 100.0, 150.0, 200.0)
LEVELS = (0.10, 0.16, 0.05, 0.05)
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/controlled_atmosphere_furnace"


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
    random = np.random.default_rng(73)
    time = np.arange(int(LENGTH * RATE)) / RATE

    swell = 1.0 + 0.10 * tone(time, 0.5) + 0.06 * tone(time, 0.83, 1.7)

    hum = sum(level * tone(time, frequency, 0.6 * index) for index, (frequency, level) in enumerate(zip(TONES, LEVELS)))
    stream = looped_noise(random, 1400, 5200, -0.3) * swell
    body = looped_noise(random, 40, 160, -0.4)

    signal = np.tanh(hum * swell + 0.34 * stream + 0.10 * body)
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "controlled_atmosphere_furnace.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
