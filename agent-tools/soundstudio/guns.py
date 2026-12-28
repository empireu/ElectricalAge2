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


def shaped_noise(random, time, curve):
    """Noise with a level in decibels per third of an octave, given for some frequencies. Its effective value is 1."""
    frequency = np.maximum(np.fft.rfftfreq(len(time), 1.0 / RATE), 1.0)
    level = np.interp(np.log(frequency), np.log(list(curve)), list(curve.values()))
    signal = np.fft.irfft(np.fft.rfft(noise(random, time)) * 10.0 ** (level / 20.0) / np.sqrt(frequency), len(time))
    return signal / signal.std()


def wander(random, time, speed):
    """A slow random movement around zero with an effective value of 1."""
    signal = lowpass(noise(random, time), speed)
    return signal / signal.std()


def flutter(random, time, speed, depth):
    return np.maximum(1.0 + depth * wander(random, time, speed), 0.05)


def electric_tone(random, time, frequency, width):
    """A tone that trembles around its frequency, like a discharge that sings."""
    return np.sqrt(2.0) * np.sin(2.0 * np.pi * np.cumsum(frequency + width * wander(random, time, 30.0)) / RATE)


SIZZLE = {30: -60, 400: -22, 700: -4, 1200: -2, 3000: 0, 6000: -4, 9000: -1, 13000: -3, 15500: -12, 17000: -50}
GROWL = {30: -30, 90: -8, 160: 0, 330: -2, 560: -5, 1000: -20, 3000: -60}
PLASMA = {30: -40, 200: -8, 500: -2, 1000: -1, 3000: 0, 8000: 0, 13000: -4, 16000: -12, 18000: -50}
SNAP = {30: -60, 500: -16, 1500: -9, 3000: -6, 5000: -3, 8000: 2, 11000: -1, 15000: -8, 18000: -50}
RUMBLE = {15: -40, 28: -3, 40: 0, 70: -2, 130: -5, 300: -10, 700: -18, 1500: -34, 3000: -60}


def railgun_sequence(seed, length):
    """The rails under voltage: a steady singing tone in dense sizzle, and a whistle that climbs out of hearing."""
    random = np.random.default_rng(seed)
    tail = 0.1
    time = timeline(length + tail)
    progress = np.minimum(time / length, 1.0)

    sizzle = shaped_noise(random, time, SIZZLE) * flutter(random, time, 10.0, 0.12)
    growl = shaped_noise(random, time, GROWL) * flutter(random, time, 6.0, 0.15) * (0.45 + 0.95 * progress ** 1.5)
    hum = sum(np.sin(2.0 * np.pi * 50.0 * n * time + n) / n ** 0.6 for n in (1, 2, 3, 4, 6)) * (0.35 + 0.5 * progress)

    singing = electric_tone(random, time, 1585.0 + 190.0 * progress, 24.0) * flutter(random, time, 8.0, 0.2)
    octave = electric_tone(random, time, 3190.0 + 560.0 * progress, 45.0) * flutter(random, time, 8.0, 0.25)
    whistle = electric_tone(random, time, 11500.0 + 4300.0 * progress, 170.0) * flutter(random, time, 8.0, 0.2)
    shimmer = electric_tone(random, time, 8650.0 - 1000.0 * progress, 140.0) * flutter(random, time, 8.0, 0.3)

    strands = sum(
        electric_tone(random, time, low + (high - low) * progress, 35.0)
        * np.exp(-((progress - middle) / 0.16) ** 2) * flutter(random, time, 8.0, 0.25)
        for low, high, middle in (
            (1080.0, 1060.0, 0.12), (2050.0, 3300.0, 0.38), (1500.0, 2900.0, 0.55), (6100.0, 5200.0, 0.72),
            (2300.0, 3500.0, 0.8), (11900.0, 11300.0, 0.97)
        )
    )

    ignition = shaped_noise(random, time, SNAP) * decay(time, 0.004, 0.02, 0.0005)

    signal = (
        sizzle + 1.25 * growl + 1.1 * hum + (0.95 - 0.35 * progress) * singing + (0.15 + 0.3 * progress) * octave
        + 0.36 * whistle * np.clip((0.95 - progress) / 0.15, 0.0, 1.0) + 0.16 * shimmer + 0.3 * strands
        + 1.2 * ignition
    )

    signal *= np.clip(time / 0.035, 0.0, 1.0) * (0.55 + 0.45 * progress)
    signal *= 1.0 - 0.3 * np.clip((time - length + 0.08) / 0.08, 0.0, 1.0)
    signal *= np.clip((length + tail - time) / tail, 0.0, 1.0)
    return normalized(np.tanh(0.2 * signal), 0.5)


def railgun_shot(seed):
    """A discharge instead of a bang: two bright snaps over a kick, hissing plasma, tones that sink with the voltage."""
    random = np.random.default_rng(seed)
    time = timeline(2.6)

    snaps = sum(
        strength * shaped_noise(random, time, SNAP) * decay(time, start, constant, 0.0004)
        for start, strength, constant in ((0.0, 1.0, 0.015), (0.0, 0.5, 0.045), (0.054, 0.8, 0.017))
    )

    kick = shaped_noise(random, time, GROWL) * decay(time, 0.0, 0.035, 0.001)
    boom = sweep(time, 0.0, 170.0, 46.0, 0.05) * decay(time, 0.0, 0.3, 0.002)

    burning = np.clip(time / 0.004, 0.0, 1.0)
    sinking = np.maximum(time - 0.33, 0.0)
    plasma = shaped_noise(random, time, PLASMA) * flutter(random, time, 30.0, 0.25) * burning
    plasma *= 0.75 * np.exp(-sinking / 0.04) + 0.25 * np.exp(-sinking / 0.26)
    embers = shaped_noise(random, time, {30: -40, 250: 0, 1000: -2, 2500: -8, 5000: -16, 12000: -30, 18000: -60})
    embers *= flutter(random, time, 22.0, 0.3) * burning * np.exp(-sinking / 0.27)

    glide = np.exp(-np.maximum(time - 0.24, 0.0) / 0.11)
    window = np.clip((time - 0.2) / 0.06, 0.0, 1.0) * np.exp(-np.maximum(time - 0.4, 0.0) / 0.11)
    falling = 0.8 * electric_tone(random, time, 1470.0 + 930.0 * glide, 75.0) * window
    falling += 0.6 * electric_tone(random, time, 1420.0 + 860.0 * glide, 45.0) * window
    falling += 0.45 * electric_tone(random, time, 4300.0 + 3000.0 * glide, 230.0) * window
    falling += 0.5 * electric_tone(random, time, 560.0 + 380.0 * glide, 22.0) * window

    ringing = sum(
        strength * electric_tone(random, time, tone * (1.0 - 0.012 * time), 5.0)
        for tone, strength in ((1125.0, 0.7), (1565.0, 1.0), (2035.0, 0.9), (2727.0, 0.6))
    ) * np.clip((time - 0.3) / 0.1, 0.0, 1.0) * np.exp(-np.maximum(time - 0.4, 0.0) / 0.3)

    swell = np.clip(time / 0.45, 0.0, 1.0) * np.exp(-np.maximum(time - 0.9, 0.0) / 0.45)
    rumble = shaped_noise(random, time, RUMBLE) * flutter(random, time, 9.0, 0.3) * swell

    recoil = shaped_noise(random, time, {30: -30, 110: -4, 200: 0, 600: -3, 1500: -14, 5000: -30, 18000: -60})
    recoil *= decay(time, 0.62, 0.09, 0.02)

    signal = (
        6.5 * snaps + 5.0 * kick + 8.0 * boom + 1.5 * plasma + 1.1 * embers + 1.5 * falling + 0.22 * ringing
        + 4.5 * rumble + 2.5 * recoil
    )

    return master(echo(signal, random, 1.6, 1600.0, 0.12), 2.6, 0.9, 0.7)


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


def powder_shot(seed, length, crack, body, boom, tail, darkness):
    """The blast of a powder charge: a crack, a rush of gas, a low boom and the echo of the landscape."""
    random = np.random.default_rng(seed)
    time = timeline(length)

    snap = normalized(noise(random, time) * decay(time, 0.0, 0.0022, 0.0001))
    snap += 0.8 * normalized(filtered(noise(random, time), 1400, 13000) * decay(time, 0.0, 0.01, 0.0002))
    gas = normalized(filtered(noise(random, time), 180, 3800) * decay(time, 0.0, body, 0.0008))
    rumble = normalized(filtered(noise(random, time), 45, 420) * decay(time, 0.004, 1.8 * body, 0.004))
    low = sweep(time, 0.0, 210.0, 48.0, 0.022) * decay(time, 0.0, 2.2 * body, 0.0008)

    signal = crack * snap + 1.1 * gas + boom * low + 0.7 * boom * rumble
    return master(echo(signal, random, length * 0.85, darkness, tail), 2.4, 0.8, 0.35 * length)


def suppressed_shot(seed, length, depth):
    """Gas that leaves slowly: no crack, a dull puff, and the action of the gun."""
    random = np.random.default_rng(seed)
    time = timeline(length)
    puff = normalized(filtered(noise(random, time), 140, 1700) * decay(time, 0.0, 0.032, 0.0025))
    hiss = normalized(filtered(noise(random, time), 2200, 8000) * decay(time, 0.003, 0.022, 0.003))
    thump = sweep(time, 0.0, 150.0, 62.0, 0.018) * decay(time, 0.0, 0.05, 0.002)
    signal = puff + 0.22 * hiss + depth * thump + 0.3 * clack(random, time, 0.03, 2400.0, 0.012)
    return master(signal, 1.4, 0.62, 0.12)


def clack(random, time, start, tone, constant):
    """Two pieces of steel that meet."""
    hit = normalized(filtered(noise(random, time), 900, 9000) * decay(time, start, 0.25 * constant, 0.0002))

    ringing = sum(
        strength * np.sin(2.0 * np.pi * tone * ratio * time + ratio) * decay(time, start, constant * length, 0.0003)
        for ratio, strength, length in ((1.0, 1.0, 1.0), (1.47, 0.7, 0.8), (2.31, 0.5, 0.6), (3.6, 0.3, 0.4))
    )

    body = np.sin(2.0 * np.pi * 0.13 * tone * time) * decay(time, start, 1.6 * constant, 0.0005)
    return normalized(hit + 0.5 * ringing + 0.6 * body)


def steel_hit(random, time, start, weight, brightness):
    """A solid piece of steel that is struck.

    It rings in many tones that have no common base and die within a few hundredths of a second, so no pitch is heard.
    weight makes the knock of the whole gun stronger, brightness shifts the tones up.
    """
    tones = brightness * np.exp(random.uniform(np.log(620.0), np.log(9200.0), 46))
    ringing = np.zeros(len(time))

    for tone in tones:
        strength = random.uniform(0.25, 1.0) * (1800.0 / (1800.0 + abs(tone - 3300.0)))
        constant = 0.019 * (900.0 / tone) ** 0.5 * random.uniform(0.6, 1.5)
        ringing += strength * np.sin(2.0 * np.pi * tone * (time - start)) * decay(time, start, constant, 0.00015)

    contact = normalized(filtered(noise(random, time), 1500, 15000) * decay(time, start, 0.0011, 0.00006))
    knock = normalized(filtered(noise(random, time), 110, 520) * decay(time, start, 0.014, 0.0012))
    return normalized(ringing) + 0.75 * contact + weight * knock


def bouncing_hit(random, time, start, weight, brightness):
    """Loose parts never meet only once."""
    signal = steel_hit(random, time, start, weight, brightness)

    for strength in (0.42, 0.2, 0.1):
        start += random.uniform(0.005, 0.013)
        signal += strength * steel_hit(random, time, start, 0.4 * weight, brightness * random.uniform(0.94, 1.08))

    return signal


def scrape(random, time, start, end):
    """A bolt that moves in its guide: friction that follows the speed, and small ticks where the steel is uneven."""
    progress = np.clip((time - start) / (end - start), 0.0, 1.0)
    speed = np.sin(np.pi * progress) ** 1.3
    raw = noise(random, time)
    friction = normalized(filtered(raw, 700, 2100)) + 0.8 * normalized(filtered(raw, 2600, 6200))
    signal = normalized(friction * speed * (0.75 + 0.25 * flutter(random, time, 140.0, 0.6)))

    for _ in range(int(150.0 * (end - start))):
        moment = random.uniform(start, end)
        strength = 0.35 * random.uniform(0.2, 1.0) * np.sin(np.pi * (moment - start) / (end - start))
        signal += strength * normalized(filtered(noise(random, time), 1800, 9000) * decay(time, moment, 0.0012, 0.0001))

    return signal


def bolt_cycle(seed):
    """A bolt that is opened and closed by hand. The times are those of the moving model of the sniper rifle."""
    random = np.random.default_rng(seed)
    time = timeline(1.1)
    signal = 0.5 * bouncing_hit(random, time, 0.03, 0.3, 1.15)
    signal += 0.17 * scrape(random, time, 0.05, 0.21)
    signal += 1.0 * bouncing_hit(random, time, 0.212, 0.65, 0.95)
    signal += 0.15 * scrape(random, time, 0.54, 0.7)
    signal += 0.28 * steel_hit(random, time, 0.6, 0.2, 1.3)
    signal += 0.85 * bouncing_hit(random, time, 0.7, 0.75, 0.85)
    signal += 0.6 * bouncing_hit(random, time, 0.752, 0.4, 1.1)
    near = np.exp(-timeline(0.12) / 0.022) * noise(random, timeline(0.12)) * np.clip(timeline(0.12) / 0.004, 0.0, 1.0)
    wet = lowpass(fftconvolve(signal, near)[:len(signal)], 5200.0)
    return master(normalized(signal) + 0.16 * normalized(wet), 0.9, 0.62, 0.2)


def reload_sound(seed, length, events):
    """The events are (time, kind, strength), with kinds clack, thud and slide."""
    random = np.random.default_rng(seed)
    time = timeline(length)
    signal = np.zeros(len(time))

    for start, kind, strength in events:
        if kind == "clack":
            signal += 0.7 * strength * bouncing_hit(random, time, start, 0.4, random.uniform(0.95, 1.2))
        elif kind == "thud":
            signal += strength * bouncing_hit(random, time, start, 1.0, 0.8)
        else:
            signal += 0.16 * strength * scrape(random, time, start, start + 0.14)

    return master(signal, 0.9, 0.55, 0.05)


def bullet_crack(seed):
    """The shock wave of a small projectile, sharper and thinner than that of a sabot."""
    random = np.random.default_rng(seed)
    time = timeline(0.9)
    signal = normalized(noise(random, time) * decay(time, 0.0, 0.0011, 0.00005))
    signal += 0.7 * normalized(filtered(noise(random, time), 2200, 15000) * decay(time, 0.0, 0.006, 0.0001))
    signal += 0.35 * normalized(filtered(noise(random, time), 700, 5000) * decay(time, 0.004, 0.05, 0.004))
    return master(echo(signal, random, 0.8, 2600.0, 0.3), 2.0, 0.8, 0.3)


def bullet_whizz(seed):
    """The air that closes behind a bullet: a hiss and a thin whistle that both fall as it passes."""
    random = np.random.default_rng(seed)
    time = timeline(0.34)
    center = 0.04
    after = time - center
    envelope = np.where(after < 0.0, np.exp(-(after / 0.014) ** 2), np.exp(-np.maximum(after, 0.0) / 0.065))
    pitch = random.uniform(3000.0, 3900.0) * (1.0 - 0.36 * np.tanh(after / 0.05))
    phase = 2.0 * np.pi * np.cumsum(pitch) / RATE
    whistle = (np.sin(phase) + 0.3 * np.sin(2.0 * phase)) * (1.0 + 0.3 * np.sin(2.0 * np.pi * 85.0 * time))
    bright = normalized(filtered(noise(random, time), 3000, 12000))
    dark = normalized(filtered(noise(random, time), 1000, 4500))
    fall = 0.5 + 0.5 * np.tanh(after / 0.03)
    return master((0.75 * whistle + 0.8 * bright * (1.0 - fall) + 0.7 * dark * fall) * envelope, 1.3, 0.85, 0.1)


def ricochet_whine(seed):
    """A bent bullet that tumbles away: a falling whine that throbs with every turn."""
    random = np.random.default_rng(seed)
    time = timeline(1.0)
    pitch = random.uniform(1000.0, 1300.0) + random.uniform(1700.0, 2300.0) * np.exp(-time / 0.3)
    turning = 2.0 * np.pi * np.cumsum(random.uniform(38.0, 55.0) * np.exp(-time / 1.2)) / RATE
    phase = 2.0 * np.pi * np.cumsum(pitch * (1.0 + 0.025 * np.sin(turning))) / RATE
    whine = np.sin(phase) + 0.45 * np.sin(2.0 * phase) + 0.2 * np.sin(3.0 * phase)
    air = normalized(filtered(noise(random, time), 1500, 7000))
    throb = 0.62 + 0.38 * np.sin(turning + 1.0)
    signal = (whine + 0.35 * air) * throb * decay(time, 0.0, 0.24, 0.006)
    return master(echo(signal, random, 0.9, 2400.0, 0.2), 1.3, 0.8, 0.35)


def distant_shot(seed, length, brightness, boom):
    """A shot from far away: the air has swallowed the bright part, and the landscape answers."""
    random = np.random.default_rng(seed)
    time = timeline(length)
    blast = normalized(lowpass(noise(random, time) * decay(time, 0.0, 0.035, 0.004), brightness))
    low = sweep(time, 0.0, 135.0, 44.0, 0.04) * decay(time, 0.0, 0.13, 0.005)
    signal = echo(blast + boom * low, random, 0.9 * length, 0.7 * brightness, 0.75)
    return master(signal, 1.7, 0.85, 0.45 * length)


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
        "gun/crack0": bullet_crack(21),
        "gun/crack1": bullet_crack(22),
        "gun/whizz0": bullet_whizz(51),
        "gun/whizz1": bullet_whizz(52),
        "gun/whizz2": bullet_whizz(53),
        "gun/whizz3": bullet_whizz(54),
        "gun/ricochet0": ricochet_whine(61),
        "gun/ricochet1": ricochet_whine(62),
        "gun/ricochet2": ricochet_whine(63),
        "automatic_rifle/distant_shot0": distant_shot(71, 1.5, 1100.0, 0.8),
        "automatic_rifle/distant_shot1": distant_shot(72, 1.5, 1000.0, 0.8),
        "sniper_rifle/distant_shot": distant_shot(73, 2.8, 800.0, 1.2),
        "railgun/distant_shot": distant_shot(74, 3.0, 900.0, 1.5),
        "automatic_rifle/shot0": powder_shot(31, 0.95, 1.0, 0.05, 0.9, 0.22, 1900.0),
        "automatic_rifle/shot1": powder_shot(32, 0.95, 1.0, 0.052, 0.9, 0.22, 1800.0),
        "automatic_rifle/shot2": powder_shot(33, 0.95, 1.0, 0.048, 0.95, 0.22, 2000.0),
        "automatic_rifle/suppressed_shot0": suppressed_shot(34, 0.32, 0.8),
        "automatic_rifle/suppressed_shot1": suppressed_shot(35, 0.32, 0.8),
        "automatic_rifle/reload": reload_sound(36, 2.3, (
            (0.24, "clack", 0.7), (0.32, "slide", 1.0), (1.3, "slide", 1.0), (1.46, "thud", 1.0),
            (1.74, "slide", 1.0), (1.86, "clack", 0.8), (2.02, "clack", 1.0)
        )),
        "sniper_rifle/shot": powder_shot(41, 2.4, 1.0, 0.085, 1.5, 0.4, 1300.0),
        "sniper_rifle/suppressed_shot": suppressed_shot(42, 0.42, 1.3),
        "sniper_rifle/bolt": bolt_cycle(43),
        "sniper_rifle/reload": reload_sound(44, 2.8, (
            (0.24, "clack", 0.7), (0.32, "slide", 0.8), (1.5, "slide", 0.8), (1.68, "thud", 1.0),
            (1.98, "clack", 0.7), (2.06, "slide", 1.0), (2.34, "slide", 1.0), (2.5, "clack", 0.8), (2.6, "clack", 1.0)
        )),
        "railgun/sequence": railgun_sequence(12, 0.95),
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
