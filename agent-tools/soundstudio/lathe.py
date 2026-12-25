"""Synthesizes the loop of a lathe that cuts steel.

A geared headstock hums, the chuck adds a slow beat and the tool sings and hisses along the work.
Every part repeats a whole number of times, so that the loop has no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/lathe.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 3.0
LOUDNESS = 0.075
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/lathe"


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
    random = np.random.default_rng(31)
    time = np.arange(int(LENGTH * RATE)) / RATE

    turn = 0.5 + 0.5 * tone(time, 4.0)
    wobble = 1.0 + 0.12 * tone(time, 0.67, 1.3) + 0.08 * tone(time, 1.67, 0.4)

    gears = sum(
        strength * tone(time, frequency, phase)
        for frequency, strength, phase in (
            (96.0, 0.9, 0.0), (192.0, 0.55, 0.8), (288.0, 0.3, 2.1), (431.0, 0.2, 0.5), (862.0, 0.09, 1.7)
        )
    )
    mesh = looped_noise(random, 180, 900, -0.5) * (0.6 + 0.4 * tone(time, 32.0))

    hiss = looped_noise(random, 2600, 9000, -0.4) * (0.55 + 0.45 * turn) * wobble
    song = (tone(time, 2310.0) + 0.6 * tone(time, 2317.0, 0.9) + 0.35 * tone(time, 4623.0, 0.2)) * (0.35 + 0.65 * turn)
    crackle = looped_noise(random, 1200, 6000)
    crackle = np.sign(crackle) * np.clip(np.abs(crackle) - 0.45, 0.0, None) * 2.2

    signal = 0.34 * gears + 0.42 * mesh + 0.5 * hiss + 0.05 * song + 0.5 * crackle
    signal = np.tanh(1.2 * signal)
    return signal * LOUDNESS / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "lathe.ogg"
    soundfile.write(str(path), loop(), RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    seam = abs(decoded[0] - decoded[-1])
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, seam {seam:.3f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
