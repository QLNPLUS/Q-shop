# P2 本地验收记录

本记录的实测源码是 `a9fddbef5c572729f5d738f637ffad98e9e75394`。这是 QShop 本地试验，不是新发行。完整验收定义见 [P2 验证矩阵](qshop-p2-validation.md) 和 [行为合同](qshop-p2-contract.md)。不修改原发布分支、协议版本或钱包物理存储，也未推送或发布。

## 同一源码静态检查

三个独立 wrapper 离线重跑 `check build`、原生 SNBT 夹具和协议 6 测试均通过。裸 Java 17 没有 Minecraft/loader classpath，结果为：引擎 170、报价计划 87、金额兼容 36,350、市场生命周期 143。每个平台另通过原始 11 组定价金样、53 项观察，旧/非空 V2 保存夹具和 37 项真实编解码测试。协议证据是合成的 native payload body，不代表混载器、旧版本握手或实际专用服联网。

| 构建目标 | JDK | 本地产物字节数 | SHA-256 |
| --- | ---: | ---: | --- |
| Forge 1.20.1 | 17 | 633328 | `3139b8190b67652a02f83ed48b28c256d80a08cb880ec55af5832d18574a4b9f` |
| NeoForge 1.21.1 | 21 | 633556 | `fd8f15854f92d60fdd17c5c802d03e509b559313de1e59837b4049e3172fd800` |
| NeoForge 26.1.2 | 25 | 633166 | `213dbfc2cf24e1e27120b7bfc01cae794fd3b37b9ad20c3f4fb7612562984b1e` |

每个 JAR 校验 19 个共享/兼容类、74 项共享资源及 loader 元数据；Forge 额外完成 reobf。完整构建/fixture 验证 JSON 与日志在 `build/p2-05-same-sha/a9fddbef5c572729f5d738f637ffad98e9e75394/`。这些 JAR 保持 2.2.0 版本，未提交到 Git 或发布。

## 真实客户端（没有可选插件）

三个目标均在各自加载器的隔离单人世界实际完成卖出 8 根橡木（1 份、100 Coins）、购买 4 颗钻石（1 份、STEP）和 EXP 币币交易。卖出后下一报价 90、独立桦木条目仍为 100；旧预览仍能提交时，服务端实际拒绝了不足库存的第二次交易，拒绝前后余额 1100，未新增第二笔成交。买入和兑换后余额为 900 Coins / 20 Tokens，未选中的兑换奖励腿不随支付腿浮动。六次受控游戏时钟推进后，橡木走势图最低 79.2%，当前回补至 95.6%；不外推未受控时钟或随机背景的轨迹。

三个目标都在游戏内新增并保存了选中支付侧的 10 分钟 V2 兑换，并重新进世界核对报价、市场历史和钱包。Forge、NeoForge 1.21.1 正常退出。NeoForge 26.1.2 的第一次准备只缺同版本隔离试验原版地形描述，未进世界，未计入；补入单个 `world_gen_settings.dat` 后实际交易，确认自动保存后受控关闭并重启核对，不记为正常菜单退出或崩溃安全。没有复制已成交的 QShop 存档或真实玩家钱包。

证据在 `build/p2-client-harness/runtime/{forge120,neo121,neo126}/`：真实子 JVM 证明 `jvm-shadow-proof*.json`、`runClient-*.log`、`game/logs/` 及 `20-saved-offer-reopened.png`、`21-market-reopened.png`。三个实际成交子进程的 JVM 参数均独立确认，验收日志无影子差异分类。NeoForge 26.1.2 重进证明与首次实际成交分开，不重复计成交。

## 有可选插件的独立测试

每个主目标另在独立可选插件配置实际卖出 8 根橡木（1 份），到账 100 Coins，余额由 1000 变为 1100。三个 KubeJS 配置均在真实交易中各触发一次 `beforeTrade` 与 `afterTrade`（请求 1 份；结算 1 份、8 件、100 Coins），不是单独运行脚本自检。各出场配置均有 FTB `qshop:money` 任务/奖励类型注册日志，实际子 JVM 影子模式已确认，未观察到影子差异分类，正常关闭并由 wrapper 返回 0。

| 目标 | 实际运行的可选组合与验证边界 |
| --- | --- |
| Forge 1.20.1 | KubeJS 2001.6.5-build.14、Rhino 2001.2.2-build.18、Architectury 9.1.12、FTB Quests/Library/Teams 2001.4.22 / 2001.2.13 / 2001.3.1。使用同版本现有本地映射产物化解离线坐标解析阻塞，真实回调与 FTB 注册通过。 |
| NeoForge 1.21.1 | KubeJS 2101.7.2-build.374、Rhino 2101.2.7-build.85、Architectury 13.0.11、FTB Quests/Library/Teams 2101.1.34 / 2101.1.35 / 2101.1.11。原版缓存 JAR 自带的三项嵌套库由 loader 读取，避免依赖缓存没有动态列表造成的开发时解析失败。真实回调与 FTB 注册通过。 |
| NeoForge 26.1.2 | 先独立验证仅 FTB Quests/Library/Teams 26.1.2.7 / 26.1.2.7 / 26.1.2.4 的实际成交与注册。另一新隔离世界加入 KubeJS 26.1.2-8.0.6、Rhino 2101.2.8-build.91 和官方 [Better Advanced Tooltips 2601.1.0-build.9](https://modrinth.com/mod/better-advanced-tooltips/version/2601.1.0-build.9)；确切版本 `dYc3PUcQ` 经官方元数据 SHA-512 和 JAR 类/元数据验证，补足初次的 `BATIcons` 启动缺项。完整组合同样实际成交、触发回调、注册 FTB。没有加载只支持 MC 26.2 的 Architectury。 |

可选测试日志与原图在 `build/p2-optional-harness/runtime/`；NeoForge 26.1.2 完整组合另存 `build/p2-optional-bat26/runtime/neo126/`，官方验证清单在 `build/p2-optional-harness/verified-third-party/verified-artifact.json`。新增依赖仅用于该隔离测试，没有改发布依赖、wrapper 或全局安装。FTB 类型注册不是任务实际完成、领取奖励或任务门槛验证；AStages、GameStages 与 KubeJS 的阶段条件未实测。

## 结算与未完成项

原生报价金额与可负担份数已主动调用共享算术；完整 `TradePlanner` 仍是可选影子比较，平时默认关闭，不负责真正扣库存、写钱包、提交事件或写入市场。此次实机显式核对真实子 JVM 的 `-Dqshop.tradePlannerShadow=true`；任何「无差异」的说法只涵盖已实际触发并核对的交易路径。脚本回调、FTB 任务/领取和各阶段提供器的实测程度分开记录，不能由起服或编译结果外推。

维护者已明确授权仅为本地隔离 QShop 测试接受 Minecraft 专用服务器 EULA。专用服验证是下一步，在这份集成服与可选插件证据中尚未启动；该授权不覆盖真实存档、公开服务器、其他用途或发布。专用服同加载器连接、真实握手拒绝、交易及原生专用服重启仍待验收；不能以集成服、合成包或 NBT 夹具代替。也未实测任意第三方 addon handler 的实际扣付补偿。P3 的首目标和前置设计已明确，专服硬门槛未过，未开始 Fabric 生产实现。

结束时复核 P2 已知端口 18781–18787 的监听数为 0，已知/匹配的测试 Java 进程为 0，无本轮遗留命令会话。只保留隔离证据和本地文档，不覆盖用户世界，未推送。
