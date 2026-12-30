# Fabric 1.21.1 迁移基线（M0）

- 本地分支：`feature/fabric-1.21.1`。起点 `97dce51bf78368cf044c3fcd915d45044ac655ff`；`8cb327c3579af0b0a1f57902a9990a8c27e5ccf5` 是祖先，其后包含 31a8f70、a1e6855、5421252 和 97dce51。未切换日常工作树。
- Fabric 1.20.1 的 QShop 2.3.1（CurseForge #10213251）SHA-256 `26c119580f9a5fd5e5a7bee259eea2e32193a77ede59923012c49fc049778165`。已独立复核发布隔离快照的 255/255 文件散列；源码清单树散列 `d1b5a64c8c0b7f7eb8a3c582922901875c74f1deb8dec7aa39ba1c3a37994d6a`。与测试 JAR `262dd9813aeb37eb35f3ee32e2bbebb7aeae4d1874b43e67b3b297bc2eb226e3` 成员比对仅 `fabric.mod.json` 版本字段变化。该补丁不是当前 Git HEAD。
- 已审旧补丁中，旧版 KubeJS 装载、脚本事件和资源白名单变更仅适用于旧目标；新 Fabric 目标不声明 KubeJS。Loom/JDK、带注册表的组件序列化、Fabric 交易和钱包仍由新适配实现。只移入适用语义：不创建钱包的清理/查询、FTB 缺失或权威不可确认时不放行、任务进度以实时权威为准。保留候选/测试日志，不覆盖现有四目标或未提交补丁。
- JDK 21.0.5；Loom 1.10.5 `d3bd0f10512aacc576e546b01e2dc82bab4a32fc82a0747d3358e5831164da9e`；Gradle 8.12 发行包 `7a00d51fb93147819aab76024feece20b6b84e420694101f276be952e08bef03`；Fabric Loader 0.20.1 `d0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad`；Fabric API 0.116.18+1.21.1 `1cb46442dda6d3be9979a2619610eb1c1f6641cd7ed7cb3eec058589ce9eed46`。API 自身声明的 Loader 下限 ≥0.15.11 不是 QShop 兼容承诺；0.16.14 是独立最低版本探测试项；可选依赖须在其验收中另锁定散列。
- 既有四条线归档的精确 2.3.0 核心包与发布账本散列匹配。所有四个包均来自上述已提交起点；旧实机收据分别覆盖 Forge 本机专服、NeoForge 1.21.1 本机专服隔离烟测、NeoForge 26.1.2 同版本旧模组升级和 Fabric 1.20.1 本机专服隔离烟测。旧证据仅说明基线；改后需重跑。

| 旧目标 | 2.3.0 JAR SHA-256 |
| --- | --- |
| Forge 1.20.1 | `2b4e41ebabc74cfad9607a37162edabfd5172ba7cdfda3cafc4ed2e4f6268100` |
| NeoForge 1.21.1 | `dcb039ef81531023e5aad3d5f2f57363fc8b807df709c29b4a65bec936abd8c4` |
| NeoForge 26.1.2 | `307444b9f7ec8e3bcb5455d99029cc0bb05cd0d0ae8198d9afe8884a2c3debdf` |
| Fabric 1.20.1 | `653ef96e64ecb1f073917673c414c67e1f4ac9f064e181c5c6fba94385a805f9` |

在未修改起点重新运行 Java 17 独立测试：170 条 MarketEngine、36,350 条 TradeCurrencyMath、143 条 EntryMarketRuntime、78 条 RequesterVisibility、87 条 TradePlanner 全通过；四目标 JEI 源文件/资源基线检查通过。此文不宣称 Fabric 1.21.1 构建或运行已通过，也不承诺存档转换或外部分发。
