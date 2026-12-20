# /// script
# dependencies = ["numpy>=2.0"]
# ///
"""Skyward, an original 46-bar cue for the sortie film: seven bars under the cold open in the drop pod bays, then the
cue proper in two passes, the raid from above and the extraction.

Render with uv run sortie_score.py output.wav.
"""
import math
import sys
import wave

import numpy as np

RATE = 48000
BEAT = 60 / 120
INTRO = 7
BARS = INTRO + 39
LENGTH = round(BARS * 4 * BEAT * RATE)
TAU = math.tau
rng = np.random.default_rng(607)
dry = np.zeros((2, LENGTH), dtype=np.float32)
room = np.zeros(LENGTH, dtype=np.float32)
# The cold open's events, in beats from the start: the four full-speed loading strokes and the four tubes firing.
STROKES = (6, 6.4, 7, 7.5)
FIRES = (14.7, 15.6, 16.5, 20.4)
# Beats the cue proper is laid after: the opening writes at zero, the cue at the opening's length.
shift = 0


def time(seconds):
    return np.arange(round(seconds * RATE)) / RATE


def note_hz(key):
    return 440 * 2 ** ((key - 69) / 12)


def place(beat, voice, level, pan=0, send=.2):
    start = round((beat + shift) * BEAT * RATE)
    voice = voice[:LENGTH - start] * level
    span = slice(start, start + len(voice))
    angle = (pan + 1) * TAU / 8
    dry[0, span] += voice * math.cos(angle)
    dry[1, span] += voice * math.sin(angle)
    room[span] += voice * send


def air(t, low, high):
    # Random phases, with smooth shoulders at either end of the requested band.
    n = 1 << (len(t) - 1).bit_length()
    hz = np.fft.rfftfreq(n, 1 / RATE)
    shape = (1 - np.exp(-(hz / low) ** 2)) * np.exp(-(hz / high) ** 2)
    noise = np.fft.irfft(np.exp(1j * rng.uniform(0, TAU, len(hz))) * shape)[:len(t)]
    return noise / noise.std()


def section(beat, key, beats, level, pan, *, brass=False):
    duration = BEAT * beats
    t = time(duration + .45)
    attack = .055 if brass else min(.32, duration * .32)
    swell = np.sin(np.minimum(t / attack, 1) * TAU / 4) ** 2
    release = np.exp(-np.maximum(t - duration, 0) * 12)
    # Slightly different starts, pitch drift and bow pressure for the five desks.
    for index, cents in enumerate([-10, -4, 0, 5, 11]):
        freq = note_hz(key) * 2 ** (cents / 1200)
        drift = .00011 * np.sin(TAU * t * rng.uniform(4.4, 5.5) + index)
        phase = TAU * freq * (t + drift * swell) + rng.uniform(0, TAU)
        voice = np.sin(phase)
        color = np.zeros_like(t)
        for harmonic in range(2, 11):
            color += np.sin(harmonic * phase) / harmonic ** (1.05 if brass else 1.55)
        if brass:
            voice += color * (.55 + .8 * np.exp(-t * 3))
        else:
            voice += color * .85
        width = .08 if brass else .16
        place(beat + rng.uniform(0, .024), voice * swell * release,
              level / 2.24, pan + (index - 2) * width, .48)


def pluck(beat, key, level, pan, bell=False):
    t = time(2.6 if bell else .7)
    phase = TAU * note_hz(key) * t
    tone = np.sin(phase) + .48 * np.sin(phase * 2.004)
    edge = .44 * np.sin(phase * (4.07 if bell else 3)) + .21 * np.sin(phase * 5.02)
    fall = np.exp(-t * (2.1 if bell else 10))
    voice = (tone + edge * fall) * fall * (1 - np.exp(-t * 460))
    place(beat, voice, level, pan, .52)
    if bell:
        place(beat + .75, voice, level * .24, -pan, .65)


def bass(beat, key, beats, level):
    t = time(beats * BEAT + .16)
    phase = TAU * note_hz(key) * t
    voice = np.sin(phase) + .47 * np.sin(2 * phase) + .27 * np.sin(3 * phase)
    env = (1 - np.exp(-t * 38)) * np.exp(-np.maximum(0, t - beats * BEAT) * 36)
    place(beat, np.tanh(1.2 * voice) * env, level, send=.045)


def drum(beat, level, pitch=52, pan=0):
    t = time(1.55)
    phase = TAU * (pitch * t + 3.1 * (1 - np.exp(-t * 25)))
    head = np.sin(phase) + .55 * np.sin(1.49 * phase) + .25 * np.sin(2.16 * phase)
    skin = .32 * air(t, 240, 1850) * np.exp(-t * 23)
    voice = (head * np.exp(-t * pitch / 12) + skin) * (1 - np.exp(-t * 850))
    place(beat, voice, level, pan, .27)


def snare(beat, level):
    t = time(.6)
    snap = air(t, 720, 7600) + .58 * air(t, 90, 570)
    body = np.sin(TAU * (184 * t + .63 * (1 - np.exp(-t * 78))))
    place(beat, (body + snap) * np.exp(-t * 14), level, .12, .48)


def swell(beat, level):
    for pan in [-.85, .85]:
        t = time(2)
        wash = air(t, 420, 6400)
        place(beat - 4, wash * (t / 2) ** 3, level, pan, .45)
        place(beat, air(t, 2300, 11500) * np.exp(-t * 2.8), level * 1.55, pan, .55)


# Low pedal and four upper voices, moving by common tones where possible.
DM = (38, 50, 57, 65, 76)
BB = (34, 53, 58, 62, 69)
F = (29, 53, 57, 60, 69)
C = (36, 52, 55, 62, 72)
G = (31, 50, 58, 62, 67)
A = (33, 52, 57, 61, 67)
# The raid, then the extraction: the second pass climbs once more before it settles on D minor.
CHORDS = [DM, DM, BB, G, A, DM, BB, F, C, G, BB, A, BB, DM, F, C, BB, C,
          DM, BB, G, A, DM, BB, F, C, G, BB, A, BB, DM, F, C, BB, C, G, A, DM]
FINAL = len(CHORDS) - 1
BREAKS = (4, 11, 22, 29)
FILLS = (4, 11, 17, 22, 29, 36)
# The second pass repeats the theme a whole statement later.
REPEAT = 18 * 4


def opening():
    # Close and low in the cutaway: a D pedal under a muted machine tick while the pistons press the pods home, a
    # thud for each tube as it fires, and the air opening up as the view comes down to the pods on the plain.
    for bar, (root, *chord) in enumerate([DM, DM, DM, BB, BB, A, A]):
        for key, pan in zip(chord, [-.32, .4, -.5, .26]):
            section(bar * 4, key - 12 if bar < 2 else key, 4.2, .03 + .008 * bar, pan)
        bass(bar * 4, root, 3.88, .12 + .03 * bar)
    for step in range(28):
        tick = time(.12)
        place(step / 2, air(tick, 3800, 9000) * np.exp(-tick * 70), .05 if step % 2 else .08, -.4 if step % 4 else .4)
    for at in STROKES:
        drum(at, .34, 74, -.2)
        pluck(at + .05, 50, .09, .3)
    for at in FIRES:
        drum(at, .62, 46)
        snare(at + .02, .16)
    for at, key in [(20, 81), (21.5, 76), (23, 77)]:
        pluck(at, key, .12, -.3 if at % 2 else .3, bell=True)
    swell(INTRO * 4, .05)


def score():
    for bar, (root, *chord) in enumerate(CHORDS):
        start = bar * 4
        lift = (1 if bar < 5 else 1.24 if bar < 12 else 1.54 if bar < 18 else 1.12 if bar < 23
                else 1.36 if bar < 30 else 1.6)
        length = 7 if bar == FINAL else 2.6 if bar in BREAKS else 4
        for key, pan in zip(chord, [-.28, .45, -.52, .24]):
            section(start, key, length, .064 * lift, pan)
        bass(start, root, length - .12, .24 * lift)
        drum(start, .57 * lift)
        if bar == FINAL:
            break
        # The machine pulse opens out from muted eighths to a full broken chord.
        for step, degree in enumerate([0, 1, 0, 2, 1, 0, 2, 1]):
            offset = step / 2
            if offset >= length or (bar < 5 and step in (1, 4, 7)):
                continue
            accent = 1 if step in (0, 3, 6) else .56
            pluck(start + offset, chord[degree], .116 * accent * lift, -.36)
            pluck(start + offset + .02, chord[degree] + 12, .042 * accent * lift, .45)
            tick = time(.14)
            place(start + offset, air(tick, 4500, 9900) * np.exp(-tick * 65),
                  .045 * accent * lift, .42 if step % 2 else -.45)
        if length == 4:
            drum(start + 1.5, .31 * lift, 82, -.2)
            drum(start + 3, .36 * lift, 69, .22)
        if bar >= 5:
            snare(start + 2, .31 * lift)
            drum(start + 2.02, .32 * lift, 110, -.18)
        if 12 <= bar <= 17 or 30 <= bar <= 36:
            drum(start + .75, .28, 98, .36)
            drum(start + 2.5, .42, 63)
            snare(start + 3.75, .12)
        if bar in FILLS:
            for index in range(6):
                snare(start + 2 + index * .25, .08 + index * .042)

    # A high signal before departure, then its answer in horns over the flight.
    for at, key in [(0, 81), (1.5, 76), (3, 77), (6, 74), (8, 81), (9.5, 77),
                    (11, 74), (14, 79), (16, 76), (18, 73), (72, 81), (73.5, 76), (75, 74),
                    (FINAL * 4, 81), (FINAL * 4 + 1.5, 76), (FINAL * 4 + 3, 74)]:
        pluck(at, key, .135, -.26 if at % 2 else .29, bell=True)
    theme = [
        (20, 62, 2.8), (23, 65, .9), (24, 69, 2.4), (26.5, 67, .46), (27, 65, .9),
        (28, 60, 1.45), (29.5, 65, 1.33), (31, 69, .9), (32, 67, 3.6),
        (36, 62, 1.45), (37.5, 65, 1.4), (39, 67, .88), (40, 69, 3.8), (44, 73, 2.6),
        (48, 74, 2.8), (51, 72, .91), (52, 69, 2.35), (54.5, 67, .46), (55, 65, .88),
        (56, 69, 1.4), (57.5, 72, 1.3), (59, 74, .88), (60, 76, 3.6),
        (64, 77, 2.83), (67, 74, .88), (68, 72, 1.44), (69.5, 67, 1.2), (71, 76, .77),
        (72, 74, 4.7),
    ]
    for again in (0, REPEAT):
        for at, key, length in theme:
            if again and at == 72:
                length = 7.4
            section(at + again, key - 12, length, .186, -.08, brass=True)
            section(at + again, key, length, .148 if at >= 48 or again else .098, .14)
        for at in (20, 36, 48, 64, 72):
            swell(at + again, .054 if at == 48 else .037)


def render(path):
    global shift
    opening()
    shift = INTRO * 4
    score()
    # A different hall response per ear, with a 24 ms pre-delay and a dark late tail.
    t = time(2.25)
    fft_size = 1 << (LENGTH + len(t) - 1).bit_length()
    spectrum = np.fft.rfft(room, fft_size)
    for channel in dry:
        impulse = air(t, 155, 3900) * np.exp(-t * 3.85) * (t > .024)
        impulse /= np.linalg.norm(impulse)
        channel += .69 * np.fft.irfft(spectrum * np.fft.rfft(impulse, fft_size))[:LENGTH]
    # Linked bus compression, measured every ten milliseconds.
    power = (dry ** 2).reshape(2, -1, RATE // 100).mean(axis=(0, 2))
    levels = np.sqrt(np.convolve(power, np.hanning(37) / 18, mode="same"))
    gain = np.minimum(1, (.22 / np.maximum(.001, levels)) ** .58)
    dry[:] *= np.interp(np.arange(LENGTH) / (RATE // 100), np.arange(len(gain)), gain)
    dry[:, -2 * RATE:] *= np.cos(time(2) * TAU / 8) ** 2
    audio = np.tanh(dry * .94) * .86
    with wave.open(str(path), "wb") as output:
        output.setparams((2, 2, RATE, LENGTH, "NONE", "not compressed"))
        output.writeframes((audio.T * 32767).astype("<i2").tobytes())


if __name__ == "__main__":
    render(sys.argv[1])
