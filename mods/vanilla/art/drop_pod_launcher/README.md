# Drop pod launcher / 空降舱发射器

The open brass frame uses Minecraft block units: X right, Y up, −Z forward.
The frame origin is its bottom centre. The docked pod origin in frame
coordinates is `(0, 0, 0)` and its hatch faces −Z.

| Part | Pivot in frame coordinates | Rotation | Closed / open |
| --- | --- | --- | --- |
| Right clamp | `(0.59, 1.28, 0)` | +Y | 0° / +90° |
| Left clamp (copy) | `(-0.59, 1.28, 0)` | +Y | 180° / 270° |
| Lid | `(0, 2.91, 0.61)` | +X | 0° / +105° |

Apply rotations in each part's local space before translating to its pivot.
The left clamp is the right clamp rotated by 180° about +Y in its closed pose.
Only the frame, one clamp and the lid are exported; the pod is rendered separately.

开放式黄铜发射架使用 Minecraft 方块单位：X 向右、Y 向上、−Z 向前。
架体原点为底面中心；停放弹体在架体坐标中的原点为 `(0, 0, 0)`，舱门朝 −Z。

| 部件 | 架体坐标系中的转轴位置 | 旋转轴 | 闭合 / 张开 |
| --- | --- | --- | --- |
| 右夹钳 | `(0.59, 1.28, 0)` | +Y | 0° / +90° |
| 左夹钳（复制） | `(-0.59, 1.28, 0)` | +Y | 180° / 270° |
| 顶盖 | `(0, 2.91, 0.61)` | +X | 0° / +105° |

先在各部件局部空间旋转，再平移到转轴位置。
左夹钳为右夹钳绕 +Y 转 180° 后的闭合姿态。
仅导出架体、一只夹钳和顶盖；弹体由渲染器单独绘制。

Regenerate / 重新生成：

```sh
/opt/blender-5.2.1-linux-x64/blender -b --python mods/vanilla/art/drop_pod_launcher/build_launcher.py
```
