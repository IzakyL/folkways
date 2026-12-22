# 架构

[English](ARCHITECTURE.md) · 简体中文

本页概述 Folkways 的核心机制：每个机制回答什么问题、归哪个包、和别的机制怎么衔接。细节以代码和 Javadoc 为准。
玩家可见的行为见 [README](README.zh-CN.md)，升级承诺见[存档兼容性](CONTRIBUTING.zh-CN.md#存档兼容性)。

**世界是唯一的事实来源。** 每个机制都尽量每次从世界读状态，只存世界里读不出来的东西：玩家的意图（谁拥有什么、
设施怎么定义、区划怎么规划）和派生的缓存。派生物（贡献、节点、路网点）一律不进存档，启动时由来源重新发布。

## 三层基础

| 层 | 基本单位 | 一句话 | 包 |
|---|---|---|---|
| 编排 | `Node`（节点） | 居民工作的最小一步 | `core/work`、`core/plan` |
| 交互 | `Control`（控件）= `Signal` \| `Port` \| `Motion` | 和世界交互的最小单位 | `core/facility/api/control` |
| 玩法 | `Facility`（设施：方块 / 路线 / 区域） | 玩法的基本单位 | `core/facility`、`core/front` |

上层用下层：设施通过控件读写世界，通过提交节点让居民干活。

### 节点

```java
interface Node { NodeSpec spec(); … }   // 在哪里做、谁能做、需要什么、产出什么、工作量多少

colony.submit(owner, dimension, work, ended);
colony.withdraw(owner, node);
```

- 节点是暂态的，不进存档。**谁提交，谁负责**：重启后由提交域（区域的 presence、施工、损害管制……）重新提交。
  可选的设施 UUID 标记工作属于哪个设施。
- 计划器（`core/plan`）把居民的需求、工作坊和节点组合成每个居民的工作计划；节点只声明自己的条件，
  不知道是谁、按什么顺序来做。
- `NodeKinds` 注册可由脚本经状态树路径 `nodes/<名>` 直接创建的节点类型。

### 控件

```java
sealed interface Control permits Signal, Port, Motion { WorldPos anchor(); String part(); }

interface Signal extends Control { … }   // 拉杆、按钮、红石输入：写值、脉冲、反馈
interface Port<R> extends Control { … }  // 箱子、流体槽、AE2/RS2 网络：存入、取出
interface Motion extends Control { … }   // 可驱动的运动部件
```

控件没有含义，也不跨 tick 保存：每次都由适配器注册表（`Controls`、`Ports`）从世界里的方块、能力和实体重新解析，
同一个位置由优先级高的适配器决定。原版方块的适配器在 `core/shell/neoforge`，集成的在各自的 `core/shell/<集成>`。
控件只是候选，被某个设施按名字引用后才有意义。

### 设施

```java
interface Facility {
    Map<String, Reading> readings(level);
    Optional<Component> invalidReason(level);          // 当前为什么不能工作
    List<Contribution> projections(level, readings);   // 对别的系统的影响
    Card card();                                       // 提供哪些操作
    …
}
```

设施不一定是方块，农田区域和施工工地都是设施。显示位置、卡片和信息都由设施自己声明，各种来源都通过 `Operating`
提供卡片，所以卡片在哪种设施上都一样用。`Facilities.at` 找出覆盖某个位置的可见设施，点选方块打开卡片就靠它。

新玩法就是一种设施：通过控件读写世界，通过提交节点让居民干活，通过贡献影响别的系统。

- **状态以世界为准。** 设施只看自己涉及的方块和读数。它们缺失或不对时，设施给出 `invalidReason`，不提交节点、
  不产出贡献，但仍然登记着，原因消失后自动恢复。规程失败后重新提交，按新的读数重新规划。
  绘制的设施只有在卡片上删除，或由 AI 智能体、脚本显式删除时才会消失。
- **操作人员。** 除了工种条件，设施的工作还须通过两个独立的 UUID 白名单：设施到居民、居民到设施；空名单表示不限。
- **形状与来源。** 玩家把设施画成方块、点、路线或区域（`Claimed`）；种类由 `Delegation` 声明，玩法由 `HoldingKind` 提供。
  设施还来自玩家或 AI 智能体的定义（`DefinedFacilities`）、直接从方块认出的工作站（`Prefabs`），以及矿车、列车、
  施工订单等实体或服务（`RuntimeFacilities`）。
- **物流路线与控件写入。** 物流路线只由设施声明，不从方块摆放识别；写入控件只在规程运行中发生。
  每次写入都由居民或直接听令的动物执行。搭乘设施的居民可以操作当前位置够得着的控件。
  其余写入交给覆盖该控件的岗位上的居民，或纳入聚落计划。核对读数无需操作员。
- **脚本。** 玩家定义的设施，玩法决策写在它的 Starlark 脚本里。Starlark 跑得太慢的运算放进 Java 内置函数，
  脚本需要的世界数据以主线程取得的读数传入。

**贡献。** `Facilities` 按 `Contribution` 的类型分发到各自的通道：

```java
sealed interface Contribution {
    record Hop(…)        // → 寻路的跳跃边；Keepout、Closure、Obstacle 也影响寻路
    record Protection(…) // 禁止居民破坏这些方块
    record Lane(…)       // → 由机械完成的搬运边
    record Workshop(…)   // → 计划器可用的工作坊
    record Field(…)      // → 环境场的源
    …
}
```

每个通道都是一个 `core/base/Published<T>`：来源每次发布都整组替换，发布空列表就是撤回。里面的东西都不进存档，
所以贡献每次重建而不是恢复。脚本写在 `fields/<名>`、`nodes/<名>` 下的条目是所属设施的声明，走同样的通道。

### 聚落的玩法作用域

玩法模块通过 `Declaring.colony` 声明每个聚落的作用域，可以只在有东西用到它时启用（`ColonyContext.activeWhileHeld`、
`activeWhileKept`、`activeWhileStores`、`activeWhileLicensed`）。休眠的作用域保留可读取的共享服务，但不做工作；
停用时撤回它的工作和发布的内容。

## 建在三层之上的系统

### 寻路与路网

`core/travel` 为每个聚落维护一张路网（`WayGraph`）：`Waypoints` 在居民走过的地方撒点并连边，`Roaming` 负责探索和裁剪。
设施的贡献加入跳跃边、改变边能不能走。边按真实步行速度计时，在 `folkways_core:fast_walk` 标签的方块上更快，
所以居民偏爱走铺过的路；方块变化会撤销受影响的边。

规划器按路网的连通区域分配工作，居民只在自己所在的区域内干活和搬运物资。跨区域通道一旦接通，两地就合为一区。
通道中断后，规划器会等待一小段时间再拆分区域，以免短暂的中断打乱计划。受小队指挥的居民需要个人补给时，
会自行前往本区域内最近的有货仓库取用。区域内没有存货时，需求会保持未满足状态。

### 小队与命令

在 `core/command/combat/group` 中，`UnitGroup` 保存小队 ID、成员名单、阵型和队员乘坐的载具。
`UnitGroups.form` 只编队，不下令。选中的成员恰好组成一支现有小队时，沿用该队，否则将选中的成员转入新小队。
只有主动解散小队或最后一名成员离队时，才会删除小队。

小队一次接受一条命令。`GroupCommand` 分别跟踪每名队员的执行进度，一人受阻时，其他队员仍可前往下一个路径点。
`AreaLoot` 将搜刮目标分给各个队员，同一目标一次只交给一人。命令结束后，小队回到待命状态，
小队卡可以显示命令结束的原因（`EndReason`）。

### 施工与图纸

`core/build` 把图纸变成世界里的方块。图纸包括蓝图（截取或上传的结构）和样式（pattern）：用 Starlark 写的 CGA 风格形状文法，
由 `core/build/draft` 解释并贴合地形；内置风格在 Vanilla 的 `folkways/pattern/` 下。`BuildOrders` 和 `BuildSite`
把图纸拆成节点交给建筑工，创造模式下 `CreativePrinting` 直接放方块。损害管制（`MaintenanceOrders`）按记录的基准修复，
建成的施工默认会得到一个损害管制区域。`Buildings` 为每次建成的施工留一条轻量记录，供图纸的 `on_built` 脚本使用，
脚本的改动可以撤销和重跑。

**建筑编辑器**和**飞艇编辑器**共用独立场景中的全屏俯瞰镜头，窗口可以拖动，叠加层可以逐一开关。建筑编辑器的**层级树**
将预览中的形状与生成它们的 Starlark 调用关联起来。`ShapeEdits` 可以修改字面量，或为作用域追加变换。
当同一处调用生成多个形状时，必须选中**共享调用**才能一起修改。`KnobEdits` 将参数改动写回默认值。
编辑器会拒绝有歧义的操作并说明原因。

选中的样式和整体设计各有独立的源码窗口。**整图脚本**用 `instance` 放置部件，也可以用 `attach` 对接具名端口，
用 `route` 为选定的端口布线。编辑器在保存整图脚本前重放脚本并核对预览结果。`DesignSource` 只在能原样还原源码时
拆出各个部件，其他自定义脚本会整体保留。玩家也可将成品导出为蓝图。
`DesignPreview` 在平地上试排地块，只有当前绘制请求的结果能刷新预览。区划涂抹范围和种子保留在本次会话的撤销记录中。
实际施工和区划发展仍读取世界。

玩家向 AI 智能体提问时，智能体通过 `run(script)` 从 `client/view` 读取快照，可将建议写入 `client/scratch/design`。
试用建议前，编辑器会核对版本。编辑器中的提问无法确认对世界的改动。

### 舰船舱室

`core/build/ship` 将舱室通过接口直接拼成舰船。舰船风格（`folkways/ship/`）声明舱室样式及所需模组。

```java
record Room(UUID id, ResourceLocation pattern, CompoundTag knobs, BlockPos origin, Rotation rotation)
record RoomPort(String id, String type, Direction face, BlockPos at, Spin spin)
record ShipAssembly(List<Room> rooms, List<Join> joins, List<Net> nets)  // 连接记录两端舱室及接口的 ID
```

- **吸附**：同类接口的格子重合、朝向相反才可连接。已连接的两个舱室仅允许在一层共用墙壁上重合；吸附前检查候选旋转。
- **检查**：报告空闲接口、重叠、无效连接及模组要求。若传动网络缺少动力源或旋转方向冲突，编辑器只提示问题，仍允许编译。
- **布线**：传动轴和 RS2 的空闲接口在至少有两个端点时按类型组成网络。
  `NegotiatedRouter` 在舱室附近的空闲格子中构建多端点树，提高拥塞格子与相邻冲突的成本来协商布线。
  传动轴转弯使用齿轮箱，布线追踪各分支的旋转方向，并按需插入反向齿轮箱；步行、安装与弹药提升井接口直接连接，AE2（频道限制暂缓实现）和链式传动接口仅报告，不参与网格布线。尽可能保留已有布线，
  并报告失败原因及拥塞格子。
- **编译**：在无世界场景中绘制舱室样式，旋转后拼成蓝图。接口格和显式开口优先于普通墙壁；优先级相同时按舱室顺序取第一个。
  标记保留舱室身份、驾驶舱与终端。蓝图记录组装数据及相对蓝图角落的原点，完工记录将它保留在舰船自身坐标系中。
- **建造与编辑**：编译的蓝图可以建成新的 Sable 船只（`Hull.New`）。服务端编辑在同一坐标系中比较新旧编译结果，
  将变化的格子作为图纸下单（包括用于拆除的空气格）；完工后更新记录。
- **编辑逻辑**：`ShipEdits` 对组装执行一步编辑，返回新组装，或返回拒绝理由及需要标出的格子。添加舱室时，
  其他恰好相接的接口也一并连接。调整舱室尺寸时，被移动接口另一侧的舱室随之平移；若会导致舱室相撞、拿走已连接的接口，
  或同一舱室被往两个方向拉，则拒绝这一步。网络的端点不动时保留已布线格子，端点一起平移时随之平移，否则重新布线。
- **编辑器**：`core/build/ship/client` 是仅客户端的编辑器。`ShipScene` 在虚拟世界中绘制编译后的舰船，
  接口、受阻区域、管线和重心作为可开关的图层叠加，选中的舱室带控制柄，手上的舱室显示为虚影，相机操作与 `Overhead` 一致。
  `ShipEditor` 将舱室层级、源码和检查放在可拖动的窗口里。Starlark 用 `room` 声明舱室，
  用 `attach` 连接具名接口，用 `route` 组装舰船并布线。客户端在已同步的样式与舰船风格上运行同一套 `ShipAssemblies` 逻辑。
  `ShipEditorPackets` 把结果存到玩家的蓝图架，已建成的船则交给 `ShipConstruction.edit`。
  安装 Sable 时，`SableBalance` 按 Sable 自己的方块质量求和，在检查中显示质量与质心。
- **终端和工位**。完工时，带 `terminal` 标签的接收器和舱室工位各自连接到同一艘船上最近的带 `helm` 标签的不记名打字机。
  打字机保留已有连接，以相对坐标保存两类位置。`HubPosts` 让就座居民在持有动力终端租约时也能操作已连接的工位。
  无人就座时，`PostRuns` 将工位任务留给聚落规划器，由它派居民前往工位。
- **设施控制**。图案中标有信号适配器路径或 `facility` 的方块通过 `RoutineCards.signals` 提供操作卡。
  脉冲信号对应按钮，三轴向量信号可在地面选点。卡片操作和自动触发都需要居民写入工位信号。
  火炮瞄准、装填或绞盘升降吊篮期间，操作员一直持有相应控件的租约。
  `Reading.worldPoint` 将 XYZ 读数标为世界坐标，设施菜单打开时显示对应标记。
- **自动驾驶**将聚落标记的驾驶台作为运行时设施显示在**控制**模式中。可选中整个船体，设施只占用驾驶台和座位。
  飞行命令沿用不记名打字机的值守岗位。就座居民持有动力终端租约，直到飞行结束或离座。`HelmFlight` 检查已连接的
  燃烧器和螺旋桨轴承，`AirshipPilot` 用离散 LQR 计算修正量，`PriorityFit` 将力和力矩分配给各终端。飞行任务不存档。

### 区划

`core/build/district` 让玩家涂抹方块的面并指定种类（居民区、农场、林场、道路、城墙……），所以区划可以覆盖洞底、崖壁和天花板。
种类的 Starlark `layout` 把涂抹范围分成地块和街道，`DistrictGrowth` 为它们下建造单，街道从居民已经能走到的地方向外排；
整片田地的种类则维护一个区域设施。建造单要等路网能从聚落已持有的位置走到它，才真正动工。
种类定义在数据包 `folkways/district/` 下（见[数据包](DATAPACKS.zh-CN.md)）。

### 空间与环境场

`core/world/api` 的 `HousingRooms` 从床、工作站等锚点泛洪，找出封闭的房间，用途由 `RoomUses` 根据数据定义匹配；
绘制范围和未完成的开挖区也算作空间。`Fields` 从世界采样安全与舒适两个环境场。等级和场只做缓存，不保存。

### 方块变化

`BlockWatch` 让系统按自己读取的方块或区域和关心的方块类型订阅，收到匹配的写入后增量更新，而不必重新扫描。
不是方块写入的变化仍由定时刷新处理。

### 居民效果与心情

居民数值统一由 `Effects` 改变，这是一份每项修饰值都注明来源的账本。心情、评价和人际关系都从当前处境和记住的经历推导；
只保存经历、亲属关系和两个特质的 ID。Talk 只呈现这些结果，素材来自各领域记录在 Core 内存日志 `ColonyTopics` 里的近期事件。

### 状态树与脚本

`core/state` 把聚落暴露成一棵可读写的状态树（`StateRegistry`）：

```
facilities/<名>   blocks/…   buildings/<id>   districts/<id>
nodes/<名>        fields/<名>   residents/…   …
```

写入先进 `StateDraft` 预览，确认后执行；可写范围由 `Scope` 限制。智能体的工具、建筑的 `on_built` 脚本和
Starlark 运行时（`core/script`）都走这棵树。

## 持久化

Core 的 `base.persist.upgrade` 在任何读取方看到之前先升级原始 NBT。每个持有世界数据的模组从自己的 `upgrade` 包注册迁移步骤：

```java
interface Step {                 // 例如 core/upgrade/V5_Facilities
    int target();                // 升级到的 DataVersion
    Surface surface();           // COLONY_REGISTRY | CROP_CARE | ENTITY | BLOCK_ENTITY
    void apply(CompoundTag raw); // 原始 NBT，字面量键
}
```

改名的注册 ID 用 NeoForge 别名解析，物品组件由各自的编解码器规范化。没有版本戳的数据按当前格式处理，因此命令和模板不会被误迁移。

## 模块分工

- **Core 提供引擎**：以上所有机制，不包含具体玩法内容，另有 `core.shell.<mod>` 下的全部第三方适配。
  适配只回答「怎么做」（端口、控件、武器怎么开火），不登记工种、区域和工作。
- **Vanilla 包含居民玩法**：工种、工作、持有物种类、预制设施、内置样式和区划种类，以及各集成的玩法部分（`vanilla.<mod>`），
  只在目标模组加载时启用。
- 被适配的对象在哪一层，适配就放在哪一层。Core 不能依赖 Vanilla，所以针对人类居民的适配留在 Vanilla；傀儡没有需求，放在 Core。
  AE2 和 RS2 是例外，整体放在 Core。
- **扩展**（Airline、Assistant、Talk）在 Core 的 API 上实现各自的玩法。只有独立玩法才单独成模组。
  集成都是可选依赖；Core 启动时检查版本，不支持时关闭该集成。
