# QShop 平台支持矩阵与扩版门槛（P4）

## QShop 2.3.2：现行六目标（本地开发，未发布）

| 平台 | 核对的加载器与 API | 游戏 Java | 构建 JDK / Gradle Wrapper |
| --- | --- | --- | --- |
| Forge 1.20.1 | Forge 47.4.20 | 17 | 17 / 8.1.1 |
| Fabric 1.20.1 | Loader 0.16.14；Fabric API 0.92.12+1.20.1（必装） | 17 | 17 / 8.8 |
| NeoForge 1.21.1 | NeoForge 21.1.248 | 21 | 21 / 8.8 |
| Fabric 1.21.1 | Loader 0.20.1；Fabric API 0.116.18+1.21.1（必装） | 21 | 25 + 21 工具链 / 9.6.1 |
| NeoForge 26.1.2 | NeoForge 26.1.2.107 | 25 | 25 / 9.2.1 |
| Fabric 26.1.2 | Loader 0.20.1；Fabric API 0.155.3+26.1.2（必装） | 25 | 25 / 9.6.1 |

表中是已核对的构建依赖和历史测试版本，不等于覆盖其他加载器版本或 Minecraft 小版本。客户端和服务器使用同一目标和版本的 JAR；不承诺跨版本、跨加载器存档转换。[现行产物清单](qshop-active-artifacts.json)只规定本地/CI 构建，不代表 2.3.2 已上线。

### 可选集成与证据边界

| 平台 | QShop KubeJS | QShop FTB Quests / JEI（均可选） |
| --- | --- | --- |
| Forge 1.20.1 | 可选插件；[KubeJS 6 2001.6.5-build.14](https://modrinth.com/mod/kubejs/version/AhYGbfUn) 有历史真实 before/after 交易样本；Wiki 参考平台 | 历史 FTB Quests/Library/Teams 2001.4.22 / 2001.2.13 / 2001.3.1 任务/奖励注册；JEI 15.20.0.129 构建和回归 |
| Fabric 1.20.1 | 可选插件；[KubeJS 6 2001.6.5-build.14](https://modrinth.com/mod/kubejs/version/scg4828e) 在 2.3.1 发布线实测旧脚本、界面报价与实际扣款、热重载、余额不足和取消。旧 2.3.0 JAR 没有此插件 | 同组 FTB 2001.4.22 / 2001.2.13 / 2001.3.1 实测扣款、领奖和离线资格；JEI 15.20.0.129 构建和回归 |
| NeoForge 1.21.1 | 可选插件；[KubeJS 2101.7.2-build.374](https://modrinth.com/mod/kubejs/version/Fw7O9eLd) 有历史真实 before/after 交易样本，不等于验证整份 Wiki | 历史 FTB 2101.1.34 / 2101.1.35 / 2101.1.11 注册和离线资格实测；JEI 19.27.0.335 构建和回归 |
| Fabric 1.21.1 | **不支持**：没有 QShop / QShopEvents 脚本绑定或 KubeJS 阶段适配 | [原生联合验收](fabric-1211-a3-receipt.md)：FTB 2101.1.41 / 2101.1.41 / 2101.1.12（Architectury 13.0.11）；JEI 19.76.1.484（MezzConfig 0.6.10） |
| NeoForge 26.1.2 | 可选插件；[KubeJS 26.1.2-8.0.6](https://modrinth.com/mod/kubejs/version/FzLyIIBB) 有历史真实 before/after 交易样本，未逐项验证 Wiki 或所有依赖组合 | 历史 FTB 26.1.2.7 / 26.1.2.7 / 26.1.2.4 注册；JEI 29.54.0.123 构建和回归 |
| Fabric 26.1.2 | **不支持**：没有 QShop KubeJS 插件或阶段适配 | [原生联合验收](fabric-2612-b3-receipt.md)：FTB 26.1.2.10 / 26.1.2.12 / 26.1.2.5；JEI 29.54.0.123（MezzConfig 0.6.10） |

FTB 版本顺序均为 Quests / Library / Teams。KubeJS 发布者的列表按 Minecraft 与 Fabric 筛选未找到这两个现代 Fabric 目标；独立地，QShop 的两个 JAR 也没有脚本插件。不安装 KubeJS 不影响普通商店、命令、JSON、交易或 FTB/JEI；受保护交易仍需要有效资格。JEI 展示目录或打开预览，不代替交易。Jade 是相关附属方块的可选 HUD，不是 QShop 本体依赖。两个 NeoForge 目标的脚本版本与测试边界分别列出，不暗示整份 Wiki 都经过实测。

当前 2.3.2 验证包括六平台本地构建与 JAR 内容检查。以下历史记录和 F8 阶段的 Fabric 1.21.1 实机验收不冒充 2.3.2 六客户端全量验收。

## 历史多版本核对记录

以下保留各里程碑当时的版本、证据和测试边界，不是当前安装说明。

> 开发主线和四目标 CI 的用法见 [多版本开发手册](qshop-development.md)。以下历史验收继续按各自的提交和范围解读。

> 本文记录 P2/P3 历史验证证据，不是发布声明。下面的 Fabric Alpha 数据属于 2.2.0-alpha.1；当前 Fabric 1.20.1 与其他目标均为 2.3.0 正式候选，见[发布准备](qshop-release-preparation.md)。NeoForge 26.4 仅列候选。

## 已验证组合与工具链

下列 **验证组合只覆盖表里的精确 Minecraft、加载器和运行 Java**。JAR 声明范围是加载器允许尝试装载的范围，不代表已实测范围。`check build`、实机客户端、专服与可选集成分别记证据。

| 目标 / 内部等级 | 精确 MC + 加载器（Fabric 含必需 API） | 运行 JDK / 构建 JDK | Wrapper / 构建插件 | JAR 已声明的范围（不是已验证范围） |
| --- | --- | --- | --- | --- |
| `forge120`：现有维护目标，P2 已验收 | MC `1.20.1`，Forge `47.4.20` | `17 / 17` | Gradle `8.1.1`，ForgeGradle `6.0.54`（含 reobf） | MC `[1.20.1,1.21)`，Forge `[47,)`；未把其他 1.20.x 或 47.x 算进支持范围 |
| `neo121`：现有维护目标，P2 已验收 | MC `1.21.1`，NeoForge `21.1.248` | `21 / 21` | Gradle `8.8`，ModDevGradle `2.0.141` | MC `[1.21.1]`，NeoForge `[21.1.248,)`；较新加载器未验证 |
| `neo126`：现有维护目标，P2 已验收 | MC `26.1.2`，NeoForge `26.1.2.107` | `25 / 25` | Gradle `9.2.1`，ModDevGradle `2.0.146` | MC `[26.1.2]`，NeoForge `[26.1.2.107,)`；不延伸到 26.2、26.3、26.4 |
| `fabric120`：P3 内部 Alpha（构建、单机、专服两身份顺次接入已验） | MC `1.20.1`，Fabric Loader `0.16.14`，Fabric API `0.92.12+1.20.1`（必需） | `17 / 17` | Gradle `8.8`，Loom `1.7.4`，官方 Mojang 映射 | MC 恰为 `1.20.1`，加载器 `>=0.16.14`，Fabric API `>=0.92.12`，Java `>=17`；只验证固定组合 |
| NeoForge 26.4：仅候选，不入 QShop 构建矩阵 | 上游 MC `26.4` 已正式发行，NeoForge `26.4.0.0-beta` 可取得；没有 QShop 验证组合 | 上游源码当前 Java `25`；QShop 的运行／构建均未验证 | 上游 ModDevGradle `2.0.150` 可取得；QShop wrapper／插件尚未选定验证 | 无 QShop JAR、无兼容声明 |

现有 2.2.0 发行基线的目标标签、精确代码 SHA、历史交付 JAR 与重建证据见 [P0 清单](qshop-p0-baseline-manifest.json)。历史已发行 JAR 的哈希不等于本地试验 JAR 哈希；时间戳等构建信息也不作为可重复逐字节构建的证明。

## 本地证据与未验证项

**现有三目标的最近完整代码验证**：`a9fddbef5c572729f5d738f637ffad98e9e75394`。专服结果记录于只追加证据的 `c7409557a838ffa4a5432afc5e018b104235e576`。见 [P2 验证结果](qshop-p2-verification-results.md)、[行为与协议合同](qshop-p2-contract.md)。三套独立 wrapper 通过 `check build`、包结构／元数据、定价金样、协议 6 合成包体和原生 NBT。实际客户端通过成交、无资产副作用的拒绝、钱包与报价重进；三个目标均通过隔离专服真实客户端连接、成交／拒绝、正常停服／重启、同桶原生 NBT 与非空延迟队列恢复。专服重启后再跨一桶的实战证据仅两条 NeoForge 有；Forge 的该细节有原生合成夹具、没有这次专服现场证据。协议 6 合成错误包不等于实机异版本拒绝。

| 旧目标 | P3 最近静态构建 `a2dc0631162d92fa7d722b02fe9dcae4b33e1d72` 的本地 JAR | SHA-256 |
| --- | --- | --- |
| `forge120` | `qshop-forge-1.20.1-2.2.0.jar`，633328 字节 | `a075916a84eb7124f2b2ee67e4499243cf047317839d9e735ea84b26d1206220` |
| `neo121` | `qshop-neoforge-1.21.1-2.2.0.jar`，633556 字节 | `7684fa424b7f78d1b032c6d9658e76a8b62c3707fbdcafc7520469496f669ab0` |
| `neo126` | `qshop-neoforge-26.1.2-2.2.0.jar`，633166 字节 | `58554274df8028675311806900ced27b9efcef7cf46c4a7e8a41c658a8778f8e` |

**可选依赖只按实际跑过的组合记录**（下列均为 P2 同代码；未普遍验证排行榜、权限整合或脚本 API）：

| 目标 | 实测的可选组合 | 已验证边界 |
| --- | --- | --- |
| `forge120` | KubeJS `2001.6.5-build.14`、Rhino `2001.2.2-build.18`、Architectury `9.1.12`、FTB Quests/Library/Teams `2001.4.22 / 2001.2.13 / 2001.3.1` | 一笔实际成交，KubeJS before/after，FTB 金钱任务/奖励类型注册；并非完成任务或领取奖励回归 |
| `neo121` | KubeJS `2101.7.2-build.374`、Rhino `2101.2.7-build.85`、Architectury `13.0.11`、FTB Quests/Library/Teams `2101.1.34 / 2101.1.35 / 2101.1.11` | 同上。使用依赖自身的嵌套加载声明，不把启动故障的解包跑法算作通过 |
| `neo126` | FTB Quests/Library/Teams `26.1.2.7 / 26.1.2.7 / 26.1.2.4`；独立复验 KubeJS `26.1.2-8.0.6`、Rhino `2101.2.8-build.91`、Better Advanced Tooltips `2601.1.0-build.9` | 真实成交、KubeJS before/after 与 FTB 类型注册；未加载只支持 MC 26.2 的 Architectury，不承诺该项可选支持 |
| `fabric120` | Fabric API 属于必需依赖。没有验证 KubeJS、FTB、GameStages 或 AStages | 不宣传这些整合；没有 Forge Capability 或 Neo 附件钱包导入。原生 Fabric UUID 钱包 `qshop_wallets.dat` 仅用于本加载器独立存档 |
| NeoForge 26.4 | 未核定任何 QShop 可选整合 | 不复用其他 MC 版本的依赖坐标，不默认支持 |

现有三目标的 GameStages/AStages 与 KubeJS 阶段提供器、FTB 实际领取、全部插件组合、跨加载器连接和存档转换均不在已验证范围。P2 的 `TradePlanner` 整体仍为默认关闭的比较路径；运行中启用影子比较的证据不能当成所有交易已切换到新结算。

**P3 四目标静态回归**：同一提交 `a2dc0631162d92fa7d722b02fe9dcae4b33e1d72` 上，三套原平台 wrapper 和 Fabric `check build remapJar`、独立包体校验均通过。该版本首次真实 Fabric 进世界时暴露初始钱包同步过早的问题，因此不是当前可用的 Alpha 产物。随后 `c94a5d40fc69e952768335047862bc1c7373f6a5` 只修 Fabric；对比确认三个旧平台及共享构建输入字节未改。三旧平台**没有**在 `c94a5d4` 重跑 wrapper 或实机；其最近静态证据为 `a2dc063`，最近完整运行证据仍为 P2 `a9fddbef`。

**Fabric 2.2.0-alpha.1 历史验证产物**：`c94a5d40fc69e952768335047862bc1c7373f6a5` 的 Fabric wrapper 原生检查与独立包体校验通过，`qshop-fabric-1.20.1-2.2.0-alpha.1.jar` 为 `588088` 字节，SHA-256 `740967e1f336571ad0adcc05ef3bc20d1879e3d13631ee0dba1981ebd28993bf`。包含 83 项 Fabric 协议及就绪检查、37 项冻结协议金样、45 项钱包、30 项服务端检查和原生旧行情/V2 非空队列夹具。依赖与包装约束见 [P3 Fabric 校验清单](qshop-p3-fabric-target.json)。

**Fabric 单机实机，固定 `c94a5d4` / Java 17**：在隔离的全新世界通过真实客户端以 100 Coins 买一份（4 颗钻石）、卖一份（8 块橡木）得 100 Coins；EXP 币币所选支付报价 100→110，奖励仍固定 20 Tokens。缺货拒绝没有再次成交。管理员新增 10 分钟换汇条目，正常退出 JVM 后重新进入同一测试世界，GUI 缩放从 2 调至 3；余额 900 Coins / 20 Tokens、4 颗钻石、橡木 84.4%／85 Coins、桦木仍 100 Coins，原生市场队列保留两个待释放项。原生钱包和市场 NBT 的重进前后各自字节一致。隔离证据位于 `build/p3-fabric-client-harness/runtime/integrated-retry/`。Java 17 测试辅助模组修正过自身 Mixin 的兼容性声明；QShop 代码和产物没有因此改动。

**Fabric 专服实机，固定 `c94a5d4` / Java 17**：同一隔离服务器上，管理员与普通玩家使用两个真实客户端身份顺次接入，不是同时在线。管理员实际卖一份八块橡木；后接入的普通玩家见到同一市场的 90 Coins 报价，但保有独立的 750 Coins / 7 Tokens 钱包。普通玩家的管理编辑命令及预览后库存不足的交易均实际被拒，钱包和市场不变。已经打开的商店在受控时钟推进后自动从 90 刷新到 85 Coins。

专服正常保存、停服、启动新 JVM；真实客户端重连同一测试世界，在同一桶看到 84.4%／85 Coins、历史和原余额，钱包与市场原生 NBT 字节不变。重启后再推进一个桶，橡木到 80.9%／81 Coins，只释放一个先前已排队的压力项，桦木仍 100 Coins，两人钱包均未被这次行情刷新改变。客户端与服务端退出均已核对，无残留测试 JVM 或监听端口。完整证据见 [P3 Fabric 验证结果](qshop-p3-fabric-verification-results.md)，其证据提交为 `faec90efb0d905a24bac6febcbee4f3afdaa2de5`。

这轮 Fabric **历史 Alpha** 实机没有覆盖同时在线的多客户端推送、高并发、故意使用不同版本/协议的客户端、伪造权限数据包或发出过期条目 UUID；协议拒绝与相关边界另有原生合成夹具，但不能代替这些实机项目。未验可选整合、跨加载器世界和钱包导入；本地验收没有授权公开测试或发布。

## NeoForge 26.4：上游可取得，QShop 尚不支持

查证时间：`2026-12-09 06:28 UTC`（公开上游；会变，实际开工需重新检查）。

1. [Mojang 正式变更日志](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-4)和 [Mojang 版本清单](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json)均确认 `26.4` 是正式版本，后者给出的发布时间为 2026-12-08 17:55:40（UTC+08）。本次客户端／服务器的连接协商与资源包／渲染也有变化，不假设旧平台适配可直用。
2. [官方 NeoForge Maven XML](https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml)更新于 2026-12-08 16:48:17 UTC；实取 HTTP 200，`26.4` 系列当时只有 `net.neoforged:neoforge:26.4.0.0-beta`。网页版索引检索曾较旧，以 XML 和直接文件请求为准。其 [POM](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.4.0.0-beta/neoforge-26.4.0.0-beta.pom)、[Gradle Module](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.4.0.0-beta/neoforge-26.4.0.0-beta.module)、[installer](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.4.0.0-beta/neoforge-26.4.0.0-beta-installer.jar) 与 universal 都返回 200（归档只检查可取得，未安装/执行）；没有验证非 Beta 的 26.4 加载器。
3. 该 POM 指向 [NeoForm 26.4-1](https://maven.neoforged.net/releases/net/neoforged/neoform/26.4-1/) 与 FancyModLoader `13.0.0`。[NeoForge 26.4 上游移植 PR](https://github.com/neoforged/NeoForge/pull/3748) 12 月 8 日合并，[上游构建文件](https://raw.githubusercontent.com/neoforged/NeoForge/26.4.x/gradle.properties)列 Java 25、ModDevGradle `2.0.150`；[插件 POM](https://maven.neoforged.net/releases/net/neoforged/moddev-gradle/2.0.150/moddev-gradle-2.0.150.pom) 返回 200。NeoForm 本身不是加载器。未用 PR Maven 的预览包作为正式回退；[正式迁移 primer 列表](https://docs.neoforged.net/primer/docs/)里没有 26.4，检查 `docs.neoforged.net/primer/docs/26.4/` 得到 404。

决定：在本文保留候选，不新增 `platforms/neoforge-26.4`、CI 行、发布物、标签、宽版本范围、或同时补做 26.2/26.3。上游首个 Beta 可下载，不等于 QShop 已验证可编译、可运行、可保存。未批准开始 26.4 候选试验时，仅保留记录；Fabric Alpha 的结论不替代对这个新目标的任何验证。

## 进入候选构建与发布评审的门槛

- **确定依赖后再立项**：从官方来源重新核对一个确切稳定/获认可的 Beta 坐标及 POM、NeoForm、对应该加载器的插件与 Wrapper/JDK 兼容性。声明正式运行 Java 之前记录实际独立开发／运行版本；正式固定可取回的文件和校验值。可选整合逐项核对同 MC 版本并独立测试；没有可取依赖时标「无」或「待查」，不得借用邻版。
- **先最小加载再验完整闭环**：拥有独立批准后，先在独立候选分支及全新目录建立 Java 25 试验构建/空服，按上游变更核对登录、协议负载、事件、时钟、钱包/行情保存与 GUI；不接触生产世界。然后固定 SHA，完成构建/元数据/金样、两个真实客户端、专服买卖与币币、拒绝无副作用、权限、跨期与保存重开。原三目标与 Fabric 已承诺目标必须各自复验；不能以脚本夹具、单机或某目标代测另一格。
- **收窄范围而非猜测**：只有实际测过的精确 MC + loader 可以写入验证组合。要给补丁/加载器区间，必须先验区间两端及已知发生破坏性的中间版本；证据不足就用独立 JAR 或收窄。确认保护旧协议/历史文件，不能在缩短验证时跳过数据恢复。
- **发布另行批准**：候选 CI 仅产验证 JAR 与证据，发行标签绑定一个明确目标；核对 JAR 哈希、兼容元数据、源码 SHA 和回退点后另报审批。不能使用上传令牌、推远端、改外部页面、给公开支持承诺或同日发布新 Fabric/NeoForge 目标。

## 回退

- `forge120` / `neo121` / `neo126`：如回归，只在试验分支回退相应变更，保留旧平台路径及既有 `v2.2.0-*` 标签和制品。回到 [P0 精确发行基线](qshop-p0-baseline-manifest.json)或已通过的 `a9fddbef` 试验基线（按维护者批准的用途）。不得强推、迁移标签、删用户存档、互换加载器制品或用某目标的存档去别的加载器验证。
- `fabric120`：在未发布时停用本地候选/校验行即可，不改三条既有路径。保留隔离 Fabric 钱包与世界快照供复查；不把 `qshop_wallets.dat` 灌进 Forge/NeoForge，不降级或覆盖已经运行后生成的存档。尚无外部 Fabric 行为承诺。
- NeoForge 26.4：目前无 QShop 代码、制品或标签可回退。若将来候选失败，停在隔离试验并记录失败依赖/步骤；不扩写其他支持目标或改变旧版公开制品。
