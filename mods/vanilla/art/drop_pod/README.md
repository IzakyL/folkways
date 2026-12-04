# Drop pods / 空降舱

All variants use a 1 × 1 × 2 block envelope with an octagonal body, a tapered
crown and a bottom buffer ring. OBJ coordinates are X right, Y up, −Z forward,
in block units. The body origin is its bottom centre.

| Variant | Hatch OBJ | Hatch pivot (body space) | Closed / open |
| --- | --- | --- | --- |
| `crew_pod` | `crew_pod_hatch` | `(0, 0.10, -0.445)` | 0° / −90° about +X |
| `bombard_shell` | None | — | — |
| `emplacement_pod` | `emplacement_pod_hatch` | `(0, 0.10, -0.445)` | 0° / −90° about +X |
| `armory_pod` | `armory_pod_hatch` | `(0, 0.10, -0.445)` | 0° / −90° about +X |

The three hatch exports have identical meshes and UVs, but each has its own
MTL pointing at its body's 64 × 64 atlas. Apply rotation in hatch-local space
before translating to the pivot. The closed envelope includes the attached
hatch; the open hatch acts as a step outside the envelope.

全部变体采用 1 × 1 × 2 格的八边形舱体、收窄的鼻锥和底部缓冲环。
OBJ 使用方块单位，X 向右、Y 向上、−Z 向前；舱体原点位于底面中心。

| 变体 | 舱门 OBJ | 舱体坐标中的铰链位置 | 闭合 / 张开 |
| --- | --- | --- | --- |
| 载人舱 | `crew_pod_hatch` | `(0, 0.10, -0.445)` | 绕 +X 旋转 0° / −90° |
| 炮击弹 | 无 | — | — |
| 布防舱 | `emplacement_pod_hatch` | `(0, 0.10, -0.445)` | 绕 +X 旋转 0° / −90° |
| 军械舱 | `armory_pod_hatch` | `(0, 0.10, -0.445)` | 绕 +X 旋转 0° / −90° |

三种舱门的网格及 UV 完全相同，分别导出 OBJ 和 MTL，使用各自舱体的 64 × 64 贴图。
先在舱门局部空间旋转，再平移到铰链位置。闭合时舱门不超出方块边界，打开后可充当踏板。

Regenerate / 重新生成：

```sh
/opt/blender-5.2.1-linux-x64/blender -b --python mods/vanilla/art/drop_pod/build_drop_pod.py
```
