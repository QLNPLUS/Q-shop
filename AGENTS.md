# QShop 多版本开发约定

## 工作主线

- 新功能、修复和版本适配在 `integration/qshop-multiversion-p1` 的共享树开发。原有 Forge/NeoForge 单版本分支保留为历史和回滚参考，不再默认逐支 cherry-pick。开发主线不是 GitHub 默认分支，不自行切换默认分支。
- 能不依赖 Minecraft/加载器的 Java 17 逻辑放在 `common/src/main/java`；需要目标平台类型的共享桥接放在 `common/src/platformCompat/java`。网络封装、存档接口、加载器注册与 GUI 渲染放在各自的 `platforms/<target>/`。
- 共享基础资产用 `common/src/main/resources/assets/qshop`。Forge/NeoForge 的可选 JEI 贴图与翻译用 `common/src/jei/resources`，不能复制进目标基础资源。Fabric 现有 JEI 资源目录和实现保持不变。详见 [开发手册](docs/qshop-development.md)。

## 编译和验收

- Forge 1.20.1、Fabric 1.20.1 用 JDK 17；NeoForge 1.21.1 用 JDK 21；NeoForge 26.1.2 用 JDK 25。始终从目标子目录运行其自带 Gradle wrapper，根 wrapper 只代理 Forge 构建。
- CI 在同一提交验证这四个目标，并单独验证无加载器的 Java 17 核心。看 [开发手册](docs/qshop-development.md) 的命令和证据边界。CI 成功不代表经过真实客户端交互，也不代表发布。
- GUI 改动先查 [界面稳定 ID](SCREENS.md)。真实 smoke test 必须用隔离 gameDir 和合成存档，不启动日常游戏、不取真实钱包或存档做测试。

## 发布与回滚

- 不因开发、构建或验收自动推送、建 tag、创建 GitHub Release、上传 CurseForge 或修改远端默认分支。目标、产物、版本和分发另行确认。
- 经授权新增发布标签时使用 `v<version>-<loader>-<minecraft>`，例如 `v2.2.0-forge-1.20.1`；保留现有 tag 及历史分支，不强推、不移动 tag。
