"""Synthesizes the loops of a pressure boiler, one of the boiling water and one of the open safety valve.

The boiler rumbles under many small bubbles that knock on the shell. The valve is a sharp, fluttering jet of steam.
Every part repeats a whole number of times, so that the loops have no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/pressure_boiler.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 6.0
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/pressure_boiler"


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


def bubbles(random, count):
    """Short falling knocks at random times. A knock that reaches the end continues at the start."""
    signal = np.zeros(int(LENGTH * RATE))

    for _ in range(count):
        duration = random.uniform(0.03, 0.09)
        time = np.arange(int(duration * RATE)) / RATE
        start = random.integers(len(signal))
        frequency = random.uniform(120.0, 420.0) * (1.0 + 0.6 * time / duration)
        knock = np.sin(2.0 * np.pi * np.cumsum(frequency) / RATE) * np.exp(-5.0 * time / duration)
        knock *= np.minimum(1.0, time / 0.003) * random.uniform(0.2, 1.0)
        np.add.at(signal, (start + np.arange(len(time))) % len(signal), knock)

    return signal / np.abs(signal).max()


def scaled(signal, loudness):
    return signal * loudness / np.sqrt(np.mean(signal ** 2))


def boiling():
    random = np.random.default_rng(83)
    time = np.arange(int(LENGTH * RATE)) / RATE
    surge = 1.0 + 0.12 * tone(time, 0.5) + 0.08 * tone(time, 1.17, 1.3)
    rumble = looped_noise(random, 30, 210, -0.6) * surge
    simmer = looped_noise(random, 300, 1400, -0.7) * (0.8 + 0.2 * tone(time, 2.0, 0.4))
    return scaled(np.tanh(1.2 * rumble + 0.3 * simmer + 0.55 * bubbles(random, 260)), 0.07)


def safety_valve():
    random = np.random.default_rng(84)
    time = np.arange(int(LENGTH * RATE)) / RATE
    flutter = 1.0 + 0.1 * tone(time, 23.0) + 0.06 * tone(time, 37.0, 0.8) + 0.08 * tone(time, 0.67, 2.0)
    jet = looped_noise(random, 900, 9500, -0.25)
    throat = looped_noise(random, 180, 900, -0.4)
    whistle = 0.03 * tone(time, 2350.0) + 0.02 * tone(time, 3130.0, 1.1)
    return scaled(np.tanh((1.3 * jet + 0.5 * throat + whistle) * flutter), 0.09)


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)

    for name, signal in (("pressure_boiler", boiling()), ("safety_valve", safety_valve())):
        path = folder / f"{name}.ogg"
        soundfile.write(str(path), signal, RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        seam = abs(decoded[0] - decoded[-1])
        print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
              f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
