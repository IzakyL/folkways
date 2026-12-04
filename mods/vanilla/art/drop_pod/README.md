# Drop pods and launcher / 空降弹体与发射闸

The shared source is `build.py`. It generates native Minecraft cuboid JSON
models using Create casing textures and a few 16 × 16 metal textures, plus
the four preview scenes in `drop_pods.blend`. Each texel covers one model
pixel (16 pixels per block).

## Models

| Variant | Body model (under `models/block/`) | Animated model |
| --- | --- | --- |
| Crew pod | `crew_pod.json` | — |
| Bombard shell | `bombard_shell.json` | — |
| Emplacement pod | `emplacement_pod.json` | — |
| Armory pod | `armory_pod.json` | — |
| Launcher | `drop_pod_launcher.json` | `drop_pod_launcher_leaf.json` |

The crew pod has a hollow cabin with an open front. The other pods are closed.

The matching item files are in `models/item/` and local textures in `textures/block/`.
`drop_pod_launcher_closed.json` combines the frame and both shut leaves for
static displays and the item model. The two-block opaque tube is exported in full for the lower half;
`drop_pod_launcher_upper.json` is empty to avoid drawing it twice.
The body and moving parts are exported
in their closed model-space positions; the renderer applies the pivots.

## Animation

Coordinates are model pixels, X right, Y up, −Z forward. The bottom-centre
origin is (8, 0, 8). Divide by 16 after subtracting that origin to obtain
bottom-centred block coordinates.

| Part | Pivot (model pixels) | Pivot (bottom-centred blocks) | Rotation axis | Closed / open |
| --- | --- | --- | --- | --- |
| Left launcher leaf | (2, 2, 8) | (−0.375, 0.125, 0) | +Z | 0° / −90° |
| Right launcher leaf | (14, 2, 8) | (0.375, 0.125, 0) | local +Z | 0° / −90° |

For the right leaf, apply the left leaf's local opening rotation first,
then yaw the entire result 180° about +Y through the bottom-centre origin.
The leaves fold down below the tube wall, clearing the 12 × 12 aperture.
A seated pod has its bottom at launcher model Y = 2.

---

唯一真源为 `build.py`。脚本生成 Minecraft 原生长方体 JSON 模型、
使用 Create 机壳贴图及少量 16 × 16 金属贴图，以及 `drop_pods.blend` 中的四个预览场景。
每一纹素对应一个模型像素（每格 16 像素）。

## 模型

| 变体 | 主体模型（`models/block/`） | 动画模型 |
| --- | --- | --- |
| 载人舱 | `crew_pod.json` | — |
| 炮击弹 | `bombard_shell.json` | — |
| 布防舱 | `emplacement_pod.json` | — |
| 军械舱 | `armory_pod.json` | — |
| 发射闸 | `drop_pod_launcher.json` | `drop_pod_launcher_leaf.json` |

载人舱内部为空腔，正面留有开口。其他弹体为封闭箱体。

对应物品模型位于 `models/item/`，贴图位于 `textures/block/`。
`drop_pod_launcher_closed.json` 包括管壁与两扇闭合叶片，用于物品和静态展示。
两格高的不透明贯通管完整导出到下半块；
`drop_pod_launcher_upper.json` 为空模型，避免重复绘制。
主体和活动部件采用闭合状态的模型坐标导出，转轴变换由渲染器应用。

## 动画

坐标以模型像素为单位，X 向右，Y 向上，−Z 向前。底面中心原点为
(8, 0, 8)。减去该原点再除以 16，即得以底面中心为原点的方块坐标。

| 部件 | 转轴（模型像素） | 转轴（方块坐标） | 旋转轴 | 闭合 / 张开 |
| --- | --- | --- | --- | --- |
| 左侧叶片 | (2, 2, 8) | (−0.375, 0.125, 0) | +Z | 0° / −90° |
| 右侧叶片 | (14, 2, 8) | (0.375, 0.125, 0) | 局部 +Z | 0° / −90° |

右侧叶片先应用左侧叶片的局部开闸旋转，再整体绕穿过底面中心的 +Y 轴旋转
180°。开闸时叶片向下折叠至管壁下方，留出 12 × 12 的方孔。
弹体就位时底面位于发射闸模型的 Y = 2。

## Regenerate / 重新生成

```sh
/opt/blender-5.2.1-linux-x64/blender -b --python mods/vanilla/art/drop_pod/build.py
```
