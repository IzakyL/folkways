"""Cut the districts short from its takes (districts.take.ts): one long shot of one stretch of wooded land (the wood
read under the town's brush and readied by one Clearing; a town, a woodlot and two fenced fields of different crops
painted on it; a road out of the town over the pond to the fields; a long wall with its gatehouses; a road laid through
the standing town; a railway off to the river; the look round), then one quick cut a building style, each town
painted, printed and looked round.

The film carries no captions; promo-districts.toml is empty. Run from the repository root after `npm run promo:districts`:
    python3 tests/promo/film/districts.py            # the film
    python3 tests/promo/film/districts.py --stills   # source frames of every take, for review before cutting
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
os.environ["PROMO_TEXT"] = str(HERE / "promo-districts.toml")
os.environ["PROMO_HEIGHT"] = "1080"
sys.path.insert(0, str(HERE))
import build  # noqa: E402
from mounted import duration  # noqa: E402

build.OUT = str(Path(build.WORK) / "districts-shots")
Path(build.OUT).mkdir(parents=True, exist_ok=True)
TAKES = Path(build.T)
FILM = Path(build.FILM)
# The long shot, then the styles in the order they are shown, each from a take of its own.
LAND = "land"
# For each paint of the long shot, in order: how much faster than life its stroke is painted, how many seconds its
# printing is squeezed into, and how much faster the look at what stands runs.
PACE = [
    (1.3, 2.5, 1.0),  # the Clearing, after the town's brush is carried over the wood at the player's pace
    (1.4, 3.0, 1.0),  # the town
    (1.6, 1.2, 1.3),  # the wheat
    (1.6, 1.2, 1.3),  # the carrots
    (1.6, 1.2, 1.0),  # the woodlot
    (1.5, 2.5, 1.0),  # the road over the pond
    (1.5, 3.0, 1.0),  # the wall
    (1.2, 2.5, 1.0),  # the road through the town: its question held long enough to read
    (1.5, 3.0, 1.0),  # the railway, the view flown over to it first
]
STYLES = ["jp", "med", "hui", "nordic", "tropical", "desert"]
GAIN = 0.4


def context(name):
    return json.loads((TAKES / f"districts-{name}" / "index.json").read_text())["context"]["shot"]


def land(shot, length):
    """The long shot, never cut away from: every paint at its own pace, each wait squeezed, the view's flights over the
    land hurried; then the look round, faded in."""
    m, pieces = shot["marks"], [(0.4, shot["marks"]["tool"], 1.0)]
    for paint, (speed, squeeze, hold) in zip(shot["paints"], PACE):
        # From where the last piece left off: the pick of the next kind is part of the take, not a jump.
        begun = pieces[-1][1]
        if "placed" in paint:
            pieces.append((begun, paint["placed"], 2.0))
            begun = paint["placed"]
        stroke = paint.get("stroke", begun)
        if stroke > begun:
            pieces.append((begun, stroke, 1.0))
        # A long stroke drags on the land as the game reads it: never more than a few seconds of it are shown.
        pieces.append((stroke, paint["painted"], max(speed, (paint["painted"] - stroke) / 6.0)))
        print_s = paint["built"] - paint["painted"]
        pieces.append((paint["painted"], paint["built"], max(1.0, print_s / squeeze)))
        pieces.append((paint["built"], paint["end"], hold))
    sections = [(LAND, pieces)]
    if "orbit" in m:
        sections.append((f"{LAND}-orbit", [(m["orbit"] + 0.2, min(m["orbitEnd"], length), 1.0)]))
    return sections


def style(name, shot, length):
    """A style at a glance: the style picked and the town painted a little faster than life, its printing squeezed
    into two seconds, then the look round."""
    m, paint = shot["marks"], shot["paints"][0]
    print_s = paint["built"] - paint["painted"]
    pieces = [(paint["start"], paint["painted"], 2.2), (paint["painted"], paint["built"], max(1.0, print_s / 2.0)),
              (paint["built"], paint["built"] + 1.0, 1.0)]
    sections = [(name, pieces)]
    if "orbit" in m:
        sections.append((f"{name}-orbit", [(m["orbit"] + 0.2, min(m["orbitEnd"], length), 1.4)]))
    return sections


def shots():
    listed = []
    for name in [LAND, *STYLES]:
        index = TAKES / f"districts-{name}" / "index.json"
        if not index.exists():
            print("no take for", name, flush=True)
            continue
        shot = context(name)
        take = f"districts-{name}/{name}.mp4"
        length = duration(TAKES / take) - 0.1
        cut = land(shot, length) if name == LAND else style(name, shot, length)
        # Each section a segment of its own, so the look round is crossfaded in rather than jumped to.
        for section, pieces in cut:
            listed.append((section, take, [(section, pieces)], GAIN, "tl"))
    return listed


def stills(directory):
    directory.mkdir(parents=True, exist_ok=True)
    for name in [LAND, *STYLES]:
        source = TAKES / f"districts-{name}" / f"{name}.mp4"
        if not source.exists():
            continue
        seconds = duration(source)
        for i, at in enumerate([1, seconds * .25, seconds * .5, seconds * .75, seconds - 1], 1):
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", f"{max(0, at):.2f}", "-i", str(source),
                            "-frames:v", "1", str(directory / f"{name}-source-{i}.png")], check=True)
    return directory


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stills", action="store_true", help="only extract source frames for review")
    args = parser.parse_args()
    directory = FILM / "districts-stills"
    if args.stills:
        print(stills(directory))
        return
    build.fetch_fonts()
    build.gradients()
    segments = []
    for shot in shots():
        print("render", shot[0], shot[2][0][1], flush=True)
        segments.append(build.render_shot(*shot))
    with open(os.path.join(build.OUT, "segments.json"), "w") as f:
        json.dump({"width": build.W, "height": build.H, "segments": segments}, f)
    os.environ["PROMO_SHOTS"], os.environ["PROMO_NAME"] = build.OUT, "folkways-districts"
    # A track of its own; PROMO_MUSIC still picks another.
    os.environ.setdefault("PROMO_MUSIC", "minecraft/sounds/music/game/creative/taswell.ogg")
    import assemble  # noqa: F401  joins the segments just written and lays the music under them
    print(FILM / "folkways-districts.mp4", flush=True)


if __name__ == "__main__":
    main()
