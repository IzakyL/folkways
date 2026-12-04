# Drop pod / 空降舱

The octagonal hull uses copper plate, brass hoops, a tapered crown and a wooden
lining. The two OBJ files use Minecraft block units: X right, Y up, −Z forward.

- Body origin: centre of its bottom face.
- Hatch origin: centre of the bottom hinge, on the X axis.
- Hatch attachment in body coordinates: `(0, 0.10, -0.445)`.
- Closed: 0°; fully open: −90° about +X (equivalently +90° about −X).
  Apply the rotation in hatch-local space, then translate by the attachment point.

八边形舱体使用铜板、黄铜箍、收窄的鼻锥和木质内衬。OBJ 使用 Minecraft 方块单位，
X 向右、Y 向上、−Z 向前。舱体原点为底面中心；舱门原点位于底部 X 轴铰链中心，
在舱体坐标中的位置为 `(0, 0.10, -0.445)`。闭合为 0°，全开为绕 +X 旋转 −90°。
先在舱门局部空间旋转，再平移到铰链位置。

Regenerate / 重新生成：

```sh
/opt/blender-5.2.1-linux-x64/blender -b --python mods/vanilla/art/drop_pod/build_drop_pod.py
```
