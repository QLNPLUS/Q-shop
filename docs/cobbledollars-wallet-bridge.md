
# CobbleDollars 钱包兼容 / CobbleDollars wallet bridge

在 QShop 中把货币 ID 设为 **`cobbledollars_native`**。安装对应 Minecraft、加载器版本的 CobbleDollars 和其官方依赖；服务端显式启用后重启。不要在 `currencies.json` 中再创建同 ID 的自有货币。停用后原 CobbleDollars 钱包保留，已有外部币商品不会从本地钱包扣款，需启用兼容或让管理员换币种。

Use currency ID **`cobbledollars_native`**. Install the matching CobbleDollars build and its required dependencies, enable the bridge on the server, and restart. Do not create a local currency with the reserved ID. Disabling the bridge does not delete or migrate the CobbleDollars wallet. Existing offers using the alias fail closed; select a supported currency or re-enable the bridge.

| Minecraft | Loader | Exact CobbleDollars version | Server configuration | Whole-unit ceiling exposed by QShop |
|---|---|---|---|---:|
| 1.21.1 | [Fabric](https://modrinth.com/mod/cobbledollars/version/NQdxKsW7) | `2.0.0+Beta-6.1+1.21.1` | `config/qshop-fabric.json` | 9,007,199,254,740,991 |
| 1.21.1 | [NeoForge](https://modrinth.com/mod/cobbledollars/version/Iqiqjfsi) | `2.0.0+Beta-6.1+1.21.1` | `config/qshop-common.toml` | 9,007,199,254,740,991 |
| 1.20.1 | [Forge](https://www.curseforge.com/minecraft/mc-mods/cobbledollars/files/5796920) | `1.5.2+1.20.1` | `config/qshop-common.toml` | 2,147,483,647 |
| 1.20.1 | [Fabric](https://www.curseforge.com/minecraft/mc-mods/cobbledollars/files/5796923) | `1.5.2+1.20.1` | `config/qshop-fabric.json` | 2,147,483,647 |

Forge / NeoForge: qshop-common.toml, add or edit the existing group:

~~~toml
[compat]
cobbleDollars = true
~~~

Fabric: merge the following fields into qshop-fabric.json, keeping other keys:

~~~json
{
  "server": {
    "compat": {
      "cobbleDollars": true
    }
  }
}
~~~

The server option defaults to false. No code from this adapter is included in any 26.x JAR. If the exact optional mod is absent or cannot be bound, QShop still boots and continues to use its regular local currencies. Direct player trades and supported addon flows use the native **online** player wallet, not offline player data or the CobbleDollars leaderboard. The native wallet is the single source of truth. External mutations publish a QShop balance update to the affected online player at the end of the server tick; QShop mutations use the original mod's synced player data so the original shop updates without reopening. Same-tick changes are coalesced to the final settled balance. No polling/mirroring or cross-loader world conversion is performed.

Fabric unit prices may be configured in Sell Box with the existing priceRules syntax, for example minecraft:stick|7|cobbledollars_native. Requester can use supported offers in a QShop shop while the funding owner is online; the adapter refuses offline withdrawals and unsupported rollbacks. QShop preserves its own insufficient-funds, dynamic quote, stock and transaction rules, and rejects fractional/overflowing native debits or credits rather than rounding or using another currency.
