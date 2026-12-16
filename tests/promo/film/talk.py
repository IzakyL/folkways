"""Cut the resident life promo from its one take: an LLM profile set up in Resident Talk's settings, then six residents
round a campfire holding three conversations at once in the model's words while they warm themselves, eat, drink and
pet a dog; then the work scenes, each a crew at real colony work that the colony's own planner sends it to, two of them
talking as they go (farm: grass tilled, wheat sown and reaped; woods: oaks felled and saplings set; pasture: sheep
shorn; pond: lines cast from two fisheries; kitchen: a Cookery kitchen cooking; serving: its dishes set on the table;
crafting: planks made for an order; hall: cake set on a table and eaten; orchard: oranges picked up in the crowns and
blueberries stooped to, one gathering motion turned up and down), and last a resident at work running from a husk
that hunts her until a guard on patrol comes off the beat and cuts it down. Every resident is a Wine Fox.

The take stamps when each talk was asked for, when the first model lines reached a bubble and when the last line of
the scene is done (marks-<clip> in its index); the wait for the model is quickened, every line plays at speed. Words
live in promo-talk.toml.
Run from the repository root after `npm run promo:talk`:
    python3 tests/promo/film/talk.py            # the film
    python3 tests/promo/film/talk.py --stills   # frames of every cut shot, for review
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
os.environ["PROMO_TEXT"] = str(HERE / "promo-talk.toml")
os.environ["PROMO_HEIGHT"] = "1080"
sys.path.insert(0, str(HERE))
import build  # noqa: E402
from mounted import duration  # noqa: E402

build.OUT = str(Path(build.WORK) / "talk-shots")
Path(build.OUT).mkdir(parents=True, exist_ok=True)
TAKE = Path(build.T) / "talk"
FILM = Path(build.FILM)
NAME = "folkways-talk"
# (shot, clip, caption section, caption place)
SHOTS = [
    ("setup", "01-setup", "setup", "bl"),
    ("farm", "02-farm", "farm", "bl"),
    ("woods", "03-woods", "woods", "bl"),
    ("pasture", "04-pasture", "pasture", "bl"),
    ("pond", "05-pond", "pond", "bl"),
    ("kitchen", "06-kitchen", "kitchen", "bl"),
    ("serving", "07-serving", "serving", "bl"),
    ("crafting", "08-crafting", "crafting", "bl"),
    ("hall", "09-hall", "hall", "bl"),
    ("orchard", "10-orchard", "orchard", "bl"),
    ("fleeing", "11-fleeing", "fleeing", "bl"),
]
LEAD = 1.6   # seconds of work before the first line appears
TAIL = 0.3   # held after the last line of the scene goes


def quick(a, b, seconds):
    """[a, b] played in about `seconds`, never slower than real time."""
    if b - a <= seconds:
        return [(a, b, 1.0)]
    return [(a, b, round((b - a) / seconds, 2))]


def pieces_for(name, marks, length):
    spoke = marks["spoke"]
    end = min(length, marks["end"] + TAIL)
    if name == "setup":
        # The settings worked at speed, the wait for the model quickened, every line of the talk at speed.
        closed = marks["closed"]
        pieces = [(0.5, closed + 1.0, 1.0)]
        if spoke - 1.0 > closed + 1.0:
            pieces += quick(closed + 1.0, spoke - 1.0, 1.0)
        pieces.append((max(closed + 1.0, spoke - 1.0), end, 1.0))
        return pieces
    if name == "fleeing":
        # From the fright itself: the run before the line quickened when it is long, and on until the guard has cut
        # the husk down.
        start = 0.3
        if marks.get("slain", -1) > 0:
            end = min(length, max(end, marks["slain"] + 2.0))
        if spoke - LEAD - start > 2.0:
            return [(start, start + 1.5, 1.0)] + quick(start + 1.5, spoke - 1.5, 1.0) + [(spoke - 1.5, end, 1.0)]
        return [(start, end, 1.0)]
    return [(max(0.3, spoke - LEAD), end, 1.0)]


def plan():
    index = json.loads((TAKE / "index.json").read_text())
    context = index.get("context", {})
    shots = []
    for name, clip, section, place in SHOTS:
        source = TAKE / f"{clip}.mp4"
        marks = context.get(f"marks-{clip}")
        if not source.exists() or not marks or "spoke" not in marks:
            print("skip", name, "(no clip or no line)", flush=True)
            continue
        pieces = [p for p in pieces_for(name, marks, duration(source) - 0.1) if p[1] - p[0] > 0.05]
        shots.append({"name": name, "source": f"talk/{clip}.mp4", "section": section, "pieces": pieces, "place": place,
                      "lines": context.get(f"lines-{clip}")})
    return shots


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stills", action="store_true", help="also write frames of every cut shot for review")
    args = parser.parse_args()
    build.fetch_fonts()
    build.gradients()
    segments, timeline = [], []
    for shot in plan():
        print("render", shot["name"], shot["pieces"], flush=True)
        path, length = build.render_shot(shot["name"], shot["source"], [(shot["section"], shot["pieces"])], 0.5,
                                         shot["place"])
        segments.append([path, duration(path)])
        timeline.append({**shot, "duration": segments[-1][1]})
    with open(os.path.join(build.OUT, "segments.json"), "w") as f:
        json.dump({"width": build.W, "height": build.H, "segments": segments}, f)
    (FILM / "talk-edit.json").write_text(json.dumps(timeline, indent=2, ensure_ascii=False) + "\n")
    os.environ["PROMO_SHOTS"], os.environ["PROMO_NAME"] = build.OUT, NAME
    os.environ.setdefault("PROMO_MUSIC", "minecraft/sounds/music/game/comforting_memories.ogg")
    import assemble  # noqa: F401  joins the segments just written with crossfades and lays the music under them
    output = FILM / f"{NAME}.mp4"
    if args.stills:
        directory = FILM / "talk-stills"
        directory.mkdir(parents=True, exist_ok=True)
        at = 0.0
        for shot in timeline:
            for i, fraction in enumerate([.15, .4, .65, .9], 1):
                subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", f"{at + shot['duration'] * fraction:.2f}",
                                "-i", str(output), "-frames:v", "1", str(directory / f"{shot['name']}-{i}.png")],
                               check=True)
            at += shot["duration"] - assemble.XF
        print(directory, flush=True)
    print(output, flush=True)


if __name__ == "__main__":
    main()
