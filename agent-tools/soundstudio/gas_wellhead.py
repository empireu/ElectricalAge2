"""Synthesizes the loop of a gas well under pressure.

Gas hisses through the valves and the pipe hums below it.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/gas_wellhead.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 6.0
LOUDNESS = 0.05
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/gas_wellhead"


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
    random = np.random.default_rng(29)
    time = np.arange(int(LENGTH * RATE)) / RATE

    waver = 1.0 + 0.1 * tone(time, 0.67) + 0.07 * tone(time, 2.17, 1.4)

    hiss = looped_noise(random, 1500, 9000, -0.35) * waver
    flow = looped_noise(random, 180, 900, -0.6) * (0.9 + 0.1 * tone(time, 1.33, 0.8))
    hum = 0.05 * tone(time, 96.0) + 0.03 * tone(time, 144.0, 0.4)

    signal = np.tanh(0.8 * hiss + 0.75 * flow + hum)
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "gas_wellhead.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
