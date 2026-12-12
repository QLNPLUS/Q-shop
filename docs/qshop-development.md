# QShop 多版本开发手册

## 当前 2.3.2 的六目标构建

在同一提交上用各 `platforms/<目标>/` 的 Gradle Wrapper 执行 `check build`；目标目录、精确 Java 与依赖见 [README](../README.md#分平台构建) 和[支持矩阵](qshop-support-matrix.md)。Forge 1.20.1 的版本来自 `build.gradle`，其余五目标来自各自的 `gradle.properties`；`qshop-active-artifacts.json` 定义当前构建产物。旧发布候选的历史清单和包不要随版本号改写。

构建 Fabric 1.21.1 时用 JDK 25 运行 Gradle，并安装 JDK 21 工具链；游戏只用 Java 21。Fabric 26.1.2 编译和运行都用 Java 25，产物是非重映射 JAR。Java 17 的共用算法保留独立验证。可用 `python3 -B .github/scripts/verify-qshop-active-jar.py --target fabric121` （从仓库根目录）读取实际 JAR 的版本、Java 字节码、KubeJS/FTB/JEI 内容和 SHA-256；六个内部目标名为 `forge120`、`fabric120`、`neo121`、`fabric121`、`neo126`、`fabric126`。

同一提交 CI 保留历史四目标回归及候选核验，并另有两个现代 Fabric 的只构建与内容校验作业。运行构建作业不会发布。以下旧四目标验证说明按其原范围保留。

新的功能、修复和版本适配从 `integration/qshop-multiversion-p1` 这一棵源码树开始。旧版 Forge/NeoForge 分支和发布标签继续提供历史、版本基准与回滚参考，不再作为日常开发起点。此约定不修改 GitHub 默认分支、发布状态或支持级别。

## 开发位置

| 层 | 目录 | 放什么 |
| --- | --- | --- |
| 不依赖 MC 的核心 | `common/src/main/java` | 定价、市场状态、交易计划和共享模型，始终可用裸 Java 17 编译 |
| 共享平台桥接 | `common/src/platformCompat/java` | 保持原有包名和平台 API 的窄适配层 |
| 普通资产 | `common/src/main/resources/assets/qshop` | 各目标共同的非 JEI 贴图、语言等 |
| Forge/NeoForge 的 JEI 资源 | `common/src/jei/resources` | 一个 JEI 卡片 PNG 与中英文翻译；三目标自动装包 |
| Fabric 的 JEI 资源 | `platforms/fabric-1.20.1/src/jei/resources` | 原有、单独且不变的输入；不装入上一行的目录 |
| 目标平台代码 | `platforms/<target>/src` | 原生网络、命令、保存、注册、渲染、可选 API 与目标测试 |

新特性先分清策略和适配，再从同一提交验证相关目标。不要为让代码看起来相同而统一真实存在的加载器差异，也不要把已发布旧分支的完整文件覆盖到共享树。共用 Java 类型和基础资产不在多个目标重复定义；Forge 系 JEI 资源不能复制到平台基础资源，`processResources` 对重复资源路径直接报错。

## JEI 可选功能与兼容边界

- 来源：Forge 1.20.1 `54f1ccd58ddadff5043dd68feacae4087e24a868`、NeoForge 1.21.1 `faa0173b7e70398cc08b820447ad6f504fabb2c7`、NeoForge 26.1.2 `98649cff61ee1cf174f1e61c5b7b762ae1fcf491`；Fabric 保留 `e02c188378b09dad28b34ce2c05515c47187b60e` 中的实现。原始四个目标的卡片 PNG 字节相同（SHA-256 `9f9ca783d4354a50024b7b27aa1099bcd63642c31ae6cb79fece09fddce7a2ab`），两种语言各 18 个 JEI 文案键和值相同。共享 overlay 从 Fabric 已验证的同一套资产取得，并用独立 `qshop_jei` 语言命名空间避免覆盖基础词典。
- 四目标的可见性、说明清洗、稳定条目标识及可见性测试源码逐文件校验相同（允许换行符差异）。可见性受服务器配置、店铺/子店铺/条目层级与玩家当前访问条件控制，隐藏项不会向 JEI 导出。公开说明去掉控制字符和格式、合并空白，每段最多 384 个 UTF-16 码元。联合检查不把玩家是否有钱、库存是否充足当成目录发布条件。
- JEI 动态条目展示每份交易的配置基价，不是实时成交价。只有 `JUMP` 可申请打开正常商店的实时预览；目录浏览不购买、不出售、不执行条目命令。正式交易仍通过平台原有交易路径。目标专属 catalog/JSON 测试负责校验原生序列化、拒绝边界和报价/跳转行为。
- Forge/NeoForge 可选 JEI 端点支持 v2 描述及兼容的 v1 无描述回退；Fabric 原生可选端点保持仅 v2。未协商可选端点时普通 QShop 不受影响。冻结的普通商店协议正文另行校验；不要据此声称跨加载器互联或存档互通。
- 普通运行不要求安装 JEI；各目标仅编译使用其匹配 API，开发客户端按需用 `-PqshopDevJei=true`。禁止把 JEI 类或 JAR 打包进 QShop 产物，禁止用单一 JEI 版本覆盖不同 MC 目标。Fabric 的 `fabric.mod.json`、本地 overlay 和构建接线不因其他三目标并入而调整。

## 在本地跑检查

在对应目录先设置匹配版本的 `JAVA_HOME`。Windows 用 `gradlew.bat`，Linux 可按表用 `bash ./gradlew`；四个 wrapper 独立，Windows 建议串行执行。若缓存完整可加 `--offline`；缺依赖时不要跳过编译、重混淆或测试。

| 目标目录 | JDK | 基本命令 |
| --- | --- | --- |
| `platforms/forge-1.20.1` | 17 | `bash ./gradlew --no-daemon check build` |
| `platforms/neoforge-1.21.1` | 21 | `bash ./gradlew --no-daemon check build` |
| `platforms/neoforge-26.1.2` | 25 | `bash ./gradlew --no-daemon check build` |
| `platforms/fabric-1.20.1` | 17 | `bash ./gradlew --no-daemon check build remapJar` |

[同一提交的开发工作流](../.github/workflows/check-shared-multiversion.yml) 运行 Java 17 核心、三个 Forge 系 wrapper 与 Fabric wrapper，保留构建日志、已验证 JAR 和校验回执。`QShop four-target development gate` 必须等这些作业全部成功。它没有发布凭据，不发布。裸 Java、原生编解码/存档、JAR 核验和真实客户端/专用服是不同证据：需要证明鼠标、热键、跳转和实时交易时，必须另跑实际客户端，不能用静态验收代替。仅在合成测试世界实测，按 [支持矩阵](qshop-support-matrix.md) 记录目标版本、提交和未覆盖项。
