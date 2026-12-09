# QShop P0 基线验收记录

关联：本地多版本实施计划 `docs/QSHOP_MULTIVERSION_IMPLEMENTATION_PLAN.md` · [固定标签、工具链与历史产物清单](qshop-p0-baseline-manifest.json)

## 结论与继续条件

已完成 P0 固定基线、合成夹具、三个精确标签的构建和实机成功／拒绝门槛，以及验证用 CI 候选。证据只覆盖下列实测项目；未运行托管 GitHub Actions、专用服务端、可选集成或跨加载器数据迁移。

## 自动化与构建：三个 2.2.0 标签均通过

在各目标独立的 detached worktree 串行执行 `.\gradlew.bat --offline --no-daemon --console=plain check build`，没有切换三条原分支。使用各自 wrapper 与 JDK 17.0.12 / 21.0.5 / 25.0.4.1；Windows 的 Gradle 连接问题用指向不存在子目录的 `jdk.net.unixdomain.tmpdir` 规避，不更改仓库配置。`--offline` 指 Gradle 依赖解析；部分 Minecraft 工具仍可能读取公开的版本元数据。

| 目标 | 标签指向 | 原有模型/定价验收 | 独立金样（用该目标编译出的真实类） | 本次重建 JAR |
| --- | --- | --- | --- | --- |
| Forge 1.20.1 | `66c7e2600abf6fc5e219e99a1a1df1769060c2b5` | 170 / 53；身份/配置通过 | 11 场景 / 53 观察 | 588,021 B；`b256a6d4c6c72e78ea719522b1d6ff523d7b11a3e40ac18cb5ec03d0ada27f4f` |
| NeoForge 1.21.1 | `371e499b01f9b112176bb75fad2011e82793237d` | 170 / 53；身份/配置通过 | 11 场景 / 53 观察 | 588,422 B；`7779c85b0ba511249cfa94d490d4f69a8eb38504a5d83455f8e82fa5f1068652` |
| NeoForge 26.1.2 | `f1c0cbd24e8a6e99fc6a8fc03ef395e39df0c9dc` | 170 / 54；身份/配置通过 | 11 场景 / 53 观察 | 590,042 B；`5cac0ad355a7744e5f4b2c58fe802842ee55e04fc79af5ae32392d0cf64b175c` |

- 三套构建退出码均为 0。Forge 的重混淆完成；JAR CRC、资源路径唯一性、内嵌 2.2.0 元数据和既有 Minecraft/loader 声明范围、核心和网络类 Java 大版本分别 61 / 65 / 69 均已检查。这里的**声明范围不是补丁版本实测承诺**。
- 与本机上以前上传且已对上 SHA-256 的三份发行件逐 JAR 条目比较：文件名集合不变，只有 `META-INF/MANIFEST.MF` 中的 `Implementation-Timestamp` 行变化；Forge、NeoForge 1.21.1 另外分别有 235、256 个 ZIP 条目时间戳变化，26.1.2 为 0。其余内容逐字节相同。历史发行哈希仍保留在清单中，从不拿重建件覆盖。
- 定价金样文件是 [pricing-v2.2.0.jsonl](../src/test/fixtures/pricing-v2.2.0.jsonl)，由独立预期检查份数、选中报价、STEP/EXP、随机市场队列、空闲与独立条目。用 Java 17 编译试验只用于模型契约；最终三目标验证另外使用各自完整生产构建的类，不用 shim。
- 历史存档 fixture 在 [legacy-persistence/manifest.json](../src/test/fixtures/legacy-persistence/manifest.json)。fixture 是合成配置与旧/新保存内层 payload，不是生产世界或跨加载器世界兼容格式。

`LegacyPayloadChecks.java` 用目标版本的 Minecraft `TagParser` 解析合成 SNBT，并调用对应版本的 `QShopSavedData` 做读写，Forge、NeoForge 1.21.1、NeoForge 26.1.2 的 2.1.0 / 2.2.0 六组独立运行均成功；2.2.0 三组还比较存在待释放压力时 same/next bucket 的重放。复现入口是相应 JDK 下 `java -cp <目标映射版 Minecraft + 对应加载器依赖 + 精确标签编译的数据类> src/test/fixtures/legacy-persistence/LegacyPayloadChecks.java src/test/fixtures/legacy-persistence <legacy|v2>`。该结果不等价于真实游戏重启、整份 `.dat` 迁移或商店 JSON 配置完整写回。

## 实机证据：区分本次精确标签与历史元数据前提交

| 目标 | 本次状态 | 核验范围与证据 |
| --- | --- | --- |
| Forge 1.20.1 | 通过实际成功成交、服务端拒绝、STEP 与 EXP | 首次窗口未激活，只证明打开；重试后真实 V2 卖 1 份（8 橡木）收 100 Coins，下一价 90，桦木仍 100。无橡木的待提交请求实际被服务端拒绝，库存仍为 0、余额仍 1100、橡木报价仍 90。STEP 买 1 份（4 钻石）付 100，下一价 110；EXP 兑换下一单付 110 Coins／领 20 Tokens。见 `game/logs/latest.log` 85–98 行和 `03-sale-settled.png`、`04-before-refusal.png`、`05-after-refusal.png`、`09-step-settled.png`、`11-exp-next.png`。 |
| NeoForge 1.21.1 | 通过实际成功、拒绝、跨期及保存重开 | V2 卖 1 份（8 橡木）收 100 Coins，下一价 90，桦木仍 100；移除剩余测试橡木后实际收到 `Not enough items`，库存 0、余额 1100、即时报价 90 不变。六档时间推进后低点 79.2%、回升到 95.6%（96 Coins），集成世界停止重开后仍为 95.6%，低点与余额保留。见 `game/logs/latest.log` 536–546 行，`03-sale-settled.png`、`04-before-refusal.png`、`05-after-refusal.png`、`07-oak-trend.png`、`10-oak-reopened.png`。 |
| NeoForge 26.1.2 | 通过实际成功、拒绝、STEP 与 EXP | V2 卖 1 份（8 橡木）收 100 Coins；同样缺库存后收到 `Not enough items`，库存 0、余额 1100，橡木 90／桦木 100 不变。STEP x4 实际付 100，下一价 110；EXP 下一价 110 Coins，而非浮动的 20 Tokens 不变。见 `game/logs/latest.log` 530–550 行，`04-before-refusal.png`、`05-after-refusal.png`、`07-step-settled.png`、`09-exp-next.png`。本次 launcher 被测试方停止，不据此声称优雅保存或重新开档通过。 |

上述截图及日志位于 `build/p0-baseline/client-harness/runtime/<target>/`。所有运行用同一份合成商店配置和明确设置的测试钱包/物品。测试地形来自以前的临时 Forge 场景（复制地形、实体和 `level.dat`，不复制旧 `data`、`serverconfig` 或 `playerdata` 目录），Neo26 在隔离目录做备份/转换并报旧加载器元数据警告。这里验证的是各自真实客户端和集成服务端内的交易，不是跨加载器兼容承诺，也不是整份旧世界迁移验证。

真实门槛：按目标实际成功成交、拒绝成交后资产/份数不变，以及能否继续查到跨期和重启证据，分别标记；任何一个没做到不得填「通过」。以前实测的代码 SHA 在 baseline manifest 的 `historicalClientSourceSha`，只作对照，不补本次失败或未运行项。P0 此处只用真实**集成**世界；没有启动专服、没有接受 EULA、没有改变现有存档、没有声称外部插件通过。

## CI 校验候选与本地证据位置

- [.github/workflows/check-multiversion.yml](../.github/workflows/check-multiversion.yml) 仅监听验证相关 PR 和显式手工校验。`permissions: contents: read`，所有 checkout 都禁用持久鉴权，每个矩阵任务按固定 SHA 重新构建。仅归档 CI 临时测试产物；未触发 GitHub/CurseForge 发布，不读取部署密钥。
- 本地验证：用 PyYAML 校验触发器／权限、用 Bash `-n` 校验三个 shell 块、Python 3.11+（使用标准库 `tomllib`）AST 和严格命令路径检查；对错配真实 SHA 的验证实测退出非零（不生成通过报告）。三个同目标 JAR／金样校验实际通过。**GitHub hosted workflow 未运行**，本次没有推送。
- 自动验证日志和逐目标 JSON：`build/p0-baseline/evidence/<target>-build-check.log`、`build/p0-baseline/evidence/<target>/verification.json`、`golden.log`；三个 detached 工作树在 `build/p0-baseline/{forge120,neo121,neo126}`。这些都是本机忽略目录下的证据，不应加入 Git。

## 恢复与边界

若界面受阻，恢复交互桌面后继续用对应标签和隔离夹具，重做实际成功、服务端实际拒绝以及重启后行情读取。不得通过放松权限或改生产代码绕过拒绝测试，不使用真实世界。P0-05 后获准的 P1 仅在独立本地试验工作树继续。保留旧标签、现有配置、发布工作流和三条原工作树，不更改远端默认设置。
