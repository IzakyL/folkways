# 数据包、标签与资源库文件夹

[English](DATAPACKS.md) · 简体中文

> **预发布阶段：** 数据包格式、文件夹结构和标签 ID 仍可能随版本变化，更新后请重新核对本页。

## 资源库文件夹

服务器会把 `<游戏目录>/folkways/` 当作一个额外的数据包读取。这个数据包名为“Folkways 资源文件夹”，始终启用；其中的文件以 `local` 命名空间载入，不会与其他数据包的 ID 冲突。不同种类的文件放在各自的分类文件夹中：

| 分类 | 文件夹 | 数据包中的对应位置 | 内容 |
|---|---|---|---|
| `pattern` | `<游戏目录>/folkways/pattern/` | `data/<ns>/folkways/pattern/` | Starlark 建筑样式（`.star`） |
| `district` | `<游戏目录>/folkways/district/` | `data/<ns>/folkways/district/` | Starlark 区划种类（`.star`） |
| `ship` | `<游戏目录>/folkways/ship/` | `data/<ns>/folkways/ship/` | Starlark 舰船风格（`.star`） |
| `piece` | `<游戏目录>/folkways/piece/` | `data/<ns>/folkways/piece/` | 供样式拼接使用的结构构件（`.nbt`） |
| `blueprint` | `<游戏目录>/folkways/blueprint/` | `data/<ns>/folkways/blueprint/` | 整栋建筑，在“蓝图”页放置（`.nbt`） |
| `resident_model` | `<游戏目录>/folkways/resident_model/` | `data/<ns>/folkways/resident_model/` | 基岩版格式的居民模型 |
| `resident_skin` | `<游戏目录>/folkways/resident_skin/` | `data/<ns>/folkways/resident_skin/` | 玩家布局的皮肤（`.png`） |

- 文件夹可以多层嵌套。文件的 ID 是它在分类文件夹内的路径（去掉后缀）。例如 `<游戏目录>/folkways/blueprint/farm/barn.nbt` 的 ID 是 `local:blueprint/farm/barn`。
- 文件名可以使用任意字符，包括大写字母、空格和中文。资源 ID 只允许 `a-z 0-9 _ - .`，所以其他名字在内部会编码成以 `__utf8_` 开头的形式；书和选择列表中仍显示原名。本来就是小写的名字保持不变。
- 启动时会自动创建各分类文件夹。修改文件后执行 `/reload` 生效。
- `/folkways library`（需要管理员权限）会显示文件夹路径，点击即可打开；随后按分类列出各数据包载入的条目数，以及每个被拒绝的文件和原因。

### 玩家自己的文件夹

玩家客户端也会读取自己的 `<游戏目录>/folkways/`，但只用于建造：

- **样式和构件：** 玩家自己的文件会加到服务器提供的内容之中。如果 ID 与服务器的相同，以玩家的为准。
- **蓝图：** 显示在“蓝图”页的“我的文件夹”下，放置时上传到服务器；共享客户端文件会在服务器创建一份受管理的副本，单个文件上限为 2 MiB。
- **居民模型和皮肤只来自服务器。** 客户端会把服务器发来的内容缓存在 `<游戏目录>/folkways/.cache/resident_models/`，请勿手动修改这个缓存。

### 各分类的规则与上限

**`pattern`（`.star`）**
- 样式可在同一脚本中定义 `on_built(b)`，在建成后登记方块和设施。写入限于建筑及其紧邻范围，由区划建造的建筑则可写入整块地块或路段。`b.lot` 提供标记的地面格子，例如用于在 `facilities/` 下创建具名区域。绘制的设施可以通过 `site` 指定显示位置。它登记的都是普通设施，与建筑相互独立。如果样式用标签 `card` 标出了格子（例如门口），它所建设施的卡片就显示在第一个这样的格子上。撤销会还原账本中的改动，不拆除方块；状态路径 `buildings/<id>` 可撤销或重跑这份账本。重跑使用建成时保存的脚本和已加载的库源码，即使图纸改动或消失也不受影响。旧记录和快照超过样式源码上限的记录仍按原图纸 ID 查找脚本。建在船上时，`b.cells`、`b.find`、`b.box` 和 `b.local` 给出船自身的格子，`b.structure` 给出船的 UUID，`b.block_path` 的 realm 写作 `frame:<uuid>`。
- 绘制时提示未注册的方块 ID。显式缺失的方块不建造也不挖空；材料槽为空时，仍按部件名拒绝绘制；未注册的材料条目保留在一旁。
- 样式需要定义 `draw(site)`。没有 `draw` 的文件视为共享库，供其他样式用 `load()` 引用，例如 `load("folkways_vanilla:materials.star", "NAME")`。
  样式也可加载标准模块 `@std//math` 和 `@std//text`。
- 样式还可以设置 `knobs`、`lang`、`accepts`（例如 `["zone"]`、`["path"]` 或 `["socket"]`）、`phases`、`capture`、`detail` 和 `grain`。`detail = "bits"` 需要 Core 的 Chisels & Bits 联动。
  Vanilla 在内置数据包 `mod/folkways_vanilla:chiselsandbits` 中提供 `folkways_vanilla:pavilion` 等样式。
- 路径样式可声明 `way_limits` 供区划规划使用。可选的正整数项有 `minimum`（路径最短长度）、`grade_run`（每升高一格所需的水平格数）、
  `landing`（桥头引道范围）、`width_margin`（城墙最短长度超出墙厚的部分）、`wet_depth` 和 `wet_length`（涉水限制）。
- `mounts` 列出样式能挂在哪些表面上：`"floor"`、`"wall"`、`"ceiling"`（默认 `["floor"]`）。主体始终在 Y 轴朝上的局部坐标里画；
  `site.mount` 给出挂载方式，`site.anchors` 给出挂载格（局部坐标），`site.normal` 给出朝外的方向。Vanilla 的 `house_kit.star`
  提供 `attach()`，按挂载方式生成基座与垫脚、插墙梁与斜撑或天花板吊杆。不是普通地面时，每个实心方块都必须经由实心方块连到挂载格，
  其他方块必须贴着这样的方块，否则草图会被拒绝。
- 载入时最多执行 200,000 步 Starlark；绘制时间受 `blueprints.drawSeconds` 限制（默认 30 秒），包括原生适配。载入与绘制中的 Starlark 执行共用 Core 的脚本内存上限。
- 每次草图扫描的格数和体素总层数均受 `blueprints.maxBuildCells` 限制（默认 262,144 格）。
  成品草图的包围盒每边最多 1,024 格，总体积受 `blueprints.maxBlueprintVolume` 限制（默认 33,554,432 格）。
- 服务器发给每名玩家的内容有以下上限：
  - 每个样式 131,072 个字符；
  - 最多 256 个样式；
  - 总计 900,000 字节。
- 样式自身文本的翻译方式见 [CONTRIBUTING.zh-CN.md](CONTRIBUTING.zh-CN.md#翻译与建筑样式)。

- 舰船舱室接受 `"socket"`：它从所吸附接口前方的那一格向外绘制，`site.socket` 给出该接口的 `facing` 和 `type`（自由放置时为 `""`）。
  在船上，`site.hull` 提供 `sockets(type = None)`、`has(point)` 和 `frame`，并以船体代替地面：船体覆盖不到的列视为比场地低一格的平整甲板。
  舱室用标签 `socket:walk`、`socket:shaft`、`socket:redstone` 和 `socket:control` 标出自己的接口。

**`district`（`.star`）**
- 服务端的区划种类声明所属层（`base` 或 `right_of_way`）、参数、地块与街巷参数、角色对应的建筑样式模板、交叉样式及布局。
- 作为屏障而非道路的线状种类可设置 `network = False`；名为 `street` 的交叉声明指定自动规划的街巷如何穿过屏障。
- 通行权种类的 `pattern` 若接受路径，就沿涂抹带的中心线绘制：每一笔成为一条路径，在分叉处断开，并切成几十格一段，涂抹带宽度传给 `breadth` 指定的计数参数（默认 `width`）。`bridge` 指定跨越水面或空洞的样式，`bridge_knobs` 把桥的参数对应到种类自己的参数（道路的桥面沿用其路面），`fixed` 给出始终传给样式的参数值（物品参数写物品 ID），`requires` 列出该种类需要的模组，未安装时不提供该种类。基础种类的 `street` 样式若接受路径，街巷也这样绘制；`mounted_streets` 的 `floor_stair` 键指定挂载区划地面街道所用的区域样式。城墙作为一条连续路径绘制，路口以场地锚点的形式交给样式。交叉写作 `"self"` 时由通行权自己绘制交叉处（城墙在此建城门楼，放不下时留出缺口），另一侧照常保留道路。
- 通行权涂过其他区划时，只要求确认它自身涂抹带上的建筑。被切开的区划围绕它重新规划：已下单或已建的地块保持原位，除非其建筑挡路；剩下的每段街巷都仍连到道路。
- 区划引擎独立于现有区域和路径登记，保存涂抹的面与规划结果；区划可以涂在地面、崖壁和天花板上。布局在规划时使用 `place(role, per = N)`（每 N 块地分配一块，四舍五入）和加权的 `fill(weights)` 分配尺寸合适的角色。每块地、每段街道只下一次建造单，先街巷后地块；玩家之后清空的地块不会重建。只有居民已经能走到的地方才会动工。创造模式可以依次打印。基础种类可以通过 `street` 指定街巷样式。
- 基础种类还可以设置 `mounted_roles`（崖壁和天花板地块，以及挂载区划里小块地面地块的角色样式模板）、`mounted_lots`（它们的地块与街巷参数）和 `grading`（地块太陡时，在建筑下整出平台并把地块其余部分顺坡衔接到周围地面的样式；引擎以区域顶部传入平台高度，以 `west`、`east`、`north`、`south` 计数参数传入平台位置）。地块参数 `irregularity`（0 到 1）会让街巷错位转折、地块退到绿地之后、进深各不相同，并让建筑在地块内略有偏移。崖壁和天花板上的街道可通过 `mounted_streets` 声明（键为 `wall`、`stair`、`ladder`、`ceiling`），分别默认使用 `district_wall_walkway`、`district_switchback_stair`、`district_cliff_ladder` 和 `district_suspension_bridge`。过渡件由 `crossings` 中的 `cliff_transition`、`ceiling_transition` 指定，分别默认为 `district_cliff_transition` 和 `district_ceiling_transition`。
- 基础种类可改用 `field = "namespace:zone_kind"`，不划分地块、不规划街道。它将所有涂抹的朝上方块登记为一个区域设施，并将同名选择参数传给设施。修改区划会调整同一设施，删除区划则移除设施。
- 田地种类还可设 `fence`（沿田地边缘格绘制的图样，以路径标记）和 `street` 交叉口（栅栏门图样，以“门柱、门、门柱”三格路径标记）。栅栏门开在道路或铺装路面与边缘相接处，否则朝向最近的道路或据点；设施不包括栅栏和每道门往里的一小段通道。删除田地区划时会拆除栅栏。原版农场与林场使用 `district_field_fence` 和 `district_field_gate`。
- 原版模块提供居民区、农场、林场、道路、城墙、清场以及（安装 Create 时的）铁路种类。居民区自带风格参数，农场与林场分别选择作物和树种。参数不同的涂抹不会扩张现有区划。
- 建筑样式可静态声明 `footprint(width=(a,b), depth=(c,d), front="street")`，并以标签 `entry` 标记入口。

**`ship`（`.star`）**
- 舰船风格列出所含舱室 `modules`（接受接口的样式）、连接各类接口的 `connectors`（`walk`、`shaft`、`redstone`；控制输出由红石连接件接入）、
  舱室必须接通的接口类型 `required`，以及所需模组 `requires`。连接件是路径样式：首尾两点是两端接口，中间各点是船规划出的路线。
- Vanilla 的 `airship` 风格使用 `ship_cockpit`、`ship_engine`、`ship_cabin` 和 `ship_droppod`，由 `ship_corridor`、`ship_shaft` 和 `ship_redstone` 连接。

**`piece`（`.nbt`）**
- 原版结构文件，压缩或未压缩均可，每个上限 8 MiB。
- 样式通过 `template("ns:name", ...)` 使用构件。
- 构件和蓝图合计最多向玩家发送 256 个。

**`blueprint`（`.nbt`）**
- 蓝图可附带同名 `.star` 文件，定义 `on_built(b)`，使用与样式相同的建筑范围限制和可撤销账本。
- 载入时提示调色板中未注册的方块 ID。未加载的格子连同原始状态及数据保留在一旁，绝不当作空气。
- 原版结构文件，整体放置，不会被样式拼接。
- 放置时按 `blueprints.maxBuildCells` 和 `blueprints.maxBlueprintVolume` 检查尺寸。
- 使用建设选区工具中的“采集蓝图”可以把选中的区域按指定名字保存。服务器会同时写入 `<游戏目录>/folkways/blueprint/<名字>.nbt` 和 `<游戏目录>/folkways/piece/<名字>.nbt`。名字已被占用或文件超过 2 MiB 时会拒绝保存。采集的蓝图归创建者所有，在共享给殖民地前仅创建者可见；配套构件仍供样式使用。旧版散装文件和数据包蓝图是公开的只读库条目。

**`resident_model`（每个模型一个文件夹）**

```text
resident_model/<模型>/
  main.json              基岩版几何模型
  main.animation.json    至少包含一个动画
  textures/*.png         每张贴图各自成为一种外观
  folkways.json          可选
```

- `folkways.json` 可以设置：
  - 动画片段名 `idle_animation`、`walk_animation`、`work_animation` 和 `seated_animation`；
  - `leisure_animations`；
  - `weight`（被抽中的权重，默认 1）；
  - `fallback` 备用皮肤。
- 没有 `folkways.json` 时，默认片段名沿用 Yes Steve Model：`idle`、`walk`、`swing_hand`，以及 `ride` 或 `sit`。
- 外观 ID 为 `<ns>:model/<模型>/<贴图名>`。
- 模型通过 GeckoLib 渲染；客户端没有安装 GeckoLib 时显示备用皮肤。

**`resident_skin`（`.png`，可附 `.json`）**
- 使用玩家皮肤布局：正方形，宽度为 64 的整数倍（64、128……）。
- 同名的 `<名字>.json` 可以写 `{"arms": "slim", "weight": 2}`；不写时会根据像素自动判断细手臂还是粗手臂。
- 外观 ID 为 `<ns>:skin/<名字>`。
- 模型和皮肤共用同一份额度：单个文件上限 8 MiB，合计上限 32 MiB。

## 数据包注册表

以下是数据包注册表，在载入世界时读取，`/reload` 不会更新它们。

| 注册表 | 文件夹 | 内容 |
|---|---|---|
| `folkways_vanilla:resident_look` | `data/<ns>/folkways_vanilla/resident_look/` | 一种外观，可以是皮肤或模型 |
| `folkways_vanilla:resident_look_set` | `data/<ns>/folkways_vanilla/resident_look_set/` | 一组外观，殖民地可在“模型池”页选用 |
| `folkways_vanilla:resident_name` | `data/<ns>/folkways_vanilla/resident_name/` | 名字和姓氏，供“姓名池”页使用 |

```json
{"type": "skin", "texture": "mypack:textures/entity/farmer.png", "arms": "slim", "weight": 2}
```

- 外观用到的贴图和模型属于客户端资源，需要由资源包提供。
- 模型外观还需要 `geometry`、`animations`、`texture` 和一个 `fallback` 备用皮肤。
- 注册表外观与资源库文件夹中的外观 ID 相同时，以注册表为准。

```json
{"looks": ["mypack:farmer", "local:skin/farmers/wren"]}
```

```json
{"names": ["Ada", "Bram"], "surnames": ["Holt", "Ward"]}
```

- 每个名字 1–16 个字符，`surnames` 可省略。
- 新殖民地从所有姓名组合并后的列表中抽取。
- 要替换内置名字，覆盖 `folkways_vanilla:default` 即可。

## 其他数据文件

设施定义通过 `ui.card` 对象声明卡片元素，例如
`{"build": [{"flag": "enabled"}], "control": [{"button": "open"}]}`。建造侧容纳设置和建造信息，
控制侧容纳手动操作及其读数。两侧均按元素类型区分只读信息与交互控件。任一侧均可省略，默认为空列表。

| 文件 | 作用 |
|---|---|
| `data/<配方命名空间>/crafting_perks/<配方路径>.json` | 居民工匠拥有对应专长时，为某个配方返还材料或产出副产品，例如 `{"refund": true, "byproduct": "minecraft:wheat_seeds", "count": 1}`。没有对应文件的配方不会获得这些效果。 |
| `folkways_vanilla:gameplay/fishing_discoveries`（战利品表） | 钓鱼时的宝藏发现。稀有鱼专长抽取的是 `minecraft:gameplay/fishing`，修改该表同样生效。 |
| `folkways_core:colony_book`（配方） | 殖民之书的配方。 |

## 标签

内置标签都没有使用 `"replace": true`，数据包可以直接追加条目。样式和殖民地设置中的物品过滤器也接受任意 `#标签`。

**仓库与网络**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_core:store/allowed` | 方块 | 允许普通 `Container` 方块纳入为仓库 |
| `folkways_core:store/refused` | 方块 | 永不作为仓库，优先于所有联动和 `store/allowed` |
| `folkways_core:store/candidates` | 方块 | 客户端提示哪些方块可以纳入 |
| `folkways_core:network_access/take`、`/put`、`/craft` | 方块 | AE2、RS2 或 QIO 设备最多能做什么，再由**设施**中对应的设施卡片收窄（见 [INTEGRATIONS.zh-CN.md](INTEGRATIONS.zh-CN.md)） |

**居民与移动**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_core:no_footing` | 方块 | 居民永远不会站在这些方块上 |
| `folkways_core:climbable` | 方块 | 居民像梯子一样攀爬这些方块 |
| `folkways_core:fast_walk` | 方块 | 居民走在上面更快，寻路也按这个速度计时；默认包含 `minecraft:dirt_path`、`gravel`、`cobblestone`、`stone_bricks`、`bricks`、`smooth_stone` 及其台阶等铺路方块 |

**食物与心情**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_vanilla:resident_food` | 物品 | 殖民地食物设置的默认值，由 `resident_food_vanilla`、`_cookery` 和 `_farmers_delight` 组成 |
| `folkways_vanilla:unsafe_food` | 物品 | 永远不会被食用 |
| `folkways_vanilla:fine_meals` | 物品 | 吃到后心情提升 |
| `folkways_vanilla:food_groups/{meat,fish,stew,grain,vegetable,fruit}` | 物品 | 用于心情的饮食多样性；未加标签的食物算作“其他” |

**住房与用餐**

房间用途由数据包的 `folkways/room_use/*.json` 文件定义，包含锚点方块标签、功能件标签（`needs`）和服务的活动。美观与安全由场标签和临时源叠加。

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_core:housing/{storage,table,lighting}` | 方块 | 房间用途需要的功能件 |
| `folkways_core:field/<场>/<强度>` | 方块 | 局部美观与安全场源 |
| `folkways_vanilla:dining/tables` | 方块 | 餐桌 |
| `folkways_vanilla:dining/chairs` | 方块 | 座位；下半台阶始终算作座位 |

**耕作、采集与清场**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_vanilla:weeds` | 方块 | 农田开启清除杂草时清除 |
| `folkways_vanilla:flowers` | 方块 | 农田开启清除花朵时清除 |
| `folkways_vanilla:tillable_under_weeds` | 方块 | 清除杂草后可以耕地的地面 |
| `folkways_vanilla:forage` | 方块 | 采集工清理并收获的植物 |
| `folkways_vanilla:fallen_logs` | 方块 | 倒木，`#minecraft:logs` 之外的补充 |
| `folkways_vanilla:fallen_log_decorations` | 方块 | 清理倒木时一并清除的装饰 |
| `folkways_vanilla:husbandry_products` | 物品 | 屠宰时的额外掉落（屠夫专长） |

**战斗**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_vanilla:resident_enemies` | 实体类型 | 居民会主动攻击的生物，包含 `undead_resident_enemies` |
| `folkways_vanilla:patrol_targets` | 实体类型 | 巡逻队视为威胁的非敌对生物 |
| `folkways_vanilla:ignored_resident_enemies` | 实体类型 | 永不攻击，优先于以上两个标签 |
| `folkways_vanilla:luminous_targets` | 实体类型 | 像发光一样容易被发现 |

**建造与修复**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_core:prospectable_minerals` | 方块 | 勘探专长可能找到的矿石 |
| `folkways_core:prospecting_stone` | 方块 | 计入勘探的石头 |
| `folkways_core:field_fence` | 方块 | 田地栅栏可用的材料；重新涂抹或删除后栅栏不再经过的位置只拆除这些方块 |
| `folkways_vanilla:damage_control_excluded` | 方块 | 不记录到修复基准中 |

**扩展模组**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_vanilla:cookery_sickles` | 物品 | 森罗厨房联动中用于镰刀收获方式的镰刀 |

Folkways 还会读取 `c:foods`、`c:tools` 和 `c:tools/melee_weapon`。

## 配置文件

服务器设置位于各世界的 `serverconfig/`：

- `folkways_core-server.toml`
- `folkways_vanilla-server.toml`
- `folkways_core-create-server.toml`
- `folkways_vanilla-create-server.toml`
- `folkways_core-tacz-server.toml`
- `folkways_core-chiselsandbits-server.toml`

施工限制（`[blueprints]`）和建造工的 `perks.buildingHaste` 位于
`folkways_core-server.toml`。同一文件里还有 `navigation.fastWalkMultiplier`（默认 1.3，`folkways_core:fast_walk` 方块上的行走倍率），
以及区划表面设置 `districts.surfaceSmoothingRadius`（默认 3 格）和 `districts.surfaceCurvatureDegrees`（默认 30°）：
平滑后的表面弯折超过这个角度的涂抹格不参与规划。

`buildings.scripts` 控制建筑建成后脚本的执行：`ALL`（默认，全部）、
`SERVER`（仅数据包脚本）或 `OFF`（全部关闭）。

Core 的 `[scripts]` 设置适用于每次 Starlark 运行，包括加载的脚本库。
`allocationMiB` 默认为 64 MiB，在受保护的操作分配内存前检查预算。
`cumulativeAllocationMiB` 默认为 256 MiB，在支持线程分配统计的 JVM 上同时适用于脚本和草图绘制。
累计值包括运行期间已回收的内存。Folkways 的 Java 内置函数不计入累计值，Starlark 操作和回调仍计入。
超出任一上限都会返回脚本错误。

启动时的可选联动开关位于 `config/folkways_core-integrations.toml`，适用于客户端和服务器。

客户端设置位于 `config/`：`folkways_core-client.toml`、`folkways-windows.properties` 和 `folkways-drawing-settings.properties`。
