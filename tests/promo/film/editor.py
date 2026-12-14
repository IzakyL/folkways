"""Cut the building and ship editor takes, with an original plucked-keyboard score.

Run npm run promo:editor, then npm run promo:editor:film with FFmpeg and Noto Sans CJK SC available.
"""
from array import array
from functools import lru_cache
import json
from math import exp, pi, sin
from pathlib import Path
from random import Random
import re
import subprocess
import wave


ROOT = Path(__file__).resolve().parents[2] / "out" / "promo"
FILM = ROOT / "film"
WORK = FILM / "work" / "editor"
RATE = 44100
BEAT = 60 / 108


@lru_cache(None)
def sample(key, voice):
    """Cache individual notes. The piano hammer excites a pair of slightly detuned strings."""
    hz = 440 * 2 ** ((key - 69) / 12)
    length = {"keys": 1.8, "bass": 1.6, "bell": 2.4, "brush": .09, "kick": .35}[voice]
    rng = Random(7)
    sound = array("f")
    for i in range(round(RATE * length)):
        t = i / RATE
        p = 2 * pi * hz * t
        if voice == "keys":
            note = (.56 * sin(p) + .44 * sin(1.002 * p)
                    + exp(-6 * t) * (.23 * sin(2 * p) + .14 * sin(3.005 * p))) * exp(-3 * t)
        elif voice == "bass":
            note = (sin(p) + .26 * sin(2 * p)) * exp(-2 * t)
        elif voice == "bell":
            note = (sin(p) + .22 * sin(2.006 * p) * exp(-4 * t)) * exp(-2.1 * t)
        elif voice == "brush":
            note = rng.uniform(-1, 1) * exp(-48 * t)
        else:
            note = sin(2 * pi * (54 * t + 2.2 * (1 - exp(-50 * t)))) * exp(-14 * t)
        sound.append(note * min(1, t * 210, (length - t) * 25))
    return sound


def score(output, seconds):
    count = round(seconds * RATE)
    left, right = [array("f", [0]) * count for _ in range(2)]

    def play(beat, key, voice, gain, pan=0):
        note = sample(key, voice)
        first = round(beat * BEAT * RATE)
        lg, rg = gain * (1 - pan), gain * (1 + pan)
        for i in range(min(count - first, len(note))):
            left[first + i] += lg * note[i]
            right[first + i] += rg * note[i]

    # Eight bars in D. Bring in the offbeats after the opening phrase.
    chords = [(38, 57, 62, 66, 69), (33, 57, 61, 64, 71),
              (35, 54, 59, 62, 69), (31, 55, 59, 62, 69),
              (38, 57, 62, 66, 73), (42, 57, 61, 66, 69),
              (31, 55, 59, 62, 69), (33, 57, 61, 64, 71)]
    melody = [78, 76, 73, 71, 69, 71, 74, 76, 78, 81, 78, 76, 74, 71, 73, 76]
    bars = int(seconds / (4 * BEAT))
    for bar in range(bars):
        start = 4 * bar
        notes = chords[bar % 8]
        play(start, notes[0], "bass", .18)
        play(start + 2.5, notes[0] + 7, "bass", .09)
        for i, index in enumerate([1, 2, 4, 3, 1, 3, 4, 2]):
            if bar < 4 and i % 2:
                continue
            play(start + i / 2, notes[index], "keys", .105 if i % 2 == 0 else .064, (-1) ** i * .22)
        if bar >= 2:
            for beat in [0, 2.5]:
                play(start + beat, 36, "kick", .135)
            for beat in [.5, 1, 1.5, 2.5, 3, 3.5]:
                play(start + beat, 36, "brush", .045 if beat in [1, 3] else .018, .24)
        if bar % 8 not in [3, 7]:
            for i, beat in enumerate([0, 1.5]):
                play(start + beat, melody[(bar % 8) * 2 + i], "bell", .062, -.15)
    for i, key in enumerate(chords[0]):
        play(bars * 4 + i / 10, key, "keys", .10)
    # Two short stereo reflections give the bells a room of their own.
    data = array("h")
    for i in range(count):
        l = left[i] + (.22 * right[i - 14700] if i >= 14700 else 0)
        r = right[i] + (.18 * left[i - 18375] if i >= 18375 else 0)
        data.extend((round(l * 29500), round(r * 29500)))
    with wave.open(str(output), "wb") as out:
        out.setparams((2, 2, RATE, 0, "NONE", ""))
        out.writeframes(data.tobytes())


# Chapter, take, title, playback speed. The copy sits in the strip just inside the left toolbar.
SHOTS = [
    ("buildings", "dock", "FOLKWAYS    /    建筑编辑器", "从系泊塔到飞艇", 1.14),
    ("buildings", "cottage", "01    /    材料", "换上深板岩瓦", 1.28),
    ("buildings", "wall", "02    /    尺寸", "拖动手柄，加高城墙", 1.10),
    ("buildings", "district", "03    /    地块", "划出地块间的空地", 1.08),
    ("buildings", "script", "04    /    Starlark", "用脚本建一座塔", 1.24),
    ("ship", "bridge", "FOLKWAYS    /    飞艇编辑器", "挂上升力气囊", 1.16),
    ("ship", "gardens", "05    /    通道", "两翼接入空中花房", 1.24),
    ("ship", "fins", "06    /    挂载", "尾翼与反转齿轮舱", 1.22),
    ("ship", "flight", "", "", 1.0),
]


def jumps(path):
    """Skip the moment before Fit reframes a regenerated drawing or a newly focused room."""
    result = subprocess.run([
        "ffmpeg", "-i", str(path), "-vf", "scale=320:180,select='gt(scene,0.03)',showinfo",
        "-an", "-f", "null", "-",
    ], capture_output=True, text=True, check=True)
    cuts = [float(value) for value in re.findall(r"pts_time:([\d.]+)", result.stderr)]
    return [(a - .02, b + .02) for a, b in zip(cuts, cuts[1:]) if .04 < b - a < .48]


def title(tag, words, font, seconds):
    if not words:
        return ""
    fade = f"min(1,min((t-0.2)/0.35,({min(seconds - .4, 3.9)}-t)/0.4))"
    lines = []
    for text, color, size, top in [(tag, "0xFFD47C", 25, 68), (words, "0xFFF9E9", 42, 110)]:
        lines.append(f"drawtext=fontfile='{font}':text='{text}':fontcolor={color}:fontsize={size}:"
                     f"x=320:y={top}:alpha='max(0,{fade})':shadowcolor=black@0.65:shadowx=2:shadowy=2")
    return "," + ",".join(lines)


def main():
    WORK.mkdir(parents=True, exist_ok=True)
    font = subprocess.check_output(["fc-match", "-f", "%{file}", "Noto Sans CJK SC:lang=zh"], text=True)
    inputs, graph, pairs = [], [], []
    total = 0
    for i, (editor, name, tag, words, speed) in enumerate(SHOTS):
        folder = ROOT / "takes" / f"editor-{editor}"
        path = folder / f"{name}.mp4"
        index = json.loads((folder / "index.json").read_text())
        entry = next(e for e in index["entries"] if e["name"] == name)
        duration = entry["gates"]["duration_s"]
        skip = jumps(path) if name in ["script", "bridge", "gardens", "fins"] else []
        cuts = "+".join(f"between(t,{a},{b})" for a, b in skip) or "0"
        seconds = round((duration - sum(b - a for a, b in skip)) * 60 / speed) / 60
        total += seconds
        print(name, round(seconds, 2), skip, flush=True)
        inputs += ["-threads", "2", "-i", str(path)]
        graph.append(f"[{i}:v]select='not({cuts})',setpts=N/(60*TB*{speed}),fps=60,"
                     f"tpad=stop_mode=clone:stop_duration=0.25,trim=duration={seconds}"
                     f"{title(tag, words, font, seconds)}[v{i}]")
        graph.append(f"[{i}:a]aselect='not({cuts})',asetpts=N/SR/TB,aresample=48000,atempo={speed},"
                     f"apad,atrim=duration={seconds},volume=0.45[a{i}]")
        pairs.append(f"[v{i}][a{i}]")
    music = WORK / "score.wav"
    score(music, total)
    inputs += ["-i", str(music)]
    graph.append("".join(pairs) + f"concat=n={len(pairs)}:v=1:a=1[cut][sounds]")
    graph.append(f"[cut]fade=in:st=0:d=0.45,fade=out:st={total-1.15}:d=1.15[film]")
    graph.append(f"[{len(pairs)}:a]aresample=48000,volume=1.65[music]")
    graph.append(f"[sounds][music]amix=inputs=2:normalize=0:duration=first,alimiter=limit=.96,"
                 f"afade=in:st=0:d=0.25,afade=out:st={total-1.8}:d=1.8[mix]")
    script = WORK / "cut.ffscript"
    script.write_text(";\n".join(graph))
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", *inputs, "-filter_complex_threads", "6", "-/filter_complex", str(script),
        "-map", "[film]", "-map", "[mix]", "-c:v", "libx264", "-crf", "16", "-preset", "fast",
        "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart",
        str(FILM / "folkways-editor.mp4"),
    ], check=True)


if __name__ == "__main__":
    main()
