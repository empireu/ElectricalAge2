"""Synthesizes the seamless loop of an electric arc furnace.

A deep hum at the mains frequency and its harmonics carries a rough buzz and irregular crackling.
Everything is periodic over the length of the file, so that the loop has no seam.
Needs numpy and soundfile.

python agent-tools/soundstudio/arc_furnace.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 4.0
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/arc_furnace"


def periodic_noise(random, count, low, high):
    """Noise between two frequencies without a jump from the last sample to the first."""
    frequencies = np.fft.rfftfreq(count, 1.0 / RATE)
    shape = 1.0 / (1.0 + (low / np.maximum(frequencies, 1.0)) ** 4) / (1.0 + (frequencies / high) ** 4)
    phases = np.exp(2.0j * np.pi * random.uniform(size=len(frequencies)))
    noise = np.fft.irfft(shape * phases, count)
    return noise / np.std(noise)


def add_wrapped(target, start, pulse):
    indices = (start + np.arange(len(pulse))) % len(target)
    np.add.at(target, indices, pulse)


def create_loop():
    random = np.random.default_rng(17)
    count = int(LENGTH * RATE)
    time = np.arange(count) / RATE

    # The current of the arc wanders slowly:
    wander = 1.0 + 0.16 * periodic_noise(random, count, 0.5, 3.0)
    hum = np.zeros(count)

    for harmonic, strength in ((1, 0.8), (2, 1.0), (3, 0.42), (4, 0.5), (6, 0.3), (8, 0.2), (10, 0.12)):
        phase = 0.25 * periodic_noise(random, count, 0.5, 4.0)
        hum += strength * np.sin(2.0 * np.pi * 50.0 * harmonic * time + phase + harmonic)

    ignition = np.abs(np.sin(2.0 * np.pi * 50.0 * time)) ** 3
    buzz = periodic_noise(random, count, 700.0, 5200.0) * ignition * (1.0 + 0.4 * periodic_noise(random, count, 4.0, 18.0))
    rumble = periodic_noise(random, count, 40.0, 180.0)

    crackle = np.zeros(count)

    for start in random.integers(0, count, 150):
        length = int(random.uniform(0.004, 0.022) * RATE)
        pulse = random.standard_normal(length) * np.exp(-np.arange(length) / (length * 0.22))
        add_wrapped(crackle, start, pulse * random.uniform(0.2, 1.0) ** 2)

    signal = wander * (0.34 * hum + 0.30 * buzz) + 0.22 * rumble + 0.75 * crackle
    signal = np.tanh(0.7 * signal)
    return 0.8 * signal / np.abs(signal).max()


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "arc.ogg"
    soundfile.write(str(path), create_loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    step = np.abs(np.diff(decoded)).max()
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, seam {seam:.3f} of at most {step:.3f}, "
          f"{path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
