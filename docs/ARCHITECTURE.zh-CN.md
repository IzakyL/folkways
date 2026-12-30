# 架构

[English](ARCHITECTURE.md) · 简体中文

本页概述 Folkways 的核心机制：每个机制回答什么问题、归哪个包、和别的机制怎么衔接。细节以代码和 Javadoc 为准。
玩家可见的行为见 [README](README.zh-CN.md)，升级承诺见[存档兼容性](CONTRIBUTING.zh-CN.md#存档兼容性)。

**世界是唯一的事实来源。** 每个机制都尽量每次从世界读状态，只存世界里读不出来的东西：玩家的意图（谁拥有什么、
设施怎么定义、区划怎么规划）和派生的缓存。派生物（贡献、节点、路网点）一律不进存档，启动时由来源重新发布。

各目标使用同一套 Core、Vanilla、Airline、Assistant、Talk 项目和带预算检查的 Starlark 运行库。
每个项目从 `mods/` 下组合四层源码。不同目标请使用独立存档。

| 目录 | 职责 |
| --- | --- |
| `common/<模块>` | 共享 Java 17 玩法，包括 Labor、规划、预订、生产、界面及脚本 |
| `minecraft/<版本>/<模块>` | 游戏方法签名、物品格式、编解码、渲染和配方数据 |
| `loader/<加载器>/<模块>` | 注册、事件分发、网络和加载器钩子 |
| `platform/<平台>/<模块>` | 特定游戏版本和加载器组合的依赖、元数据和例外 |

Minecraft 1.20.1 和 1.21.1 跳过 Stonecutter。Fabric 1.21.11、Fabric 26.4.1 和 NeoForge 26.1.2
通过 Stonecutter 在独立构建目录预处理公共层、1.21.1 游戏适配层和所选加载器层。
两个较新的 Fabric 目标还复用 Fabric 1.21.1 适配层和 `minecraft/26.1.2` 下的游戏适配层。
Stonecutter 负责机械性的 API 变化，行为差异由少量适配代码处理。替换规则放在 `gradle/stonecutter/rules/`，
只针对某个游戏版本的规则放在 `rules/<版本>/`。每个重名 Java 路径都要在模块的 `platformOverrides`
中显式声明，按上表顺序取最后一个匹配的实现。`checkSourceLayout` 对照完整原始源码树检查编译输入，
拒绝缺失文件、未声明的覆盖和过期声明。规划器、订单和居民行为统一留在共享层。

共享的游戏数据包通过 `core/base/net` 中的 `PacketCodec` 和 `PacketFields` 定义字段顺序和长度限制。
文本组件、NBT 等格式随版本变化，由各平台的 `NativeFields` 负责读写。
`PlayChannel` 负责向加载器注册共享的处理函数，并安排它们在游戏主线程上执行。

配置路径、默认值和校验规则统一在共享层声明。Forge 和 NeoForge 注册原生配置。
Fabric 在 `config/folkways/` 下为每个设置类保存一份 JSON 文件。
注入点一致的 Mixin 可以共用 Java 源码和配置清单。Forge 在打包这些清单时加入引用映射并设置 Java 兼容级别。

## 面板会话

殖民书和塔台在各加载器上共用 Folkways 的面板协议。只有客户端构建控件树。
Fabric 通过 `loader/fabric/core` 中的适配层使用 Elementa，构建任务 `prepareFabricPages` 将共享页面的控件引用
指向该适配层。Forge 和 NeoForge 使用 LDLib2 绘制界面。

服务端的 `PanelSession` 把玩家与打开面板时选定的殖民地或交互的方块关联起来。殖民书的每个页面在
`Draw.connect` 中按名称注册操作和读取快照的函数。客户端在 `Draw.build` 中创建控件，`PanelClient`
负责分发最新数据，稍后打开的编辑器也能收到。概览和设施页共用一份设施快照。
`PanelMessages` 通过 `PlayChannel` 传递操作请求和有变化的快照。

每次请求都要匹配玩家当前的会话。服务端核实选定的殖民地依然有效，或确认原来的方块仍在玩家触及范围内。
具体玩法在执行操作前检查权限和目标归属。居民等操作目标使用稳定的标识，客户端可以自行排序和筛选列表。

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
- `NodeKinds` 注册可由脚本经状态树路径 `nodes/<名>` 直接创建的节点类型。每种类型根据世界状态回答这件工作是否还需要做。
- 规划器会丢弃无法继续的工作，但不负责恢复。由需要这件工作的一方重新提交：来源说明现在需要什么，`Asking` 补交缺少的，撤回多余的。

### 控件

```java
sealed interface Control permits Signal, Port, Motion { WorldPos anchor(); String part(); }

interface Signal extends Control { … }   // 拉杆、按钮、红石输入：写值、脉冲、反馈
interface Port<R> extends Control { … }  // 箱子、流体槽、AE2/RS2 网络：存入、取出
interface Motion extends Control { … }   // 可驱动的运动部件
```

控件没有含义，也不跨 tick 保存：每次都由适配器注册表（`Controls`、`Ports`）从世界里的方块、能力和实体重新解析，
同一个位置由优先级高的适配器决定。原版方块的适配器在 `core/shell/vanilla`，集成的在各自的 `core/shell/<集成>`。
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
  绘制的设施只有在玩家、AI 智能体、脚本或附属模组显式删除时才会消失。
- **层级。** 居民和设施各自归入一棵分组树，就像文件放进文件夹。每项设置取最近一级的值：先看成员自己，再由内到外看所在分组，
  最后看整个聚落。居民的这类设置有装备方案、工作时间、遇敌反应和分工（`ResidentSettings`，居民自己的分工存在 `Licences`）；
  两侧还各有下面的准入名单，其中设施一侧只到分组，没有整个聚落这一级。
- **草稿。** 玩家在书中对分组、各层级设置、准入名单和名字的修改先放在服务端的 `SettingsDraft` 里。
  它保存的是操作本身，并在 `Trial`（聚落的替身，由同一套规则读取）上执行，所以页面立即显示结果。
  保存时按聚落当时的状态重新执行一遍，并告知哪些已无法进行。单个设施的卡片、AI 智能体和脚本仍直接修改聚落。
- **操作人员。** 居民能否使用设施要同时满足三项：工种获准、居民的名单包含该设施、设施的名单包含该居民。
  每份名单都有开关：关闭时不限；开启时严格按列出的成员和分组执行，分组代表其中的全部内容，名单为空则不接受任何对象，界面会给出警告。
  岗位、巡逻和床位只在设施接受的居民中挑选。
- **工作与休息。** 工作时间对所有种类的居民都有效，包括傀儡；昼夜循环停止时，所有人都视为在班。每个 `Urge` 都标明自己是否属于工作。
  居民下班时，运行时会一并丢弃工作类 urge 和已规划的工作，设施无需自己看时间。下班的居民仍留在规划器的人手中，但只能归还身上属于聚落的
  东西（`Node.putsAway`），包括借用的工具，也不论它原本是为哪一步准备的：没做完的工作交给在班的人，可以等的需求会为此推迟一段有限的时间。
  居民在单个节点之外还牵着的东西（例如手推车）是 `Tether`：居民去办自己的需求、下班或离开聚落时，运行时按各个 `Tether` 的规定让他们就地松手。
- **岗位。** 岗位（`Post`）指列车驾驶室、载具座位、哨位或设施指定的座位等，由它管着在岗的居民：除了指名交给本人的事，
  规划器不再给他们派活，自身需求也不能直接把人带走（`Tenure`）。规划器只负责招人，有人就位后便不再过问；
  来源也可以直接任命某位居民，由其径直上岗（`Appointment`）。需求要么让居民暂时离开、岗位仍归其所有，要么结束任期、另行招人；
  下班和撤岗也会结束任期。这些都要等岗位的 `Station` 到达停留点才生效，不设期限：列车停靠车站、载具走完航线并停稳、设施的规程运行完毕。
  只有危险、紧急的需求、玩家的命令和岗位本身消失无需等待。居民若在停留点之前又到了上班时间，就继续留任。
- **形状与来源。** 玩家把设施画成方块、点、路线或区域（`Claimed`）；种类由 `Delegation` 声明，玩法由 `HoldingKind` 提供。
  设施还来自玩家或 AI 智能体的定义（`DefinedFacilities`，包括蓝图在 `on_built` 中附带的设施）、直接从方块认出的工作站（`Prefabs`），以及矿车、列车、
  施工订单等实体或服务（`RuntimeFacilities`）。
- **从代码登记设施。** 附属模组用 `BlockEnrollment` 登记方块或点，重复调用只登记一次，也可以在框选范围内按种类批量登记。
  每次成功调用 `DrawnFacilities.zone` 或 `DrawnFacilities.path` 都会新建一个区域或一条路线。
  记下 ID 后，可通过 `Fronts.of(colony)` 查询或删除。
  需要重试时，`ensureZone` 和 `ensurePath` 可按种类、世界坐标和生效设置复用设施。
  复用的设施可能由玩家创建，只有 `created()` 为真时才应将 ID 加入清理名单。
- **操作卡。** 设施定义将控件绑定到规程，并决定卡片提供哪些规程。连接工位或在样式中标记方块都不会自动生成操作卡。
  已加载的列车和马车只提供部件：列车可以同时提供驾驶控件和货物端口，而设施可以只提供装货操作。
  卓越前线的载具和武器站是带默认操作卡的预制设施，按钮只运行基于载具控件的普通规程；玩家定义的设施也可以绑定这些控件。
  任何设施的规程所选取的地点都可以排队：控件的 `Signal.travel` 报告抵达后才开始下一段。队列不存档。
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

### 由附属模组开局的聚落

Folkways 自己不会建立聚落。附属模组或整合包模组可以用 `core/colony/api` 的 `Founding` 安排自己的开局，何时、何地、
给谁、带什么物资都由该模组决定：

```java
Colony colony = Founding.found(server, name, founder);  // founder 可以为空：聚落暂时没有成员
Founding.admit(server, colony, player);                 // 无需邀请即成为成员；第一位成员成为创建者
Founding.enroll(colony, resident);                      // 已加载的居民，可加入聚落的种类均可
```

没有成员的聚落照常运作。加入聚落不影响玩家已有的其他聚落；交给队伍管理的聚落只能通过队伍加入。
该模组需要自己记住聚落 ID，避免重复开局。`Founding.switchTo` 可以为玩家切换到已加入的聚落。
`Colony.raze` 解散聚落时，当前选中它的成员会切换到自己加入的其他聚落（若有）。

Vanilla 的 `Settlers.admit` 按通常的条件接纳等待加入的新居民。附属模组可以指定落脚点，也可以让 Vanilla 在聚落持有的位置附近寻找。

### 不属于聚落的居民

由附属模组自行记账的地方（例如远处的据点）也可以让人看到居民在活动。Vanilla 的 `person/ambient` 中的
`AmbientResidents` 会放出只是看上去在生活的居民：

```java
AmbientResidents.spawn(level, position, id, life);      // 名字和外观由 id 决定
interface AmbientLife { Optional<AmbientScene> next(ResidentEntity resident); }   // 站在哪里、做什么、做多久
```

作息、职业和地点由附属模组决定；Folkways 负责让居民走过去、做出动作、睡觉，以及战斗或逃跑。这种居民不消耗也不产出任何
物品，任何聚落都不能收编，也不会存档：附属模组在该地点加载时放出，在它停止运转时移除。只有死亡是真实的。
每段活动结束后，`AmbientLife.finished` 报告完成、中断或无法到达。`died` 报告已确认的死亡，
`removed` 报告实体离开世界，包括区块卸载。

## 建在三层之上的系统

### 寻路与路网

`core/travel` 为每个聚落维护一张路网（`WayGraph`）：`Waypoints` 在居民走过的地方撒点并连边，`Roaming` 负责探索和裁剪。
设施的贡献加入跳跃边、改变边能不能走。边按真实步行速度计时，在 `folkways_core:fast_walk` 标签的方块上更快，
所以居民偏爱走铺过的路；方块变化会撤销受影响的边。`Colony.travel` 提供路网的只读快照，供调用方比较行程时间。
路线尚未探明时返回 `Later`，查询本身不会触发探索。

步行（`core/work/support/walk` 的 `Walking`）属于 Core，任何居民种类都可以使用；骑乘、马车和水下找气留在 Vanilla。
模块通过 `Legwork` 声明某项活动中的走动锻炼哪个工种。

规划器按路网的连通区域分配工作，居民只在自己所在的区域内干活和搬运物资。仓库或工作点周围还有未探明的站位时，
不会被判为不连通，这样才会有人前往探路。跨区域通道一旦接通，两地就合为一区。通道中断后，规划器会等待一小段时间
再拆分区域，以免短暂的中断打乱计划。

受小队指挥的居民需要个人补给时，会自行前往本区域内最近的有货仓库取用。区域内没有存货时，需求会保持未满足状态。
`PersonalSupply` 节点让居民在取货时就能使用物资，例如装上零件。若仍有缺口，由提交节点的一方再次提出需求。

### 仓库

聚落的仓库就是它以 `ColonyStores.ID` 持有的容器。`core/store` 负责登记：把可用的仓库提供给规划器，并显示其中的物资；
清点和存取由 `core/inventory` 完成。无论装了哪些模组，会搬运的居民都能使用仓库。玩法模块在同一批仓库上扩展：
Vanilla 让居民在带工作站升级的仓库处合成，并为每个仓库保存备货订单。

在 Vanilla 的机械动力集成中，聚落可以通过 `NetworkHandover` 分别接管或交还物流网络和链网。
物流网络的管理权限仍由机械动力检查。

居民携带的物品分为三部分，按数量区分，与背包格子无关，同一堆里可以各占一些。物品和背包上都不为此保存任何标记：

- **常驻**：所任职业的工具每种一件、装备配置、口粮和其他由 `PackKeeps` 规则指定的物品。
  由 `Kit` 计数，留在居民身上，多数在缺少时会去补充。
- **被规划**：规划器以 `Claims` 为后续工作预定的物品，由该工作消耗、交付或归还。借用中的工具和 AE2/RS2 批次的物品
  也这样预定，依据是它们各自存档的账目。
- **其他**：战利品、副产物、多余的工具等。其他工作可以预定它们，居民空闲时会把它们放进仓库。

### 小队与命令

在 `core/command/combat/group` 中，`UnitGroup` 保存小队 ID、成员名单、阵型和队员乘坐的载具。
`UnitGroups.form` 只编队，不下令。选中的成员恰好组成一支现有小队时，沿用该队，否则将选中的成员转入新小队。
只有主动解散小队或最后一名成员离队时，才会删除小队。

服务端附属模组可以通过 `core/command/api` 的 `SquadOrders` 在没有玩家时编队和下令。玩家已选中或编入快捷编队的居民不能参与。
附属模组撤销自己的命令时，小队仍然保留，后续命令也不受影响。`Vehicles.Provider.weaponRule` 可以单独调整一件车载武器的规则，
其余武器仍可继承方案中的设置。

玩家与附属模组共用 `UnitGroups` 和小队卡的进度。`Order.status()` 提供阶段、结束原因和失败成员。
`SquadOrders.find` 按小队和命令 ID 查找仍在执行的扩展命令。重启后只保留编队，
附属模组可用 `members` 和 `idleRoster` 核对名单及空闲情况后重新下令。

`Targets` 允许明确指定其他聚落的居民为攻击目标。不同聚落不会自动开战。
`ColonyDamage.sameColony` 检查双方是否同属任一聚落，包括加入多个聚落的玩家。
即使弹射物标记的是另一聚落，也会拦截来自友方的伤害。

客户端调用 `Overhead.keep` 可空手使用原有的俯瞰工具，返回的会话只能关闭自己打开的视角。
服务端仍会检查玩家对当前聚落的操作权限。

小队一次接受一条命令。`GroupCommand` 分别跟踪每名队员的执行进度，一人受阻时，其他队员仍可前往下一个路径点。
`AreaLoot` 将搜刮目标分给各个队员，同一目标一次只交给一人。
命令结束后，小队回到待命状态，
小队卡可以显示命令结束的原因（`EndReason`）。

命令属于居民的 UUID，不属于当时接到命令的实体。区块重新加载或同一维度内实体被替换后，`ResidentCommands` 会重新查找实体，
命令照常继续。其他维度的目的地无法到达，因此队员转移后会放弃旧命令，在落地处原地待命。
无论乘空投舱、载具、传送门还是其他模组的穿梭机，`UnitGroups` 都按同一流程处理抵达。
留在原维度的队员继续执行命令，玩家下达的命令只作用于与其同一维度的队员。
附属模组可以调用 `core/command/api` 中的 `CrewSelection.arriving`，为一组居民指定落点。命令不会存档。

跟随命令以实体为锚点，默认是下令的玩家，也可以指定其他玩家、居民或载具。
`SquadAnchor` 在锚点周围寻找落脚处，锚点移动一段距离后，`GroupCommand` 才会调整队员的位置。
队员遇袭时先自卫，再步行跟上。锚点死亡、离线或身处其他维度时，队员原地待命，等锚点回到同一维度再继续跟随。
玩家自己的快捷编队（0 号）列出正在跟随该玩家的居民。其他命令会取代跟随，玩家失去聚落权限时跟随也会结束。

### 施工与图纸

`core/build` 把图纸变成世界里的方块。图纸包括蓝图（截取或上传的结构）和样式（pattern）：用 Starlark 写的 CGA 风格形状文法，
由 `core/build/draft` 解释并贴合地形；内置风格在 Vanilla 的 `folkways/pattern/` 下。`BuildOrders` 和 `BuildSite`
把图纸拆成节点交给建筑工，创造模式下 `CreativePrinting` 直接放方块。损害管制（`MaintenanceOrders`）按记录的基准修复，
建成的施工默认会得到一个损害管制区域。`Buildings` 为每次建成的施工留一条轻量记录，供图纸的 `on_built` 脚本使用，
脚本的改动可以撤销和重跑。

附属模组可以通过 `core/build/api` 在服务端管理施工。

- `Construction.commission` 将库中的蓝图或样式交给建筑工施工。`Construction.raise` 分多个 tick 直接放置方块，无需建筑工或材料。
  订单与建筑共用 ID。用 `Construction.lookup` 查询订单卡上的进度，`completion` 等待结果，`cancel` 取消未完成的订单。
  重新加载后需按 ID 重新订阅。
- 对已经立在世界里的结构，`StandingBuildings.adopt` 按蓝图核对、登记建筑，并在服务端允许时运行 `on_built`。
  记录还在时不会重复登记。`StandingBuildings.runOnBuilt` 经过同样的检查，只运行 `on_built`，脚本中 `b.id == None`。
  它不登记建筑，也不自动去重或撤销。
  调用方负责避免重复运行，保管返回的状态路径以便清理。即使后续写入失败，先前成功的写入也会保留。
- `Demolition.queue` 让居民拆除已登记的建筑，`Demolition.removeNow` 立即拆除。两者都在受理时移除建筑记录并撤销脚本的改动，
  保留与其他建筑共用或状态已改变的方块。

### 舰船控制

- **终端和工位**。玩家将红石链接接收器（连接后成为终端）和工位方块连接到船上的不记名打字机
  （`BlockLinks`；脚本使用方块的 `links` 状态路径）。打字机以相对坐标保存两类位置。
  `HubPosts` 让就座居民在持有动力终端租约时也能操作已连接的工位。
  无人就座时，`PostRuns` 将工位任务留给聚落规划器，由它派居民前往工位。
- **飞行控制**。对于玩家自建的飞艇，AI 智能体根据玩家的要求定义设施规程和卡片。`tests/promo/` 中的 sortie 样板艇自行定义飞行命令。
  设施脚本读取船体位姿，通过 `HelmServo` 的 `setpoint` 信号设置目标位置或速度，以及目标航向。
  在打字机前就座的居民操作相连的驱动装置。`HelmFlight` 检查燃烧器和螺旋桨轴承，`AirshipPilot` 用离散 LQR 计算修正量，
  `PriorityFit` 将力和力矩分配给各终端。飞行任务不存档。
- **世界坐标**。`Reading.worldPoint` 将 XYZ 读数标为世界坐标。设施菜单打开时，对应位置会显示标记，例如空投舱的预计落点。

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
只保存经历、上次睡觉的住房情况、亲属关系和两个特质的 ID。Talk 只呈现这些结果，素材来自各领域记录在 Core 内存日志 `ColonyTopics` 里的近期事件。
`Residents.Chat` 中两位说话者的资料可以分别取自通过 `Residents.install` 注册的不同来源。各来源只提供聚落可以向成员公开的信息。

### 状态树与脚本

`core/state` 把聚落暴露成一棵可读写的状态树（`StateRegistry`）：

```
facilities/<名>   blocks/…   buildings/<id>   districts/<id>
nodes/<名>        fields/<名>   residents/…   …
```

写入先进 `StateDraft` 预览，确认后执行；可写范围由 `Scope` 限制。智能体的工具、建筑的 `on_built` 脚本和
Starlark 运行时（`core/script`）都走这棵树。

受信任的服务端 Java 代码可以通过 `StateContext.forExtension(colony, id, origin, scope)` 在没有玩家时访问状态树。
ID 标识附属模组，`scope` 限制可写范围，需要玩家的操作仍须有玩家参与。这个上下文和其他特权 Java 接口不向 Assistant 工具或客户端请求开放。
客户端的 `AssistantClient.prefill` 可以打开预填了问题的输入框，可附带框选范围，由玩家编辑和发送。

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

## 居民与武器

- 居民的 `ResidentKind` 以实体类型为键。居民参与哪些事务，通过种类的参与关系询问；身体的类只说明身体能做什么。
  附属模组可以注册自己的实体类型，以 Vanilla 的 `ResidentEntity` 作为身体，并用该类型的 ID 声明种类；
  不带需求（`living` 需求）的种类没有心情、人际关系和特质。渲染器、属性和 Epic Fight 补丁由附属模组自行注册。
- `WeaponHands` 是身体使用武器所需的能力：把背包里的真实物品移到主手，持有进行中的攻击，再把武器收回。
  身体能用哪些武器、是否徒手作战、能否操作武器站，也由它回答。只实现 `Body` 的种类不能使用武器。
- `core/combat/weapon` 的 `PersonalWeapons` 负责选择、取出和发射武器，适配器登记在 `Weapons` 和 `Loadouts`。
  玩法从 `Combatant` 接入：Vanilla 安装自己的 `ArmedCombatant`，加入坐骑、恐惧、威胁和宠物。
- 傀儡的主手属于它自己，直到 Folkways 取出武器。此时它自己的物品存放在会存档的附件里，
  战斗结束、玩家与它交互、死亡、离开聚落或重新加载时归还。

## 模块分工

- **Core 提供引擎**：以上所有机制，包括仓库和步行，不包含具体玩法内容，另有 `core.shell.<mod>` 下的全部第三方适配。
  适配只回答「怎么做」（端口、控件、武器怎么开火），不登记工种、区域和工作。
- **Vanilla 包含居民玩法**：工种、合成和烹饪等工作、持有物种类、预制设施、内置样式和区划种类，以及各集成的玩法部分（`vanilla.<mod>`），
  只在目标模组加载时启用。
- 被适配的对象在哪一层，适配就放在哪一层。Core 不能依赖 Vanilla，所以针对人类居民的适配留在 Vanilla；傀儡没有需求，连同武器使用都放在 Core。
  AE2 和 RS2 是例外，整体放在 Core。
- **扩展**（Airline、Assistant、Talk）在 Core 的 API 上实现各自的玩法。只有独立玩法才单独成模组。
  集成都是可选依赖；Core 启动时检查版本，不支持时关闭该集成。
