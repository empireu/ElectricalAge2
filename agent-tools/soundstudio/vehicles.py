"""Synthesizes the sounds of the vehicles. The engine of a car uses the sound of the diesel engine.

Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/vehicles.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

import chemistry
from chemistry import looped_noise, tone
from guns import OUTPUT, RATE, decay, filtered, lowpass, master, noise, normalized, sweep, timeline


BLADE_RATE = 13.0 + 1.0 / 3.0
FIRING_RATE = 22.5


def cranking(random, time, end, rate=9.0):
    """The starter turns the engine against its compression, which makes the whine rise and fall."""
    strokes = 0.5 + 0.5 * np.cos(2 * np.pi * rate * time)
    pitch = 210.0 + 70.0 * strokes + 40.0 * np.clip(time / 0.2, 0, 1)
    phase = 2 * np.pi * np.cumsum(pitch) / RATE
    whine = np.sin(phase) + 0.6 * np.sin(2.02 * phase) + 0.35 * np.sin(5.03 * phase)
    grind = filtered(noise(random, time), 600, 3800) * (0.3 + 0.7 * strokes ** 2)
    thump = np.sin(2 * np.pi * 55 * time) * strokes ** 4
    envelope = np.clip(time / 0.03, 0, 1) * np.clip((end - time) / 0.05, 0, 1)
    return envelope * (0.5 * normalized(whine) + 0.5 * normalized(grind) + 0.7 * thump)


def firing(random, time, start, strength=1.0):
    """The first ignitions, which come faster until the engine runs."""
    signal = np.zeros(len(time))
    moment, interval = start, 0.12

    while moment < time[-1] - 0.05:
        burst = filtered(noise(random, time), 60, 900) * decay(time, moment, 0.035, 0.002)
        signal += strength * (normalized(burst) + 0.9 * sweep(time, moment, 120.0, 62.0, 0.02) * decay(time, moment, 0.05, 0.002))
        interval = max(interval * 0.86, 0.045)
        moment += interval * random.uniform(0.9, 1.1)

    return signal


def starter(seed):
    random = np.random.default_rng(seed)
    time = timeline(1.7)
    return master(cranking(random, time, 0.85) + 0.8 * firing(random, time, 0.72), 1.4, 0.75, 0.35)


def starter_failure(seed):
    random = np.random.default_rng(seed)
    time = timeline(1.5)
    slowing = cranking(random, time, 1.25, 7.0) * np.clip(1.25 - time * 0.55, 0.2, 1.0)
    return master(slowing + 0.35 * decay(time, 1.27, 0.01) * noise(random, time), 1.2, 0.7, 0.15)


def breakdown(seed):
    random = np.random.default_rng(seed)
    time = timeline(2.6)
    bang = normalized(filtered(noise(random, time), 90, 5200) * decay(time, 0.0, 0.07, 0.0006))
    boom = sweep(time, 0.0, 140.0, 38.0, 0.05) * decay(time, 0.0, 0.3, 0.001)
    clank = np.zeros(len(time))

    for start, base in ((0.09, 310.0), (0.31, 420.0), (0.47, 265.0), (0.78, 350.0), (1.02, 240.0)):
        for ratio, strength, constant in ((1.0, 1.0, 0.16), (2.31, 0.7, 0.1), (3.87, 0.45, 0.06)):
            clank += strength * np.sin(2 * np.pi * base * ratio * time) * decay(time, start, constant, 0.0008)

    turns = np.sin(2 * np.pi * np.cumsum(np.maximum(26.0 - 13.0 * time, 0.0)) / RATE)
    engine = np.tanh(3.0 * turns) * np.clip(1.0 - time / 1.9, 0, 1)
    hiss = lowpass(filtered(noise(random, time), 1800, 9000), 7000) * decay(time, 0.2, 0.8, 0.15)
    return master(bang + boom + 0.35 * normalized(clank) + 0.3 * engine + 0.12 * normalized(hiss), 1.8, 0.9, 0.6)


def refuel(seed):
    random = np.random.default_rng(seed)
    time = timeline(1.5)
    signal = 0.3 * normalized(filtered(noise(random, time), 350, 2600)) * np.clip(time / 0.08, 0, 1) * np.clip((1.3 - time) / 0.2, 0, 1)
    moment = 0.05

    while moment < 1.25:
        pitch = 230.0 + 330.0 * moment / 1.25 + random.uniform(-40, 40)
        glug = np.sin(2 * np.pi * np.cumsum(pitch * (1 + 0.9 * np.clip((time - moment) / 0.06, 0, 1))) / RATE)
        signal += random.uniform(0.6, 1.0) * glug * decay(time, moment, 0.03, 0.006)
        moment += random.uniform(0.07, 0.13)

    cap = np.sin(2 * np.pi * 1900 * time) + 0.6 * np.sin(2 * np.pi * 3170 * time)
    signal += 0.4 * cap * decay(time, 1.36, 0.02, 0.0005)
    return master(signal, 1.2, 0.75, 0.05)


def plate(seed):
    random = np.random.default_rng(seed)
    time = timeline(0.6)
    base = random.uniform(380, 460)
    ring = sum(
        strength * np.sin(2 * np.pi * base * ratio * time) * decay(time, 0.0, constant, 0.0005)
        for ratio, strength, constant in ((1.0, 1.0, 0.12), (1.71, 0.8, 0.1), (2.63, 0.6, 0.07), (4.4, 0.4, 0.04))
    )
    hit = normalized(filtered(noise(random, time), 900, 8000) * decay(time, 0.0, 0.007, 0.0003))
    return master(0.8 * hit + 0.7 * normalized(ring), 1.4, 0.75, 0.15)


def helicopter(seed):
    """A loop with whole beats of the four blades, over a small turbine and the buzz of the tail rotor."""
    random = np.random.default_rng(seed)
    beats = round(BLADE_RATE * chemistry.LENGTH)
    position = chemistry.TIME / chemistry.LENGTH * beats
    phase = position % 1.0
    blade = np.floor(position).astype(int) % 4
    strength = np.array([1.0, 0.86, 0.95, 0.82])[blade]

    # Every blade slaps the air that the blade before it has pushed down:
    slap = np.minimum(phase / 0.06, 1.0) * np.exp(-5.5 * phase) * strength
    seconds = phase / BLADE_RATE
    thump = np.sin(2.0 * np.pi * (52.0 * seconds + 1.9 * (1.0 - np.exp(-seconds / 0.012)))) * slap
    air = looped_noise(random, 110, 1500, -0.55) * (0.18 + slap)
    turbine = 0.05 * tone(1420.0) + 0.03 * tone(2130.0, 0.4) + 0.14 * looped_noise(random, 1200, 6000, -0.4)
    tail = 0.07 * tone(86.0) + 0.05 * tone(172.0, 0.8) + 0.03 * tone(258.0, 0.2)
    signal = np.tanh(1.5 * thump + 2.1 * air + turbine + tail)
    signal -= signal.mean()
    return signal * 0.11 / np.sqrt(np.mean(signal ** 2))


def motorbike(seed):
    """A loop with whole firing strokes of one cylinder, with its open exhaust and the clatter of valves and chain."""
    random = np.random.default_rng(seed)
    strokes = round(FIRING_RATE * chemistry.LENGTH)
    position = chemistry.TIME / chemistry.LENGTH * strokes
    phase = position % 1.0
    strength = random.uniform(0.86, 1.0, strokes)[np.floor(position).astype(int) % strokes]
    seconds = phase / FIRING_RATE

    attack = np.minimum(seconds / 0.0015, 1.0) * strength
    thump = np.sin(2.0 * np.pi * (74.0 * seconds + 1.6 * (1.0 - np.exp(-seconds / 0.005)))) * np.exp(-seconds / 0.013)
    pipe = np.sin(2.0 * np.pi * 212.0 * seconds) * np.exp(-seconds / 0.009)
    bark = looped_noise(random, 260, 2800, -0.45) * np.exp(-seconds / 0.007)
    clatter = looped_noise(random, 2200, 7500, -0.3) * (0.25 + np.exp(-((phase - 0.55) / 0.06) ** 2))
    intake = looped_noise(random, 180, 900, -0.5) * (0.5 - 0.5 * np.cos(2.0 * np.pi * phase))

    signal = np.tanh(1.5 * attack * (thump + 0.45 * pipe + 1.1 * bark) + 0.10 * clatter + 0.22 * intake)
    signal -= signal.mean()
    return signal * 0.11 / np.sqrt(np.mean(signal ** 2))


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT

    sounds = {
        "vehicle/starter": starter(2),
        "vehicle/starter_failure": starter_failure(3),
        "vehicle/breakdown": breakdown(5),
        "vehicle/refuel": refuel(7),
        "vehicle/plate0": plate(8),
        "vehicle/plate1": plate(9),
        "vehicle/helicopter": helicopter(11),
        "vehicle/motorbike": motorbike(12),
    }

    for name, signal in sounds.items():
        path = folder / f"{name}.ogg"
        path.parent.mkdir(parents=True, exist_ok=True)
        soundfile.write(str(path), signal, RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        print(f"{name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
              f"loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, {path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
