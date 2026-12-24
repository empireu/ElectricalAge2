"""Synthesizes a seamless loop of a three cylinder diesel engine at 1000 revolutions per minute.

Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/diesel_engine.py [output.ogg]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
CYLINDERS = 3
CYCLE = 0.12
CYCLES = 40
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds/diesel_engine/diesel_engine.ogg"


def band_noise(random, count, low, high):
    """Noise between two frequencies that repeats seamlessly."""
    spectrum = np.fft.rfft(random.standard_normal(count))
    frequency = np.fft.rfftfreq(count, 1.0 / RATE)
    shape = 1.0 / (1.0 + (low / np.maximum(frequency, 1e-3)) ** 4) / (1.0 + (frequency / high) ** 4)
    noise = np.fft.irfft(spectrum * shape, count)
    return noise / np.abs(noise).max()


def add_wrapped(target, start, pulse):
    np.add.at(target, (start + np.arange(len(pulse))) % len(target), pulse)


def thump(frequency, decay, length):
    time = np.arange(int(length * RATE)) / RATE
    attack = 1.0 - np.exp(-time / 0.0015)
    sweep = frequency * time + 0.35 * (1.0 - np.exp(-time / 0.01))
    return attack * np.exp(-time / decay) * np.sin(2.0 * np.pi * sweep)


def main():
    output = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT
    random = np.random.default_rng(7)
    count = int(round(CYCLE * CYCLES * RATE))
    knock_noise = band_noise(random, count, 900, 3200)
    clatter_noise = band_noise(random, count, 2500, 7000)
    body, knock, clatter = np.zeros(count), np.zeros(count), np.zeros(count)
    strength = (1.0, 0.9, 0.96)
    pitch = (1.0, 1.05, 0.97)

    for cycle in range(CYCLES):
        for cylinder in range(CYLINDERS):
            time = (cycle + cylinder / CYLINDERS) * CYCLE + random.normal(0.0, 0.0006)
            start = int(time * RATE)
            power = strength[cylinder] * random.uniform(0.9, 1.08)
            add_wrapped(body, start, power * thump(58 * pitch[cylinder], 0.022, 0.12))
            add_wrapped(body, start, 0.55 * power * thump(121 * pitch[cylinder], 0.014, 0.08))
            add_wrapped(body, start, 0.3 * power * thump(263 * pitch[cylinder], 0.008, 0.05))

            length = int(0.03 * RATE)
            envelope = np.exp(-np.arange(length) / (0.0045 * RATE))
            grain = knock_noise[(start + np.arange(length)) % count]
            add_wrapped(knock, start, power * envelope * grain)

            for offset, level in ((0.013, 1.0), (0.027, 0.7)):
                tick = int((time + offset) * RATE)
                length = int(0.012 * RATE)
                envelope = np.exp(-np.arange(length) / (0.0018 * RATE))
                grain = clatter_noise[(tick + np.arange(length)) % count]
                add_wrapped(clatter, tick, level * random.uniform(0.7, 1.1) * envelope * grain)

    phase = 2.0 * np.pi * np.arange(count) / RATE / CYCLE
    breath = band_noise(random, count, 120, 900) * (0.7 + 0.3 * np.sin(phase * CYLINDERS))
    signal = body + 0.5 * knock + 0.12 * clatter + 0.12 * breath
    signal = np.tanh(1.3 * signal / np.abs(signal).max())
    signal *= 0.8 / np.abs(signal).max()

    output.parent.mkdir(parents=True, exist_ok=True)
    soundfile.write(str(output), signal, RATE, format="OGG", subtype="VORBIS")

    decoded, rate = soundfile.read(str(output))
    jump = abs(decoded[0] - decoded[-1])
    step = np.abs(np.diff(decoded)).max()
    print(f"{output.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
          f"loop jump {jump:.3f}, largest step {step:.3f}, {output.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
