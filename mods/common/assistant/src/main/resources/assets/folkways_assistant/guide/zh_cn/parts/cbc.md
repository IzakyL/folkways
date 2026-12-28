## `aim`
<!-- guide:parts/aim requires=createbigcannons -->

设置受支持的机械动力火炮炮架的偏航和俯仰。
实数向量 `[yaw, pitch]`，单位为度。偏航范围 -360 至 360，俯仰范围以部件显示的最大俯角和仰角为准。
尚未组装的炮架也可能显示此部件，此时俯仰范围为零。给原生组装输入供电并确认 `assembled`，断开组装供电会拆解炮架。
给每一路需要转动的轴接上机械动力的手摇曲柄，重炮可加减速齿轮。写入角度后用 `folkways_core:cbc/aim`
或机械图的偏航和俯仰确认。炮架用 CBC 的原生转角限位控制最后不足一刻的转动。轴正由其他动力源驱动时返回忙碌，
炮也必须可由炮架转动且没有卡住。

此部件转动炮架承载的任何火炮：大炮、自动炮或投弹迫击炮。带握把的自动炮由坐在炮位上的射手瞄准，其炮架没有 `aim`。
适配的是常规炮架方块实体，固定炮架和炮车没有此部件。

在大炮上，此部件还为 `@std//ballistics` 发布 `<控件>.ballistics`（见 `guide:facilities`）：转轴、炮口距离、炮架坐标系、
瞄准范围、`loaded` 和炮膛现有装填的弹道，逐格列出的炮膛（`item`、`cell`，以及大型药筒的 `power` 和 `spent`），
`tube`、`chambers`、`max_stress`、`ram_strength`、`ram_reach`、CBC 的卡弹失效是否开启，以及 `munitions`：按物品给出
弹体自身的发射威力、重力、速度保留、尺寸和爆炸范围，发射药包的威力和承压，以及大型药筒按其
`createbigcannons:power` 组件每级的威力和承压。

## `breech`
<!-- guide:parts/breech requires=createbigcannons -->

像玩家亲手装填那样，经速射炮闩向已组装的大炮装填，每次存入一件弹药。
物品端口，适用于水平组装且带速射炮闩的大炮。先存入一枚弹体，再逐件存入发射药或大型弹药。
第一次存入在需要时打开炮闩，并等待 CBC 的 `quickfiringBreechOpeningCooldown`（开关各默认 5 刻）。
开闩会像原生拉杆那样弹出用过的大型弹药；炮膛里有未击发的装药时端口不会开闩。之后每次存入都把装药向里推一格。
炮闩自己只能推动一件弹药，更长的一列要像用装药杆那样推入：装药杆一次最多推 `ramRodStrength` 件（默认 3），
之后要等 `loadingToolCooldown`（默认 20 刻），冷却期间存入返回忙碌。因此手工装填最多 `ramRodStrength + 1` 格。

大型药筒的装药量存在 `createbigcannons:power` 数据组件中（默认 1 至 4）；请求时要带上这个组件，空药筒无法点燃。
击发后的药筒会留在第一个药室里成为空药筒。下一次存入会打开炮闩，把它作为物品弹出；若炮闩已经开着而里面是空药筒，
端口会像手工那样先关上再打开。

CBC 不能安全击发的装填会被拒绝并给出原因：发射药先于弹体、第二枚弹体、最靠炮闩的发射药无法点燃、
CBC 不接受的发射药组合（大型弹药必须最靠炮闩）、发射药落在非药室的格子里，或发射药总承压超过
`getMaxSafeCharges`（材料与炮闩强度中较低者；所有速射炮闩的强度都是 2，除非数据包调高，否则只能装两份发射药）。
从 `folkways_core:cbc/refusal` 读取原因。用 `folkways_core:cbc/charges`（弹体后方的发射药数）、
`folkways_core:cbc/projectile`（弹体的方块 ID）、`folkways_core:cbc/stress`（`[承压, 安全上限]`）和
`folkways_core:cbc/loaded` 查看装填情况。例程可在每次存入后等待 `charges`。端口按装填顺序列出炮膛内容，无法取出。

CBC 装填大炮的其他方式：

- 楔式炮闩和镙式炮闩只在动力驱动下开合，火炮装载器靠装药机头把弹药推进炮管。两者都不是手上动作，
  Folkways 不为它们提供部件，而是操作玩家自己搭的装填结构。用 `mechanism()` 找到它，再用 `probe()` 逐个校准控件：
  哪个拉杆或离合器开关炮闩，哪个换挡器或离合器让装药机头伸出和收回。写一个按顺序操作它们的 Starlark 例程，
  炮架重新组装后用 `charges`、`projectile` 和 `loaded` 确认装填（见 `guide:facilities`）。
- 玩家也可以从炮口塞入弹药再用装药杆推入：使用 `muzzle` 和 `ram` 部件。

## `muzzle`
<!-- guide:parts/muzzle requires=createbigcannons -->

像玩家亲手操作那样，把一件弹药塞进已组装大炮的炮口。
物品端口，适用于水平组装、炮管最后一格在炮口处敞开且未与其他炮块相连的大炮，与炮闩种类无关。每次存入一件弹药，
放进炮口那一格并顺着炮膛朝向，且只能在这一格为空时放入：放下一件前先用 `ram` 推下去。先放发射药，最后放弹体。
端口会拒绝以下情况并把原因写入 `folkways_core:cbc/refusal`：弹药推不到装填处（装药杆只能伸进 `ramRodReach` 格，
默认 5，所以长于 `ramRodReach + 1` 格的炮管无法从炮口装填）、炮膛里已有弹体或中途有空格、药室里有空药筒
（打开炮闩将其退出），以及推到位后 CBC 无法安全击发的装填，规则与 `breech` 相同。端口从第一个药室向外列出
炮膛内容，无法取出。

## `ram`
<!-- guide:parts/ram requires=createbigcannons -->

用装药杆往已组装大炮的炮口里推一下。
脉冲，适用的大炮与 `muzzle` 相同。每推一下，找到离炮口 `ramRodReach` 格以内的第一件弹药，把它后面的一列向里推一格，
最多推 `ramRodStrength` 件，且只能推进敞开的炮管；已经顶住炮闩的一列不会移动。每推一下用时 `loadingToolCooldown`
刻（默认 20）。什么都没推动时写入被拒绝，原因写入 `folkways_core:cbc/refusal`。塞进炮口的弹药要推的次数等于
炮口与装填顶端之间的格数；`@std//ballistics` 会算好次数。

## `ammo`
<!-- guide:parts/ammo requires=createbigcannons -->

像玩家亲手操作那样，为炮架上的自动炮或投弹迫击炮供弹。
物品端口。在自动炮上，它是炮尾的弹药容器槽：槽空时存入一个装满的机炮弹药箱，任何时候都可以取出容器，
用完与否都行。更换容器时先取出旧的，再存入新的。`folkways_core:cbc/ammo` 统计容器和炮尾队列中剩余的弹数，
有剩余时 `folkways_core:cbc/loaded` 为真。

在投弹迫击炮上，它是炮口：存入一枚 CBC 认作 `DropMortarMunition` 的炮弹。CBC 要求炮管为空且没有正在下落的炮弹。
迫击炮在 `dropMortarDelay`（默认 5 刻）后自行发射，炮弹下落期间 `loaded` 为真。之后同一位居民要等
`dropMortarItemCooldown`（默认 40 刻）才能再投同种炮弹，期间存入返回忙碌。投弹迫击炮没有 `fire` 部件。

从 `folkways_core:cbc/refusal` 读取拒绝原因。这两种火炮都不报告 `ballistics`。

## `fire`
<!-- guide:parts/fire requires=create,createbigcannons -->

有两种互不相关的方块都把部件命名为 `fire`：发射管和炮架。先确认部件所在的方块，只看对应的一节。

**发射管。** 投下已装填的空投舱。`fire` 位于发射管下半部，为无参数脉冲。须先用机械动力的动力活塞或黏性动力活塞
推入空投舱。发射前读取 `loaded`、`blocked_below`、`kind` 和 `payload`（货物或乘员的 UUID）。发射管为空或下方受阻时，
写入会被拒绝。`landing` 是预计落点的世界坐标。每根发射管各有一个 `fire`，只触发玩家指定的发射管。

**炮架。** 让炮架上的火炮开火：大炮为脉冲，自动炮为强度。
在大炮上为无参数脉冲。要求已水平组装的大炮，装填需从可点燃的发射药开始，连续延伸至弹体。
先检查 `assembled`、`loaded` 和瞄准角度。若速射炮闩打开，适配器会开始关闭并等开启进度降为零，
再调用一次原生供电输入。再次装填或重试前重新读 `loaded`。滑动和镙式炮闩须先由玩家的结构关闭。

在自动炮上取 0 至 15 的整数强度，即炮架会收到的红石信号强度。大于零时炮尾按 CBC 对该强度的节奏持续发射弹药
（强度 1 每发间隔 120 刻，强度 15 间隔 4 刻），为零时停火。`folkways_core:cbc/fire_rate` 读回当前强度。
炮架处的红石变化会按其自身信号重新设置强度。
