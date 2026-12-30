# 模组联动

[English](INTEGRATIONS.md) · 简体中文

Folkways 可以与不少模组配合使用。本页介绍各联动为聚落带来什么、如何开始使用以及需要注意的地方。
请先安装 **Core 和 Vanilla**；所有 Folkways jar 须来自同一次构建。除标注“仅客户端”的项目外，服务器和每个客户端都需要安装。

下表未标明加载器的版本适用于 NeoForge。Forge 1.20.1 使用[独立联动配置](../tests/platforms/forge1201/blockwright.toml)，
其中机械动力为 6.0.8，马车为 AstikorCarts Redux 1.2.5，模块化傀儡为 2.7.9，雕凿工艺为 20.1.20。
Forge 构建未包含 Create Simulated、Create: FireFighting Additions、Let it Walk!、Kaleidoscope Orchard 和 Sable。
空投舱、Create: Liberate 联动、Lootr 联动和 Create Aeronautics 飞艇操控仅在 NeoForge 1.21.1 上提供。

## 一览

| 模组 | Folkways jar | 联动内容 |
|---|---|---|
| [机械动力 Create](https://modrinth.com/mod/create) [6.0.7,7.0) | Core / Vanilla | 蓝图施工、列车、电梯、铺设铁路、通过物流网络订货、供设施读取的鼓风机气流读数 |
| Create Simulated 1.3.2+（Create Aeronautics 也内置），需同时安装机械动力 | Core | 控制中枢：用不记名打字机让一名居民就座操作控制终端和设施工位 |
| [机械动力：消防附加](https://modrinth.com/mod/create-firefighting-additions) 0.2.3-beta+ | Core / Vanilla | 损害管制使用灭火器和消防栓水带 |
| [Create Big Cannons](https://modrinth.com/mod/create-big-cannons) 5.11.7 (NeoForge), 5.11.4 (Forge) | Core | 炮架、自动炮和投弹迫击炮的设施控件和读数 |
| Create: Liberate 26.2.607-fix1 | Vanilla | 战备弹体 |
| [Lootr](https://modrinth.com/mod/lootr) 1.21.1-1.11.38.127 | Core | Lootr 容器中的物品分别属于每位玩家，因此不计入聚落储物设施；**搜刮区域**收取下令玩家的个人战利品 |
| [When Dungeons Arise](https://modrinth.com/mod/when-dungeons-arise) 1.21.1-2.1.68 | — | 强盗村中的刷怪笼和 Lootr 容器可用**搜刮区域**处理。 |
| [Sable](https://modrinth.com/mod/sable) | Core | 居民在 Create Aeronautics 飞船等子世界结构上生活和工作 |
| [Valkyrien Skies 2](https://modrinth.com/mod/valkyrien-skies/version/pOkdwuUh) 2.4.11 (Forge 1.20.1) | Core | 追踪移动船只上的方块和居民 |
| [Let it Walk!](https://www.curseforge.com/minecraft/mc-mods/let-it-walk) [0.1.5,0.2) | Core | 步行机成为设施，居民把它开到指定地点 |
| NeoForge 1.21.1 — Sable 2.0.6 和 Create [6.0.10,6.1) <br> Forge 1.20.1 — Create [6.0.8,6.1) | Folkways Airline（必需） | 机场图纸、勘测、塔台和移动着陆设施 |
| [AstikorCarts Redux](https://modrinth.com/mod/astikorcarts-redux) 1.2.2+ | Core + Vanilla | 车站之间的马车线路 |
| [Chisels & Bits](https://www.curseforge.com/minecraft/mc-mods/chisels-bits) 21.1.33 (NeoForge), 20.1.20 (Forge) | Core | 雕刻建筑与体素细节样式 |
| [森罗厨房 Kaleidoscope Cookery](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) 1.6.0+ | Core + Vanilla | 完整运作的聚落厨房和水田 |
| [森罗酒馆 Kaleidoscope Tavern](https://github.com/KaleidoscopeMods/KaleidoscopeTavern) 1.2.0+ | Core + Vanilla | 葡萄园、酿酒与吧台 |
| [森罗物语：果园 Kaleidoscope Orchard](https://modrinth.com/mod/kaleidoscope-orchard) 0.0.2+ | Vanilla | 果树摘果或砍伐，蓝莓和草莓田 |
| [模块化傀儡 Modular Golems](https://modrinth.com/mod/modular-golems) 3.1.43 | Core | 傀儡作为劳动力加入聚落 |
| [TACZ](https://modrinth.com/mod/timeless-and-classics-zero) 1.1.8+（含 1.2.0） | Core + Vanilla | 居民使用实体弹药射击 |
| [卓越前线 Superb Warfare](https://modrinth.com/mod/superb-warfare) [0.8.9.2,0.8.9.3) 及 Kotlin for Forge 5.x | Core + Vanilla | 居民使用枪械并操作火炮阵地 |
| [Epic Fight](https://modrinth.com/mod/epic-fight) 21.17.3.1 | Core | Epic Fight 原生近战、受击反应与动画 |
| [Sophisticated Storage](https://modrinth.com/mod/sophisticated-storage) 1.6.17+ | Core | 其容器可作为仓库；合成、切石升级兼作工作站 |
| [Curios](https://modrinth.com/mod/curios) 9.3.1+ / [Accessories](https://modrinth.com/mod/accessories) 1.1.0-beta.54+ | Core | 装备方案中的饰品槽，穿戴后获得真实效果 |
| [Sophisticated Backpacks](https://modrinth.com/mod/sophisticated-backpacks) 3.26.21+ | Core | 放置的背包可作为仓库；穿戴的背包为居民增加货物空间、升级功能和音乐 |
| [Storage Drawers](https://modrinth.com/mod/storagedrawers) 13.11.1+ | Core | 抽屉作为仓库，可直接或经控制器存取 |
| [Functional Storage](https://modrinth.com/mod/functional-storage) 1.5.7+ | Core | 抽屉作为仓库，可直接或经控制器存取 |
| [Create: Storage（ausmez 移植）](https://modrinth.com/mod/create-storage-neo-forge) 1.3.5+、Create 6.0.7+ | Core | 储物箱和放置的背包作为仓库；控制器用于存入物品 |
| [Tom’s Simple Storage](https://modrinth.com/mod/toms-storage) 2.0.8–2.x | Core / Vanilla | 经连接器和终端存取连通的库存网络；在终端向聚落下单 |
| [Colossal Chests](https://modrinth.com/mod/colossal-chests) 1.9.1+、CyclopsCore 1.30.1+ | Core | 完整的巨型箱子作为一个仓库 |
| [Mekanism QIO](https://modrinth.com/mod/mekanism) 10.7.0+ | Core | 经仪表盘存取 QIO 网络 |
| [Applied Energistics 2](https://modrinth.com/mod/ae2) 19.0.20-beta–19.x | Core | 终端作为仓库、下单网络自动合成，以及聚落工坊为网络加工 |
| [Refined Storage 2](https://modrinth.com/mod/refined-storage) 2.0.9–2.x | Core | 网格作为仓库、下单网络自动合成，以及聚落工坊为网络加工 |
| [GeckoLib](https://modrinth.com/mod/geckolib) 4.7.5+（NeoForge 1.21.1），[4.8.4,5)（Forge 1.20.1） | Vanilla，仅客户端 | 基岩版格式的居民模型 |
| [车万女仆 Touhou Little Maid](https://modrinth.com/mod/touhou-little-maid) 1.5+ | Vanilla | 女仆模型用作居民外观 |
| [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams-forge) 2101.1+ | Core | 把聚落交给队伍 |
| [JEI](https://modrinth.com/mod/jei) / [EMI](https://modrinth.com/mod/emi) | Core，仅客户端 | 把物品拖进 Folkways 的筛选格 |
| [Just Enough Characters（JEC）](https://www.curseforge.com/minecraft/mc-mods/just-enough-characters) [4.5,6) | Core，仅客户端 | 拼音搜索 |
| [Shoulder Surfing Reloaded](https://modrinth.com/mod/shoulder-surfing-reloaded) 5.0.1+ | Core，仅客户端 | 聚落之书沿其准星瞄准 |
| [Diorama](https://modrinth.com/mod/diorama) [0.13.0,0.16)（NeoForge 1.21.1）、0.15.1（Forge、NeoForge 26.1.2 和 Fabric 1.20.1 至 1.21.11） | Core，*仅客户端* | 俯瞰模式的远景地图 |
| [AppleSkin](https://modrinth.com/mod/appleskin) 2.5.x（Minecraft 1.20.1）、3.0.x（后续版本） | Core，仅客户端 | 俯瞰时隐藏其叠加层 |
| [Iris](https://modrinth.com/mod/iris) | Core，仅客户端 | 区域、房间和路线标记不投射光影阴影 |

### 关闭联动

有验证版本范围的联动在装有受支持版本时自动启用；已安装的版本不在范围内时，该联动会被关闭，并在日志中记录警告。
`config/folkways_core-integrations.toml` 为这些联动各提供一个以模组 ID 命名的开关：`create`、`createbigcannons`、`createfirefightingadd`、`simulated`、`modulargolems`、`epicfight`、`chiselsandbits`、`kaleidoscope_cookery`、`kaleidoscope_tavern`、`kaleidoscope_orchard`、`astikorcartsredux`、`lootr`、`tacz`、`superbwarfare`、`jecharacters`、`let_it_walk`；
设为 `false` 并重启即可关闭该联动。

Sophisticated Storage 与 Backpacks 还需 Sophisticated Core 1.5.33+；Functional Storage 需 Titanium 4.0.52+。
AE2、Refined Storage 与 Tom’s Simple Storage 支持到下一个大版本之前（不含）；其他仓储模组不设上限。

潜行并滚动滚轮可切换聚落之书的手势。点选时，左键纳入或移出目标。框选区域时，左键依次选两个对角。绘制路径时，左键逐个添加路径点。完成后右键选择区域或路线的用途。提到的 **教程** 都在聚落面板的 **教程** 页。

## 建造与运输

### 机械动力

居民会绕开运动中的机械装置。安装机械动力后：

- **蓝图施工。** 用机械动力的工具摆放蓝图，另一只手拿着聚落之书，选择 **交给聚落**。建造者会像对待普通建造单一样施工，创造模式下也一样，
  建成后可由**自动修复**维护。
- **列车。** 副手持聚落之书，用列车时刻表右键一列尚无时刻表的列车的驾驶座。拥有 **驾驶** 工种的居民负责开车，其他居民作为乘客搭乘。
  列车至少需要两个具名车站，等待条件只能是时间类。空手右键驾驶座即可收回时刻表。
  如需其他操作，请 AI 智能体为列车定义设施。例如，设施可以把目的地交给司机，也可以让居民把货物端口三格内的掉落物装上车。
- **电梯。** 选中 **纳入** 后左键有动力的机械动力电梯的滑轮。居民会走进轿厢、乘坐并走出；各层落脚处须平整无遮挡。
- **铺设铁路。** 选中 **样式** 绘制路径并选择 **铁路**，或涂抹 **铁路** 区划。居民会平整路基、开凿隧道、架桥，并铺设互相连通的机械动力轨道；
  线路须为直线或 45° 斜线，坡度平缓，转弯不超过 90°。
- **通过物流网络订货。** 选中 **纳入** 后，左键仓储管理器或库存链接以接管网络，左键青蛙港或邮箱用于收发货。
  拥有 **调度** 工种的居民在仓储管理器旁的岗位值守；**调度** 页会列出妨碍网络使用的问题。
- **曲柄与阀门手轮。** 居民可以按设定次数转动手摇曲柄或阀门手轮，让设施打开由它带动的门或转动轴承。
- **控制中枢。** 需要安装 Create Simulated（Create Aeronautics 已内置）。用**无线红石打字机**合成**不记名打字机**（也可合成回去），
  手持它右击频率为空的无线红石信号终端接收器，把它们转换为**控制终端**。右击带有按钮或世界选点控件的设施工位即可连接，再次右击即可断开。
  放下打字机，在其带标记的一面紧贴放置机械动力坐垫，设施就可召集居民就座操作终端。就座居民还能操作发射管等已连接的工位，飞行也不会中断。
  座位空着时，工位指令会派居民直接前往工位。破坏打字机会恢复原来的接收器。
  脚本可通过 `blocks/<realm>/<x>,<y>,<z>/links` 设置同一结构内所有相连终端和工位的格子列表。
- **鼓风机气流。** 围绕鼓风机搭建的设施可以读取气流在置物台或传送带处做哪种加工。

教程：铁路、调度、电梯，以及把机械动力蓝图交给聚落。

### 机械动力：消防附加

在损害管制区域设置中开启 **借用消防工具并补水**。居民会优先使用备好器材的消防栓柜，否则借用灭火器，并用区域内的水源、流体储罐或聚落库存中的水补充。

### Create Big Cannons

Forge 使用 CBC 5.11.4，搭配机械动力 6.0.8 和 Ritchie’s Projectile Library 2.1.1。
NeoForge 使用 CBC 5.11.7，搭配机械动力 6.0.7 至 6.0.x 和 Ritchie’s Projectile Library 2.1.2。AI 智能体把火炮底座、自动炮或投弹迫击炮设为设施后，
居民就能像玩家亲手操作那样使用它。居民要转动哪一路轴，就给那一路接上手摇曲柄。居民在 CBC 自身的安全限制内装填；炮闩和火炮装载器通过玩家自己搭的拉杆和换挡器操作，
或从炮口装填。聚落火控会避开聚落实体与方块。

### 空投舱

在 NeoForge 1.21.1 上安装机械动力后，Vanilla 提供**发射管**、**载人舱**和**补给舱**，也可装在 Sable 船上。
每次装填都要用机械动力的**动力活塞**或**黏性动力活塞**把空投舱推进发射管。发射管不会从附近的容器取舱。
每根发射管都有独立的 `fire` 控件和预计落点。可以请 AI 智能体定义一个设施，显示预计落点，并让你下令由居民发射。

可以把多根发射管绑定到同一设施，按需定义单独或成组发射。发射管也能用红石触发。
分乘多个载人舱的队员仍属于原小队。每名队员出舱后立即在各自的落点待命。

补给舱触地后先插入地面，再升起展开，成为发射管所属聚落的临时仓库。居民可以在舱体到期前自行前来取用物资。舱体到期或被击破时，剩余物品会掉落。

居民在载人舱内保持站姿。触地后，载人舱插入地面，顶盖向两侧滑开，升降台将居民托出地面。飞艇悬停时，空投舱每刻下降 3 格，与 Liberate 的默认速度一致。
Vanilla 可选支持 Create: Liberate 26.2.607-fix1，提供**布防舱**。

### 船上机械

搭好机械后，请 AI 智能体把它和操作部件设为设施。居民需要能走到操作位置，自动触发时也一样。
例如，给朝下的发射器装入 TNT，在顶面装一个石按钮，下方留空。居民按一次按钮，发射器就会投下一枚已点燃的 TNT。
给有动力的机械动力绳索滑轮接上离合器和换挡器，居民就能通过拉杆控制启停和换向。吊篮的停靠位置由你搭建的机械决定。
火炮用法见 [Create Big Cannons](#create-big-cannons)。
也可以把按钮连到不记名打字机，让驾驶员在飞行中按下按钮。站在高处的居民能看得更远，并向聚落火控报告目击的敌人。

### Sable

在 Minecraft 1.21.1 上，请在服务端和所有客户端安装对应加载器（Fabric 或 NeoForge）的 Sable 2.0.6。

居民可以走上走下飞船等子世界结构，结构移动时也能继续在上面工作，已纳入的方块会随飞船一起移动。
居民可以在相距四格以内的安全落脚点之间瞬移，以跨越结构之间或结构与岸边。

### Valkyrien Skies 2

在 Forge 1.20.1 上，服务端和客户端都安装 Valkyrien Skies 2.4.11 和 Kotlin for Forge。Core 会按船只的局部坐标记录方块，船只平移或转向时仍能定位这些方块。要停用联动，将 `config/folkways_core-integrations.toml` 中的 `valkyrienskies` 设为 `false` 后重启。

在 NeoForge 1.21.1 上使用 Create Aeronautics 自建飞艇时，告诉 AI 智能体你希望居民怎样驾驶。例如，可以请它定义一个设施，让你点选地面目的地，
由居民保持当前高度飞往该处。**控制**模式下有哪些命令由设施决定。纳入船上的木桶或连接打字机都不会自动生成飞行菜单。

每个气囊各用一个热气燃烧器，每个螺旋桨都要有动力并处于运行状态。在各燃烧器和各螺旋桨的离合器上分别装一个无线红石信号终端接收器，
逐个连接到不记名打字机。居民坐在打字机前操作驱动装置。居民离座后，终端停止输出。

使用自动控制时，飞艇要有约 10% 的升力余量，能在前后左右四向保持配平推进，也能向两边转向。最多支持 64 路驱动。
高度越高，气球提供的升力越小。等气球充气后再解缆，结束控制前先系泊。系泊、解缆和避障由玩家负责。
船体质量变化时，控制器会重新检查原有驱动能否配平飞艇。无法配平、动力中断或飞艇卸载时，自动控制结束。

### Let it Walk!

支持 Let it Walk! 0.1.5 至 0.1.x，搭配 Sable 2.0.6 与 Create 6.0.10。步行机行走时，居民可以在甲板上站立、走动和就座。
AI 智能体把步行机设为设施后，在**控制**模式下选中它并右键地面，站在 Pilot Controls 旁的居民会把它开过去。乘员必须事先在船上。
跳跃、飞行和 Remote Controller 仍由玩家操作。

### 机场（Folkways Airline）

Airline 提供机场图纸、勘测、塔台、跑道、直升机坪、滑行道和停机位。NeoForge 1.21.1 需要机械动力 6.0.10 至 6.0.x 与 Sable 2.0.6，机场可建在 Sable 结构上随之移动。
Forge 1.20.1 的固定机场需要机械动力 6.0.8 至 6.0.x。要在移动船体上建机场，还需安装 Valkyrien Skies 2.4.11，并启用 Core 的对应联动。

跑道按航向编号，标线与真实跑道相仿；相连道面即可滑行，无法到达的机位或跑道会报告。居民在塔台座位值守时塔台记为有人值守。
卓越前线的出动与降落按申请先后排队使用跑道；预订不写入存档。

### AstikorCarts Redux

绘制路径并选择 **马车线路**。每个点都是一个车站，最多 16 个；选择车型，以及 **往返** 或 **环线**。聚落会制作或取用一辆车，放在第一站。
搬运居民拉手推车；运输车需要从牧场调用一匹驯服的成年马。车辆在每站停靠，装卸聚落的配送货物。
居民去吃饭、睡觉或下班时，会把手推车连同货物留在原地，之后由接手的居民走完这一圈。
线路需要宽敞的入口和转角，不能有跳跃、落差或攀爬；马车不会搭乘列车或电梯。

如果设施提供指定目的地的操作，拉车的动物会直接听令。马可以独自拉车，也可以载着居民拉车。
没有牵引者或由玩家驾驶时，马车会拒绝指令。装货方式与[列车车厢](#机械动力)相同。设施也可以升降犁刀并存取工具。

教程：马车线路：车站与往返。

### Chisels & Bits

建造者用整块材料雕出造型，会因取整损失少量材料。自带样式包括鸟居、穹顶圆厅、哥特回廊、飞檐亭、石拱桥、收分城防和曲顶长廊。
用建设选区工具中的 **采集蓝图** 将选区保存为蓝图，在 **蓝图** 页管理。

从旧的 Folkways × Chisels & Bits jar 升级时，请看[模组一览](README.zh-CN.md#模组一览)下方的说明。

## 仓储与随身装备

### Forge 1.20.1 的仓储模组版本

请选择 Minecraft 1.20.1 对应的 Forge 版本。[Forge 配置](../tests/platforms/forge1201/blockwright.toml) 固定使用 Storage Drawers 12.15.1、
Functional Storage 1.2.14 与 Titanium 3.8.37、Sophisticated Storage 1.5.29 和 Backpacks 3.26.27 与
Sophisticated Core 1.5.47，以及 Colossal Chests 1.8.7 与 CyclopsCore 1.22.5。Create: Storage 1.2.7 支持储物箱、
放置的背包和控制器。该 Forge 版本没有储备箱，也没有简易储物箱的压缩升级。

网络仓储配置使用 Mekanism 10.4.16、AE2 15.4.12 与 GuideME 20.1.15、Tom’s Simple Storage 1.7.1 和
Refined Storage 1.12.4。使用 Refined Storage 1 时，聚落仅在合成队列为空时提交订单。工坊加工样板的输入和
输出各最多 9 项，每项 1–64 个物品，每种原料选用一种匹配物品。下文中 Refined Storage 2 的说明适用于 NeoForge 1.21.1。

### Lootr

执行**搜刮区域**时，小队会代下令的玩家打开 Lootr 的箱子、陷阱箱、木桶和潜影盒。队员走到容器旁时，Lootr 会为该玩家标记已开启。
队员只取走背包装得下的物品，保留容器方块和其他玩家的战利品。下令的玩家需保持在线。
小队不会搜刮矿车。个人战利品容器不能用作聚落仓库。

### 仓储模组的仓库

用聚落之书将受支持的容器纳入聚落，操作与普通箱子相同。居民遵守该模组自身的锁定、过滤和槽位上限。
会加工、转换、生成或销毁物品的升级或模式会使容器不可使用；框线和仓库页面显示原因，不会删除任何东西。
整合包可用方块标签准许或拒绝其他容器（见[数据包](DATAPACKS.zh-CN.md#标签)）。

纳入控制器等访问点后，所有相连的仓库都会自动加入，包括以后接入的仓库。如果能少走路，居民还会经网络转运货物。

- **Sophisticated Storage / Backpacks：** 放置的容器和背包是仓库；控制器和存储 IO 是访问点。合成、切石和锻造升级可配合 Vanilla 作为工作站。
- **Storage Drawers / Functional Storage：** 每个抽屉各是一个仓库；控制器和扩展是访问点。
  Fabric 1.20.1 和 1.21.1 使用 [Functional Storage Fabric 2.0.1](https://modrinth.com/mod/functional-storage-fabric)，无需 Titanium。
- **Create: Storage：** 储物箱和放置的背包是仓库；其控制器只能存入物品。
  Fabric 1.20.1 使用 [Create: Storage Refabricated 0.22](https://modrinth.com/mod/create-storage-refabricated)
  和 Create Fabric 6.0.8.1。安装 Refabricated 时，服务端和客户端都需要 Java 21。
- **Tom’s Simple Storage：** 连接器和终端是访问点。安装 Vanilla 后，已纳入的终端会多出**聚落物品**（按**一次**或**保持库存**订购聚落能制作的任何物品）
  和**聚落订单**（跟踪或取消这些请求）。
- **Colossal Chests：** 完整的巨型箱子是一个仓库。
- **Mekanism QIO：** 纳入 QIO 仪表盘；仪表盘及其驱动器须位于同一维度。不使用 QIO 合成。
  在 Fabric 1.20.1 上使用 QIO 时，请安装 [Mekanism for Fabric 0.1.1.12](https://modrinth.com/mod/mekanism-for-fabric) 和 Cloth Config。

### Applied Energistics 2 与 Refined Storage 2

用聚落之书纳入 ME 终端、合成终端或 ME 箱子（AE2），或者 Grid 和存储监控器（RS2）；同一网络的所有设备共享一份聚落库存，
居民可以在这里下单，让网络自动合成物品。开启 **网络代工** 工种（默认关闭）后，网络可以使用聚落工坊配方：居民领取材料、加工并把产物送回网络。
在**设施**页打开设备的设施卡片，可设置存入、取用、合成订单和**物品筛选**，并在**整个网络**下设置聚落订单能使用的合成 CPU 数量。

### 装备方案、饰品与背包

每名居民遵循一个 **装备方案**：穿戴槽位，加上带目标数量的武器、弹药和补给库存列表。**骑马** 会让居民领取牧场马匹和鞍。
居民从仓库领取所需物品并归还多余部分。

- **Curios / Accessories：** 居民拥有与玩家相同的饰品槽，穿戴后获得真实效果。
- **Sophisticated Backpacks：** 居民可同时在胸甲栏和 `back` 饰品槽各穿一个背包。穿戴的背包把库存加入居民自身的物品栏；合成、拾取、磁铁、喂食和唱片机升级与玩家一致。
- 居民死亡或随被拆除的聚落离开时，穿戴的饰品和背包连同内容物只掉落一次。

## 饮食

### 森罗厨房

用聚落之书纳入厨具作为 **厨房工作站**，在 **厨房** 页查看状态。只需为想要的成品菜下订单，拥有 **制作** 工种的居民会规划中间所有步骤。
居民还会耕种水田并共用厨具。热源须点燃并遮雨，炒菜放太久会烧焦。居民把菜摆上原生餐桌，相连餐桌周围的所有座位共享这些食物。

教程：**厨房** 目录下共十二节。

### 森罗酒馆

需要同时安装森罗厨房。居民会在葡萄地上搭棚架，然后榨汁、发酵并装瓶酿酒。
在用餐区内纳入吧台并选择 **吧台饮品**，居民会补货，用餐者会在那里喝酒。酒桶顶部需要能走上去，库存中还需备有桶和空瓶。

教程：酒馆：从葡萄园到一杯葡萄酒。

### 森罗物语：果园

需要同时安装森罗厨房和森罗酒馆。农田区划可以种果树、蓝莓和草莓。橙子、猕猴桃和柠檬树还要嫁接一个对应的水果，库存里需备有。
每种果树在作物列表中出现两次：**（砍伐）** 砍倒后补种，**（采集水果）** 只摘熟果，果树留着继续结果。
居民会把树根周围被吸干的土锄回泥土；树根旁有水时收成更多，但居民不会自己引水。

## 居民与防御

### 模块化傀儡

选中 **纳入** 后，左键自己拥有的傀儡即可接纳，再次点击则释放。傀儡按种类承担工种：金属傀儡负责搬运、建造和巡逻；
犬型傀儡负责搬运和巡逻；人形傀儡还能制作、驾驶列车和调度。傀儡不吃不睡，但和其他居民一样遵守工作时间，技能不会成长，会用背包里的修复材料自行修补。

人形傀儡和人一样使用**装备方案**里的武器，也能驻守哨位、操作武器站。你交给傀儡的物品仍归它自己，战斗结束后回到手上。
金属傀儡只使用专为它制作的武器，否则徒手作战；犬型傀儡始终徒手作战。方案里有傀儡用不了的武器时会拒绝分配；
给整个编组分配时，则列出用不了的傀儡。傀儡死亡时会掉落背包里的物品。

教程：傀儡：让你的傀儡为聚落干活。

### TACZ 与卓越前线（Core 与 Vanilla）

Forge 1.20.1 的可选战斗联动适配 TACZ 1.2.0-hotfix2、卓越前线 0.8.9.2 和 Epic Fight 20.15.3。
请使用各模组的 Forge 版本。[Forge 配置](../tests/platforms/forge1201/blockwright.toml) 默认在客户端加载 GeckoLib 4.8.6，以便并行加载模型时安全地访问动画变量。
使用卓越前线 0.8.9.2 时，请在客户端和服务端都安装 Kotlin for Forge 4.13.0，并改用 GeckoLib 4.8.4。
卓越前线的客户端混入需要读取模型计时字段，GeckoLib 4.8.5 已移除这些字段。请勿同时安装多个版本的 GeckoLib。

把受支持的枪械放入**装备方案**的库存条目，分配给居民，并在聚落库存中备好匹配的弹药，然后安排巡逻路线或哨位，或直接指挥居民。
居民只装填实体弹药，按枪械本身的节奏射击。同一聚落的实体与成员玩家之间免疫伤害，自动射击会避开聚落实体及方块。

- **TACZ：** 支持默认的 `tacz:` 枪械；不支持爆炸弹、燃烧弹和无限弹药。服务器可在 `folkways_core-tacz-server.toml` 中调整允许的枪械和射程。
- **卓越前线**（仅限已验证的 0.8.9.2 版本线）：Glock 17、MP5、AK-47、M4、M870 和 SVD，以及 MK-42、BL-132、MLE-1934、FH-77BW、迫击炮和 HPJ-11 火炮阵地。
  点选火炮阵地并选择 **独立武器站**，或将其放在哨位范围内；操作手用随身炮弹为其补弹。
  独立武器站自带操作卡，提供**瞄准**和**开火**。

为可以操作卓越前线载具的居民启用**载具乘员**工种。**载具配置**页按载具类型设定必需座位、乘员装备和补给。
默认情况下，驾驶位和射击位由乘员使用，其余座位供乘客使用。乘客无需启用该工种。点击**登乘**即可补齐缺少的乘员，
点击**放弃归属**即可放弃载具。

有乘员的载具自带操作卡。地面载具和直升机提供**移动**、**攻击**和**停止**，固定翼飞机提供**盘旋**；
飞机还可以降落和调整高度，支持加速或诱饵弹的载具会显示对应按钮。右键执行默认命令，按住 Shift 可让多个地点排队，再次选取路线上较早的地点即可循环巡逻。有多个机场时，点击**降落**可选择机场。同时选中多辆载具时显示它们共有的命令。
飞机在聚落机场起降。需要其他操作时，可以请 AI 智能体另外定义设施。

### Epic Fight

手持 Epic Fight 可识别的近战武器的居民会使用其原生攻击、受击反应、硬直和动作；安装 GeckoLib 时，基岩版模型会套用其骨架。
居民不会使用 Epic Fight 的闪避、举盾或空手招式。

### GeckoLib 与车万女仆

GeckoLib 让居民可以在 **模型池** 页使用基岩版格式模型；未安装时这些外观会退回为皮肤。
安装车万女仆后，内置女仆和已安装的模型包会出现在模型池中，可逐个或按包选用（客户端需要 GeckoLib）。骨骼与酒狐兼容的模型也会播放居民的工作与休闲动作。

## 聚落管理与界面

- **FTB Teams：** 创始人可在 **成员** 页选择 **交给 FTB 队伍管理**。之后成员由队伍管理，队长持有创始人权限，并可收回聚落。
  Fabric 1.20.1、1.21.1 和 1.21.11 分别使用 FTB Teams 2001.3.2、2101.1.12 和 2111.1.1，另装 FTB Library 与 Architectury。
  NeoForge 26.1.2 使用 FTB Teams 26.1.2.5 和 FTB Library 26.1.2.13。
- **JEI / EMI：** 把配方查看器中的物品拖进 Folkways 的筛选格和选择格。
- **Just Enough Characters：** 在物品与目录选择器、居民分工和库存页支持拼音搜索。联动关闭或不兼容时，仍可按原文搜索。
  拼音可与[选择器搜索语法](DATAPACKS.zh-CN.md#配置文件)搭配使用，也可在居民分工和设施页按名称搜索，例如 `name:zhang`。
- **Shoulder Surfing Reloaded：** 聚落之书沿第三人称准星瞄准。
- **AppleSkin：** 俯瞰时，其叠加层随生命条和饥饿条一起隐藏。
- **Iris：** 使用光影包时，Folkways 的区域、房间与路线标记不会投射阴影。

### Diorama

在俯瞰模式下向外滚动滚轮，透视逐渐变平，随后淡入 Diorama 地图。可以继续缩放和平移地图，
也可以向内滚动回到地形视图。列车、动态结构和 Sable 飞艇会显示在地图上的实际位置。未安装 Diorama 时，拉远到渲染范围边缘后停止。屏幕右侧的缩放条标出视图所处的阶段
（**3D**、**沙盘**、**地图**），也可以拖动或点击它代替滚轮。
此联动使用 Diorama 的实验性 MapView API。

## AI 智能体

Folkways Assistant 提供由大语言模型（LLM）驱动的 AI 智能体。客户端和服务器都安装该模组后，点击聚落界面上的智能体图标，或在控制设置中绑定**打开 AI 智能体**。
在**设置**中从服务商预设（如 OpenAI、Anthropic、Google Gemini、DeepSeek 或本地模型服务）或 Custom 开始，修改 API 协议、服务地址和模型 ID，
端点需要时填写 API 密钥。然后就可以问“Anna 为什么闲着？”或“聚落缺什么？”。

- **隐私。** 智能体在客户端运行，把你的问题和它读取的聚落数据发送给你配置的服务商。凭证留在客户端的 `config/jpi-mini/` 中；智能体设置保存在
  `config/folkways-assistant.json`。
- **更改。** 智能体在「确认更改」窗口中逐组展示更改，提供「定位」「确认」和「拒绝」，并在你决定前把待定更改标在世界中。
  开启**自动确认：常规设置**后，智能体会自动确认普通设置变更；修改设施定义、设施参数或聚落脚本始终需要你确认。创造模式下，建造也可以直接建成。
- **图片。** 智能体会从附近视角截图来检查草案；使用纯文本模型时，在**设置**中关闭**模型支持图片输入**。
- **历史。** 客户端按世界或服务器分别保存每位玩家的对话。打开「历史对话」可以继续之前的对话，也可以请智能体查阅旧对话。
- **玩家自建设施。** 请智能体指定一台机械，例如由拉杆操纵的铁门或由阀门手轮升起的门。它会在不移动机械的情况下弄清每个操作位的作用，并把读取的部件标在世界中。
  设施卡片可从**设施**或**控制**模式打开，用于执行操作、查看读数和修改参数。能把物品加工成别的物品的机械可以设成工坊为订单供料，
  自建的升降机和渡船可以搭载居民，这样的大门开启时居民可以步行通过。保存后的设施所有成员都能使用，无论是否安装 Folkways Assistant。
- **载具。** 可以请智能体把设施绑定到已加载的聚落载具（例如卓越前线载具、已牵引的马车或机械动力列车），
  并指定卡片上需要的操作。例如，可以让马车只接受装货指令。

## 居民聊天

Folkways Talk 会在居民头顶用气泡显示日常对话和关于心情的感想，内容取自居民的实际经历。对话默认使用模板。
如需由语言模型撰写，在 Talk 设置中启用并选择**对话使用的配置**（与智能体共享，也可在**管理 AI 配置**中添加）。
此后客户端会把可见对话者的状态及附近近期发生的聚落事件发送给该服务商。模型不得虚构具体细节。
