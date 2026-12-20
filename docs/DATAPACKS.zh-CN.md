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

- **样式、区划和构件：** 玩家自己的文件会加到服务器提供的内容之中。如果 ID 与服务器的相同，以玩家的为准。
- **蓝图：** 显示在“蓝图”页的“我的文件夹”下，放置时上传到服务器；共享客户端文件会在服务器创建一份受管理的副本，单个文件上限为 2 MiB。
- **居民模型和皮肤只来自服务器。** 客户端会把服务器发来的内容缓存在 `<游戏目录>/folkways/.cache/resident_models/`，请勿手动修改这个缓存。

### 建筑编辑器

在**蓝图**页打开**建筑编辑器**，左侧默认显示**层级树**。从**视图**菜单可以重新打开层级树，也可以打开
**检查器**、**方块统计**或 **AI 智能体**。拖动标题栏可移动窗口。镜头操作同俯瞰，按 F 查看全景，按 ? 查看快捷键。

在顶栏打开**目录**，将样式或蓝图拖到地面或已有部件的某个面上。也可以点击模板直接放置第一个部件。
此后点击模板，部件会跟随指针，单击即可放下。按 R 旋转，按住 Shift 连续放置，按 Esc 或右键取消。
选中部件后，拖动箭头可沿各轴移动，拖动面上的方块柄可调整尺寸。**编辑**菜单提供**撤销**（Ctrl+Z）、
**复制**（Ctrl+D）和**删除**（Del）。

打开**文件** → **整图脚本**，可以看到 Starlark 中记录各个部件及其位置的 `instance` 调用。
可以直接编辑自己的本地脚本。游戏自带和数据包提供的模板为只读。点击**从模板新建**可编辑草稿，
也可以从**文件** → **新建样式**开始设计。点击**预览**查看修改结果。

顶栏的**保存**会把 Starlark 脚本（`.star`）写入本地 `pattern` 或 `district` 文件夹，资源使用 `local` 命名空间。
在源码和整图脚本窗口中，点击**保存脚本**即可保存。保留原名可更新当前打开或刚保存的本地文件，换个新名字可另存一份。
要导出成品方块，点击**文件** → **导出蓝图**，在本地 `blueprint` 文件夹中新建 `.nbt` 文件。

空闲传动轴和 RS2 接口与飞艇舱室共用布线逻辑。两个编辑器中都可以在**图层**里打开**管线**（或按 X），
让其他方块变为半透明，透过墙体查看线路。

样式可定义 `handles(site)`，返回从整数参数名到不同控制点的字典，坐标相对于选区锚点。
打开区划预览时，镜头会自动对准整块样地。拖动边缘的控制柄可调整大小。选择**划出排除区域**，在地面上拖动即可排除或恢复格子。
**种子**决定区划布局。点击**换种子**可重新生成布局，也可以撤销这次更改。若区划包含地块，预览还会显示街道与地块，并按地块用途和权重选择建筑。
单击地块可**锁定**其建筑，或**换栋建筑**。在「示例建筑」中可以按用途选择建筑，也可以隐藏建筑来编辑被遮挡的格子。
这些选择仅影响预览。
区划副本可用 `pattern_namespace` 指定相对样式名所属的原始数据包命名空间。要在实际区划使用，需将文件装到服务器并重新加载。

### 各分类的规则与上限

**`pattern`（`.star`）**
- 样式需要定义 `draw(site)`。没有 `draw` 的文件视为共享库，供其他样式用 `load()` 引用，例如 `load("folkways_vanilla:materials.star", "NAME")`；
  也可加载标准模块 `@std//math` 和 `@std//text`。
- 样式可定义 `on_built(b)`，在建成后登记建筑周边的普通方块和设施（`b.lot` 提供标记的地面，标签为 `card` 的格子承载所建设施的卡片）。
- 绘制时提示未注册的方块 ID，这些方块不会建造。
- 样式还可以设置 `knobs`、`lang`、`accepts`（例如 `["zone"]` 或 `["path"]`）、`phases`、`capture`、`detail` 和 `grain`。`detail = "bits"` 需要 Core 的 Chisels & Bits 联动。
  Vanilla 在内置数据包 `mod/folkways_vanilla:chiselsandbits` 中提供 `folkways_vanilla:pavilion` 等样式。
- 路径样式可声明 `way_limits`（最短长度、坡度、桥头引道、涉水）供区划规划使用。
- `mounts` 列出样式能挂在哪些表面上：`"floor"`（默认）、`"wall"`、`"ceiling"`。主体始终朝上绘制；`site.mount`、`site.anchors`
  和 `site.normal` 描述挂载方式，Vanilla 的 `house_kit.star` 提供生成支撑的 `attach()`。挂载的草图必须连到挂载格。
- 载入和绘制有步数、时间（`blueprints.drawSeconds`）和内存上限，草图有尺寸上限（`blueprints.maxBuildCells`、`blueprints.maxBlueprintVolume`），
  服务器发给每名玩家的样式源码也有总量上限。
- 样式自身文本的翻译方式见 [CONTRIBUTING.zh-CN.md](CONTRIBUTING.zh-CN.md#翻译与建筑样式)。

- 舰船舱室定义 `ports(site)`，返回 `port(id, type, face, at, spin = "any")` 的列表。ID 在舱室内唯一；
  `type` 为 `walk`、`shaft`、`chain`、`ae2`、`rs2`、`mount` 或 `hoist`
  （弹药提升井，与 `mount` 一样直接接通，不参与布线）。
  `face` 为向外的方向，`at` 为舱室边界的 `point(x, y, z)`，相对于与 `draw(site)` 相同的朝北原点。
  两个函数均可读取参数。例如 `port("door", "walk", "south", point(0, 0, 0))`。接通的墙壁共用一层。
  传动接口可声明 `spin` 为 `clockwise`（顺时针）或 `counter-clockwise`（逆时针），以从舱外看向接口为准；
  默认值 `any` 不限制方向。
  在舱室方块上使用 `rotation_source` 和 `rotation_consumer` 标签即可启用传动网络检查。
  带 `terminal` 标签的空频率红石链接接收器无线连接到同船最近的带 `helm` 标签的不记名打字机。

**`district`（`.star`）**
- 服务端的区划种类声明所属层（`base` 或 `right_of_way`）、参数、地块与街巷参数、角色对应的建筑样式模板、交叉样式及布局；
  布局用 `place(role, per = N)` 和加权的 `fill(weights)` 分配角色。
- 通行权种类的 `pattern` 若接受路径，就沿涂抹带的中心线绘制，涂抹带宽度传给 `breadth` 指定的参数。`bridge` 和 `bridge_knobs`
  选择跨越水面或空洞的样式，`fixed` 传入固定参数值，`requires` 列出该种类需要的模组。作为屏障的线状种类（如城墙）可设置
  `network = False`，并用 `crossings`（`street` 交叉，或写作 `"self"` 由自己绘制）声明道路如何穿过。
- 基础种类可以用 `street` 指定街巷样式，用 `mounted_roles`、`mounted_lots`、`mounted_streets` 设置崖壁和天花板上的地块与街道，
  用 `grading` 处理太陡的地块，并可设置地块参数 `irregularity`。Vanilla 的默认值是它的 `district_*` 样式。
- 基础种类可改用 `field = "namespace:zone_kind"`：在涂抹的地面上建一个区域设施，同名参数传给设施，可选用 `fence` 样式和 `street` 栅栏门交叉围起来。
- 原版模块提供居民区、农场、林场、道路、城墙、清场以及（安装 Create 时的）铁路种类。
- 建筑样式可静态声明 `footprint(width=(a,b), depth=(c,d), front="street")`，并以标签 `entry` 标记入口。

**`ship`（`.star`）**
- 舰船风格声明舱室样式 `modules` 与所需模组 `requires`。
- `modules` 可以是样式名称列表，也可以是字典，例如 `{"ship_cabin": [], "ship_workshop": ["create"]}`。
  字典中的舱室仅在其列出的所有模组均可用时提供。风格和舱室的模组要求均需对应模组已加载；对于 Core 的可选联动，还需启用对应联动。
- Vanilla 的 `airship` 风格需要 Create、Sable 和 Create Simulated，使用 `ship_cockpit`、`ship_power`、`ship_cabin`、`ship_corridor`、`ship_conservatory`、`ship_fin`、`ship_reverser` 和 `ship_droppod`；加载 Create Aeronautics（`aeronautics`）时还有 `ship_engine` 和 `ship_lift`。
- 拼装硬式飞艇时，`ship_keel` 可连接驾驶舱并提供两个带传动轴的挂点。`ship_tail` 可接到 `ship_envelope` 尾端的挂点。
  `ship_envelope` 和 `ship_nacelle` 需要 Create Aeronautics。

**`piece`（`.nbt`）**
- 原版结构文件，压缩或未压缩均可，每个上限 8 MiB。
- 样式通过 `template("ns:name", ...)` 使用构件。
- 构件和蓝图合计最多向玩家发送 256 个。

**`blueprint`（`.nbt`）**
- 原版结构文件，整体放置，不会被样式拼接；放置时按 `[blueprints]` 上限检查尺寸。
- 蓝图可附带同名 `.star` 文件，像样式一样定义 `on_built(b)`。
- 使用建设选区工具中的“采集蓝图”可以把选中的区域在服务器上同时保存为蓝图和构件，上限 2 MiB。采集的蓝图在共享给聚落前仅创建者可见；数据包蓝图公开且只读。

**`resident_model`（每个模型一个文件夹）**

```text
resident_model/<模型>/
  main.json              基岩版几何模型
  main.animation.json    至少包含一个动画
  textures/*.png         每张贴图各自成为一种外观
  folkways.json          可选
```

- `folkways.json` 可以设置动画片段名 `idle_animation`、`walk_animation`、`work_animation` 和 `seated_animation`，以及 `leisure_animations`、
  `weight`（被抽中的权重，默认 1）和 `fallback` 备用皮肤。没有它时，片段名沿用 Yes Steve Model：`idle`、`walk`、`swing_hand`，以及 `ride` 或 `sit`。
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
| `folkways_vanilla:resident_look_set` | `data/<ns>/folkways_vanilla/resident_look_set/` | 一组外观，聚落可在“模型池”页选用 |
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
- 新聚落从所有姓名组合并后的列表中抽取。
- 要替换内置名字，覆盖 `folkways_vanilla:default` 即可。

`folkways:trait` 注册表从 `data/<ns>/folkways/trait/*.json` 读取人类居民的特质，每位居民抽取两个相容的特质。例如：

```json
{"translation":"mypack.trait.careful","modifiers":[{"op":"multiply","stat":"folkways_core:work_speed","value":0.95}],"weights":{"comfort":1.2},"excludes":["folkways_vanilla:easygoing"]}
```

`modifiers` 调整居民的数值或标志，可限定工种或活动；`weights` 调整聊天、追求舒适等行为倾向；`excludes` 和 `compatibility` 决定特质如何搭配。

Talk 的 `folkways_talk:persona` 注册表从 `data/<ns>/folkways_talk/persona/*.json` 读取附加人设，仅影响 AI 台词。
`match` 按外观 ID、名字或两者选择居民，匹配最好的一项生效：

```json
{"match":{"look":"mypack:resident","name":"青禾"},"priority":100,"description":"说话温和，称呼亲切。"}
```

`folkways:immigration` 注册表从 `data/<ns>/folkways/immigration/*.json` 读取移民要求。聚落人口达到 `population` 的条目全部生效，
设定 `average_mood`、`average_bedroom_grade`、`average_bed_safety`、`average_bedroom_comfort` 等全聚落的最低要求。空床和存粮始终必需。
Vanilla 提供 `founding`、`hamlet`、`village` 和 `town`。

```json
{"population":10,"average_mood":55,"average_bed_safety":2}
```

## 其他数据文件

设施定义通过 `ui.card` 声明卡片，例如
`{"build": [{"flag": "enabled"}], "control": [{"button": "open"}]}`：建造侧放设置，控制侧放手动操作和读数。
任一侧均可省略；可选的 `ui.places` 偏移可以移动卡片。

| 文件 | 作用 |
|---|---|
| `data/<配方命名空间>/crafting_perks/<配方路径>.json` | 居民工匠拥有对应专长时，为某个配方返还材料或产出副产品，例如 `{"refund": true, "byproduct": "minecraft:wheat_seeds", "count": 1}`。没有对应文件的配方不会获得这些效果。 |
| `folkways_vanilla:gameplay/fishing_discoveries`（战利品表） | 钓鱼时的宝藏发现。稀有鱼专长抽取的是 `minecraft:gameplay/fishing`，修改该表同样生效。 |
| `data/<ns>/folkways/camp/<id>.json` | 敌对营地模块定义：各阶段从带权重的建筑 `pattern` ID 池中抽取模块。`biomes` 指定生物群系 ID 或标签，`mobs` 和 `loot` 设置刷怪笼和战利品箱内容，`shallowWater` 允许浅水选址。 |
| `folkways_core:colony_book`（配方） | 聚落之书的配方。 |

## 标签

内置标签都没有使用 `"replace": true`，数据包可以直接追加条目。样式和聚落设置中的物品过滤器也接受任意 `#标签`。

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
| `folkways_core:no_footing` | 方块 | 居民永远不会站在这些方块上或攀爬它们 |
| `folkways_vanilla:kitchen/appliance_tops` | 方块 | 居民不会站在这些厨具顶部 |
| `folkways_core:climbable` | 方块 | 居民像梯子一样攀爬这些方块 |
| `folkways_core:fast_walk` | 方块 | 居民走在上面更快，因此偏爱这些方块；默认包含常见铺路方块 |

**食物与心情**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_vanilla:resident_food` | 物品 | 聚落食物设置的默认值，由 `resident_food_vanilla`、`_cookery` 和 `_farmers_delight` 组成 |
| `folkways_vanilla:unsafe_food` | 物品 | 永远不会被食用 |
| `folkways_vanilla:fine_meals` | 物品 | 吃到后心情提升 |
| `folkways_vanilla:food_groups/{meat,fish,stew,grain,vegetable,fruit}` | 物品 | 用于心情的饮食多样性；未加标签的食物算作“其他” |

**空间与用餐**

空间由数据包的 `folkways/space/*.json` 定义。`region` 为 `enclosed`（从锚点方块标签 `anchor` 找出，功能件标签写在 `needs`）、
`facility`（按 `delegation` 指定绘制的设施种类）或 `excavation`；`serves` 列出受益的工种、活动或用途；`criteria` 列出具名的世界评分项，
可带参数，例如 `{"scorer":"light","minimum":8}`。Vanilla 提供卧室、餐厅、厨房、娱乐、工坊、铁匠铺、农田、牧场和矿场空间。

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_core:housing/{storage,table,lighting}` | 方块 | 房间用途需要的功能件 |
| `folkways_core:field/<场>/<强度>` | 方块 | 局部舒适（`comfort`）与安全（`safety`）场源 |
| `folkways_core:field/noisy_workstations` | 方块 | 在这些方块完成工作会产生临时噪声 |
| `folkways_vanilla:dining/tables` | 方块 | 餐桌 |
| `folkways_vanilla:dining/chairs` | 方块 | 座位；下半台阶始终算作座位 |

**耕作、采集与清场**

| 标签 | 类型 | 作用 |
|---|---|---|
| `folkways_vanilla:weeds` | 方块 | 农田开启清除杂草时清除 |
| `folkways_vanilla:compostable_seeds` | 物品 | 只有带此标签且可播种的物品（默认种子和树苗）才可堆肥 |
| `folkways_vanilla:flowers` | 方块 | 农田开启清除花朵时清除 |
| `folkways_vanilla:tillable_under_weeds` | 方块 | 清除杂草后可以耕地的地面 |
| `folkways_vanilla:soil_to_prepare` | 方块 | 即使原版锄头无法耕作，居民也会将其整理为耕地的天然土壤 |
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
| `folkways_core:field_fence` | 方块 | 田地栅栏可用的材料，也是拆除栅栏时拆掉的方块 |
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
- `folkways_hostile_camps-server.toml`
- `folkways_core-create-server.toml`
- `folkways_vanilla-create-server.toml`
- `folkways_core-tacz-server.toml`
- `folkways_core-chiselsandbits-server.toml`

施工限制（`[blueprints]`）、建造工的 `perks.buildingHaste`、铺装路面速度 `navigation.fastWalkMultiplier` 以及 `[districts]` 下的区划表面设置位于
`folkways_core-server.toml`。`buildings.scripts` 选择执行哪些建筑建成后脚本（`ALL`、`SERVER` 或 `OFF`），`[scripts]` 限制每次 Starlark 运行可分配的内存。

启动时的可选联动开关位于 `config/folkways_core-integrations.toml`，适用于客户端和服务器（见[模组联动](INTEGRATIONS.zh-CN.md#关闭联动)）。

客户端设置位于 `config/`：`folkways_core-client.toml`、`folkways-windows.properties` 和 `folkways-drawing-settings.properties`。

Talk 的 `folkways_talk-client.toml` 设置 AI 模式是否回退到模板，以及等待生成的时长。
