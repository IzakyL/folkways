"""Cut the sortie to the 42-bar score: the map opening, the raid from the rooms aboard, and the extraction."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[2] / "out" / "promo"
FILM = ROOT / "film"
# Source, in point, source length, cut length, chapter, caption.
SHOTS = [
    ("sortie/overview", .6, 8.4, 6, "FOLKWAYS · DIORAMA    /    俯瞰", "从地图一路拉近到云帆号"),
    ("sortie/camp", .3, 7, 4.5, "FOLKWAYS · HOSTILE CAMPS    /    敌对营地", "聚落附近冒出一座匪营，慢慢扩建"),
    ("sortie/order", .6, 6.3, 4.5, "01    /    舵令", "选中飞艇，右键指定目的地"),
    ("sortie/arrival", .2, 7, 4, "CREATE · AERONAUTICS", "云帆号压低高度，驶向营地"),
    ("sortie/aim", .6, 7.4, 6, "02    /    炮甲板", "在设施卡上点地面瞄准"),
    ("sortie/fire", .6, 4.2, 3.5, "CREATE BIG CANNONS", "开火：真炮弹"),
    ("sortie/impact", .3, 4.5, 3.5, "", ""),
    ("sortie/bomb", .4, 5.9, 4.5, "03    /    炸弹舱", "释放，炸掉刷怪笼"),
    ("sortie/launch", .4, 3.7, 3.5, "04    /    小队卡", "一键投送：只开小队所在的舱门"),
    ("sortie/descent", .2, 4, 3.5, "", ""),
    ("sortie/assault", .3, 7, 5.5, "", "出舱仍是同一支小队，按指令进攻"),
    ("sortie/supply", .4, 8.9, 5.5, "05    /    补给舱", "落地即是容器，队员就近自取"),
    ("sortie/loot", .2, 10, 6.5, "06    /    搜刮", "把营地箱子搬进空补给舱"),
    ("sortie/cleared", .2, 4, 3, "", "刷怪笼全毁，营地就此清剿"),
    ("sortie/return", .6, 6.3, 3.5, "07    /    撤离", "再下舵令，飞回小队上空"),
    ("sortie/lower", .5, 4, 3, "", "救援绞车：放下"),
    ("sortie/basket", .3, 6, 3.5, "", ""),
    ("sortie/board", .3, 6, 4, "", "吊篮落地，小队赶来会合"),
    ("sortie/reveal", .3, 7, 6, "FOLKWAYS    /    COLONY BUNDLE", "云帆号 · 空袭行动"),
]


def caption(font, tag, words, seconds):
    if not words:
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
        graph.append(f"[{i}:a]aresample=48000,atempo={speed ** .5},atempo={speed ** .5},apad,"
                     f"atrim=duration={seconds},afade=in:d=0.05,afade=out:st={seconds-.1}:d=0.1,volume=.55[a{i}]")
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
