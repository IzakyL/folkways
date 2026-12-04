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

- 节点是暂态的，不进存档。**谁提交，谁负责**：重启后由 owner（设施、区域的 presence、施工、损管……）重新提交。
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

**失效但保留。** 设施只看自己涉及的方块和读数。它们缺失或不对时，设施给出 `invalidReason`，不提交节点、不产出贡献，
但仍然登记着，原因消失后自动恢复。持有的方块（包括登记为点的原生方块）只有在启用修复的损害管制区域基准中包含原来的方块类型时才会挂起，否则释放。
区域被删除、关闭修复或基准不再包含该方块时，也会释放。玩家可以在原处登记另一种方块，也可以主动释放挂起的登记。
挂起的仓库不再计入殖民地库存，原方块恢复时重新提供。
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

## 建在三层之上的系统

### 寻路与路网

`core/travel` 为每个殖民地维护一张路网（`WayGraph`）：`Waypoints` 在居民走过和需要的地方撒点并连边，
`Roaming` 负责探索和裁剪。设施的 `Hop` 加入跳跃边，`Closure`、`Keepout` 和 `Obstacle` 改变边能不能走。

路面只有两种速度。居民走在 `folkways_core:fast_walk` 标签里的方块上更快，倍率是 `navigation.fastWalkMultiplier`（`Gait`）。
探测（`Sweep`）和居民寻路都按这个真实速度给每一步计时，所以铺过的路上的边更便宜，居民自然偏爱走在上面。
除此之外没有别的东西引导路线：规划了但还没铺的街道不产生任何影响。区划用路网判断地块能否到达。

### 施工与图纸

`core/build` 负责把一份图纸变成世界里的方块：

- **图纸**：蓝图（截取或上传的结构）和 pattern。pattern 是用 Starlark 写的形状文法（shape grammar，CGA 风格），
  由 `core/build/draft` 解释：体块、切分、立面、构件、调色板，再贴合到地形上。内置风格在 Vanilla 的
  `folkways/pattern/` 下。`BlueprintShelf` 随结构文件记录采集蓝图的所有者和殖民地共享状态；服务器按权限提供蓝图并校验编辑；
- **订单与施工**：`BuildOrders` 和 `BuildSite` 把图纸拆成节点交给建筑工；创造模式下 `CreativePrinting`
  分批直接放方块。锚点落在移动结构坐标系（Sable 船）里的建造单就建进这艘船：工地在它的存储坐标里施工，
  记录按所在 realm 的坐标保存格子，因此随船移动。作为新船交付的图纸由 `Shipyards` 在落点铺设一艘船，先放好龙骨方块，
  系泊直到下水；`BuildPresence` 保存系泊状态，重新加载后再次系住；
- **损管**：`MaintenanceOrders` 按记录的基线生成修复节点，由 Vanilla 的损管区域驱动。`ChangeCauses` 区分每次改动的原因：
  只有真实玩家的拆和放被接受为新基线；爆炸、怪物、火烧、流体冲毁、方块掉落以及与基线不符且原因不明的改动都算作损坏，
  即使重新加载后也需要修复；居民自己施工的改动两者都不算；
- **建筑记录**：`Buildings` 为每次建成的施工留一条轻量记录，只为运行图纸的 `on_built` 脚本。记录没有卡片；定期巡查发现记录的格子均已加载且为空时，移除记录。

```java
record Building(UUID id, String source, CompoundTag settings, String name,
    WorldPos anchor, Direction facing, List<BlockPos> cells, Marks marks,   // 位置、格子、构件标记
    long builtAt, List<Entry> ledger, List<String> problems, Optional<BuildingScriptSnapshot> script)

record Entry(String path, JsonElement before, JsonElement after)          // on_built 写过的一条状态路径
```

账本可以通过状态路径 `buildings/<id>` 撤销和重跑。恢复失败的条目会保留以便重试。重跑使用记录中的脚本及其加载的库，图纸改名或删除也不受影响。
如果快照超过样式源码上限，则记录问题，重跑时与没有快照的旧记录一样按原图纸 ID 查找脚本。
`on_built` 登记的东西（床、区域、场源、节点）
都是独立设施，不以建筑为父设施，各自失效或恢复。

维护归损管。自动损管默认开启，可以在涂抹区划时、交接样式或蓝图时切换。这样的施工建成时，`BuildingCompletion` 让 Vanilla
在图纸的整个盒子（含空气）上建一个普通的损管区域，修复开启，基线是建成那一刻的世界（区块未加载时则取补建时的世界）。
施工侧统一记录未建的自动损管区域：区块未加载时等待补建，图纸超过 `damageControl.maxZoneCells` 时记录永久拒绝。
发起玩家、完成的建造单卡片和区划卡片提示同一个原因；关闭建造单提示不会取消待补建的损管，也不会隐藏区划卡片的提示。删除建筑或区划会移除对应的待办损管。引入自动损管前保存的建造单完成时不会自动启用维护。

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

- **表面**：涂抹的是方块的面，所以区划可以覆盖洞底、崖壁和天花板。`SurfaceAtlas` 在 `districts.surfaceSmoothingRadius`
  范围内平滑法线，把每个面归为地面、崖壁或天花板挂载，弯折超过 `districts.surfaceCurvatureDegrees` 的格子不参与规划，
  其余切成由接缝相连的平面图。地块按平面图规划；挂载的地块落成挂载格旁一个 Y 轴朝上的盒子，盒子的冲突在所有平面图之间检查。
- **规划**：涂抹时算出规划。种类的 `layout` 给每个地块分配一个图纸放得进、且支持该挂载的角色；重新规划时，保留下来的地块沿用原来的角色。
  `SurfaceRoads` 把区划的每一块各自接成一张街道网，挂载面上用栈道、盘山楼梯、梯子、吊桥和过渡件。地面街道与折线道路会整平地形，
  形成可步行的坡段，并尽可能接入相邻的道路区划。区划没有中心：地形上不相连的区域不要求连通。
- **下单**（`DistrictGrowth`）：一次规划过程中下完全部地块和街道的建造单；建造单之间的依赖让街道从居民已经能走到的地方向外排，
  地块排在它临街的街道之后。已建成的地块不再重建，玩家清空了也不管；已取消或消失的建造单可以重新下单。擦除时取消已离开范围的未完成建造单。下单失败会告知涂抹的玩家；「重试」使用区划保存的涂抹选项重新运行生成。
  创造模式下开启「立即完成」时，涂抹经 `CreativePrinting` 放出街道和地块；整片田地类区划则由其持有类型立即耕种所涂抹的地面。「暂停」和「继续」控制建造单和创造模式打印，而非区划记录。
- **重叠**：所有区划（包括清场区划）互斥。默认在已有区划边缘停下，开启「覆盖已有区划」时，新区划占用其涂抹的地块。
- **可达性从世界读**：区划的建造单要等它的起点在路网上能从殖民地已持有的位置（床、仓库、工作站……）走到，才真正动工；
  在那之前卡片上把地块显示为「暂时到不了」。自动损管未建时，区划卡片按建筑显示原因；区块未加载则等加载后补建。
  建造单和已建成建筑记录均不存在的下单记录可以重试；区划不根据损管记录决定是否生成。
- **统计从事实推出**（`DistrictStats`）：卡片的「区内概况」一节统计床在区划范围内的居民、范围内的设施（及其中无法工作的数量）
  和殖民地过去一天在这里的产出，全部从这片范围里的事实读出。这些数字是不保存的缓存：按区块建立的设施索引找出范围内的设施；
  区划的涂抹改变、它的区块上有设施重新发布，或过了几百刻，才重新读取。

种类用 Starlark 定义在数据包 `folkways/district/` 下，具体格式见[数据包](DATAPACKS.zh-CN.md)。
区划在俯瞰视图建设模式的区划工具里涂抹。

### 舰船舱室

`core/build/ship` 与 `ShipModules` 用舱室拼出一艘船，正如区划用地块拼出城镇：舰船风格（`folkways/ship/`）指定舱室样式，
以及每类接口所用的连接件样式。

```java
record Hint.Socket(BlockPos at, Direction facing, String type, UUID frame)   // 舱室吸附的位置
record HullSocket(BlockPos cell, Direction facing, String type)              // walk、shaft、redstone、control
sealed interface Hull permits Ground, New, Into                              // 交付的图纸建在哪里
```

- **接口**：在船上绘制的图纸读取 `HullWorld`，以船体代替地面；接口来自门和门洞、传动轴端、红石链接与终端，
  以及船上已建舱室的 `socket:<type>` 标签。在船上标记时，舱室吸附到最近的可连接接口前方；标记落在船内的图纸会建进这艘船（`Hull.Into`）。
- **接通**：舱室画好后，`ShipRouter` 在船自身的格子里为风格要求的每类接口找一个船上的兼容接口并布线：走廊保证净空、每次升降一格，
  传动轴经齿轮箱转向，红石线保持同一层、不碰其他带电红石并正对目标接入，因此控制连接分析会接受它。每条路线由风格的连接件绘制，
  先于舱室下单，舱室等它建成。没有可接的接口时只提示，不拒绝放置。
- **检查是派生的**（`ShipChecks`）：船的卡片显示哪些舱室走不到、哪些接口没接上、终端出发的控制连接被拒绝的原因，以及船的质量与重心。
  与区划的统计一样，这是不存档的缓存，舱室变化或过几百刻后重新读取。

### 房间与环境场

`core/world/api` 的 `HousingRooms` 从床、工作站等锚点泛洪，找出有顶、有门、够亮的房间，用途由 `RoomUses` 推断；
`Fields` 把方块标签、事件和发布的源叠加成美观、安全等环境场。两者都完全从世界推出，只做缓存。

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
- **扩展**（Airline、Assistant）：在 Core 的 API 上注册自己的设施、图纸和工具。

模组可在 `assets/<modid>/folkways_guide/` 下提供助手指南；章节可用 `requires` 声明仅当所列模组中至少一个已加载且其可选集成已启用时才提供。
