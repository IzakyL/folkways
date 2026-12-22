"""Cut the sortie to the game's own Aria Math: the cold open in two drop pod bays cut away, then the whole raid on a
bandit town of When Dungeons Arise villages in one unbroken shot from above. Nothing is cut out of the raid: what takes
long runs faster, the pace easing from one stretch to the next."""
from array import array
from bisect import bisect_right
from pathlib import Path
import json
import math
import subprocess

ROOT = Path(__file__).resolve().parents[2] / "out" / "promo"
FILM = ROOT / "film"
STORE = Path(__file__).resolve().parents[3] / ".blockwright-store"
MUSIC = "minecraft/sounds/music/game/creative/aria_math.ogg"
# Where the track's own ending has died away; the film ends there, so its last bars play under the last shot.
MUSIC_END = 297
FPS, RATE = 60, 48000
# The cold open: in point and length. It melts into the white about Diorama's map.
OPEN = (.3, 13.4)
MELT = 1
# How long each stretch the take marked should run in the film, in seconds, and how much faster than life what lies
# between them passes. No stretch runs slower than life.
PACE = {"map": 8.5, "shell-west": 11, "helm": 5, "shell-east": 11, "drop": 1.5, "launch": 8, "attack": 11, "stand-off": 1,
        "fight": 10, "loot": 6, "carry": 8, "board": 4, "return": 4, "return-trim": 1, "lower": 4, "raise": 6, "end": 8}
BETWEEN = 16
# How fast the pace may change: e-folds a second of film.
EASE = 3.5
# Frames of the shot blended into one of the film where it runs fast.
BLEND = 6
# Film time from and to, the line, and where it stands: beside what it tells of, on a quiet part of the picture.
CAPTIONS = [
    # On the water under the tubes.
    (.5, 6.2, "发射管：可以发射居民和补给仓", "130", 925),
    # On the grass at the turret's feet, gone before the picture whitens.
    (6.7, 12.3, "当安装Create：Liberate时，可以发射其战备", "w-tw-110", 925),
    # Above the zeppelin.
    (14.2, 20.8, "当安装Diorama时，可从俯瞰模式无缝切换", "330", 135),
]


def captions(font):
    result = ""
    for start, end, line, x, y in CAPTIONS:
        fade = f"max(0,min(1,min((t-{start})/.35,({end}-t)/.4)))"
        result += (f",drawtext=fontfile='{font}':text='{line}':fontcolor=0xFFF9E9:fontsize=50:"
                   f"x={x}:y={y}:alpha='{fade}':borderw=2:bordercolor=black@.5:"
                   "shadowcolor=black@.7:shadowx=2:shadowy=3")
    return result


def track():
    """The track among the assets the game downloaded for the client the takes ran in."""
    for index in STORE.glob("linktree/client-*/assets/indexes/*.json"):
        entry = json.loads(index.read_text())["objects"].get(MUSIC)
        if entry:
            return index.parents[1] / "objects" / entry["hash"][:2] / entry["hash"]
    raise SystemExit(f"{MUSIC} is not in {STORE}: record a take first")


def lerp(x, xs, ys):
    i = min(max(bisect_right(xs, x) - 1, 0), len(xs) - 2)
    return ys[i] + (ys[i + 1] - ys[i]) * (x - xs[i]) / (xs[i + 1] - xs[i])


def pace(marks, seconds):
    """The film time at which each moment of the shot is shown: both in seconds, a frame of the shot apart."""
    step = 1 / FPS
    frames = int(seconds * FPS)
    log = [math.log(BETWEEN)] * frames
    for mark in marks:
        speed = max(1, (mark["to"] - mark["from"]) / PACE[mark["name"]])
        for i in range(int(mark["from"] * FPS), min(frames, int(mark["to"] * FPS))):
            log[i] = math.log(speed)
    for i in [*range(int(marks[0]["from"] * FPS)), *range(int(marks[-1]["to"] * FPS), frames)]:
        log[i] = 0
    # A faster stretch gathers and loses its pace within itself, so a slower one keeps its own throughout.
    for i in range(1, frames):
        log[i] = min(log[i], log[i - 1] + EASE * step / math.exp(log[i - 1]))
    for i in range(frames - 2, -1, -1):
        log[i] = min(log[i], log[i + 1] + EASE * step / math.exp(log[i + 1]))
    film = [0.0]
    for one in log:
        film.append(film[-1] + step / math.exp(one))
    return [i * step for i in range(frames + 1)], film


def curve(xs, ys):
    """An ffmpeg expression for ys over T, as straight pieces found by halving."""
    def piece(lo, hi):
        if hi - lo == 1:
            slope = (ys[hi] - ys[lo]) / (xs[hi] - xs[lo])
            return f"{ys[lo]:.5f}+(T-{xs[lo]:.5f})*{slope:.7f}"
        mid = (lo + hi) // 2
        return f"if(lt(T,{xs[mid]:.5f}),{piece(lo, mid)},{piece(mid, hi)})"
    return piece(0, len(xs) - 1)


def picture(source, shot, film, target):
    """Writes the shot at its pace: laid out at several times the frame rate, then blended down to it."""
    # Straight pieces an eighth of a second of film long.
    count = max(2, int(film[-1] * 8))
    ys = [film[-1] * i / count for i in range(count + 1)]
    xs = [lerp(y, film, shot) for y in ys]
    graph = (f"[0:v]setpts='({curve(xs, ys)})/TB',fps={FPS * BLEND},tmix=frames={BLEND},"
             f"select='eq(mod(n,{BLEND}),{BLEND - 1})',setpts=N/{FPS}/TB[v]")
    script = target.with_suffix(".txt")
    script.write_text(graph)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(source), "-filter_complex_script", str(script), "-map", "[v]",
                    "-r", str(FPS), "-c:v", "libx264", "-preset", "veryfast", "-crf", "10", str(target)], check=True)
    script.unlink()


def sound(source, shot, film, target):
    """Writes the shot's own sound at the same pace, in short overlapping grains, fainter the faster it runs."""
    raw = ["-f", "f32le", "-ac", "2", "-ar", str(RATE)]
    data = array("f", subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(source), "-vn", *raw, "-"]))
    hop = RATE // 20
    window = [.25 - .25 * math.cos(math.pi * (i // 2) / hop) for i in range(4 * hop)]
    length = int(film[-1] * RATE)
    out = array("f", bytes(4 * 2 * (length + 2 * hop)))
    for begin in range(0, length, hop):
        now, soon = (lerp(min(begin / RATE + ahead, film[-1]), film, shot) for ahead in (0, .05))
        gain = max(1, (soon - now) / .05) ** -.6
        start = int(now * RATE) * 2
        for i, sample in enumerate(data[start:start + 4 * hop]):
            out[2 * begin + i] += sample * window[i] * gain
    subprocess.run(["ffmpeg", "-v", "error", "-y", *raw, "-i", "-", str(target)], input=out[:2 * length].tobytes(), check=True)


def main():
    FILM.mkdir(parents=True, exist_ok=True)
    font = subprocess.check_output(["fc-match", "-f", "%{file}", "Noto Sans CJK SC:lang=zh"], text=True)
    takes = ROOT / "takes"
    shot = takes / "sortie" / "raid.mp4"
    marks = json.loads((takes / "sortie" / "index.json").read_text())["context"]["marks"]
    seconds = float(subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries",
                                             "stream=duration", "-of", "csv=p=0", str(shot)], text=True))
    moments, film = pace(marks, seconds)
    raid, noise = FILM / "sortie-raid.mp4", FILM / "sortie-raid.wav"
    picture(shot, moments, film, raid)
    sound(shot, moments, film, noise)
    start, length = OPEN
    total = length + film[-1] - MELT
    graph = [
        f"[0:v]fps={FPS},trim=duration={length},setpts=PTS-STARTPTS,settb=AVTB[open]",
        f"[1:v]fps={FPS},setpts=PTS-STARTPTS,settb=AVTB[raid]",
        f"[open][raid]xfade=transition=fadewhite:duration={MELT}:offset={length - MELT},fade=in:d=0.35{captions(font)},"
        f"fade=out:st={total - 1}:d=1[film]",
        f"[0:a]aresample={RATE},atrim=duration={length},asetpts=PTS-STARTPTS,afade=in:d=0.05,volume=.5[bay]",
        f"[bay][2:a]acrossfade=d={MELT}[fx]",
        f"[3:a]afade=in:d=1.5,afade=out:st={total - 1.5}:d=1.5[score]",
        "[fx][score]amix=inputs=2:duration=first:normalize=0,alimiter=limit=.94:latency=true[mix]",
    ]
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", "-ss", str(start), "-i", str(takes / "sortie-section" / "section.mp4"),
        "-i", str(raid), "-i", str(noise), "-ss", str(MUSIC_END - total), "-i", str(track()),
        "-filter_complex", ";".join(graph), "-map", "[film]", "-map", "[mix]", "-c:v", "libx264",
        "-crf", "16", "-preset", "fast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "256k",
        "-movflags", "+faststart", str(FILM / "folkways-sortie.mp4"),
    ], check=True)
    raid.unlink()
    noise.unlink()
    print(f"{total:.1f} s of film from {seconds:.0f} s of raid")


if __name__ == "__main__":
    main()
