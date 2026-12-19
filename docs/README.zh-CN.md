# Folkways

[![License][badge-license]](../LICENSE)
[![Last commit][badge-last-commit]](https://github.com/IzakyL/folkways/releases/tag/nightly)
[![Last release][badge-last-release]](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)
[![Discord][badge-discord]](https://discord.gg/n5T4x3mk9q)
[![KOOK][badge-kook]](https://kook.vip/5RTovu)

[English](../README.md) · 简体中文

Folkways 是面向 **NeoForge 1.21.1** 和 **Forge 1.20.1** 的殖民地模组。
建立殖民地、登记方块和工作区域，再为居民设置工种优先级；殖民地会规划取料、生产、搬运和建造。

**Forge 1.20.1** 的五个模组均使用 Java 17 和 Forge 47.4.10。请安装同一次构建的 Core 与 Vanilla，
另装 LDLib2 Forge 2.2.46.b 和 Kotlin for Forge 4.13.0。Airline 需要机械动力 6.0.8，助手与 Talk 按需安装。
请新建世界，与 NeoForge 存档分开使用。下方安装表对应 NeoForge，
另见 [Forge 开发环境](CONTRIBUTING.zh-CN.md#开发环境)和[联动版本](INTEGRATIONS.zh-CN.md)。

在 Forge 上，手持殖民书对空使用建立殖民地，再次使用打开面板。左击箱子或木桶登记储物点。
副手拿着目标数量的物品，用殖民书右击已登记的容器设置库存。用殖民书右击床招募居民。

**预发布阶段：** 存档、数据包格式与 Java API 仍可能随版本变化。体验 nightly 构建前，请备份世界。

[模组一览](#模组一览) · [安装](#安装) · [快速上手](#快速上手) · [模组联动](INTEGRATIONS.zh-CN.md) · [参与贡献](CONTRIBUTING.zh-CN.md)

## 玩法特色

- **用方块定义殖民地。** 手持殖民书左键点击箱子、床和工作站即可登记。
- **安排工种，由居民规划任务。** 在**居民分工**页设置优先级，殖民地负责选择任务、物资和执行顺序。
- **划出工作区域。** 圈出农田、牧场和渔场，选择作物、牲畜目标数量，或绘制巡逻路线。
- **维持容器库存。** 指定物品和目标数量，居民会通过制作、烧炼、收获或搬运补足。
- **照着样式建造。** 选择道路、桥梁、城墙、码头、矿场、铁路等样式，居民会清理现场并使用殖民地库存施工。
- **涂抹区划。** 涂抹居民区、农田、林场、道路和城墙等区划，居民会规划并建造其中的街道和地块。
- **照顾居民。** 居民睡在自己的床上、在餐桌用餐、会因工作疲劳、逃离危险，并在工种上逐渐成长；心情、房间和人际关系会略微影响工作速度。
- **配装并守卫殖民地。** 分配装备方案，为巡逻路线和哨点安排人手，或直接指挥居民和魔像。
- **保护并修复建筑。** 损害管制区域会扑灭火焰，并用殖民地库存补回缺失的方块。
- **聊天与提问。** 安装 Talk 后居民会谈论自己的经历；安装 Assistant 后，由你配置的语言模型回答殖民地相关问题（[详情](INTEGRATIONS.zh-CN.md#聚落助手)）。

## 模组一览

七个目标共享 `mods/common/` 中的玩法，并组合[游戏版本和加载器适配](ARCHITECTURE.zh-CN.md)。

| 加载器与 Minecraft 版本 | 当前进度 |
| --- | --- |
| NeoForge 1.21.1 | 基准版本，使用下方安装说明。 |
| Forge 1.20.1 | 可构建五个模组，依赖见页首。 |
| Fabric 1.20.1、1.21.1、1.21.11、26.4.1 | 开发版，四个版本的客户端界面均使用 Elementa。 |
| NeoForge 26.1.2 | 开发版，五个模块均已构建，已通过木井图纸和建立殖民地测试。 |

Fabric 客户端需要 Elementa 787、与游戏版本对应的 UniversalCraft 555 和 Fabric Language Kotlin 1.14.4。Vanilla 在 1.20.1 和 1.21.1 上需要 GeckoLib 4，在 1.21.11 和 26.4.1 上需要 GeckoLib 5。
各版本的 `blockwright-fabric*.toml` 列出了下载地址。
Fabric 1.21.11 和 26.4.1 缺少对应的 Ponder 构建，因此不显示教程页。

各版本可用的联动不同。试用 Fabric 开发构建前，请查看[开发环境和验证范围](CONTRIBUTING.zh-CN.md#开发环境)。

所有扩展都需要 Core，Airline 还需要 Vanilla。

| 模组               | 模块名           | 额外依赖                                          | 作用                                                                                       |
| ------------------ | ---------------- | ------------------------------------------------- | ------------------------------------------------------------------------------------------ |
| Folkways Core      | `core`           | —                                                 | 殖民地引擎：自行规划工作的居民、寻路、殖民书和管理面板、直接指挥和编队、施工与蓝图         |
| Folkways Vanilla   | `vanilla`        | Core                                              | 居民在原版方块中的工种：种植、畜牧、捕鱼、制作、搬运；内置建造样式；武器、装备和巡逻       |
| Folkways Airline   | `airline`        | Core、Vanilla、机械动力 6.0.10–6.0.x、Sable 2.0.6 | 机场图纸、勘测、塔台、跑道、直升机坪、滑行道和停机位，机场可建在 Sable 结构上随之移动      |
| Folkways Assistant | `assistant`      | Core；客户端和服务器都需安装                      | 游戏内聊天助手，通过你配置的语言模型读取殖民地并回答问题                                   |
| Folkways Talk      | `talk`           | Core；客户端和服务器都需安装                      | 反映殖民地生活的居民对话                                                                   |

第三方模组联动内置于 Core 和 Vanilla，见[模组联动](INTEGRATIONS.zh-CN.md)。从以前以独立 jar 发布联动的构建升级时，请移除旧的
`folkways-golems-*.jar`、`folkways-epicfight-*.jar`、`folkways-carving-*.jar`、`folkways-chiselsandbits-*.jar`、
`folkways-cookery-*.jar`、`folkways-carts-*.jar`、`folkways-firearms-*.jar` 和 `folkways-create-*.jar`。

## 安装

从上游的 [nightly 构建](https://github.com/IzakyL/folkways/releases/tag/nightly)下载预发布文件。
[正式版本](https://github.com/IzakyL/folkways/releases?q=-tag%3Anightly)与 nightly 分开列出。

| 运行条件                                 | 版本                          |
| ---------------------------------------- | ----------------------------- |
| Minecraft                                | 1.21.1                        |
| [NeoForge](https://neoforged.net/)       | 21.1.233 或更新版本           |
| [LDLib2](https://modrinth.com/mod/ldlib) | 2.2.37 或更新版本，需单独安装 |

**Core 和 Vanilla 必装**，Airline、助手和 Talk 按需安装。**所有 Folkways jar 必须来自同一次构建。**
Core 已内置 Ponder、Flywheel 和 Starlark 解释器。

## 快速上手

1. 用一本书合成**殖民书**。
2. 右键打开面板，选择**新建殖民地**。
3. 手持殖民书左键点击箱子、床和工作站即可登记。
4. 生存模式下，在已登记的箱子中准备食物，并留出空床。新人会陆续出现，在**居民分工**页点击**接纳一人**即可接纳；**居民分工**页会列出尚缺的条件。
5. 潜行并滚动鼠标滚轮，把书切换到下一种手势：点选、圈地或画线。圈出地块的两个对角后右键并选择**农田**，农田的卡片随即打开供你设置。
   设置**每日骨粉上限**后，农民会给尚未成熟的作物施肥，每块农田每天不超过该上限。
6. 按 **V** 进入俯瞰视角，殖民书的工具在此按用途分组。按 **Tab** 在**建设**（设置与施工）和**控制**（指挥居民和设施）之间切换。
   选中世界对象后，镜头以卡片的主体为焦点。滚动滚轮使镜头靠近或远离鼠标指向的位置（或选中的主体），
   继续向外滚动即可进入缩放条上的**沙盘**和**地图**视角。中键拖动平移视角，三维视角下按住 Alt 并拖动中键可环绕焦点。

面板的**教程**页提供各个系统的游戏内教程。

### 排查居民行为

在**设置**页开启**调试日志**后，任务中断和失败会即时出现在聊天栏，规划状态每 10 秒汇报一次。
开启期间，注视（32 格内）一名居民或一个已登记方块，屏幕右侧会显示调试卡片，按住 Alt 滚动滚轮可翻看：

- **居民**：当前状态与工作阶段、排队的工作及其为何还没开始、冲动、携带物品与预留，以及近期事件。编号连线标出它接下来要去的地点。
- **已登记方块**：容器的记录状态及其与实际内容的差异、预留，以及在此安排的工作和负责的居民。

附近已登记的仓库会按殖民地记录的新旧加上细框：绿色为已读取，黄色为待更新，灰色为未读取，蓝色为未加载，红色为不支持；
角上的红色标记表示记录与实际内容不一致。附近的路点图也会画出。调试信息只有开启者能看到，退出服务器后自动关闭。

## 更多文档

- [模组联动](INTEGRATIONS.zh-CN.md)：约三十个受支持的模组，以及助手和 Talk。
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
