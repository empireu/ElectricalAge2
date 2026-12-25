"""Synthesizes the loop of an arc weld.

The arc buzzes with twice the frequency of the current, sputters and hisses, and drops of metal pop in it.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/welding.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 4.0
LOUDNESS = 0.08
CURRENT_FREQUENCY = 50.0
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/welding"


def looped_noise(random, low, high, slope=0.0):
    """Noise from the spectrum of the whole loop, which makes its end fit its start."""
    count = int(LENGTH * RATE)
    frequencies = np.fft.rfftfreq(count, 1.0 / RATE)
    strength = np.where((frequencies > low) & (frequencies < high), np.maximum(frequencies, 1.0) ** slope, 0.0)
    spectrum = strength * np.exp(2j * np.pi * random.uniform(0.0, 1.0, len(frequencies)))
    signal = np.fft.irfft(spectrum, count)
    return signal / np.abs(signal).max()


def drops(random, count):
    """Short pops at random times, which wrap around the end of the loop."""
    length = int(LENGTH * RATE)
    signal = np.zeros(length)

    for start in random.integers(0, length, count):
        size = int(random.uniform(0.003, 0.012) * RATE)
        time = np.arange(size) / RATE
        pop = np.sin(2.0 * np.pi * random.uniform(500.0, 1800.0) * time) + 0.6 * random.normal(0.0, 1.0, size)
        signal[(start + np.arange(size)) % length] += pop * np.exp(-np.linspace(0.0, 6.0, size)) * random.uniform(0.2, 1.0)

    return signal / np.abs(signal).max()


def loop():
    random = np.random.default_rng(83)
    time = np.arange(int(LENGTH * RATE)) / RATE

    pulse = np.abs(np.sin(2.0 * np.pi * CURRENT_FREQUENCY * time))
    sputter = 0.72 + 0.28 * np.clip(2.2 * looped_noise(random, 3, 22), -1.0, 1.0)

    buzz = (pulse ** 6 - 0.3) * sputter
    sizzle = looped_noise(random, 1400, 9500, -0.35) * (0.25 + 0.75 * pulse ** 2) * sputter
    hum = np.sin(2.0 * np.pi * 2.0 * CURRENT_FREQUENCY * time) + 0.5 * np.sin(2.0 * np.pi * 4.0 * CURRENT_FREQUENCY * time)

    signal = np.tanh(0.5 * buzz + 1.3 * sizzle + 0.16 * hum + 0.5 * drops(random, 150))
    signal -= signal.mean()
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "welding.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
