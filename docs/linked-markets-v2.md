# QShop linked markets (development)

This feature is opt-in. This development build includes linked markets on Minecraft 1.20.1 Forge/Fabric, and on 1.21.1, 26.1.2, 26.2, 26.3 and 26.4 NeoForge/Fabric. Install the matching target and version of QShop on both the client and dedicated server. Older QShop peers are not wire-compatible with this feature update. Sell Box and currency provider APIs are unchanged.

## Configure a group

Create the optional `serverconfig/qshop/markets.json` under the target **world** directory (not a different save):

```json
{
  "schemaVersion": 1,
  "markets": {
    "example:iron": {
      "randomInterval": "MINECRAFT_DAY",
      "stepPercent": 2,
      "stepVolume": 64,
      "randomVolumeImpactPercent": 1,
      "referenceUnits": 100,
      "minMultiplier": 0.90,
      "maxMultiplier": 1.10
    }
  }
}
```

`stepVolume` is the instantaneous reference volume. `referenceUnits` controls delayed pressure. The familiar V2 defaults also apply to `maxPeriods`, `maxImpactPercent`, `idleGrace`, `idleGainPercent`, `idleCapPercent`, `periodCapPercent` and `totalCapPercent`. Use `/qshop reload` after changing the server file. IDs are namespaced and case-sensitive; author configurations should not depend on duplicate keys.

For each joined offer set `marketId`, a positive integer `marketUnitsPerTrade` (default 1), one explicit `quoteSide`/`quoteCurrency` and an explicit `direction`. The server chooses group bounds and periods. A grouped quote uses its own original price; all other fees, items and amounts stay fixed. For example:

```json
[
  {
    "uuid": "b83699cd-3b2e-4dc2-b91c-2eb9683ae30e",
    "type": "BUY",
    "item": { "item": "minecraft:iron_ingot", "count": 64 },
    "currency": "coins",
    "price": 640,
    "dynamicPricing": {
      "marketId": "example:iron", "marketUnitsPerTrade": 64,
      "quoteSide": "PAY", "quoteCurrency": "coins", "direction": "INCREASE"
    }
  },
  {
    "uuid": "835d8f89-bd48-4497-8a9e-aa9510df8886",
    "type": "SELL",
    "item": { "item": "minecraft:iron_ingot", "count": 1 },
    "currency": "coins",
    "price": 7,
    "dynamicPricing": {
      "marketId": "example:iron", "quoteSide": "REWARD",
      "quoteCurrency": "coins", "direction": "DECREASE"
    }
  }
]
```

The existing KubeJS Builder uses the same entry parser on 1.20.1 Forge/Fabric and 1.21.1 or 26.1.2 NeoForge. Use JSON on the other targets; this feature does not add KubeJS support to them:

```js
let configured = false
ServerEvents.tick(() => {
  if (configured) return
  configured = true
  QShop.entry('exchange', 0)
    .uuid('9b657819-a721-4692-a2a8-02876d9d0887')
    .payCurrency(640, 'coins')
    .payCurrency(1, 'points')
    .rewardItem(Item.of('minecraft:iron_ingot', 64))
    .dynamicPricing({
      marketId: 'example:iron', marketUnitsPerTrade: 64,
      quoteSide: 'PAY', quoteCurrency: 'coins', direction: 'INCREASE'
    })
    .add()
})
```

The point fee stays 1 per completed recipe. A currency on both sides is chosen by its side as well as its ID. An offer with no currencies stays a regular item exchange, even if it was accidentally given a market ID. Missing/invalid group, ambiguous leg, or automatic direction on a grouped currency offer are not silently converted to fixed-price sales. Use distinct stable entry UUIDs in canonical 36-character form if the offer is also bound to Requester. Register script offers after QShop has loaded shop files; in this build the KubeJS loaded event can fire first. Other offers with no market ID act exactly as before.

## Settlement and storage

- Three completed 64-iron trades count 192 market units. A failed request counts none. Purchase limits still count trades, not market units. Offered item quantities never change.
- With instant pressure enabled, the first recipe uses the current multiplier and subsequent recipes use its projected progression from the same snapshot. The sum is rounded once using normal QShop currency rules. The client's total, server affordability check and amount charged use the same weights.
- Each market has one world state. Once a sale settles, subscribed shop windows also refresh their shared volume when the multiplier stays identical (for example, at a cap or with zero instantaneous movement). Positive and negative completed trades may cancel their delayed pressure in the same bucket; an active bucket is never treated as idle just because its net pressure is zero. A grouped offer takes the shared movement without copying state between entries.
- No published or legacy trade volume is imported. A new market starts at 1×. Existing independent V2 records stay separate; taking a bound offer out of its group resumes its previous standalone multiplier without playing the grouped history or its old delayed queue. Take a world backup before enabling a group. The separate `linked_markets_v1` data does not overwrite `entry_markets_v2`.
- A product with a tight difference between buy and sell prices may be profitable to cycle after price moves, especially with large weights. Check both directions against the full band and currency rounding; avoid enabling overlapping rates, cross-item exchanges or market manipulation rules you have not tested. The mod does not change either trade's base price automatically.

# QShop 联动市场（开发版）

- 不填 `marketId` 就按旧规则。组内只加 ID 和每份市场量；报价选择与 `direction` 沿用原设置，但加入组要明确币项及涨跌。市场文件的时钟、范围、涨跌阈值只设一份。
- 同 ID 只保存一份行情，不按物品 ID 推断；只调指定币项的每份金额。物品数、限购、其他币项和费用不被市场量改写。成交失败不记量；同期开买卖量抵消了也不算空闲。
- 上述 JSON 或已有 KubeJS Builder 可以写条目；`markets.json` 仍只在游戏世界所在服务端定义。先备份，使用相同的客户端与服务器 JAR，确认批量的预览和扣款一致。不建议未经价差测试就把卖价很接近的条目接入较宽市场。
