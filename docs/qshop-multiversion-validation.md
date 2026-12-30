# QShop 多版本本地验证

适用：`integration/qshop-multiversion-p1` 的共享源码布局。维护入口见 [AGENTS.md](../AGENTS.md)，界面定位见 [SCREENS.md](../SCREENS.md)。本文记录的是本地试验证据，不替代原发行分支的发布或兼容声明。

## 构建和核验

1. 用 `git rev-parse HEAD` 记录唯一源码 SHA，确认 `git status --porcelain` 无未提交改动。三个目标用同一个 SHA，不用平台旧分支的不同 tip。历史对照见 [P0 清单](qshop-p0-baseline-manifest.json)、[P0 实机证据](qshop-p0-baseline-evidence.md) 与 [P1-02 原样导入](qshop-p1-import-baseline.md)。
2. 用 [目标清单](qshop-multiversion-targets.json) 选择平台目录、wrapper 和 JDK。JDK 17 / 21 / 25 对应 Forge 1.20.1 / NeoForge 1.21.1 / NeoForge 26.1.2。每个目标独立运行 `gradlew --no-daemon --console=plain check build`；Windows 用 `.\gradlew.bat`。本地串行跑；已经缓存全部依赖时可以加 `--offline`，缺依赖时不要关闭测试或跳过重新混淆。若本机出现 Gradle daemon 回环报错，可按 P0 的 Windows 日志用一个**确实不存在**的目录作为 `-Djdk.net.unixdomain.tmpdir` 的值后重试；不要创建该目录。
3. 在仓库根运行独立的共享源码检查与包核验。用实际源 SHA、Gradle 完整日志（保留真实进程退出码）及各目标独立证据目录替换示例参数：

```bash
python3 .github/scripts/verify-qshop-shared.py --manifest docs/qshop-multiversion-targets.json \
  common --source-sha "<SHA>" --require-retired-root --evidence build/trial-evidence/common

python3 .github/scripts/verify-qshop-shared.py --manifest docs/qshop-multiversion-targets.json \
  platform --target forge120 --source-sha "<SHA>" --require-retired-root \
  --build-log build/trial-evidence/forge120/build-check.log --evidence build/trial-evidence/forge120
```

同样核验 `neo121`、`neo126`。目标检查包含共享类、资源数量/字节、JAR CRC、加载器/游戏元数据、classfile、Forge reobf 和 golden 验证结果；不能用根目录的 Forge 兼容任务替代。三个目标的历史 [P0 工作流](../.github/workflows/check-multiversion.yml) 仍用于固定标签的回归。试验 [同 SHA 工作流](../.github/workflows/check-shared-multiversion.yml) 仅产生检查产物；本地对照未启动 GitHub 托管运行。

## P1 本地候选证据

源码 `573d25b96699f428326dc735c7c49dffe29979a5`，三套构建均显式重跑任务。直接用 Java 17 检查纯目录，170 项通过。独立手算 golden 在三目标各通过 11 场景、53 个观察；本地核验每个 JAR 仅各含保留的 6 个共享/兼容定义和 74 个共享资产。

| 目标 | `check build` / 原有条目验收 | 该次 JAR SHA-256 |
| --- | --- | --- |
| Forge 1.20.1 | 成功 / 53，身份与存档检查通过；reobf 完成 | `413f43cd5960dc79e6f10c3312b7f1dec12e9bf369dc1bc34fba8e52d9ae692a` |
| NeoForge 1.21.1 | 成功 / 53，身份与存档检查通过 | `b00e33d19b078338ee06205a560eda4aeb8d781e99d6f49d4036a326a46fd4ea` |
| NeoForge 26.1.2 | 成功 / 54，身份与存档检查通过 | `fb51614987b47c7a4dbba4c1a62a8e103294fab6f62e1c291834eba83914562c` |

日志在该试验 worktree 的 `build/p1-same-sha/<源码 SHA>/<目标>/`，包含每目标的 `verification.json`。JAR 的构建时间或文本换行可能导致重建哈希不同；用当次清单记录，不将其与已正式发布或日后重建文件混用。

### 真实客户端

所有客户端都从上述同一源码 SHA 启动，并使用隔离的单人世界和集成服务端。三目标均实际卖出 8 根橡木（1 份）、到账 100 Coins，余额 1100；下一报价 90，独立桦木条目仍为 100。推进六个游戏内周期，橡木报价倍率最低 79.2%，随后恢复至 95.6%。

| 平台 | 定价编辑、重新进入与退出 |
| --- | --- |
| Forge 1.20.1 | 在游戏内新增基础 1 Coins 换 1 Token 的币币条目，设置 V2、PAY/coins、`REAL_10M`。返回标题后重进，核对图表周期和 1100 Coins 余额；客户端正常退出。 |
| NeoForge 1.21.1 | 同样新增并保存 V2 10 分钟报价条目；返回标题后重进，核对新条目、图表周期和 1100 Coins 余额；客户端正常退出。 |
| NeoForge 26.1.2 | 保存同样的条目，待测试世界写盘后受控关闭并重新运行客户端。重进仍有 1100 Coins、橡木历史最低 79.2% / 当前 95.6%；新币币条目跨真实周期后只浮动支付侧（2 Coins、108.9%），仍收 1 Token。受控关闭不冒充正常退回标题。 |

实测结束后，三个测试桥端口均无监听，未留测试客户端进程。证据在 `build/p1-client-harness/runtime/<目标>/`：启动日志 `runClient-*.log`、Minecraft 日志 `game/logs/latest.log`（NeoForge 26.1.2 首次成交在该目录的归档日志）、`05-oak-chart-confirmed.png`、`09-admin-saved.png` 和 `14-saved-offer-reopened.png`；NeoForge 26.1.2 另有 `15-oak-history-reopened.png`。这些隔离世界和原始截图不加入 Git。橡木试验的随机振幅固定为 0，用于区分成交压力和空闲回补；随机背景的独立波动另由 golden 夹具验证。NeoForge 26.1.2 在隔离的旧测试世界副本升级中还出现旧 Forge 实体属性警告；此测试不说明跨加载器存档兼容。P0 拒绝截图不视作本候选的拒绝证据。

重跑时用隔离的 gameDir、新/测试副本和专用测试账号数据，串行运行匹配版本的 `runClient`。用 `/qshop open <id>` 打开测试商店，记录物品、钱款、成交份数、下一报价、独立对照和曲线；如果改了出价规则，先保留旧曲线证据，再记录编辑写入后 rejoin 的配置。关闭后验证只停了自己的测试实例。不使用现有生产存档，集成服和专用服证据分开记录。

## 专用服和回退边界

专用服验证需匹配目标的 loader/JDK、独立临时世界、回环监听和可追溯的 EULA 接受前提。未找到适用于这些隔离环境的既有确认，不由工具代为同意。专服启动或 RCON 检查本身不能替代匹配客户端经网络连接、实际成交、拒绝与保存重启；可选 KubeJS、FTB、阶段提供器另列实际覆盖与未测项。这次不发布新包，不声明跨 loader 互连或存档可互换。

回退本地布局时按验证提交或历史 P0 标签重新构建，保留既有分支和标签；不要覆盖真实世界的文件。启用远端默认分支、CI 发布矩阵或公开上传需另行确认。
