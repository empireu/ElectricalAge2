"""Synthesizes the alarm of the siren: a horn that rises and falls once in 2 seconds and loops without a seam.

Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/siren.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy.signal import butter, sosfilt

RATE = 44100
SECONDS = 2.0
LOW = 420.0
HIGH = 780.0
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/siren"


def alarm():
    count = int(SECONDS * RATE)
    time = np.arange(count) / RATE
    frequency = LOW + (HIGH - LOW) * (0.5 - 0.5 * np.cos(2.0 * np.pi * time / SECONDS))

    # Whole turns in one loop, so that the end meets the start:
    turns = np.cumsum(frequency) / RATE
    turns *= round(turns[-1]) / turns[-1]
    signal = np.zeros(count)

    for harmonic in range(1, 12):
        signal += np.sin(2.0 * np.pi * harmonic * turns) / harmonic ** 1.1

    signal *= 0.92 + 0.08 * np.sin(2.0 * np.pi * 40.0 * time)

    # The horn is a filter. It runs over the loop three times and the last one is kept, which hides its start:
    horn = butter(2, (350, 3200), btype="bandpass", fs=RATE, output="sos")
    signal = sosfilt(horn, np.tile(np.tanh(1.6 * signal), 3))[-count:]
    return signal / np.abs(signal).max()


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "alarm.ogg"
    signal = alarm()
    print(f"seam {abs(signal[0] - signal[-1]):.3f}, largest step {np.abs(np.diff(signal)).max():.3f}")
    soundfile.write(str(path), 0.6 * signal, RATE, format="OGG", subtype="VORBIS")
    decoded, rate = soundfile.read(str(path))
    print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
          f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
