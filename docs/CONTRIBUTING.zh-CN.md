# 参与 Folkways 贡献

[English](CONTRIBUTING.md) · 简体中文

欢迎向 [IzakyL/folkways](https://github.com/IzakyL/folkways) 提交问题报告、文档、翻译、建筑样式和代码。
玩法见 [README](README.zh-CN.md)，代码怎么组织见[架构](ARCHITECTURE.zh-CN.md)。

[报告问题](#报告问题) · [准备开发环境](#开发环境) · [验证修改](#验证修改) ·
[提交 PR](#提交-pr) · [存档兼容性](#存档兼容性) · [贡献约定](#贡献约定)

## 报告问题

使用[问题报告表单](https://github.com/IzakyL/folkways/issues/new?template=bug_report.yml)，写明复现步骤、预期结果与实际现象。
列出 Minecraft、加载器和界面库版本、所有 Folkways jar 及其他模组，并附上 `logs/latest.log`（崩溃时再附 `crash-reports/` 中的报告）。
居民行为异常时附上调试卡片截图：在**设置**页开启**调试日志**，注视 32 格内的居民或已纳入方块即可显示卡片，按住 Alt 滚动滚轮可翻页。
任务中断和失败也会出现在聊天栏。

新功能请用[功能建议表单](https://github.com/IzakyL/folkways/issues/new?template=feature_request.yml)提出。

## 开发环境

需要 JDK 21 和 Node.js 22.14 或更新版本；Gradle 使用仓库内的 wrapper。在仓库根目录执行：

```sh
npm ci           # 锁定的测试依赖，包括 Blockwright SDK
npm run setup    # 下载 blockwright.toml 锁定的测试模组
./gradlew build  # 第一次构建联网解析依赖
```

修改 [`blockwright.toml`](../blockwright.toml) 后重新执行 setup；第一次构建之后，Gradle 一律使用 `--offline`。
根构建将 NeoForge 的模组 jar 汇总到 `build/libs/`。每个模组是 `mods/platform/neoforge1211/` 下的一个 Gradle 子项目。
也可以运行 `./gradlew --offline -p mods/platform/neoforge1211 check collectJars`，从平台目录执行同一套 NeoForge 构建。
这时五个 jar 输出到 `mods/platform/neoforge1211/build/libs/`。

CI 运行在 Linux x64 上。[Blockwright](https://github.com/IzakyL/blockwright) 也把 Windows 11 x64 作为候选开发平台，
在那里跑客户端测试需要已登录的桌面和支持 OpenGL 的 GPU。请注明测试所用平台。

构建 Forge 1.20.1 需要 JDK 17 和 21。请用 Python 3.11 以上版本和 curl 在根目录执行
`python3 mods/platform/forge1201/setup.py`，再运行一次 `./gradlew -p mods/platform/forge1201 check collectJars`。
后续使用 `./gradlew --offline -p mods/platform/forge1201 check collectJars`。五个 jar 输出到 `mods/platform/forge1201/build/libs/`。
[tests/platforms/forge1201/blockwright.toml](../tests/platforms/forge1201/blockwright.toml) 有变化时重新生成依赖清单。
也可以使用支持 Forge 的 Blockwright CLI 运行 `blockwright mods sync --config tests/platforms/forge1201/blockwright.toml` 生成清单。

按[源码分层说明](ARCHITECTURE.zh-CN.md)选择目录。共享代码兼容 Java 17，修改后请检查 NeoForge 1.21.1、Forge 1.20.1 和四个 Fabric 目标。
`npm ci` 安装的 Blockwright 支持全部七个目标。需要用未发布的 Blockwright 测试时，参照 Blockwright 的 `CONTRIBUTING.md` 中的 “Versioned development agents”，
在该仓库依次执行 `npm run build:native`、`npm run build:agents -- --all` 和 `npm run build:dev`。
将 `BLOCKWRIGHT_ROOT` 指向该工作区，每次构建 SDK 后在 Folkways 中
执行 `npm run setup:sdk`，将开发包部署到当前工作区的 `tests/node_modules`。

将 `JAVA17_HOME`、`JAVA21_HOME` 和 `JAVA25_HOME` 分别指向 Minecraft 1.20.1、1.21.x 和 26.x 所用的 JDK。
根目录 wrapper 使用 JDK 21，保持 `JAVA_HOME` 指向该版本。Fabric 和 NeoForge 26 的 wrapper 使用 JDK 25。
首次运行去掉 `--offline` 下载依赖。修改清单后，重新同步对应目标。

[平台清单](../gradle/platforms.json)记录各目标的加载器、Minecraft 版本、Gradle wrapper、构建 JDK 和 Blockwright 配置路径。
游戏版本条目单独记录运行游戏所需的 Java 版本和数据格式。NeoForge 1.21.1 使用根目录配置，
其他目标的配置放在 `tests/platforms/<目标>/` 下。Blockwright 在各配置所在目录的 `.blockwright/` 中写入依赖清单，
所有目标共用工作区根目录的 `.blockwright-store/`。

```sh
./gradlew --offline -p gradle/stonecutter check
for target in fabric1201 fabric1211 fabric12111 fabric2641 neoforge2612; do
  node tests/shared/blockwright-cli.mjs mods sync --config "tests/platforms/$target/blockwright.toml"
done
for target in fabric1201 fabric1211 fabric12111 fabric2641; do
  JAVA_HOME="$JAVA25_HOME" mods/loader/fabric/gradlew --offline -p "mods/platform/$target" check collectJars
done
JAVA_HOME="$JAVA25_HOME" mods/platform/neoforge2612/gradlew --offline -p mods/platform/neoforge2612 check collectJars
```

构建成功后，五个 jar 位于 `mods/platform/<目标>/build/libs/`。Fabric 版 Core 内置 Taffy 布局引擎。
`mods sync` 会按清单下载 Elementa 787、UniversalCraft 555 和 Fabric Language Kotlin 1.14.4。按游戏版本选择
UniversalCraft 构建，1.21.1 使用 `1.21`，26.4.1 使用 `26.4`。Elementa 和 UniversalCraft 仅在客户端加载。
Vanilla 在 1.20.1 和 1.21.1 上需要 GeckoLib 4，在 1.21.11 和 26.4.1 上需要 GeckoLib 5。
Fabric 1.21.11 和 26.4.1 缺少对应的 Ponder 构建，因此不显示教程页。
[联动源码清单](../gradle/integrations.json)中的 `ports` 指明哪些移植目标会编译对应源码。
运行联动测试前，还需在对应的 `tests/platforms/<目标>/blockwright.toml` 中确认依赖和测试配置。

移植时可用以下任务快速检查源码选择、预处理和资源打包。编译并测试完整源码集请使用上面的 `check collectJars`。

```sh
for target in fabric12111 fabric2641; do
  JAVA_HOME="$JAVA25_HOME" mods/loader/fabric/gradlew --offline -p "mods/platform/$target" checkSourceLayout processResources
done
```

七个 Playwright 项目共用同一套用例。运行 `npm run test:e2e -- --list` 可检查用例收集结果。
省略项目参数会运行全部七个目标。请分开使用存档。Fabric 26.4.1 需要 Vulkan。
Fabric 1.20.1 的 `storage_createStorage` 服务端测试使用依赖 Java 21 的 Refabricated，请设置 `JAVA21_HOME`。

接受 Minecraft EULA 后，运行 `npm run test:e2e -- --project=neoforge1211`。Linux 客户端离屏运行，不需要显示器。
测试 Forge 时使用 `--project=forge1201`。NeoForge 26.1.2、Fabric 1.21.11 和 Fabric 26.4.1 若使用 GeckoLib 5 渲染居民模型，需在两端安装。
以下命令复测木井图纸和建立殖民地。

```sh
npm run test:e2e -- --project=fabric1201 --project=fabric1211 --project=neoforge2612 \
  server-integrations.spec.ts colony-charter-blackbox.spec.ts -g "packaged timber well|a player founds"
```

以下命令在七个目标上验证面板的建城、切换和解散流程。Stonecutter 检查和平台构建共用生成源码，请依次执行。

```sh
npm run test:e2e -- colony-charter-blackbox.spec.ts -g "a player founds" --workers=1
```

有兼容版本的配方浏览器在 Fabric 清单中各有独立的测试配置。请求缺失的 profile 会在启动时报错。

在 `tests/e2e/` 下按功能分组，各平台共用一份场景和断言，使用共享的双端或独立服务端启动工具。API 差异放在 `tests/platforms`。
仅在缺少 VS2、Forge 库存命令等特有功能时注明原因并跳过对应场景。`npm run test:sable` 还会在 Sable 上运行共享场景的船上版本。
默认使用 NeoForge 1.21.1。执行 `FW_PLATFORM=fabric1211 npm run test:sable` 可在 Fabric 1.21.1 上运行船上场景。

## 验证修改

无需启动 Minecraft 的检查：

```sh
npm run test:unit
npm run typecheck
./gradlew --offline check
./gradlew --offline -p mods/platform/forge1201 check
```

行为变更应新增或更新测试，玩家可观察到的行为优先用黑盒 e2e 测试覆盖。然后运行所改模组的 GameTests：
`-Psuite` 选择套件（默认 `core`），`-Ptests` 按类名、`Class#method`、注册的测试名（包括生成的测试）或 `/正则/` 缩小范围：

```sh
./gradlew --offline -Psuite=core -Ptests=PlanLifecycleGameTests runGameTestServer
```

每个模组和每个集成都有自己的套件（`core`、`vanilla`、`create`、`storage-drawers`……）；
`tests/gametest/suites.json` 列出全部套件及其加载的模组，`save-upgrade` 重新加载一份发布版存档。
运行前在运行目录的 `eula.txt` 中接受 Minecraft EULA。`npm run test:airline:shards` 用多个服务器并行运行 Airline 套件。

CI 会构建并检查所有平台，并在 NeoForge 1.21.1 上运行按模组划分的 GameTests 和一个真实客户端冒烟测试
（`.github/workflows/build.yml`）。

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

### 修改持久化格式

只与 `origin/master` 上已有的格式比较。PR 是 squash 合并的，所以分支内先写后改的格式、尚未合入 master 的模组，
都直接改成最终形态：不写迁移步骤、缺字段回退、版本判断或旧格式测试。

1. 修改写入和读取代码。可能合法缺失的字段保持可选。
2. 每个 PR 只递增一次 `DataVersion.CURRENT`，并在所属模组的 `upgrade` 包中新增 `Vn_Description` 步骤
   （步骤如何执行见[持久化](ARCHITECTURE.zh-CN.md#持久化)）。
3. 用当前 `origin/master` 写出的存档加载并重新保存一次。不要提交样例存档或迁移测试；`save-upgrade` 套件的发布版夹具是唯一例外。
4. 运行 `./gradlew --offline check` 及受影响的 GameTests。

master 上的步骤冻结不可改，修正需新增版本和步骤；`check` 中的 `checkDataUpgrades` 会检查这一点。
没有检查能发现漏了递增版本的格式变化，只能依靠评审和第 3 步。

## 贡献约定

### 代码与测试

- 沿用周围代码的命名、注释密度和写法。不使用制表符和行尾空白。
- GameTest 源码和资源放在 `tests/gametest/<suite>/`，共享夹具放在 `tests/gametest/fixtures/`。
- TypeScript 共享辅助代码放在 `tests/shared/`；套件可引用此处及 `tests/ldlib2/`，不可引用其他套件。
- `tests/promo/` 按主题存放宣传视频的拍摄脚本，共用辅助代码在 `kit/`；不随玩法改动维护，也不属于验证范围。

### 翻译与建筑样式

- 模组拥有的玩家可见文本加入 `mods/common/<模块>/src/main/resources/assets/<命名空间>/lang/` 下的四份语言文件：
  `en_us`、`zh_cn`、`zh_hk` 和 `zh_tw`，使用各地区 Minecraft 的术语，不能只做简繁转换。
- 文本传到客户端前保留为 `Component`；在服务器调用 `getString()` 会丢失玩家的语言选择。
- 样式自身的文本（标题、控件、材料、拒绝提示）放在它的 `lang` 字典里；内置样式和共享库提供四种语言。
  缺失的词条先回退到其他中文地区，再回退到 `en_us`。
- 样式里预期内的拒绝用 `reject("error.key", ...)`，需要翻译的参数用 `translated("key")`，脚本诊断用 `fail(...)`。

### 文档

同步更新英文和中文版，按节对应。界面名称以游戏语言文件为准，命令、路径和 Java 符号保持原文。
一个概念直接对应一个类型时，用简化后的代码表示。

文档只保留概述层面，同一件事只在一页讲，其他页链接过去：README、架构概述、本指南、模组联动说明和数据包指南。
不再添加详细参考页面或单个模组的 README。除根目录的 `README.md` 外，其余页面（包括中文 README）都放在 `docs/` 下。`docs/THIRD_PARTY.md` 是许可证清单，`AGENTS.md` 是面向编程智能体的索引，两者都只保留英文。
