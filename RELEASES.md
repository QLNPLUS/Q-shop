# QShop · Releases / 正式版索引

Latest stable file per target, verified 2026-12-13 (UTC). / 按平台列出截至 2026-12-13（UTC）核验的最新正式版。

Choose the file for **both** your Minecraft version and loader. Install it on the client and server. Fabric requires Fabric API.

请按 **Minecraft 版本和加载器** 同时匹配，客户端和服务端安装同一版本。Fabric 另需 Fabric API。

| Minecraft | Loader | Mod | CurseForge | UTC | Source / 构建记录 |
| --- | --- | --- | --- | --- | --- |
| 1.20.1 | Forge | 2.3.2 | [#10236964](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/10236964) | 2026-12-12 | [37251509f](https://github.com/QLNPLUS/Q-shop/commit/37251509f8d1befa17817d46166913fb89ed4ef5) |
| 1.20.1 | Fabric | 2.3.2 | [#10236967](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/10236967) | 2026-12-12 | [37251509f](https://github.com/QLNPLUS/Q-shop/commit/37251509f8d1befa17817d46166913fb89ed4ef5) |
| 1.21.1 | NeoForge | 2.3.2 | [#10236965](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/10236965) | 2026-12-12 | [37251509f](https://github.com/QLNPLUS/Q-shop/commit/37251509f8d1befa17817d46166913fb89ed4ef5) |
| 1.21.1 | Fabric | 2.3.2 | [#10236968](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/10236968) | 2026-12-12 | [37251509f](https://github.com/QLNPLUS/Q-shop/commit/37251509f8d1befa17817d46166913fb89ed4ef5) |
| 26.1.2 | NeoForge | 2.3.2 | [#10236966](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/10236966) | 2026-12-12 | [37251509f](https://github.com/QLNPLUS/Q-shop/commit/37251509f8d1befa17817d46166913fb89ed4ef5) |
| 26.1.2 | Fabric | 2.3.2 | [#10236969](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/10236969) | 2026-12-12 | [37251509f](https://github.com/QLNPLUS/Q-shop/commit/37251509f8d1befa17817d46166913fb89ed4ef5) |

The [2.3.2 manifest](https://github.com/QLNPLUS/Q-shop/blob/bf17d983b8416ab5faefc05bc311c468d114df9f/.github/scripts/qshop-cf-batch-232.json) lists the build revision and six SHA-256 digests. The [publisher run](https://github.com/QLNPLUS/Q-shop/actions/runs/48923819968) used a separate deployment commit. / 表中为清单记录的构建提交，不是上传工作流的提交。

[QShop on CurseForge / 全部历史文件](https://www.curseforge.com/minecraft/mc-mods/q-shop/files/all)

## SHA-256

Checksums of the public JARs, not of GitHub source archives. / 下列校验值对应 CurseForge 的 JAR，不是源码压缩包。

```text
ebcfd413d01790a9774c051f2bfe715a8e7dc98d23143e2d525fdd145ebb08ee  qshop-forge-1.20.1-2.3.2.jar
40ae24c6bb04402918f40822264aaa518a3c04405f2b1fffca2bcda385a5a938  qshop-neoforge-1.21.1-2.3.2.jar
832eb07f17fdae4450a054cc647d45dbc4271109a3edde2174bfaf45aab76a35  qshop-neoforge-26.1.2-2.3.2.jar
0638011c4795f1fe05aca7293e1e4e05fd7ce95b7697c50bd962d1e5f2e74ca7  qshop-fabric-1.20.1-2.3.2.jar
d7575726c44d3024e8ecfc8ab9b2dcf642c81dd2b349becf9949c2db5a1d920b  qshop-fabric-1.21.1-2.3.2.jar
a8447a2027eb70091bc5dba929347b34468d06a70a6d684b48f02a8b1440a962  qshop-fabric-26.1.2-2.3.2.jar
```

## Maintaining this index / 后续发布

1. **Publish once on CurseForge.** Check for an existing upload first. Verify the public file ID, target and downloaded SHA-256 before recording it. / 先查重，正式包只上传一次。确认公开文件的 ID、版本、加载器和下载校验值。
2. **Record on GitHub.** Update this index and add a links-only release record after verifying that no upload job can run. Include the original source revision only when proven. If the record is missing, repair the record, never re-upload the JAR. / 再更新本索引并补 GitHub 发布记录，只链接原文件。先核实不会触发再次上传。源码提交有凭据才标注；缺记录只补记录，不重传。
