# 架构

[English](ARCHITECTURE.md)

本页概述 Folkways 的核心机制：每个机制回答什么问题、归哪个包、和别的机制怎么衔接。一个概念直接对应一个类型时，
本页用简化后的代码表示；细节以代码和 Javadoc 为准。玩家可见的行为见 [README](README.zh-CN.md)，
存档规则见[存档兼容性](CONTRIBUTING.zh-CN.md#存档兼容性)。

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
// core/work/api，已简化
record NodeSpec(
    WorkSite site, Stances stances,                    // 在哪里做、站在哪里
    Optional<Vocation> vocation, List<ToolUse> tools,  // 谁能做
    List<Need> needs,                                  // 需要什么
    List<Amount> gives, List<Amount> leaves,           // 产出什么
    Workload workload, WorkEffort effort, …)           // 要多少工作量

interface Node { NodeSpec spec(); … }

colony.submit(owner, dimension, work, ended);          // 把节点交给殖民地
colony.withdraw(owner, node);
```

- 节点是暂态的，不进存档。**谁提交，谁负责**：重启后由提交域 owner（区域的 presence、施工、损管……）重新提交。另有可选的设施 UUID 标记工作属于哪个设施。
- 计划器（`core/plan`）把居民的需求、工作坊和节点组合成每个居民的工作计划；节点只声明自己的条件，
  不知道是谁、按什么顺序来做。
- `NodeKinds` 是可以由脚本直接创建的节点类型注册表，状态树路径 `nodes/<名>` 用它。

### 控件

```java
sealed interface Control permits Signal, Port, Motion {
    WorldPos anchor();
    String part();
}

interface Signal extends Control {                     // 拉杆、按钮、红石输入
    Write write(level, writer, Value value);
    Write press(level, writer, settled);               // 打一次脉冲
    Optional<Reading> feedback();
}

interface Port<R> extends Control {                    // 箱子、流体槽、AE2/RS2 网络
    R deposit(level, writer, R offered, boolean simulate);
    R draw(level, writer, R wanted, boolean simulate); // 按物品身份
}

interface Motion extends Control {                     // 可驱动的运动部件
    Optional<AABB> sweep();
}
```

控件没有含义，也不跨 tick 保存：每次都由适配器注册表（`Controls`、`Ports`）从世界里的方块、能力和实体重新解析，
同一个位置由优先级高的适配器决定。原版方块的适配器在 `core/shell/neoforge`，集成的在各自的 `core/shell/<集成>`。
控件只是候选，被某个设施按名字引用后才有意义。

控制联动分析从已知元件推导终端到效果的传递表，并为无法解析的路径报告带位置的拒绝原因。

### 设施

```java
interface Facility {
    UUID id();
    WorldPos site();                                   // 悬停卡片和立在世界里的卡片指向的位置
    FacilityExtent extent(level);                      // 涉及哪些方块，用于判定和点选
    Visibility visibility();  Optional<UUID> parent(); // 承载脚本所建场源和节点的 HIDDEN 设施
    List<Trigger> triggers();
    Map<String, Value> parameters();
    Map<String, Reading> readings(level);
    Optional<Component> invalidReason(level);          // 当前为什么不能工作
    List<Contribution> projections(level, readings);   // 对别的系统的影响
    Card card();                                       // 提供哪些操作
    List<Line> lines(level, readings);                 // 卡片上显示的信息
}
```

设施不一定是方块，农田区域和施工工地都是设施。各种来源的设施都通过 `Operating` 提供信息卡，所以卡片在哪种设施上都一样用。
显示位置、卡片和信息都由设施自己声明，不存在替设施拼出来的卡片。`Facilities.at` 找出覆盖某个位置的可见设施，点选方块打开卡片就靠它。玩家画出的设施以最后标记的格子为显示和操作位置，与范围无关；脚本也可以显式给出这个位置。

**操作人员。** 除了职业条件，设施的工作还须通过两个独立的 UUID 白名单：设施到居民、居民到设施；空名单表示不限。
只有删除设施或居民时才清理其中的 ID。

**失效但保留。** 设施只看自己涉及的方块和读数。它们缺失或不对时，设施给出 `invalidReason`，不提交节点、不产出贡献，
但仍然登记着，原因消失后自动恢复。缺失的持有方块在启用修复的基准仍需要它时挂起，否则释放；挂起的仓库在方块恢复前不计入殖民地库存。
绘制的设施只有在卡片上删除，或由助手、脚本显式删除时才会消失。

**形状。** 设施按玩家怎么画分成三种，在殖民地里以 `Claimed` 持有：

```java
sealed interface Claimed {
    record Block(WorldPos cell)         // 单个方块
    record Point(WorldPos cell)         // 不是方块的点
    record Line(List<WorldPos> points)  // 路线
    record Area(Set<WorldPos> covered)  // 区域
    …
}
```

种类由 `Delegation(id, shape, schema, …)` 声明（模块经 `Enrollment` 注册），玩法由 `HoldingKind` 提供。

**来源。**

- 持有物设施（`HeldFacilities`）：玩家在殖民地书里画的方块、路线和区域；
- 定义设施（`FacilityDefinition`，`DefinedFacilities`）：玩家或助手把一组命名控件、通道、闸门和乘坐点定义成一台设施；
- 预制设施（`Prefabs`）：直接从方块认出来的工作站，例如堆肥桶、厨房；
- 运行时设施（`RuntimeFacilities`、`ListedFacility`）：由实体或服务提供，例如矿车、列车、施工订单。

**贡献。** `Facilities` 按 `Contribution` 的类型分发到各自的通道：

```java
sealed interface Contribution {
    record Hop(Hop hop)                                // → Passages：寻路的跳跃边
    record Keepout(Keepout area)                       // → 寻路禁入
    record Closure(WorldPos cell, boolean impassable)  // → 寻路的开合口
    record Obstacle(Obstacles obstacles)               // → 寻路障碍
    record Protection(Set<WorldPos> cells)             // 禁止居民破坏这些方块
    record Lane(Inlet from, ControlRef to, …)          // → 由机械完成的搬运边
    record Workshop(Workshop workshop)                 // → 计划器可用的工作坊
    record Field(Fields.Source source)                 // → 环境场的源
    record Parts(Map<String, ControlRef> controls)     // 它引用的控件
}
```

脚本写在 `fields/<名>`、`nodes/<名>` 下的条目是所属设施的声明（`FacilityDeclarations`），因此走同样的通道；
没有所属设施的条目各自由一个隐藏的承载设施持有。每个通道都是一个 `core/base/Published<T>`，里面的东西都不进存档：

```java
final class Published<T> {
    // 按 (维度, 殖民地, owner) 整组替换；发布空列表就是撤回
    void publish(level, colony, owner, List<T> values);
    List<T> published(level, colony);
}
```

### 殖民地的玩法作用域

玩法模块通过 `Declaring.colony` 声明每个殖民地的作用域。没有启用条件的作用域始终运行；其他作用域通过
`ColonyContext.activeWhileHeld`、`activeWhileKept`、`activeWhileStores` 或 `activeWhileLicensed` 声明玩法的启用条件。
持有物、保留状态、仓储发布和居民执照的变化会令相关条件重新求值，空闲刻不扫描这些条件。休眠时仍保留可读取的共享服务，
但不执行每刻工作、不提供冲动，也不监听持有物变化。停用时执行关闭回调、撤回工作和发布的内容，并从保留状态重建服务；
重新启用时先接收当前的持有物，再开展工作。

## 建在三层之上的系统

### 寻路与路网

`core/travel` 为每个殖民地维护一张路网（`WayGraph`）：`Waypoints` 在居民走过和需要的地方撒点并连边，
`Roaming` 负责探索和裁剪。设施的 `Hop` 加入跳跃边，`Closure`、`Keepout` 和 `Obstacle` 改变边能不能走。

路面只有两种速度：居民走在 `folkways_core:fast_walk` 标签里的方块上更快（`Gait`），边按这个真实速度计时，
所以居民偏爱走铺过的路。方块变化会撤销受影响的边，等待重新探测。除此之外没有别的东西引导路线：
规划了但还没铺的街道不产生任何影响。区划用路网判断地块能否到达。

### 施工与图纸

`core/build` 负责把一份图纸变成世界里的方块：

- **图纸**：蓝图（截取或上传的结构）和 pattern。pattern 是用 Starlark 写的形状文法（shape grammar，CGA 风格），
  由 `core/build/draft` 解释：体块、切分、立面、构件、调色板，再贴合到地形上。内置风格在 Vanilla 的
  `folkways/pattern/` 下。`BlueprintShelf` 随结构文件记录采集蓝图的所有者和殖民地共享状态；服务器按权限提供蓝图并校验编辑；
- **订单与施工**：`BuildOrders` 和 `BuildSite` 把图纸拆成节点交给建筑工；创造模式下 `CreativePrinting`
  分批直接放方块。锚点落在移动结构坐标系（Sable 船）里的建造单就建进这艘船：工地在它的存储坐标里施工，
  记录按所在 realm 的坐标保存格子，因此随船移动。作为新船交付的图纸由 `Shipyards` 在落点铺设一艘船，先放好龙骨方块，
  系泊直到下水；`BuildPresence` 保存系泊状态，重新加载后再次系住；
- **损管**：`MaintenanceOrders` 按记录的基线生成修复节点，由 Vanilla 的损管区域驱动。`ChangeCauses` 把玩家的改动、
  居民获准进行的工作和植物生长（这些会更新基线）与需要修复的损坏区分开；
- **建筑记录**：`Buildings` 为每次建成的施工留一条轻量记录，只为运行图纸的 `on_built` 脚本。记录没有卡片；定期巡查发现记录的格子均已加载且为空时，移除记录。

```java
record Building(UUID id, String source, CompoundTag settings, String name,
    WorldPos anchor, Direction facing, List<BlockPos> cells, Marks marks,   // 位置、格子、构件标记
    long builtAt, List<Entry> ledger, List<String> problems, Optional<BuildingScriptSnapshot> script)

record Entry(String path, JsonElement before, JsonElement after)          // on_built 写过的一条状态路径
```

账本可以通过状态路径 `buildings/<id>` 撤销和重跑；重跑使用随建筑记录的脚本。`on_built` 登记的东西（床、区域、场源、节点）
都是独立设施，不以建筑为父设施，各自失效或恢复。

维护归损管。除非在涂抹区划或交接图纸时关闭，`BuildingCompletion` 会让 Vanilla 在建成施工的盒子上建一个普通的损管区域，
修复开启，基线是建成那一刻的世界。等待区块加载或超过 `damageControl.maxZoneCells` 的区域会在建造单和区划卡片上提示。

### 区划

`core/build/district` 让玩家涂抹一片表面并指定种类（居民区、农场、林场、道路、城墙……）。区划保存涂抹的格子、规划和已经下过的建造单。整片田地的种类则在涂抹的地面上维护一个区域设施，不下建造单：

```java
record District(UUID id, ResourceLocation kind, ResourceLocation dimension, CompoundTag knobs, long seed,
    Set<SurfaceCell> cells, DistrictPlan plan, SurfaceAtlas atlas, Map<Cell, Terrain> terrain,
    Map<String, Filing> filed, boolean print, boolean maintenance)

record SurfaceCell(BlockPos block, Direction face)                  // 方块被涂的那一面
record Filing(UUID order, Optional<BlockPos> street)                // 为一块地或一段街道下的建造单

record DistrictPlan(Set<Cell> streets, List<Lot> lots, Set<Cell> connections, Map<Cell, String> crossings)
record Lot(Rect rect, Direction facing, String role, long seed,     // 正面朝街
    Direction normal, Set<SurfaceCell> anchors, boolean local)      // 挂载方式和挂载格
```

- **表面**：涂抹的是方块的面，所以区划可以覆盖洞底、崖壁和天花板。`SurfaceAtlas` 把各个面归为地面、崖壁或天花板挂载，
  并切成平面图；地块按平面图规划。
- **规划**：涂抹时算出规划。种类的 `layout` 给每个地块分配一个图纸放得进的角色，`SurfaceRoads` 把区划的每一块各自接成一张
  整平到可步行高度的街道网。区划没有中心：地形上不相连的区域不要求连通。
- **下单**（`DistrictGrowth`）：一次下完全部地块和街道的建造单，街道从居民已经能走到的地方向外排，地块排在它的街道之后。
  已建成的地块不再重建；失败或消失的下单记录可以重试。创造模式下开启「立即完成」时改由 `CreativePrinting` 直接放出。
- **重叠**：所有区划（包括清场区划）互斥，除非开启「覆盖已有区划」。
- **可达性从世界读**：区划的建造单要等它的起点在路网上能从殖民地已持有的位置（床、仓库、工作站……）走到，才真正动工；
  在那之前卡片上把地块显示为「暂时到不了」。
- **统计从事实推出**（`DistrictStats`）：卡片的「区内概况」一节（居民、设施和近期产出）从这片范围里的事实读出，只做缓存，不保存。

种类用 Starlark 定义在数据包 `folkways/district/` 下，具体格式见[数据包](DATAPACKS.zh-CN.md)。
区划在俯瞰视图建设模式的区划工具里涂抹。

### 舰船舱室

`core/build/ship` 与 `ShipModules` 用舱室拼出一艘船，正如区划用地块拼出城镇：舰船风格（`folkways/ship/`）指定舱室样式，
以及每类接口所用的连接件样式。

```java
record Hint.Socket(BlockPos at, Direction facing, String type, UUID frame)   // 舱室吸附的位置
record HullSocket(BlockPos cell, Direction facing, String type)              // walk、shaft
sealed interface Hull permits Ground, New, Into                              // 交付的图纸建在哪里
```

- **接口**：在船上绘制的图纸读取 `HullWorld`，以船体代替地面；接口来自门和门洞、传动轴端，
  以及船上已建舱室的 `socket:<type>` 标签。在船上标记时，舱室吸附到最近的可连接接口前方；标记落在船内的图纸会建进这艘船（`Hull.Into`）。
- **接通**：舱室画好后，`ShipRouter` 在船自身的格子里为风格要求的每类接口找一个船上的兼容接口并布线：走廊保证净空、每次升降一格，
  传动轴经齿轮箱转向。每条路线由风格的连接件绘制，
  先于舱室下单，舱室等它建成。没有可接的接口时只提示，不拒绝放置。
- **终端**：舱室建成时，Core 将带 `terminal` 标签的接收器无线连接到同一艘船上最近的带 `helm` 标签的不记名打字机。
  驾驶舱建成时，打字机也会接管殖民地在本船上尚未绑定的终端，保留已有连接。
- **检查是派生的**（`ShipChecks`）：船的卡片显示哪些舱室走不到、哪些接口没接上、哪些终端未绑定驾驶舱、终端出发的控制连接被拒绝的原因，以及船的质量与重心。
  与区划的统计一样，这是不存档的缓存，舱室变化或过几百刻后重新读取。

### 空间与环境场

`core/world/api` 的 `HousingRooms` 从床、工作站等锚点泛洪，找出封闭的房间，用途由 `RoomUses` 根据数据定义匹配；
已登记设施的绘制范围和未完成的开挖区也算作空间。每种用途的指标从世界读取评分，再合成等级。`Fields` 从世界采样安全与舒适两个环境场。
等级和场只做缓存，不保存，由俯瞰**房间**透镜和热力图显示。

### 方块变化

`BlockWatch` 让系统按自己读取的方块或区域、关心的方块类型订阅，收到匹配的写入后增量更新，而不必重新扫描。
动物和天空光照等不是方块写入的变化仍由定时刷新处理。

### 居民效果与心情

居民数值统一由 `Effects` 改变：每项修饰值注明来源，同一份记录提供总值和居民卡片上的明细。空间、舒适及人际关系效果从世界推导，不会保存。
心情由当前处境和事件的限时记忆共同决定，只保存经历。人类居民只保存两个天生特质的 ID，由它们提供 `trait/<id>` 修饰项和行为权重。

人际关系使用同一账本：社交记忆可以指向另一名居民。只保存经历和明确的亲属关系；评价以及朋友、对头、挚友等关系都由它们推导。
居民在日常活动中聊天，服务端根据评价和特质选出互动，附近的朋友、对头和经验丰富的同行会影响工作。只读路径 `residents/<id>/traits` 和
`residents/<id>/relationships` 提供这些信息。

Talk 只呈现这些结果：成员的客户端收到居民快照（以特质和外观作为人设，另加数据包人设），用模板或配置的模型生成视野内的感想和简短对话。
各玩法领域将具体事件记录到 Core 的 `ColonyTopics`（每个殖民地一份有上限的内存日志）。附近重复发生的事件会合并；
服务器按距离、时间、共享地点和参与情况对近期话题排序，并随对话发送最相关的几条。日志不存档。

### 状态树与脚本

`core/state` 把殖民地暴露成一棵可读写的状态树（`StateRegistry`）：

```
facilities/<名>   blocks/…   buildings/<id>   districts/<id>
nodes/<名>        fields/<名>   residents/…   …
```

格子路径 `blocks/<realm>/<x>,<y>,<z>` 用所在 realm 自己的坐标表示格子：realm 是维度 ID，移动结构则写作
`frame:<uuid>`，因此船上的格子无论船开到哪里，路径都不变。打字机这类中枢通过 `BlockLinks` 端口提供
`blocks/<realm>/<cell>/links`，只能绑定同一结构内的方块。

写入先进草稿预览，确认后执行；可写范围由 `Scope` 限制：

```java
draft.write(path, delete, value, …);   // StateDraft：此时什么都还没改
draft.changes();                       // List<Change(path, before, after)>，确认后执行

interface Scope { boolean allows(Affected affected); }   // Scope.COLONY，或 Scope.building(b, owned)
```

助手的工具、建筑的 `on_built` 脚本和 Starlark 运行时（`core/script`）都走这棵树。

## 模块分工

- **Core**：以上所有机制和 API，不包含具体玩法内容。
- **Vanilla**：原版方块上的职业、持有物种类、内置 pattern 和区划种类。
- **扩展**（Airline、Assistant、Talk、Camps）：在 Core 的 API 上实现各自的玩法。

模组可在 `assets/<modid>/folkways_guide/` 下提供助手指南；章节可用 `requires` 声明仅当所列模组中至少一个已加载且其可选集成已启用时才提供。
