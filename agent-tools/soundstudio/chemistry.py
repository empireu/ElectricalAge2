"""Synthesizes the loops of the machines for heavy chemistry.

The arcs of the Birkeland-Eyde furnaces roar and crackle, the air separator thumps and hisses, water trickles through
the absorption column and the flame of the hydrogen chloride oven rushes. Dust tumbles in the drum of the rotary kiln,
and the compressor of the catalytic reactor hums.
Every part repeats a whole number of times, so that the loops have no seam.
Needs numpy, scipy and soundfile.

python agent-tools/soundstudio/chemistry.py [names of the machines]
"""

import sys
from pathlib import Path

import numpy as np
import soundfile

RATE = 44100
LENGTH = 6.0
COUNT = int(RATE * LENGTH)
TIME = np.arange(COUNT) / RATE
OUTPUT = Path(__file__).parents[2] / "src/main/resources/assets/eln2/sounds"


def looped_noise(random, low, high, slope=0.0):
    """Noise from the spectrum of the whole loop, which makes its end fit its start."""
    frequencies = np.fft.rfftfreq(COUNT, 1.0 / RATE)
    strength = np.where((frequencies > low) & (frequencies < high), np.maximum(frequencies, 1.0) ** slope, 0.0)
    spectrum = strength * np.exp(2j * np.pi * random.uniform(0.0, 1.0, len(frequencies)))
    signal = np.fft.irfft(spectrum, COUNT)
    return signal / np.abs(signal).max()


def tone(frequency, phase=0.0):
    whole = round(frequency * LENGTH) / LENGTH
    return np.sin(2.0 * np.pi * whole * TIME + phase)


def add_wrapped(signal, start, grain):
    """Adds a short sound, what is past the end goes on at the start."""
    np.add.at(signal, (np.arange(len(grain)) + start) % COUNT, grain)


def decay(length, time_constant):
    return np.exp(-np.arange(int(length * RATE)) / RATE / time_constant)


def birkeland_eyde_furnace():
    random = np.random.default_rng(1903)

    # An arc is loudest at both peaks of the current, which gives a hard buzz:
    buzz = np.abs(tone(50.0)) ** 0.4 - 0.7
    buzz += 0.35 * np.sign(tone(100.0)) * np.abs(tone(100.0)) ** 0.3
    roar = looped_noise(random, 90, 1400, -0.45) * (0.65 + 0.35 * np.abs(tone(50.0)))
    hiss = looped_noise(random, 2200, 9000, -0.3) * np.abs(tone(50.0)) ** 2
    crackle = np.zeros(COUNT)

    for _ in range(210):
        length = random.uniform(0.004, 0.02)
        grain = random.uniform(-1, 1, int(length * RATE)) * decay(length, length / 4)
        add_wrapped(crackle, random.integers(COUNT), grain * random.uniform(0.2, 1.0) ** 2)

    # The arc climbs, breaks and starts again:
    climb = (TIME * 2.5) % 1.0
    return np.tanh((0.34 * buzz + 0.8 * roar) * (0.75 + 0.35 * climb) + 0.28 * hiss + 0.55 * crackle), 0.085


def air_separator():
    random = np.random.default_rng(1895)
    stroke = (TIME * 3.0) % 1.0
    thump = np.sin(2 * np.pi * 46.0 * stroke / 3.0) * np.exp(-stroke * 6.5)
    valve = looped_noise(random, 900, 4200, -0.4) * np.exp(-((stroke - 0.5) % 1.0) * 14.0)
    hum = 0.10 * tone(50.0) + 0.16 * tone(100.0, 0.7) + 0.05 * tone(300.0, 1.9)
    flow = looped_noise(random, 1400, 6500, -0.7) * (1.0 + 0.12 * tone(0.33))
    return np.tanh(0.62 * thump + 0.22 * valve + hum + 0.10 * flow), 0.06


def absorption_column():
    random = np.random.default_rng(1910)
    signal = 0.05 * looped_noise(random, 500, 5200, -0.6)

    # A drop of water rings with a pitch that rises while its bubble closes:
    for _ in range(330):
        length = random.uniform(0.02, 0.07)
        time = np.arange(int(length * RATE)) / RATE
        pitch = random.uniform(620, 2400)
        grain = np.sin(2 * np.pi * (pitch * time + 0.5 * pitch * random.uniform(2, 7) * time ** 2))
        attack = np.clip(time / 0.002, 0, 1)
        add_wrapped(signal, random.integers(COUNT), grain * attack * decay(length, length / 4)[:len(time)] * random.uniform(0.03, 0.22))

    return np.tanh(signal), 0.03


def hydrogen_chloride_oven():
    random = np.random.default_rng(1830)
    flutter = 1.0 + 0.12 * tone(5.5) + 0.09 * tone(8.33, 1.1) + 0.07 * tone(12.5, 2.3)
    rush = looped_noise(random, 160, 900, -0.5) * flutter
    burner = looped_noise(random, 1100, 5200, -0.8) * (1.0 + 0.06 * tone(2.33))
    body = looped_noise(random, 40, 150, -0.3)
    return np.tanh(0.7 * rush + 0.34 * burner + 0.3 * body), 0.06


def rotary_kiln():
    random = np.random.default_rng(1885)

    # The dust slides down again and again while the drum turns:
    slide = np.maximum(tone(1.5), 0.0) ** 1.5 + 0.5 * np.maximum(tone(1.5, 2.2), 0.0) ** 2
    dust = looped_noise(random, 300, 3400, -0.6) * (0.35 + 0.65 * slide)
    rumble = looped_noise(random, 28, 120, -0.2) * (1.0 + 0.25 * tone(1.5, 0.8))
    signal = 0.42 * dust + 0.75 * rumble

    # The teeth of the gear knock lightly:
    teeth = 72
    for tooth in range(teeth):
        time = np.arange(int(0.05 * RATE)) / RATE
        pitch = random.uniform(150, 210)
        grain = np.sin(2 * np.pi * pitch * time) * decay(0.05, 0.009)[:len(time)]
        add_wrapped(signal, int(COUNT * tooth / teeth), grain * random.uniform(0.10, 0.2))

    return np.tanh(signal), 0.06


def catalytic_reactor():
    random = np.random.default_rng(1913)
    hum = 0.2 * tone(50.0) + 0.24 * tone(100.0, 0.4) + 0.09 * tone(200.0, 1.3) + 0.04 * tone(400.0, 2.1)
    stroke = (TIME * 5.0) % 1.0
    compressor = np.sin(2 * np.pi * 58.0 * stroke / 5.0) * np.exp(-stroke * 7.0)
    gas = looped_noise(random, 700, 4800, -0.7) * (1.0 + 0.2 * tone(5.0, 1.0))
    return np.tanh(hum + 0.34 * compressor + 0.2 * gas), 0.05


def acheson_furnace():
    random = np.random.default_rng(1893)
    hum = 0.42 * tone(50.0) + 0.34 * tone(100.0, 0.7) + 0.15 * tone(150.0, 1.9) + 0.07 * tone(300.0, 0.3)
    swell = 1.0 + 0.1 * tone(0.67) + 0.06 * tone(1.33, 1.4)
    flames = looped_noise(random, 110, 780, -0.5) * (1.0 + 0.2 * tone(3.0, 0.5) + 0.14 * tone(4.67, 2.0))
    signal = hum * swell + 0.42 * flames

    # The heap settles and cracks:
    for _ in range(26):
        pitch = random.uniform(700, 2400)
        length = random.uniform(0.01, 0.03)
        time = np.arange(int(length * RATE)) / RATE
        grain = random.normal(0, 1, len(time)) * np.sin(2 * np.pi * pitch * time) * np.exp(-time / (0.25 * length))
        add_wrapped(signal, int(random.integers(COUNT)), grain * random.uniform(0.15, 0.5))

    return np.tanh(signal), 0.07


def hot_press():
    random = np.random.default_rng(1951)
    inverter = 0.05 * tone(3000.0) + 0.03 * tone(3003.0, 0.6) + 0.02 * tone(6000.0, 1.0)
    hum = 0.3 * tone(100.0) + 0.14 * tone(200.0, 0.8)
    pump = looped_noise(random, 90, 420, -0.4) * (1.0 + 0.45 * tone(24.0))
    oil = looped_noise(random, 900, 3200, -0.8) * (1.0 + 0.3 * tone(0.67, 1.2))
    return np.tanh(inverter + hum + 0.4 * pump + 0.08 * oil), 0.05


def molten_salt_pot():
    random = np.random.default_rng(1886)
    hum = 0.26 * tone(50.0) + 0.2 * tone(100.0, 0.4) + 0.06 * tone(200.0, 1.1)
    bath = looped_noise(random, 60, 420, -0.6) * (1.0 + 0.25 * tone(1.33, 0.4) + 0.15 * tone(2.17, 2.2))
    signal = hum + 0.34 * bath

    # Bubbles rise under the anodes and break through the crust:
    for _ in range(95):
        length = random.uniform(0.03, 0.09)
        time = np.arange(int(length * RATE)) / RATE
        pitch = random.uniform(110, 330) * (1.0 + 2.2 * time / length)
        grain = np.sin(2 * np.pi * pitch * time) * np.sin(np.pi * time / length) ** 2
        add_wrapped(signal, int(random.integers(COUNT)), grain * random.uniform(0.08, 0.42))

    return np.tanh(signal), 0.06


def vacuum_arc_furnace():
    random = np.random.default_rng(1940)
    inverter = 0.05 * tone(2400.0) + 0.03 * tone(2403.0, 0.6)
    pump = 0.24 * np.abs(tone(12.0)) ** 3 * tone(75.0) + 0.16 * looped_noise(random, 120, 600, -0.4) * np.abs(tone(12.0))
    buzz = np.abs(tone(50.0)) ** 0.5 - 0.65 + 0.24 * np.sign(tone(100.0)) * np.abs(tone(100.0)) ** 0.4
    arc = looped_noise(random, 160, 1700, -0.5) * (0.6 + 0.4 * np.abs(tone(50.0)))
    waver = 1.0 + 0.14 * tone(3.5, 0.3) + 0.1 * tone(5.17, 1.7)
    return np.tanh(inverter + pump + (0.26 * buzz + 0.5 * arc) * waver), 0.065


def coating_chamber():
    random = np.random.default_rng(1936)
    inverter = 0.05 * tone(2700.0) + 0.03 * tone(2703.0, 0.6)
    hum = 0.2 * tone(100.0) + 0.08 * tone(200.0, 0.9)
    strokes = np.abs(tone(8.0)) ** 4
    pump = 0.3 * strokes * tone(62.0) + 0.2 * looped_noise(random, 180, 900, -0.5) * strokes
    motor = 0.05 * tone(24.0) * tone(310.0, 0.4)
    glow = 0.1 * looped_noise(random, 2600, 6400, -0.3) * (1.0 + 0.3 * tone(1.33, 0.7))
    return np.tanh(inverter + hum + pump + motor + glow), 0.045


def gas_turbine():
    random = np.random.default_rng(1939)

    # The blades pass so fast that each row sings, the jet behind them only rushes:
    whine = 0.1 * tone(1180.0) * (1.0 + 0.15 * tone(1.67)) + 0.05 * tone(1770.0, 0.7) + 0.03 * tone(2954.0, 1.3)
    gears = 0.08 * tone(410.0, 0.3) + 0.12 * tone(25.0) * tone(205.0, 0.9)
    roar = 0.55 * looped_noise(random, 60, 700, -0.5) * (1.0 + 0.12 * tone(3.0, 0.5))
    rush = 0.2 * looped_noise(random, 900, 5200, -0.45)
    return np.tanh(whine + gears + roar + rush), 0.075


def cobblestone_generator():
    random = np.random.default_rng(1804)

    # The teeth of the drill rattle over the stone:
    rattle = 0.6 + 0.4 * np.abs(tone(13.5)) ** 0.6
    grind = looped_noise(random, 240, 2600, -0.35) * rattle
    motor = 0.1 * tone(81.0) + 0.06 * tone(162.0, 0.9)
    rumble = 0.4 * looped_noise(random, 40, 170, -0.3) * (1.0 + 0.2 * tone(2.5))
    signal = 0.7 * grind + motor + rumble

    # Water hisses on the lava again and again:
    for _ in range(9):
        length = random.uniform(0.35, 0.8)
        count = int(length * RATE)
        start = random.integers(COUNT)
        steam = np.take(looped_noise(random, 2600, 9500, -0.3), np.arange(start, start + count), mode="wrap")
        add_wrapped(signal, start, steam * np.sin(np.pi * np.arange(count) / count) ** 1.5 * random.uniform(0.15, 0.35))

    return np.tanh(signal), 0.055


def gas_compressor():
    random = np.random.default_rng(1650)

    # Two cylinders push the gas out in turn, 7 times per second together:
    stroke = np.clip(tone(3.5), 0.0, 1.0) ** 3 + 0.8 * np.clip(-tone(3.5), 0.0, 1.0) ** 3
    puff = looped_noise(random, 180, 1500, -0.5) * stroke
    knock = (0.5 * tone(62.0) + 0.25 * tone(124.0, 0.4)) * stroke ** 2
    motor = 0.08 * tone(98.0) + 0.05 * tone(196.0, 0.7)
    valves = 0.12 * looped_noise(random, 2200, 6500, -0.2) * np.clip(tone(7.0), 0.0, 1.0) ** 8

    return np.tanh(0.9 * puff + knock + motor + valves), 0.06


def filling_station():
    random = np.random.default_rng(1859)

    # A small gear pump, with the liquid that rushes through the hose:
    gears = (0.3 * tone(74.0) + 0.16 * tone(148.0, 0.6) + 0.06 * tone(296.0, 1.1)) * (1.0 + 0.15 * tone(9.0))
    flow = 0.5 * looped_noise(random, 260, 1700, -0.5) * (1.0 + 0.2 * tone(1.5, 0.3))
    hiss = 0.08 * looped_noise(random, 2400, 6200, -0.3)
    return np.tanh(gears + flow + hiss), 0.045


def fuel_cell():
    random = np.random.default_rng(2203)

    # The blower that feeds the air, and nothing else, because the cell itself is silent:
    blades = (0.3 * tone(196.0) + 0.12 * tone(392.0, 0.7) + 0.05 * tone(588.0, 0.2)) * (1.0 + 0.05 * tone(2.0))
    air = 0.6 * looped_noise(random, 180, 2400, -0.6)
    return np.tanh(blades + air), 0.035


def pressure_electrolyzer():
    random = np.random.default_rng(3141)

    # A soft hum of the rectifier and many small bubbles behind thick steel:
    signal = 0.16 * tone(100.0) + 0.08 * tone(200.0, 0.5) + 0.12 * looped_noise(random, 120, 700, -0.5)

    for _ in range(140):
        length = int(RATE * random.uniform(0.02, 0.06))
        time = np.arange(length) / RATE
        pitch = random.uniform(420, 980)
        bubble = np.sin(2 * np.pi * pitch * time * (1.0 + 5.0 * time)) * np.sin(np.pi * np.arange(length) / length)
        add_wrapped(signal, random.integers(len(signal)), bubble * random.uniform(0.05, 0.22))

    return np.tanh(signal), 0.04


def main():
    builds = (
        birkeland_eyde_furnace, air_separator, absorption_column, hydrogen_chloride_oven, rotary_kiln,
        catalytic_reactor, acheson_furnace, hot_press, molten_salt_pot, vacuum_arc_furnace, coating_chamber,
        gas_turbine, cobblestone_generator, gas_compressor, filling_station, fuel_cell,
        pressure_electrolyzer
    )

    for build in builds:
        name = build.__name__

        if len(sys.argv) > 1 and name not in sys.argv[1:]:
            continue

        signal, loudness = build()
        signal = signal - signal.mean()
        signal *= loudness / np.sqrt(np.mean(signal ** 2))
        path = OUTPUT / name / f"{name}.ogg"
        path.parent.mkdir(parents=True, exist_ok=True)
        soundfile.write(str(path), signal, RATE, format="OGG", subtype="VORBIS")
        decoded, rate = soundfile.read(str(path))
        print(f"{path.name}: {len(decoded) / rate:.2f} s, peak {np.abs(decoded).max():.2f}, "
              f"seam {abs(decoded[0] - decoded[-1]):.3f}, loudness {np.sqrt(np.mean(decoded ** 2)):.3f}, "
              f"{path.stat().st_size // 1024} KiB")


if __name__ == "__main__":
    main()
