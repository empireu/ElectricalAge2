"""Synthesizes the loop of a stirred liquid that bubbles.

Bubbles are short tones that rise in pitch, the stirrer adds a slow swash.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/stirred_reactor.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 5.0
LOUDNESS = 0.07
TURNS = 10
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/stirred_reactor"


def looped_noise(random, low, high, slope=0.0):
    """Noise from the spectrum of the whole loop, which makes its end fit its start."""
    count = int(LENGTH * RATE)
    frequencies = np.fft.rfftfreq(count, 1.0 / RATE)
    strength = np.where((frequencies > low) & (frequencies < high), np.maximum(frequencies, 1.0) ** slope, 0.0)
    signal = np.fft.irfft(strength * np.exp(2j * np.pi * random.uniform(0.0, 1.0, len(frequencies))), count)
    return signal / np.abs(signal).max()


def bubbles(random, count):
    """Bubbles at random times, which wrap around the end of the loop."""
    length = int(LENGTH * RATE)
    signal = np.zeros(length)

    for start in random.integers(0, length, count):
        size = int(random.uniform(0.03, 0.11) * RATE)
        time = np.arange(size) / RATE
        pitch = random.uniform(170.0, 620.0)
        phase = 2.0 * np.pi * (pitch * time + pitch * random.uniform(1.5, 4.0) * time ** 2)
        envelope = np.minimum(1.0, np.arange(size) / (0.004 * RATE)) * np.exp(-np.linspace(0.0, 5.5, size))
        signal[(start + np.arange(size)) % length] += np.sin(phase) * envelope * random.uniform(0.15, 1.0)

    return signal / np.abs(signal).max()


def loop():
    random = np.random.default_rng(47)
    time = np.arange(int(LENGTH * RATE)) / RATE
    swash = 0.5 + 0.5 * np.sin(2.0 * np.pi * TURNS / LENGTH * time)
    water = looped_noise(random, 180, 1500, -0.7) * (0.3 + 0.7 * swash ** 2)
    signal = np.tanh(1.2 * bubbles(random, 95) + 0.42 * water + 0.12 * looped_noise(random, 40, 120))
    signal -= signal.mean()
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "stirred_reactor.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
          f"seam {abs(decoded[0] - decoded[-1]):.3f}, loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, "
          f"{path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
