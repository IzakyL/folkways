# Drop pods and launcher / 空降弹体与发射闸

The shared source is `build.py`. It generates native Minecraft cuboid JSON
models in two styles, plus the preview scenes in `drop_pods.blend`. Each texel
covers one model pixel (16 pixels per block).

- The launcher and the crew pod ship in the mod in an industrial style. Their 16 × 16
  textures are built from vanilla iron block and anvil textures, so they need no other mod.
- The Create: Liberate stratagem pods (bombard shell, emplacement pod, armory pod) exist
  only with Liberate and are drawn only in its style. Their models ship in the built-in
  resource pack `resourcepacks/droppod_liberate`, enabled only when Liberate is loaded. Liberate's
  textures are All Rights Reserved, so the pack holds none of its pixels: each texel
  of its textures is a coordinate into `createliberate:entity/stratagem_materials`,
  and a `paletted_permutations` block atlas source looks the colours up at load time.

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

唯一真源为 `build.py`。脚本生成两套风格的 Minecraft 原生长方体 JSON 模型，
以及 `drop_pods.blend` 中的预览场景。每一纹素对应一个模型像素（每格 16 像素）。

- 发射闸和载人舱随模组发布，采用工业风格。其 16 × 16 贴图由原版铁块和铁砧贴图生成，不依赖其他模组。
- 机械动力：解放斗士的战备弹体（炮击弹、布防舱、军械舱）仅在加载解放斗士时存在，只采用其风格。
  模型位于内置资源包 `resourcepacks/droppod_liberate`，仅在加载解放斗士时启用。
  解放斗士的贴图为保留所有权利，因此资源包不含其任何像素：包内贴图的每个纹素都是
  `createliberate:entity/stratagem_materials` 中的坐标，由方块图集的 `paletted_permutations`
  来源在加载时取色。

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
