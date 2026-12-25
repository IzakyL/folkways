# Folkways

[![License][badge-license]](../LICENSE)
[![Last commit][badge-last-commit]](https://github.com/IzakyL/folkways/releases/tag/nightly)
[![Last release][badge-last-release]](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)
[![Discord][badge-discord]](https://discord.gg/n5T4x3mk9q)
[![KOOK][badge-kook]](https://kook.vip/5RTovu)

[English](../README.md) · 简体中文

Folkways 是面向 **NeoForge 1.21.1** 和 **Forge 1.20.1** 的聚落模组。
建立聚落，纳入方块和工作区域，再为居民设置工种优先级；聚落会规划取料、生产、搬运和建造。

**Forge 1.20.1** 的五个模组均使用 Java 17 和 Forge 47.4.10。请安装同一次构建的 Core 与 Vanilla，
另装 LDLib2 Forge 2.2.46.b 和 Kotlin for Forge 4.13.0。Airline 需要机械动力 6.0.8，助手与 Talk 按需安装。
请新建世界，与 NeoForge 存档分开使用。下方安装表对应 NeoForge，
另见 [Forge 开发环境](CONTRIBUTING.zh-CN.md#开发环境)和[联动版本](INTEGRATIONS.zh-CN.md)。

在 Forge 上，手持聚落之书对空使用建立聚落，再次使用打开面板。左击箱子或木桶即可将其纳入储物点。
副手拿着目标数量的物品，用聚落之书右击已纳入的容器设置库存。用聚落之书右击床招募居民。

**预发布阶段：** 存档、数据包格式与 Java API 仍可能随版本变化。体验 nightly 构建前，请备份世界。

[模组一览](#模组一览) · [安装](#安装) · [快速上手](#快速上手) · [模组联动](INTEGRATIONS.zh-CN.md) · [参与贡献](CONTRIBUTING.zh-CN.md)

## 玩法特色

- **用方块定义聚落。** 手持聚落之书左键点击箱子、床和工作站即可将其纳入聚落。
- **安排工种，由居民规划任务。** 在**居民分工**页设置优先级，聚落负责选择任务、物资和执行顺序。
- **一次设置，多人生效。** 居民和设施都可以放进能嵌套的分组。装备方案、工作时间、遇敌反应、分工以及谁能使用什么，都可以为整个聚落、分组或单个居民设置，以最近一级为准。修改先不生效，查看具体变化后一并保存。
- **划定工作区域。** 框选农田、牧场和渔场，选择作物、牲畜目标数量，或绘制巡逻路线。
- **维持容器库存。** 指定物品和目标数量，居民会通过制作、烧炼、收获或搬运补足。
- **照着样式建造。** 选择道路、桥梁、城墙、码头、矿场、铁路等样式，居民会清理现场并使用聚落库存施工。
- **涂抹区划。** 涂抹居民区、农田、林场、道路和城墙等区划，居民会规划并建造其中的街道和地块。
- **照顾居民。** 工作时间可以选择自由作息，或在 24 小时时间轴上拖出固定时段。居民在餐桌用餐、睡在自己的床上。居民会逐渐熟悉自己的工种，心情、房间和人际关系也会略微影响工作速度。
- **配装并守卫聚落。** 选择聚落报告附近有敌人时谁迎战、谁逃跑。为巡逻路线和哨点安排人手，或直接指挥居民和魔像。
- **保护并修复建筑。** 损害管制区域会扑灭火焰，并用聚落库存补回缺失的方块。
- **聊天与提问。** 安装 Talk 后居民会谈论自己的经历；安装 Assistant 后，由大语言模型（LLM）驱动的 AI 智能体可以回答聚落相关问题，也可以帮你调整设置（[详情](INTEGRATIONS.zh-CN.md#ai-智能体)）。

## 模组一览

七个目标共享 `mods/common/` 中的玩法，并组合[游戏版本和加载器适配](ARCHITECTURE.zh-CN.md)。

| 加载器与 Minecraft 版本 | 当前进度 |
| --- | --- |
| NeoForge 1.21.1 | 基准版本，使用下方安装说明。 |
| Forge 1.20.1 | 可构建五个模组，依赖见页首。 |
| Fabric 1.20.1、1.21.1、1.21.11、26.4.1 | 开发版，四个版本的客户端界面均使用 Elementa。 |
| NeoForge 26.1.2 | 开发版，五个模块均已构建，已通过木井图纸和建立聚落测试。 |

Fabric 客户端需要 Elementa 787、与游戏版本对应的 UniversalCraft 555 和 Fabric Language Kotlin 1.14.4。Vanilla 在 1.20.1 和 1.21.1 上需要 GeckoLib 4，在 1.21.11 和 26.4.1 上需要 GeckoLib 5。
各版本的 `blockwright-fabric*.toml` 列出了下载地址。
Fabric 1.21.11 和 26.4.1 缺少对应的 Ponder 构建，因此不显示教程页。

各版本可用的联动不同。试用 Fabric 开发构建前，请查看[开发环境和验证范围](CONTRIBUTING.zh-CN.md#开发环境)。

所有扩展都需要 Core，Airline 还需要 Vanilla。

| 模组               | 模块名           | 额外依赖                                          | 作用                                                                                       |
| ------------------ | ---------------- | ------------------------------------------------- | ------------------------------------------------------------------------------------------ |
| Folkways Core      | `core`           | —                                                 | 聚落引擎：自行规划工作的居民、寻路、聚落之书和管理面板、仓库、直接指挥和编队、施工与蓝图       |
| Folkways Vanilla   | `vanilla`        | Core                                              | 居民在原版方块中的工种：种植、畜牧、捕鱼、制作、搬运；内置建造样式；武器、装备和巡逻     |
| Folkways Airline   | `airline`        | Core、Vanilla、机械动力 6.0.10–6.0.x、Sable 2.0.6 | 机场图纸、勘测、塔台、跑道、直升机坪、滑行道和停机位，机场可建在 Sable 结构上随之移动    |
| Folkways Assistant | `assistant`      | Core；客户端和服务器都需安装                      | 由大语言模型（LLM）驱动的 AI 智能体，可查看聚落状态、回答问题并提出更改                  |
| Folkways Talk      | `talk`           | Core；客户端和服务器都需安装                      | 反映聚落生活的居民对话                                                                   |
| [Lootr 与 When Dungeons Arise](INTEGRATIONS.zh-CN.md#lootr) | 外部模组 | Core | 在强盗村使用**搜刮区域**，小队会收取下令玩家的个人战利品并挖掉刷怪笼 |

在俯瞰视图中，给整支小队下达新命令会保留原有编队。只选中部分队员或混选多支小队的成员下令时，所选成员会组成新小队。
清空选择或关闭卡片都会保留小队。要解散小队，选中整队，点击小队卡上的**解散小队**。

你可以选中整队统一下令。队员各自移动、巡逻或攻击，无需等待全员集合。即使有人受阻，其他队员也会继续执行命令。

**跟随**会让所选居民在你移动时留在你身边。他们遇袭会还击，随后跟上；你死亡、离线或身处其他维度时，他们会原地等待。
右键点击按钮，可以改选其他玩家、居民或载具作为跟随对象。按 Ctrl+0 也会让所选居民跟随你。
新命令会取代当前命令。

要搜刮一片区域，选中小队，点击**搜刮区域**，再点击两个对角，框出要搜刮的范围。
队员会分头搜刮已加载区块内的目标，优先挖掉刷怪笼。每名队员会在出发前确认去路和退路，把战利品装进自己的背包，先叠到同类物品上。
他们会跳过试炼刷怪笼、聚落自有的方块、受保护的方块和无权使用的容器。
所有队员的背包都装满后，小队会停止收取物品，继续挖掉剩余的刷怪笼。命令结束时，小队卡会提示背包已满。

第三方模组联动内置于 Core 和 Vanilla，见[模组联动](INTEGRATIONS.zh-CN.md)。从以前以独立 jar 发布联动的构建升级时，请移除旧的
`folkways-golems-*.jar`、`folkways-epicfight-*.jar`、`folkways-carving-*.jar`、`folkways-chiselsandbits-*.jar`、
`folkways-cookery-*.jar`、`folkways-carts-*.jar`、`folkways-firearms-*.jar` 和 `folkways-create-*.jar`。

在 NeoForge 1.21.1 上安装机械动力后，Vanilla 还提供[空投舱](INTEGRATIONS.zh-CN.md#空投舱)。对于自建的[船上机械](INTEGRATIONS.zh-CN.md#船上机械)或载具，
告诉 AI 智能体你希望居民做什么。它可以据此定义设施，并在设施卡片上提供相应操作。

## 安装

从上游的 [nightly 构建](https://github.com/IzakyL/folkways/releases/tag/nightly)下载预发布文件。
[正式版本](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)与 nightly 分开列出。

| 运行条件                                 | 版本                          |
| ---------------------------------------- | ----------------------------- |
| Minecraft                                | 1.21.1                        |
| [NeoForge](https://neoforged.net/)       | 21.1.233 或更新版本           |
| [LDLib2](https://modrinth.com/mod/ldlib) | 2.2.37 或更新版本，需单独安装 |

**Core 和 Vanilla 必装**，Airline、Assistant 和 Talk 按需安装。**所有 Folkways jar 必须来自同一次构建。**
Core 已内置 Ponder、Flywheel 和 Starlark 解释器。

## 快速上手

1. 用一本书合成**聚落之书**。
2. 右键打开面板，选择**新建聚落**。
3. 手持聚落之书左键点击箱子、床和工作站即可将其纳入聚落。
4. 生存模式下，在已纳入的箱子中准备食物，并留出空床。新人会陆续出现，在**概览**页点击**接纳一人**即可让一位新人入住。页面会列出尚缺的条件。
5. 潜行并滚动滚轮，在点选、框选区域和绘制路径之间切换。选择**框选区域**，左键依次点选地块的两个对角，再右键选择**农田**，即可在农田卡片中进行设置。
   设置**每日骨粉上限**后，农夫会给尚未成熟的作物施肥，每块农田每天不超过该上限。
6. 按 **V** 进入俯瞰视角，聚落之书的工具在此按用途分组。按 **Tab** 在**建设**（设置与施工）和**控制**（指挥居民和设施）之间切换。
   选中世界对象后，镜头以卡片的主体为焦点。滚动滚轮使镜头靠近或远离鼠标指向的位置（或选中的主体），
   继续向外滚动即可进入缩放条上的**沙盘**和**地图**视角。中键拖动平移视角，三维视角下按住 Alt 并拖动中键可环绕焦点。
   在**控制**模式下，可操作的设施上方会显示标记。将鼠标悬停在标记上可查看设施摘要，点击标记或设施即可打开菜单，查看详情并操作设施。
   鼠标悬停在带 › 的菜单项上或点击该项，即可展开子菜单。点击选项立即生效，按 Esc 可单独收起子菜单。
   悬停在菜单标题或状态灯上，可查看开关状态以及当前或最近一次操作。
   可以同时打开多个菜单。若新菜单会遮挡已有菜单，后者会自动关闭。再次点击标记可关闭菜单，按 Esc 可关闭最近打开的菜单。
   有警告或已打开菜单的设施移出视野后，屏幕边缘会显示提示。打开菜单还会显示设施的位置标记，需要输入位置时，可直接在场景中选点；
   按住 Shift 可连续选取多个地点，设施会依次前往；再次选取路线上较早的地点，即可循环巡逻。

面板的**教程**页提供各个系统的游戏内教程。

### 排查居民行为

在**设置**页开启**调试日志**后，任务中断和失败会即时出现在聊天栏，规划状态每 10 秒汇报一次。
开启期间，注视（32 格内）一名居民或一个已纳入方块，屏幕右侧会显示调试卡片，按住 Alt 滚动滚轮可翻看：

- **居民**：当前状态与工作阶段、排队的工作及其为何还没开始、冲动、携带物品与预留，以及近期事件。编号连线标出它接下来要去的地点。
- **已纳入方块**：容器的记录状态及其与实际内容的差异、预留，以及在此安排的工作和负责的居民。

附近已纳入的仓库会按聚落记录的新旧加上细框：绿色为已读取，黄色为待更新，灰色为未读取，蓝色为未加载，红色为不支持；
角上的红色标记表示记录与实际内容不一致。附近的路点图也会画出。调试信息只有开启者能看到，退出服务器后自动关闭。

## 更多文档

- [模组联动](INTEGRATIONS.zh-CN.md)：约三十个受支持的模组，以及 Assistant 和 Talk。
- [数据包](DATAPACKS.zh-CN.md)：`folkways/` 资源库文件夹、数据包注册表、标签和配置文件。
- [贡献指南](CONTRIBUTING.zh-CN.md)：从源码构建（[开发环境](CONTRIBUTING.zh-CN.md#开发环境)）、检查和 PR。

请在上游[报告问题](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml)或[提出功能建议](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml)，
也可以加入 [Discord](https://discord.gg/n5T4x3mk9q) 或 [KOOK](https://kook.vip/5RTovu) 参与社区讨论。

## 许可证

Folkways 使用 [MIT 许可证](../LICENSE)。内置的 [Starlark](https://github.com/bazelbuild/starlark) 使用 Apache-2.0；
[Ponder](https://github.com/Creators-of-Create/Ponder) 和 [Flywheel](https://github.com/Engine-Room/Flywheel) 使用 MIT，
对应许可证文本随 jar 放在 `META-INF/licenses/` 下。

`tests/promo/models/` 中按需准备的酒狐模型使用 **CC BY-NC-SA 4.0**，不属于 Folkways 的 MIT 授权范围，
仅用于宣传视频，不随模组分发。第三方组件与素材许可见 [THIRD_PARTY.md](THIRD_PARTY.md)。

[badge-license]: https://img.shields.io/github/license/IzakyL/folkways?style=flat-square&label=license&color=22c55e
[badge-last-commit]: https://img.shields.io/github/last-commit/IzakyL/folkways/master?style=flat-square&logo=github&logoColor=white&label=last%20commit&color=0ea5e9
[badge-last-release]: https://img.shields.io/badge/dynamic/regex?url=https%3A%2F%2Fapi.github.com%2Frepos%2FIzakyL%2Ffolkways%2Freleases%3Fper_page%3D100&search=%22tag_name%22%5Cs*%3A%5Cs*%22v%3F%5B0-9%5D%2B%5C.%5B0-9%5D%2B%28%3F%3A%5C.%5B0-9%5D%2B%29%3F%28%3F%3A-%28%3F%3Aalpha%7Cbeta%7Crc%29%5B%5E%22%5D*%29%3F%28%3F%3A%5C%2B%5B%5E%22%5D*%29%3F%22%5B%5Cs%5CS%5D*%3F%22published_at%22%5Cs*%3A%5Cs*%22%28%5B0-9%5D%7B4%7D-%5B0-9%5D%7B2%7D-%5B0-9%5D%7B2%7D%29&replace=%241&flags=i&label=last+release&color=0ea5e9&style=flat-square&logo=github&logoColor=white
[badge-discord]: https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white
[badge-kook]: https://img.shields.io/badge/KOOK-join-34D399?style=flat-square
