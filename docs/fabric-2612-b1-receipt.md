# Fabric 26.1.2 · B1 核心原生回执

本地基线候选，不等于正式发布，也不移植跨 Minecraft / 加载器旧存档。父提交为通过 Fabric 1.21.1 A3 的 `e169a7e6c851a72c0360ca62d4583be0358bbe98`。旧五个目标与 Java 17 共用源未修改。

- 产物 `qshop-fabric-26.1.2-2.3.0.jar`（682966 bytes），SHA-256 `7d5336e94ef6ee14d6b86f8a133457a6de3632a3e5b65b617817854ca78e19c0`。
- Java 25.0.4.1、Minecraft 26.1.2、Fabric Loader 0.20.1、Fabric API 0.155.3+26.1.2；非混淆 Loom 1.17.21 / Gradle 9.6.1 普通 jar，不做 remap。针对公开 Mojang 清单逐项核对旧缓存与本地 Maven 107 个文件。Gradle `check build` 成功，含访问表校验。
- 模块复用 NeoForge 26.1.2 的原版 GUI 提取、保存/物品桥，以及 Fabric 1.21.1 可复用通用类型。Fabric 仅通过局部生成的五个 GUI 接缝适配原版新增鼠标/编辑框规则，未复制维护另一套界面实现。
- 原生 Fabric Java25 专服装精确核心和 Fabric API，真实客户端使用相同两个产品 JAR。夹具仅在测试客户端驱动原版 MouseHandler 移动/按下/放开回调。没有伪造交易包或后台快捷下单。
- 普通钻石不能代替带组件货品：原生预览确认拒绝，20 Coins 和两颗普通钻石不变。成功购买 4 Coins，20→16、得到两颗 `minecraft:custom_data` 标记钻石；出售 5 Coins，16→21、只消费标记钻石；2 Coins 时实点确认失败，不扣款、不交付。随后恢复测试余额并正常买入，余额 17。
- 真实原生编辑器修改商店名，服务端 JSON、商店命令和客户端均显示新名。停止专服、真实客户端重登同一世界后，17 Coins、2 普通＋2 标记物品和新名称仍在，未回放扣款或出货。
- Fabric 采用 typed play payload、隔离协议 8。钱包为该世界的 UUID SavedData；映射类型以原版 `Identifier` 为准。核心扩展接口仍提供 `Storage<ItemVariant>`、Requester picker 契约 1 和 `OpenShopPacket.STREAM_CODEC`。使用不同目标的二进制不受支持。
- B1 未接 FTB/JEI 可选桥、未宣称 KubeJS、未测试更低 Loader 或迁移。核心本身没有扩展方块，Sell Box / Requester 的原生方块与菜单位于 B2。没有 Git 推送或发布。
