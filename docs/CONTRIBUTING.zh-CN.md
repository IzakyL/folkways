# 参与 Folkways 贡献

[English](CONTRIBUTING.md) · 简体中文

欢迎向 [IzakyL/folkways](https://github.com/IzakyL/folkways) 提交问题报告、文档、翻译、建筑样式和代码贡献。
安装与玩法入门请先阅读 [README](README.zh-CN.md)；代码怎么组织见[架构](ARCHITECTURE.zh-CN.md)。

[报告问题](#报告问题) · [准备开发环境](#开发环境) · [验证修改](#验证修改) ·
[提交 PR](#提交-pr) · [存档兼容性](#存档兼容性) · [贡献约定](#贡献约定)

## 报告问题

使用[问题报告表单](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml)，说明操作步骤、预期结果与实际现象。
列出 Minecraft、NeoForge、LDLib2、所有已安装 Folkways jar 的版本，以及其他模组清单。
附上 `logs/latest.log`；发生崩溃时，再附上 `crash-reports/` 中对应的报告。
居民行为异常时，可先开启**调试日志**，注视相关居民或方块，把调试卡片截图附上；用法见 [README](README.zh-CN.md#排查居民行为)。

新功能请使用[功能建议表单](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml)，
描述期望行为、使用场景，以及考虑过的替代方案。

## 开发环境

需要 JDK 21 和 Node.js 22.14 或更新版本；Gradle 使用仓库内的 wrapper（Windows 用 `gradlew.bat`）。在仓库根目录执行：

```sh
npm ci           # 锁定的测试依赖，包括 Blockwright SDK
npm run setup    # 下载 blockwright.toml 锁定的测试模组
./gradlew build  # 第一次构建联网解析依赖
```

第一次运行 Gradle 前必须先执行 setup，修改 [`blockwright.toml`](../blockwright.toml) 后也要重新执行。
第一次构建之后，Gradle 一律使用 `--offline`。模组 jar 汇总到 `build/libs/`；每个模组是 `mods/` 下的一个 Gradle 子项目
（见[模组一览](README.zh-CN.md#模组一览)）。

CI 运行在 Linux x64 上。[Blockwright](https://github.com/IzakyL/blockwright) 也把 Windows 11 x64 作为候选开发平台；
在那里跑客户端测试需要已登录的桌面和支持 OpenGL 的 GPU。报告结果时请注明平台。

## 验证修改

先运行无需启动 Minecraft 的检查：

```sh
npm run test:unit
npm run typecheck
./gradlew check
```

行为变更应新增或更新测试，玩家可观察到的行为优先用黑盒 e2e 测试覆盖。然后运行所改模组的 GameTests：
用 `-Psuite` 选择套件（默认 `core`），用 `-Ptests` 缩小范围，接受类名、`Class#method` 或 `/正则/`：

```sh
./gradlew --offline -Psuite=core -Ptests=PlanLifecycleGameTests runGameTestServer
```

每个模组有一个套件（`core`、`vanilla`、`assistant`、`airline`），每个集成有一个或多个以它命名的套件
（`create`、`cookery`、`tacz`、`ae2`、`storage-drawers`……）；完整清单和各自加载的模组见 `tests/gametest/suites.json`。
使用 `-Psuite=vanilla-no-create -Ptests=VanillaDropPodGameTests` 检查未安装 Create 时的空投舱；常规 `vanilla` 套件还会加载 Create 以测试铁路。
`save-upgrade` 重新加载一份发布版存档（见[存档兼容性](#存档兼容性)）。套件请逐个运行以控制内存，
运行前在运行目录的 `eula.txt` 中接受 Minecraft EULA。`npm run test:airline:shards` 用多个服务器并行运行 Airline 套件。

CI 运行构建检查、按模组划分的 GameTests 和一个真实客户端冒烟测试，不运行全部客户端套件；见 `.github/workflows/build.yml`。

## 提交 PR

1. 在自己的 fork 中创建聚焦单一主题的分支。
2. 遵循下方约定，更新相关测试和文档。
3. 运行与改动相关的检查和游戏测试。
4. 向 [IzakyL/folkways](https://github.com/IzakyL/folkways/pulls) 提交 PR，说明问题、修改后的行为和验证方式；列明未运行的检查及剩余限制。

PR 以 squash 方式合并到 master。提交信息使用 `type(scope): summary` 格式，例如：

```text
fix(plan): keep rations out of cargo
feat(draft): add a dock pattern
```

## 存档兼容性

### 版本

所有模组统一以 `0.MINOR.PATCH` 发布：PATCH 是修复和小改动，MINOR 是新功能或新玩法。1.0.0 之前不承诺扩展 API 稳定，
客户端和服务器必须使用同一构建。

存档格式由 `DataVersion` 单独记录，这是所有模组共享、单调递增的一个数字。修改持久化格式的 PR 合入时递增一次。

### 兼容承诺

- 每个正式版和 master 提交（包括 nightly）都能打开此前所有正式版和 master 提交的存档，并向前迁移。
  未合入的分支和本地构建不作承诺，也不支持降级。
- 升级期间请保留所有持有数据的模组：缺失的模组无法迁移自己的数据。
- 迁移只改写世界 NBT。命令、数据包、资源包、配置文件和样式须使用当前 ID；导出的蓝图在导入时自动规范化。

### 迁移机制

Core 的 `base.persist.upgrade` 在任何读取方看到之前先升级原始 NBT。每个持有世界数据的模组从自己的 `upgrade` 包注册迁移步骤：

```java
interface Step {                 // 例如 core/upgrade/V5_Facilities
    int target();                // 升级到的 DataVersion
    Surface surface();           // COLONY_REGISTRY | CROP_CARE | ENTITY | BLOCK_ENTITY
    void apply(CompoundTag raw); // 原始 NBT，字面量键
}
```

改名的注册 ID 用 NeoForge 别名解析，物品组件由各自的编解码器规范化。没有版本戳的数据按当前格式处理，因此命令和模板不会被误迁移。

### 修改持久化格式

只与 `origin/master` 上已有的格式比较。PR 是 squash 合并的，所以分支内先写后改的格式、尚未合入 master 的模组，
都直接改成最终形态：不写迁移步骤、缺字段回退、版本判断或旧格式测试。

1. 修改写入和读取代码。可能合法缺失的字段保持可选。
2. 每个 PR 只递增一次 `DataVersion.CURRENT`，并在所属模组的 `upgrade` 包中新增 `Vn_Description` 步骤。
3. 用当前 `origin/master` 写出的存档加载并重新保存一次。不要提交样例存档或迁移测试；`save-upgrade` 套件的发布版夹具是唯一例外。
4. 运行 `./gradlew --offline check` 及受影响的 GameTests。

master 上的步骤冻结不可改，修正需新增版本和步骤；`check` 中的 `checkDataUpgrades` 会检查这一点。
没有检查能发现漏了递增版本的格式变化，只能依靠评审和第 3 步。

## 贡献约定

### 模组划分

- **Core 提供引擎**：[架构](ARCHITECTURE.zh-CN.md)里的所有机制，以及 `core.shell.<mod>` 下的全部第三方适配。
  适配只回答「怎么做」（端口、控件、武器怎么开火），不登记职业、区域和工作。
- **Vanilla 包含居民玩法**：职业、工作、预制设施、内置样式和区划种类，以及各集成的玩法部分（`vanilla.<mod>`），只在目标模组加载时启用。
- 被适配的对象在哪一层，适配就放在哪一层。Core 不能依赖 Vanilla，所以针对人类居民的适配留在 Vanilla；傀儡没有需求，放在 Core。
  AE2 和 RS2 是例外，整体放在 Core。
- 只有独立玩法才单独成模组（Airline、Assistant）。集成都是可选依赖；Core 启动时检查版本，不支持时关闭该集成。

### 设施

- 新玩法就是一种设施：通过控件读写世界，通过提交节点让居民干活，通过贡献影响别的系统（见[架构](ARCHITECTURE.zh-CN.md#设施)）。
- 设施状态以世界为准。规程失败后重新提交，按新的读数重新规划；贡献每次重建，不进存档。
- 物流路线只由设施声明，不从方块摆放识别；写入控件只在规程运行中发生。
- 玩家定义的设施，玩法决策写在它的 Starlark 脚本里。Starlark 跑得太慢的运算放进 Java 内置函数，脚本需要的世界数据以主线程取得的读数传入。

### 代码与测试

- 沿用周围代码的命名、注释密度和写法。不使用制表符和行尾空白。
- GameTest 源码和资源放在 `tests/gametest/<suite>/`，共享夹具放在 `tests/gametest/fixtures/`。
- TypeScript 共享辅助代码放在 `tests/shared/`；套件可引用此处及 `tests/ldlib2/`，不可引用其他套件。
- `tests/promo/` 存放宣传视频的拍摄脚本，不随玩法改动维护，也不属于验证范围。

### 翻译与建筑样式

- 模组拥有的玩家可见文本加入 `mods/<目录>/src/main/resources/assets/<命名空间>/lang/` 下的四份语言文件：
  `en_us`、`zh_cn`、`zh_hk` 和 `zh_tw`，使用各地区 Minecraft 的术语，不能只做简繁转换。
- 文本传到客户端前保留为 `Component`；在服务器调用 `getString()` 会丢失玩家的语言选择。
- 样式自身的文本（标题、控件、材料、拒绝提示）放在它的 `lang` 字典里；内置样式和共享库提供四种语言。
  缺失的词条先回退到其他中文地区，再回退到 `en_us`。
- 样式里预期内的拒绝用 `reject("error.key", ...)`，需要翻译的参数用 `translated("key")`，脚本诊断用 `fail(...)`。

### 文档

同步更新英文和中文版，按节对应。界面名称以游戏语言文件为准，命令、路径和 Java 符号保持原文。
一个概念直接对应一个类型时，用简化后的代码表示。

文档只保留概述层面：README、架构概述、本指南、模组联动说明和数据包指南，不再添加详细参考页面或单个模组的 README。
除根目录的 `README.md` 外，其余页面都放在 `docs/` 下。`docs/THIRD_PARTY.md` 是许可证清单，`AGENTS.md` 是面向编程智能体的索引，两者都只保留英文。
