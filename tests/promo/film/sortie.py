"""Cut the sortie to the game's own Aria Math: the cold open in two drop pod bays cut away, then the whole raid on a
bandit town of When Dungeons Arise villages, seen from above at one angle."""
from pathlib import Path
import json
import subprocess

ROOT = Path(__file__).resolve().parents[2] / "out" / "promo"
FILM = ROOT / "film"
STORE = Path(__file__).resolve().parents[3] / ".blockwright-store"
MUSIC = "minecraft/sounds/music/game/creative/aria_math.ogg"
# Where the track's own ending has died away; the film ends there, so its last bars play under the last shot.
MUSIC_END = 297
MUSIC_GAIN = 1
# Source, in point, source length, cut length. A cut shorter than its source runs faster.
SHOTS = [
    # Cold open, one unbroken move: the bays cut away while the pistons load, then down to the pods landing in a fight.
    ("sortie-section/section", .3, 13.4, 13.4),
    ("sortie/map", .4, 9.4, 9.4),
    ("sortie/shell-west", .4, 34, 14),
    ("sortie/helm", .4, 17, 5),
    ("sortie/shell-east", .4, 34, 12),
    ("sortie/launch", .4, 9.4, 8),
    ("sortie/attack", .4, 13.4, 9),
    ("sortie/fight", .2, 11.6, 5),
    ("sortie/loot", .4, 7.6, 6),
    ("sortie/carry", .2, 17.6, 8),
    ("sortie/board", .4, 8.4, 4),
    ("sortie/return", .3, 15, 4),
    ("sortie/lower", .3, 8.6, 4),
    ("sortie/raise", .4, 15.2, 6),
    ("sortie/end", .3, 8.5, 7.5),
]
# Film time from and to, then the lines.
CAPTIONS = [
    (.5, 6.6, ["发射管：可以发射居民和补给仓"]),
    (6.9, 13, ["当安装Create：Liberate时，可以发射其战备"]),
    (13.9, 20.5, ["当安装Diorama时，可从俯瞰模式无缝切换"]),
]


def captions(font):
    result = ""
    for start, end, lines in CAPTIONS:
        fade = f"max(0,min(1,min((t-{start})/.35,({end}-t)/.4)))"
        for i, line in enumerate(reversed(lines)):
            result += (f",drawtext=fontfile='{font}':text='{line}':fontcolor=0xFFF9E9:fontsize=50:"
                       f"x=(w-tw)/2:y={930 - 70 * i}:alpha='{fade}':borderw=2:bordercolor=black@.5:"
                       "shadowcolor=black@.7:shadowx=2:shadowy=3")
    return result


def track():
    """The track among the assets the game downloaded for the client the takes ran in."""
    for index in STORE.glob("linktree/client-*/assets/indexes/*.json"):
        entry = json.loads(index.read_text())["objects"].get(MUSIC)
        if entry:
            return index.parents[1] / "objects" / entry["hash"][:2] / entry["hash"]
    raise SystemExit(f"{MUSIC} is not in {STORE}: record a take first")


def main():
    FILM.mkdir(parents=True, exist_ok=True)
    font = subprocess.check_output(["fc-match", "-f", "%{file}", "Noto Sans CJK SC:lang=zh"], text=True)
    inputs, graph, pairs = [], [], []
    for i, (name, start, length, seconds) in enumerate(SHOTS):
        inputs += ["-threads", "2", "-ss", str(start), "-i", str(ROOT / "takes" / (name + ".mp4"))]
        speed = length / seconds
        graph.append(f"[{i}:v]setpts=(PTS-STARTPTS)/{speed},fps=60,tpad=stop_mode=clone:stop_duration=0.2,"
                     f"trim=duration={seconds}[v{i}]")
        # Sped-up shots keep their sound only faintly: a time-lapse is no place for its own clatter.
        level = .5 if speed < 1.6 else .2
        graph.append(f"[{i}:a]aresample=48000,atempo={min(speed, 4) ** .5},atempo={min(speed, 4) ** .5},apad,"
                     f"atrim=duration={seconds},afade=in:d=0.05,afade=out:st={seconds-.1}:d=0.1,volume={level}[a{i}]")
        pairs.append(f"[v{i}][a{i}]")
    graph.append("".join(pairs) + f"concat=n={len(pairs)}:v=1:a=1[cut][fx]")
    total = sum(shot[3] for shot in SHOTS)
    graph.append(f"[cut]fade=in:d=0.35{captions(font)},fade=out:st={total - 1}:d=1[film]")
    graph.append(f"[{len(pairs)}:a]volume={MUSIC_GAIN},afade=in:d=1.5,afade=out:st={total - 1.5}:d=1.5[score]")
    graph.append("[fx][score]amix=inputs=2:duration=first:normalize=0,alimiter=limit=.94:latency=true[mix]")
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", *inputs,
        "-ss", str(MUSIC_END - total), "-i", str(track()), "-filter_complex_threads", "6",
        "-filter_complex", ";".join(graph), "-map", "[film]", "-map", "[mix]", "-c:v", "libx264",
        "-crf", "16", "-preset", "fast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "256k",
        "-movflags", "+faststart", str(FILM / "folkways-sortie.mp4"),
    ], check=True)


if __name__ == "__main__":
    main()
