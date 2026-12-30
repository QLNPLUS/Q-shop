# QShop 与两个附属的多版本构建

本批移植基于 QShop 1c447a2（2.4.1）、Requester d0395e1（2.1.2）和 Sell Box 3fc218e（2.1.2-dev.1）。三个仓库各自保留版本号。以下每个游戏版本都提供独立的 Fabric 和 NeoForge 目标。

| Minecraft | JDK | 适配来源 |
| --- | --- | --- |
| 1.21.4、1.21.5、1.21.8 | 21 | 从 1.21.1 接口出发，按目标适配物品、界面、存档和方块移除 |
| 1.21.10、1.21.11 | 21 | 复用 26.x 的输入和平台实现，适配 1.21 系列映射、渲染和权限 |
| 26.4.1 | 25 | 沿用 26.4 的共享实现，使用 26.4.1 依赖和元数据，NeoForge 为 26.4.1.5-beta |

## 在 Windows 上构建

将 QShop、QShop-Requester、QShop-SellBox 放在同一父目录下。设置 JAVA_HOME 为对应 JDK，使用 Python 3.11 或更新版本。在 QShop 目录运行以下示例。

~~~powershell
./scripts/build-suite.ps1 -Loader fabric -Game 1.21.8
./scripts/build-suite.ps1 -Loader neoforge -Game 1.21.11
~~~

脚本依次在各仓库的 `platforms/<loader>-<game>` 内调用其 gradlew.bat check build，读取本体版本和 SHA-256 后传给附属。可用 -JeiRepo 指定 JEI 本地 Maven 目录，用 -JadeJar 指定目标对应的 Jade 文件。仅在依赖已缓存时加 -Offline。本轮使用了这两个本地依赖选项。

手工执行时，Requester 使用 -PqshopJar 和 -PqshopJarSha256，Sell Box 使用 -Pqshop_jar、-Pqshop_sha256 和 -Pqshop_version=2.4.1。传入同一加载器和游戏版本的本体成品 JAR 绝对路径。不要直接修改 build/generated 下的文件。

## 验收与安装

单组构建后会生成对应 ZIP 和清单。全部构建后可运行以下命令重新汇总。

~~~powershell
python scripts/verify_suite.py ../verified
python scripts/verify_suite.py ../verified --loader fabric --game 1.21.8
~~~

校验器检查压缩文件、加载器元数据、游戏版本、本体依赖声明、关键类、字节码版本及跨模组重复类。完整清单为 manifest.csv。QShop-suite-all.zip 按目标分成 12 个目录，每个目录有三个 JAR 和 SHA256.txt。每次只解压一个目标的 ZIP，将其中三个 JAR 放入对应实例的 mods 目录。Fabric 另需匹配的 Fabric API。JEI 和 Jade 未捆绑。此次未适配 KubeJS 和 FTB Quests。

本地构建与静态检查无法验证游戏内交易。实机验收应使用隔离 gameDir、合成存档和测试钱包，检查商店买卖、Requester 供货与购买、Sell Box 在线及离线结算、拒付保留、重进存档和拆箱掉落。1.21.5 及以上的 preRemoveSideEffects 接收旧状态，需确认拆除时内容只掉一次，同方块状态变化时不掉落。
