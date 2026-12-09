# P1-02 原样导入基线

P0 回退点 `c7ce6f015cd4558b7af3ec51ff6065d0eda42784`。本地试验分支上的 P1-02 快照为 `944d7045d65d5693efe1857ba13b0ced4bfcf675`；只导入三个平台，尚未共享生产源码、资产或发布。原根目录 Forge 仍在这一历史检查点，作为待退役的过渡布局；不把这个阶段称为一源构建。

| 平台目录 | 精确源 SHA | 文件数 / 字节数 | 路径＋Git blob 清单 SHA-256 |
| --- | --- | --- | --- |
| `platforms/forge-1.20.1` | `66c7e2600abf6fc5e219e99a1a1df1769060c2b5` | 195 / 1,472,077 | `0aa79bcf30811e8718c87c82547ef32b56aa4e54f221fb6d161d95b650ba195b` |
| `platforms/neoforge-1.21.1` | `371e499b01f9b112176bb75fad2011e82793237d` | 196 / 1,480,133 | `193ae68a8fb3ca051924408c86b8ab7fee962f9f8bf5dd0886c454e7e32d9fa5` |
| `platforms/neoforge-26.1.2` | `f1c0cbd24e8a6e99fc6a8fc03ef395e39df0c9dc` | 197 / 1,481,489 | `934ef3d306c6aa2e3b7acef3826d79422d1ee341b4d4c108896674d03c7fa53b` |

核验逐文件计算 Git blob 哈希，清单流按 `git ls-tree -r` 顺序拼接「blob SHA-1、两个 ASCII 空格、相对路径、LF」。比对暂存后索引中的 blob ID 和模式；总数 588。仅排除各发行树的嵌套 `.github/**` 与 `AGENTS.md`，不放入构建缓存/游戏存档。四个源文件原来就有末尾空行（Forge `gradle.properties`、三个 `QEditBox.java`），为保留逐字节原样导入，经核验只对这类已知继承项放宽 whitespace 检查。

| 目标 | Windows 各自 wrapper `check build` | 170 引擎检查外的验收 | 导入后重建 JAR（字节 / SHA-256） |
| --- | --- | --- | --- |
| Forge 1.20.1 / JDK17 | 成功，25 秒；10 任务 | 53 份数/报价/存档检查，另含身份/架构；完成 reobf | 587,942 / `b65285e7f6f3ecabf494c1bdad49c144fcb6140df390c10921b0c34d78b1425e` |
| NeoForge 1.21.1 / JDK21 | 成功，17 秒；7 任务 | 53，另含身份/架构 | 588,353 / `914bd647a5a9bbc73101552b2cf40a0ee1586e40724b07d06956c47e1debed25` |
| NeoForge 26.1.2 / JDK25 | 成功，16 秒；7 任务 | 54，另含身份/架构 | 589,973 / `456a6acf35b078bfb3243cc373f529157157ec772a83c812270790c9d4e8d018` |

按目标顺序串行构建，成功日志在 `platforms/<target>/build/p1-02-evidence/check-build-with-uds-sentinel.log`。使用 `.\gradlew.bat --offline --no-daemon --console=plain check build` 与已记录的 Windows 空缺 UDS 路径。26.1.2 一次前置 daemon 回环失败，经相同配置重试后通过。JAR CRC、内嵌游戏与加载器声明、版本及关键类版本另通过包核验。

相对 P0 独立工作树的 JAR：条目路径集合相同。归档内容变化包括 manifest 的 `Implementation-Timestamp`、文本资源 LF/CRLF 差异（Forge / Neo121 / Neo126 为 10 / 9 / 9）。另外 Forge 的 `QShopCommands.class` 原始字节不同；`javap -private -c -s` 去除常量池编号后输出相同（可见描述符、操作码和分支一致）；没有其他未分类的归档差异。这是复现性观察，不用来声称所有 class 原始字节相等，也不替代共享改动后的实机复测。

后续用同一试验提交和三个平台目录重新构建、核验共享类/资源，以及重新跑真实客户端。保留原版分支、标签与发布工作流；本阶段未推送、未触发托管 CI，无新发行。
