"""Cut the sortie to its score: the cold open in two drop pod bays cut away, then the whole raid on a When Dungeons
Arise bandit village from the player's view from above, every order given through the marks' menus and the squad's
card."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[2] / "out" / "promo"
FILM = ROOT / "film"
# Source, in point, source length, cut length, chapter, caption. A cut shorter than its source runs faster.
SHOTS = [
    # Cold open, the score's seven-bar opening, one unbroken move split only for its words: the bays cut away while the
    # pistons load at full speed, then back until the plain is in frame for the firing, and down to the pods on it.
    ("sortie-section/section", .3, 2.5, 2.5, "空投舱室", "居民走进载人舱"),
    ("sortie-section/section", 2.8, 4.5, 4.5, "空投舱室", "活塞全速把舱体压进发射管"),
    ("sortie-section/section", 7.3, 3.3, 3.3, "空投舱室  /  发射", "从舱底射出，落到地面"),
    ("sortie-section/section", 10.6, 3.7, 3.7, "补给舱", "插入地面，再升起展开"),
    # The body: one view from above, every order through the marks' menus and the squad's card.
    ("sortie/map", .8, 8.8, 6, "FOLKWAYS · DIORAMA", "从地图拉近到云帆号，旁边就是强盗村落"),
    ("sortie/helm", .3, 7.7, 5, "飞艇 · 云帆号  /  飞往", "点选飞艇，右键指定目的地"),
    ("sortie/flight", .3, 15.5, 3.5, "WHEN DUNGEONS ARISE", "舵手驾驶飞艇，直奔强盗村落"),
    ("sortie/aim", .5, 7.4, 4.5, "火炮指挥仪  /  瞄准", "点炮甲板的标记，菜单里瞄准弓手站的屋顶"),
    ("sortie/fire", .4, 11.5, 5, "火炮指挥仪  /  发射", "一轮齐射，炮弹砸进村子"),
    ("sortie/bomb-helm", .3, 5.5, 3, "", "再下舵令，飞到村子上空"),
    ("sortie/bomb", .5, 8, 5, "炸弹挂架  /  投放", "两组挂弹架依次投放"),
    ("sortie/launch", .5, 8.3, 5.5, "小队  /  发射", "框选舱里的小队，空投舱落在村外"),
    ("sortie/attack", .5, 9.3, 4.5, "小队  /  攻击", "出舱仍是同一支小队，攻进村子"),
    ("sortie/fight", .2, 11.6, 4, "", "清剿残敌"),
    ("sortie/loot", .5, 7.5, 5.5, "搜刮区域", "点两个对角：村口地面，东北角的屋顶"),
    ("sortie/carry", .2, 17.6, 7, "", "搜集物资、挖掉刷怪笼；Lootr 箱领取下令玩家那份"),
    ("sortie/board", .4, 8.4, 3.5, "移动", "小队在接应点集合"),
    ("sortie/return", .3, 6.5, 3, "飞艇 · 云帆号  /  飞往", "飞回小队上空"),
    ("sortie/lower", .3, 8.6, 3.5, "救援绞盘  /  放下", ""),
    ("sortie/raise", .4, 15.2, 4.5, "救援绞盘  /  升起", "绞盘把小队连同战利品吊回船上"),
    ("sortie/end", .3, 8.5, 5, "FOLKWAYS    /    COLONY BUNDLE", "四名队员满载返航"),
]


def caption(font, tag, words, seconds):
    if not tag and not words:
        return ""
    fade = f"max(0,min(1,min((t-.12)/.32,({seconds - .24}-t)/.4)))"
    result = ""
    for line, size, color, y in [(tag, 26, "FFD47C", 862), (words, 48, "FFF9E9", 912)]:
        if not line:
            continue
        result += (f",drawtext=fontfile='{font}':text='{line}':fontcolor=0x{color}:fontsize={size}:"
                   f"x=94:y={y}:alpha='{fade}':borderw=2:bordercolor=black@.45:"
                   "shadowcolor=black@.7:shadowx=2:shadowy=3")
    return result


def main():
    FILM.mkdir(parents=True, exist_ok=True)
    music = FILM / "sortie.wav"
    subprocess.run(["uv", "run", str(Path(__file__).with_name("sortie_score.py")), str(music)], check=True)
    font = subprocess.check_output(["fc-match", "-f", "%{file}", "Noto Sans CJK SC:lang=zh"], text=True)
    inputs, graph, pairs = [], [], []
    for i, (name, start, length, seconds, tag, words) in enumerate(SHOTS):
        inputs += ["-threads", "2", "-ss", str(start), "-i", str(ROOT / "takes" / (name + ".mp4"))]
        speed = length / seconds
        graph.append(f"[{i}:v]setpts=(PTS-STARTPTS)/{speed},fps=60,tpad=stop_mode=clone:stop_duration=0.2,"
                     f"trim=duration={seconds}{caption(font, tag, words, seconds)}[v{i}]")
        # Sped-up shots keep their sound only faintly: a time-lapse is no place for its own clatter.
        level = .55 if speed < 1.6 else .22
        graph.append(f"[{i}:a]aresample=48000,atempo={min(speed, 4) ** .5},atempo={min(speed, 4) ** .5},apad,"
                     f"atrim=duration={seconds},afade=in:d=0.05,afade=out:st={seconds-.1}:d=0.1,volume={level}[a{i}]")
        pairs.append(f"[v{i}][a{i}]")
    graph.append("".join(pairs) + f"concat=n={len(pairs)}:v=1:a=1[cut][fx]")
    total = sum(shot[3] for shot in SHOTS)
    graph.append(f"[cut]fade=in:d=0.35,fade=out:st={total - 1}:d=1[film]")
    graph.append(f"[{len(pairs)}:a]volume=.7[score]")
    graph.append("[fx][score]amix=inputs=2:duration=first:normalize=0,alimiter=limit=.94:latency=true[mix]")
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", *inputs, "-i", str(music), "-filter_complex_threads", "6",
        "-filter_complex", ";".join(graph), "-map", "[film]", "-map", "[mix]", "-c:v", "libx264",
        "-crf", "16", "-preset", "fast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "256k",
        "-movflags", "+faststart", str(FILM / "folkways-sortie.mp4"),
    ], check=True)


if __name__ == "__main__":
    main()
