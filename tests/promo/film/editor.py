"""Cut the building and ship editor takes, with an original plucked-keyboard score.

Run npm run promo:editor, then npm run promo:editor:film with FFmpeg and Noto Sans CJK SC available.
"""
from array import array
from functools import lru_cache
import json
from math import exp, pi, sin
from pathlib import Path
from random import Random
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
    ("buildings", "hold", "FOLKWAYS    /    建筑编辑器", "从目录拿起部件，跟手吸附到墙面", 1.08),
    ("buildings", "handles", "01    /    手柄", "拖箭头移动，拖面手柄改尺寸", 1.0),
    ("buildings", "windows", "02    /    窗口", "顶栏只留常用功能，方块统计和源码按需打开", 1.1),
    ("ship", "hold", "FOLKWAYS    /    飞艇编辑器", "拿起舱室，吸附到能接上的接口", 1.08),
    ("ship", "combat", "03    /    战斗舱室", "炮甲板、弹药库、炸弹舱、空投舱室", 1.3),
    ("ship", "refuse", "04    /    接不上", "救援绞盘放不下：标红，并说明原因", 1.25),
    ("ship", "layers", "05    /    图层", "接口、重心分别开关", 1.2),
    ("buildings", "district", "06    /    区划", "打开即铺满，重掷换一批建筑", 1.8),
    ("buildings", "lock", "07    /    锁定", "锁住满意的地块，旁边的逐个换", 3.2),
    ("buildings", "brush", "08    /    排除格", "用画笔圈出不建的地", 3.0),
    ("buildings", "workshops", "FOLKWAYS    /    自动布线", "让两座工坊共用传动轴和线缆", 1.04),
    ("buildings", "xray", "09    /    管线图层", "其余方块压暗，管线穿墙可见", 1.0),
    ("buildings", "reroute", "10    /    机械动力", "抬高风扇，传动轴自动改道", 1.0),
    ("buildings", "branch", "11    /    扩建", "第三座工坊接入两套网络", 1.05),
    ("ship", "flight", "", "", 1.0),
]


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
        seconds = round(duration * 60 / speed) / 60
        total += seconds
        print(name, round(seconds, 2), flush=True)
        inputs += ["-threads", "2", "-i", str(path)]
        graph.append(f"[{i}:v]setpts=N/(60*TB*{speed}),fps=60,"
                     f"tpad=stop_mode=clone:stop_duration=0.25,trim=duration={seconds}"
                     f"{title(tag, words, font, seconds)}[v{i}]")
        graph.append(f"[{i}:a]asetpts=N/SR/TB,aresample=48000,atempo={speed},"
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
