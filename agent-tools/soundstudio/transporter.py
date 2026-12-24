"""Synthesizes the sounds of the transporter: a shimmering rise of 3 seconds, and the release that follows it.

Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/transporter.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy.signal import butter, sosfilt

RATE = 44100
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/transporter"


def filtered(signal, low, high):
    return sosfilt(butter(2, (low, high), btype="bandpass", fs=RATE, output="sos"), signal)


def tone(frequency):
    """A sine whose frequency is given for every sample."""
    return np.sin(2.0 * np.pi * np.cumsum(frequency) / RATE)


def fade(signal, attack, release):
    time = np.arange(len(signal)) / RATE
    length = len(signal) / RATE
    return signal * np.clip(time / attack, 0.0, 1.0) * np.clip((length - time) / release, 0.0, 1.0)


def start():
    random = np.random.default_rng(5)
    time = np.arange(int(3.05 * RATE)) / RATE
    progress = time / time[-1]
    rise = progress ** 1.6
    signal = np.zeros(len(time))

    for ratio, level in ((1.0, 0.5), (1.5, 0.32), (2.0, 0.26), (3.01, 0.16), (4.02, 0.1)):
        vibrato = 1.0 + 0.006 * np.sin(2.0 * np.pi * (5.0 + ratio) * time)
        tremolo = 0.7 + 0.3 * np.sin(2.0 * np.pi * (6.0 + 9.0 * progress) * time + ratio * 2.1)
        signal += level * tremolo * tone(180.0 * 2.0 ** (1.35 * rise) * ratio * vibrato)

    sparkle = np.zeros(len(time))

    for _ in range(46):
        moment = 3.0 * random.uniform(0.05, 0.97) ** 0.7
        begin = int(moment * RATE)
        count = min(int(0.22 * RATE), len(time) - begin)
        local = np.arange(count) / RATE
        pitch = random.choice((1318.5, 1760.0, 1975.5, 2637.0, 3520.0))
        sparkle[begin:begin + count] += np.sin(2.0 * np.pi * pitch * local) * np.exp(-local / 0.05)

    air = filtered(random.standard_normal(len(time)), 900, 5200)
    air /= np.abs(air).max()
    signal = signal * (0.25 + 0.75 * progress) + 0.12 * sparkle * (0.4 + 0.6 * progress) + 0.22 * air * progress ** 2
    return fade(signal, 0.12, 0.06)


def release():
    random = np.random.default_rng(9)
    time = np.arange(int(1.5 * RATE)) / RATE
    air = filtered(random.standard_normal(len(time)), 500, 6500)
    air /= np.abs(air).max()
    signal = 0.7 * air * np.exp(-time / 0.16)
    signal += 0.6 * tone(80.0 + 380.0 * np.exp(-time / 0.09)) * np.exp(-time / 0.2)

    for frequency, level, decay in ((659.3, 0.28, 0.5), (987.8, 0.2, 0.42), (1318.5, 0.16, 0.34), (2637.0, 0.07, 0.2)):
        signal += level * np.sin(2.0 * np.pi * frequency * time) * np.exp(-time / decay) * (1.0 - np.exp(-time / 0.01))

    return fade(signal, 0.002, 0.3)


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    folder.mkdir(parents=True, exist_ok=True)

    for name, signal in (("start", start()), ("release", release())):
        path = folder / f"{name}.ogg"
        signal = np.tanh(1.2 * signal / np.abs(signal).max())
        soundfile.write(str(path), 0.7 * signal / np.abs(signal).max(), RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
              f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
