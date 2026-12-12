# QShop

[简体中文](README.md) · [Support and evidence matrix](docs/qshop-support-matrix.md) · [Changelog](CHANGELOG.md)

QShop adds in-game shop editing, virtual wallets, item and currency exchanges, purchase limits, dynamic prices and market history. **2.3.2 is the current local development build, not a new public release.** Use the matching QShop JAR on client and server.

| Minecraft | Loader | Game Java | Optional QShop KubeJS |
| --- | --- | --- | --- |
| 1.20.1 | Forge | 17 | KubeJS 6 |
| 1.20.1 | Fabric + Fabric API | 17 | KubeJS 6, in public Fabric releases from QShop 2.3.1 |
| 1.21.1 | NeoForge | 21 | Plugin included; historical trade callbacks tested, not full Wiki parity |
| 1.21.1 | Fabric + Fabric API | 21 | **Not supported** |
| 26.1.2 | NeoForge | 25 | Plugin included; historical trade callbacks tested, not full Wiki parity |
| 26.1.2 | Fabric + Fabric API | 25 | **Not supported** |

KubeJS is not required for ordinary trading, commands or JSON. Optional **FTB Quests** and **JEI** bridges work separately from scripting. Choose packages for your exact Minecraft and loader. **Jade** tooltips tested for companion blocks are not a QShop core feature or dependency. See the [matrix](docs/qshop-support-matrix.md) for pins and what was tested in the game.

- `/qshop open <id-or-uuid>` opens a shop; `/qshop balance` shows your wallet.
- Shop and currency JSON live in the world's `serverconfig/qshop/` directory. Back up before an in-place upgrade. Cross-version and cross-loader world conversion are not supported.
- Enable client layout debugging to use **F8**: drag the grid or use the arrow keys. Fitting and overflowing grids save independently. **Delete** resets only the current position. See the [F8 guide](docs/qshop-f8-grid-layout.md).
- For scripts, see the [KubeJS Wiki](KUBEJS_WIKI.md). The examples use the reference platform and do not guarantee parity across adapters.

## Build from source

Use the wrapper inside the matching `platforms/<loader>-<minecraft>` directory: `./gradlew check build` (Windows: `gradlew.bat check build`). Use the JDK in the [support matrix](docs/qshop-support-matrix.md). Fabric 1.21.1 builds with a JDK 25 Gradle JVM and a Java 21 toolchain but needs only Java 21 to play. Use the normal or remapped JAR under the target's `build/libs/`, not a dev JAR. See the [development guide](docs/qshop-development.md). Local and CI builds do not publish.
