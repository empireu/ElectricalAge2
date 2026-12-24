"""Synthesizes the sounds of the guns.

Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/guns.py [folder]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy.signal import butter, fftconvolve, sosfilt

RATE = 44100
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds"


def timeline(length):
    return np.arange(int(length * RATE)) / RATE


def filtered(signal, low, high, order=2):
    return sosfilt(butter(order, (low, high), btype="bandpass", fs=RATE, output="sos"), signal)


def lowpass(signal, frequency, order=2):
    return sosfilt(butter(order, frequency, btype="lowpass", fs=RATE, output="sos"), signal)


def normalized(signal, peak=1.0):
    return peak * signal / np.abs(signal).max()


def decay(time, start, constant, attack=0.0008):
    after = np.maximum(time - start, 0.0)
    return np.where(time >= start, (1.0 - np.exp(-after / attack)) * np.exp(-after / constant), 0.0)


def noise(random, time):
    return random.standard_normal(len(time))


def sweep(time, start, high, low, constant):
    """A sine that falls from a high to a low frequency."""
    after = np.maximum(time - start, 0.0)
    frequency = low + (high - low) * np.exp(-after / constant)
    return np.sin(2.0 * np.pi * np.cumsum(np.where(time >= start, frequency, 0.0)) / RATE)


def echo(signal, random, length, brightness, amount):
    """The reflections of an open landscape: noise that gets darker and quieter."""
    time = timeline(length)
    tail = noise(random, time) * np.exp(-time / (length / 5.0)) * np.clip(time / 0.03, 0.0, 1.0)
    dark = lowpass(tail, brightness)
    wet = fftconvolve(signal, normalized(dark))[:len(signal)]
    return signal + amount * normalized(wet, np.abs(signal).max())


def master(signal, drive, peak, fade):
    signal = np.tanh(drive * normalized(signal))
    count = int(fade * RATE)
    signal[-count:] *= np.linspace(1.0, 0.0, count) ** 1.5
    return normalized(signal, peak)


def seamless(signal, overlap):
    """Crossfades the end into the beginning, so that the sound can loop."""
    count = int(overlap * RATE)
    fade = np.linspace(0.0, 1.0, count)
    body = signal[:-count].copy()
    body[:count] = body[:count] * np.sqrt(fade) + signal[-count:] * np.sqrt(1.0 - fade)
    return body


def coilgun_shot(seed, pitch):
    random = np.random.default_rng(seed)
    time = timeline(0.55)
    crack_time = 0.028
    rise = np.clip(time / crack_time, 0.0, 1.0)
    after = np.maximum(time - crack_time, 0.0)

    frequency = pitch * (180.0 + 1500.0 * rise ** 2)
    phase = 2.0 * np.pi * np.cumsum(frequency) / RATE
    coils = np.tanh(3.0 * np.sin(phase)) * rise * np.where(time >= crack_time, np.exp(-after / 0.012), 1.0)

    crack = normalized(filtered(noise(random, time), 1500, 11000) * decay(time, crack_time, 0.011))
    rush = normalized(filtered(noise(random, time), 300, 2600) * decay(time, crack_time, 0.07))
    thump = sweep(time, crack_time, 150.0, 58.0, 0.018) * decay(time, crack_time, 0.07)

    ringing = sum(
        strength * np.sin(2.0 * np.pi * pitch * tone * after) * decay(time, crack_time, constant)
        for tone, strength, constant in ((742.0, 1.0, 0.13), (1893.0, 0.5, 0.08), (3310.0, 0.25, 0.05))
    )

    return master(0.35 * coils + crack + 0.5 * rush + 0.75 * thump + 0.13 * ringing, 1.5, 0.8, 0.1)


def charging(seed):
    """The buzz of a converter that fills the capacitors, a loop."""
    random = np.random.default_rng(seed)
    length = 2.0
    time = timeline(length + 0.25)
    hum = sum(np.sin(2.0 * np.pi * 100.0 * n * time) / n ** 0.8 for n in (1, 2, 3, 5, 7))
    buzz = np.tanh(4.0 * np.sin(2.0 * np.pi * 200.0 * time)) * (0.7 + 0.3 * np.sin(2.0 * np.pi * 8.0 * time))
    whine = np.sin(2.0 * np.pi * 2100.0 * time + 2.0 * np.sin(2.0 * np.pi * 6.0 * time))
    overtone = np.sin(2.0 * np.pi * 4200.0 * time + 3.0 * np.sin(2.0 * np.pi * 5.0 * time))
    crackle = filtered(noise(random, time) * (random.uniform(0, 1, len(time)) > 0.9985), 1800, 9000)

    signal = (
        0.42 * normalized(hum) + 0.3 * normalized(filtered(buzz, 180, 3600)) + 0.13 * whine + 0.05 * overtone
        + 0.22 * normalized(crackle)
    )

    return normalized(seamless(signal, 0.25), 0.55)


def railgun_sequence(seed, length):
    """Capacitors charging: the hum climbs, arcs crackle faster and faster, and everything holds its breath at the end."""
    random = np.random.default_rng(seed)
    time = timeline(length)
    progress = time / length

    frequency = 55.0 * 2.0 ** (2.6 * progress ** 1.5)
    phase = 2.0 * np.pi * np.cumsum(frequency) / RATE
    hum = sum(np.sin(n * phase + n) / n ** 0.7 for n in (1, 2, 3, 4, 6, 8))
    whine_phase = 2.0 * np.pi * np.cumsum(420.0 * 2.0 ** (3.1 * progress ** 1.3)) / RATE
    whine = np.sin(whine_phase + 0.8 * np.sin(2.0 * np.pi * 11.0 * time)) + 0.4 * np.sin(2.01 * whine_phase)

    arcs = np.zeros(len(time))
    moment = 0.05

    while moment < length - 0.12:
        share = moment / length
        burst = filtered(noise(random, time), 900 + 1500 * random.uniform(), 9000) * decay(time, moment, 0.006 + 0.02 * random.uniform())
        arcs += burst * random.uniform(0.3, 1.0) * (0.35 + 0.65 * share)
        moment += random.exponential(0.17 * (1.0 - share) + 0.022)

    swell = 0.12 + 0.88 * progress ** 2.0
    throb = 1.0 + 0.35 * np.sin(2.0 * np.pi * np.cumsum(6.0 + 26.0 * progress ** 2) / RATE)

    signal = 0.55 * normalized(hum) * swell * throb + 0.32 * normalized(whine) * swell ** 1.4 + 0.5 * normalized(arcs)
    signal *= np.where(time > length - 0.05, np.clip((length - time) / 0.05, 0.0, 1.0), 1.0)
    return normalized(np.tanh(1.3 * signal), 0.85)


def railgun_shot(seed):
    random = np.random.default_rng(seed)
    time = timeline(3.2)
    snap = normalized(filtered(noise(random, time), 2200, 15000) * decay(time, 0.0, 0.007, 0.0002))
    crack = normalized(filtered(noise(random, time), 500, 6000) * decay(time, 0.001, 0.035))
    plasma = normalized(filtered(noise(random, time), 180, 1500) * decay(time, 0.004, 0.22, 0.004))
    boom = sweep(time, 0.002, 190.0, 33.0, 0.045) * decay(time, 0.002, 0.42, 0.002)
    sub = sweep(time, 0.01, 60.0, 26.0, 0.2) * decay(time, 0.01, 0.7, 0.01)
    discharge = np.tanh(5.0 * sweep(time, 0.0, 2600.0, 70.0, 0.09)) * decay(time, 0.0, 0.16, 0.001)

    ringing = sum(
        strength * np.sin(2.0 * np.pi * tone * time + strength) * decay(time, 0.01, constant)
        for tone, strength, constant in ((311.0, 1.0, 0.5), (478.0, 0.7, 0.42), (1121.0, 0.4, 0.3), (2203.0, 0.2, 0.2))
    )

    dry = 1.1 * snap + 1.0 * crack + 0.65 * plasma + 1.35 * boom + 0.8 * sub + 0.3 * discharge + 0.1 * ringing
    return master(echo(dry, random, 2.6, 900.0, 0.4), 2.2, 0.88, 0.6)


def sonic_boom(seed):
    """The double crack of a shock wave right next to the listener, with the air rushing in behind it."""
    random = np.random.default_rng(seed)
    time = timeline(2.2)
    signal = np.zeros(len(time))

    for start, strength in ((0.0, 1.0), (0.009, 0.85)):
        signal += strength * normalized(noise(random, time) * decay(time, start, 0.0035, 0.0001))
        signal += 0.8 * strength * normalized(filtered(noise(random, time), 800, 12000) * decay(time, start, 0.014, 0.0002))

    signal += 1.1 * sweep(time, 0.0, 240.0, 38.0, 0.03) * decay(time, 0.0, 0.2, 0.001)
    wake = filtered(noise(random, time), 250, 4200) * decay(time, 0.015, 0.16, 0.02)
    signal += 0.55 * normalized(wake)
    return master(echo(signal, random, 1.8, 1300.0, 0.45), 2.6, 0.85, 0.5)


def slug_passing(seed):
    random = np.random.default_rng(seed)
    time = timeline(0.4)
    center = 0.13
    envelope = np.exp(-((time - center) / 0.045) ** 2) + 0.35 * decay(time, center, 0.07, 0.01)
    doppler = 1500.0 - 750.0 * np.tanh((time - center) / 0.03)
    whistle = np.sin(2.0 * np.pi * np.cumsum(doppler) / RATE)
    air = filtered(noise(random, time), 900, 8000)
    return master((0.8 * normalized(air) + 0.4 * whistle) * envelope, 1.4, 0.8, 0.08)


def metal_impact(seed):
    random = np.random.default_rng(seed)
    time = timeline(0.9)
    hit = normalized(filtered(noise(random, time), 1800, 14000) * decay(time, 0.0, 0.006, 0.0002))
    base = random.uniform(620.0, 760.0)

    ringing = sum(
        strength * np.sin(2.0 * np.pi * base * ratio * time + ratio) * decay(time, 0.0, constant, 0.0004)
        for ratio, strength, constant in (
            (1.0, 0.8, 0.22), (1.58, 0.7, 0.18), (2.24, 1.0, 0.16), (2.92, 0.6, 0.12), (4.1, 0.5, 0.09), (5.43, 0.4, 0.06)
        )
    )

    thud = sweep(time, 0.0, 240.0, 90.0, 0.02) * decay(time, 0.0, 0.05, 0.001)
    return master(hit + 0.6 * normalized(ringing) + 0.6 * thud, 1.5, 0.85, 0.2)


def stone_impact(seed):
    random = np.random.default_rng(seed)
    time = timeline(0.5)
    hit = normalized(filtered(noise(random, time), 700, 9000) * decay(time, 0.0, 0.012, 0.0003))
    crumble = np.zeros(len(time))

    for _ in range(14):
        start = 0.02 + random.exponential(0.07)
        crumble += random.uniform(0.2, 1.0) * filtered(noise(random, time), 900, 6000) * decay(time, start, 0.008)

    thud = sweep(time, 0.0, 180.0, 70.0, 0.02) * decay(time, 0.0, 0.045, 0.001)
    return master(hit + 0.35 * normalized(crumble) + 0.8 * thud, 1.5, 0.85, 0.12)


def heavy_impact(seed):
    """Metal and stone torn apart: a blast with a shower of debris."""
    random = np.random.default_rng(seed)
    time = timeline(1.8)
    blast = normalized(filtered(noise(random, time), 120, 5000) * decay(time, 0.0, 0.09, 0.0005))
    boom = sweep(time, 0.0, 150.0, 40.0, 0.04) * decay(time, 0.0, 0.28, 0.001)
    hiss = normalized(filtered(noise(random, time), 3500, 13000) * decay(time, 0.02, 0.3, 0.02))
    debris = np.zeros(len(time))

    for _ in range(46):
        start = 0.08 + random.exponential(0.32)
        tone = random.uniform(1200, 5200)
        debris += random.uniform(0.15, 1.0) * np.sin(2.0 * np.pi * tone * time) * decay(time, start, random.uniform(0.008, 0.05))

    signal = blast + 1.1 * boom + 0.22 * hiss + 0.3 * normalized(debris)
    return master(echo(signal, random, 1.4, 1100.0, 0.3), 1.9, 0.95, 0.4)


def main():
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else OUTPUT

    sounds = {
        "coilgun/shot0": coilgun_shot(5, 1.0),
        "coilgun/shot1": coilgun_shot(17, 1.07),
        "gun/charging": charging(3),
        "gun/passing0": slug_passing(1),
        "gun/passing1": slug_passing(2),
        "gun/metal_impact0": metal_impact(4),
        "gun/metal_impact1": metal_impact(9),
        "gun/stone_impact0": stone_impact(6),
        "gun/stone_impact1": stone_impact(7),
        "gun/heavy_impact": heavy_impact(8),
        "gun/sonic_boom": sonic_boom(11),
        "railgun/sequence": railgun_sequence(12, 2.0),
        "railgun/shot": railgun_shot(13),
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
