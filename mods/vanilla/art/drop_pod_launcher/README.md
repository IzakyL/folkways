# Drop pod launcher / 空投发射闸

The gate is a 1 × 1 × 1 block at the bottom of a vertical tube. OBJ coordinates
are X right, Y up, −Z forward, in block units. The frame origin is its bottom
centre. A seated pod has origin `(0, 1, 0)` and hatch facing −Z.

| Part | Pivot in frame coordinates | Local rotation | Closed / open |
| --- | --- | --- | --- |
| Frame | `(0, 0, 0)` | None | — |
| Leaf | `(-0.48, 0.91, 0)` | +Z | 0° / −90° |
| Opposite leaf | `(0.48, 0.91, 0)` | Local +Z | 0° / −90° |
| First clamp | `(0.445, 1, -0.445)` | +Y | 0° / +90° |

For the opposite leaf rotate the first leaf's pivot and local basis 180° about
+Y (equivalent to mirroring the opening arrangement). Apply the −90° opening
rotation about its own local +Z before the yaw. Instantiate the remaining
three clamps with yaw offsets 90°, 180°, and 270° about +Y, rotating both the
pivot and the local basis. Apply the +90° release rotation in local space,
then yaw and translate. Only one OBJ of each moving part is exported.
Clamps rise at most 0.23 blocks above the frame.

空投发射闸位于竖直发射管底部，为 1 × 1 × 1 格方块。
OBJ 使用方块单位，X 向右、Y 向上、−Z 向前；框架原点位于底面中心。
停放时弹体原点为 `(0, 1, 0)`，舱门朝 −Z。

| 部件 | 框架坐标中的转轴位置 | 局部旋转轴 | 闭合 / 张开 |
| --- | --- | --- | --- |
| 框架 | `(0, 0, 0)` | 无 | — |
| 第一扇闸门 | `(-0.48, 0.91, 0)` | +Z | 0° / −90° |
| 对侧闸门 | `(0.48, 0.91, 0)` | 局部 +Z | 0° / −90° |
| 第一只夹爪 | `(0.445, 1, -0.445)` | +Y | 0° / +90° |

对侧闸门由第一扇的转轴和局部坐标系绕 +Y 旋转 180° 得到（等效镜像开合）。
先绕自己的局部 +Z 旋转 −90°，再应用上述方位旋转和转轴平移。
其余三个夹爪则将第一只的转轴与局部坐标系分别绕 +Y 旋转 90°、180°、270°，
松开时先执行局部 +90° 转动，再应用方位旋转和平移。
每种活动部件仅导出一个 OBJ；夹爪最高伸出框架 0.23 格。

Regenerate / 重新生成：

```sh
/opt/blender-5.2.1-linux-x64/blender -b --python mods/vanilla/art/drop_pod_launcher/build_launcher.py
```
