# QShop KubeJS 中文 Wiki

本手册以 Forge 1.20.1 的 Builder API 为参考，列出 QShop 2.3.2 源码对应的平台边界。普通商店与交易不要求安装 KubeJS。

## 依赖与平台支持

| QShop 目标 | KubeJS 状态 |
| --- | --- |
| Forge 1.20.1 | 可选，KubeJS 6 `2001.6.5-build.14`，下文 API 参考目标。 |
| Fabric 1.20.1 | 可选，KubeJS 6 `2001.6.5-build.14`，已发 QShop 2.3.1 路线实测。见 [Fabric 脚本说明](docs/qshop-fabric-kubejs.md)。 |
| NeoForge 1.21.1 | 可选，适配版本 `2101.7.2-build.374`；历史实机验证了交易 before/after 回调，未验证整份 Wiki。 |
| NeoForge 26.1.2 | 可选，适配版本 `26.1.2-8.0.6`；历史实机验证了交易 before/after 回调，未验证整份 Wiki。 |
| Fabric 1.21.1、26.1.2 | **不支持**。没有 QShop 脚本插件、`QShop` / `QShopEvents` 绑定或 KubeJS 阶段适配。 |

按同一平台安装 QShop、KubeJS 及后者自己的依赖。FTB Quests 不依赖 KubeJS。GameStages / AStages 示例只用于适用的 Forge 系配置；Fabric 1.20.1 只查询在线 KubeJS 的权威阶段数据，不读取 Forge 的阶段存档。见[支持矩阵](docs/qshop-support-matrix.md)与 [Fabric 阶段和任务说明](docs/qshop-fabric-quest-integrations.md)。

## 设计原则

1. **Builder-first**：写入商店、子商店和交易项目只使用 Builder。
2. **对象读取**：使用 `getShop()`、`getTab()`、`getEntry()` 读取完整对象字段。
3. **稳定引用**：长期脚本优先使用 UUID，临时脚本可以使用零基索引。
4. **服务端主动同步**：写入操作保存数据后由服务端立即推送客户端；刷新过程中打开的交易子窗口会被打断，避免购买旧内容。客户端不再每 2 秒轮询请求。

旧的 JSON CRUD（`addEntry`、`updateEntry`、`addTab`、`updateTab`）和直接使用 `JsonIO` 的流程不属于当前公开 API。

## 基本入口

KubeJS 中的全局对象是：

```js
QShop
```

常用方法：

| 分类 | 方法 |
| --- | --- |
| 打开和查询 | `open`、`openByUuid`、`exists`、`getShopIds`、`getShopUuid`、`getShop`、`getTab`、`getEntry`、`getTabCount`、`getEntryCount` |
| 商店写入 | `createShop`、`removeShop`、`tab`、`removeTab`、`entry`、`removeEntry` |
| 货币 | `getCurrencies`、`getCurrency`、`createCurrency`、`setCurrencySymbol`、`setCurrencyDecimals`、`getBalance`、`giveCurrency`、`takeCurrency`、`setCurrency` |
| 限购、动态价和刷新 | `clearEntryLimits`、`clearTabLimits`、`clearShopLimits`、`getDynamicVolume`、`getEffectivePrice`、`clearDynamicVolume`、`clearTabDynamicVolumes`、`clearShopDynamicVolumes`、`refreshTab`、`reload` |

失败的写入方法返回 `false`，成功返回 `true`。查询不到对象时返回 `null`，数量查询返回 `0`。

## 引用规则

参数名称中的 `Ref` 表示引用：

| 参数 | 可用形式 | 含义 |
| --- | --- | --- |
| `shopRef` | 商店 ID 或商店 UUID | 选择顶层商店 |
| `tabRef` | 零基数字、子商店 UUID、`null` | 选择商店中的子商店；`null` 表示第一个子商店 |
| `entryRef` | 零基数字或交易项目 UUID | 选择子商店中的交易项目 |

数字只在所属层级内表示索引：

```js
// vip 是商店 ID；省略 tabRef 表示第一个子商店
QShop.getEntryCount('vip')

// 1 表示第二个子商店，不是商店 ID
QShop.getEntryCount('vip', 1)

// vip = 商店，1 = 第二个子商店，0 = 该子商店的第一个项目
const entry = QShop.getEntry('vip', 1, 0)
const entryUuid = entry ? entry.uuid : null
```

长期脚本建议使用 UUID：

```js
const shop = QShop.getShop('vip')
const tab = QShop.getTab('vip', 'daily-offers')
const entry = QShop.getEntry('vip', 'daily-offers', 'daily-diamond')

console.log(shop.uuid.toString())
console.log(tab.uuid)
console.log(entry.uuid)
```

## 对象读取

`getShop()`、`getTab()`、`getEntry()` 返回实际的 Java 对象。对象字段可直接读取，但不建议直接修改字段；直接修改不会自动保存或同步，应使用 Builder。

### Shop

常用字段：`id`、`uuid`、`displayName`、`currency`、`icon`、`tabs`。

### ShopTab

常用字段：`uuid`、`name`、`icon`、`description`、`entries`、`requiredQuests`、`requiredStages`、`requiredStageDescriptions`、`hideWhenEmpty`。

子商店的 `description` 会在鼠标悬停时显示为 tooltip，支持换行。`icon` 支持物品 ID、物品对象和 NBT。

### ShopEntry

常用字段：

```text
uuid, type, displayName, description
item, displayItem, give, receive
payItems, payCurrencies, rewardItems, rewardCurrencies, layoutMode
currencyId, price, globalLimit, playerLimit, reset, dynamicPricing
commands, requiredQuests, requiredStages, requiredStageDescriptions, count
```

`count` 是 `getCount()` 的 KubeJS 属性形式，两种写法都支持：

```js
const entry = QShop.getEntry('vip', 0, 0)
console.log(entry.count)
console.log(entry.getCount())
console.log(entry.type.name())
```

`type` 是 Java 枚举，类型判断使用：

```js
if (entry.type.name() === 'BUY') {
  // BUY、SELL、BARTER、COMMAND
}
```

`count` 的含义是一个交易单位包含的物品数量：普通项目读取 `item.count`，BARTER 项目读取 `receive` 的总数量。它不是玩家点击次数。

## 打开和管理商店

```js
QShop.open('starter', event.player)
QShop.openByUuid('shop-uuid', event.player)

QShop.exists('starter')
QShop.getShopIds()
QShop.getShopUuid('starter')
```

创建商店：

```js
QShop.createShop('vip')
QShop.createShop('vip', 'VIP 商店')
QShop.createShop('vip', 'VIP 商店', 'coins')
```

创建时会生成 UUID，并保证至少存在一个子商店。重复使用已有 ID 会返回 `false`。

删除商店：

```js
QShop.removeShop('vip')
```

## 货币

货币定义保存在世界存档的 `serverconfig/qshop/currencies.json`。

```js
QShop.getCurrencies()
QShop.getCurrency('coins')

// 创建货币（可选符号/位置/空格/小数位数；decimals 范围 0..4，默认 2）
QShop.createCurrency('coins', '金币', '#FFD700')
QShop.createCurrency('usd', 'Dollar', '#55FF55', '$')
QShop.createCurrency('usd', 'Dollar', '#55FF55', '$', 'PREFIX', false, 2)

// 运行时更新货币缩写符号与小数精度（自动保存并推送在线玩家）
QShop.setCurrencySymbol('usd', '$', 'PREFIX', false) // 显示为 $1.5
QShop.setCurrencyDecimals('coins', 2)                // 支持 0.1 / 1.5 等小数价格

QShop.getBalance(player, 'coins')
QShop.giveCurrency(player, 'coins', 100.5)
QShop.takeCurrency(player, 'coins', 25.25)
QShop.setCurrency(player, 'coins', 500)
```

`getCurrency(id)` 返回 `Currency` 对象，可读取 `id`、`displayName`、`symbol`、`symbolPosition`、`symbolSpace`、`decimals` 等字段。`position` 支持 `PREFIX`（前缀，如 `$1`）或 `SUFFIX`（后缀，如 `1$`）。

这三个 KubeJS 修改方法会修改余额、同步客户端，并在余额实际变化时触发货币变动事件。
货币变动事件还会由交易、FTB 货币奖励/任务扣款、配置的死亡货币保留、Java 附属 API
以及 `/qshop currency` 指令触发。

## 子商店和 TabBuilder

每个商店至少有一个子商店。第一个子商店的索引是 `0`。

```js
QShop.tab('vip')
  .name('每日特惠')
  .icon({
    item: 'minecraft:paper',
    count: 1,
    nbt: '{display:{Name:"每日卡片"}}'
  })
  .description('每天刷新一次')
  .uuid('daily-offers')
  .quest('chapter_1')
  .stage('vip_unlocked')
  .stageDescription('VIP 阶段')
  .showWhenRequirementsNotMet(true)
  .hideWhenEmpty(true)
  .add()
```

可用方法：

```text
name(text)       icon(item)
description(text) uuid(id)
quest(id)        stage(id)
stageDescription(text)
showWhenRequirementsNotMet(bool)
hideWhenEmpty(bool)
add()
```

如果 UUID 已存在，`add()` 会更新子商店的名称、图标、描述和检测条件，并保留该子商店已有的交易项目。`hideWhenEmpty` 会随 builder 一起更新；若要保留空子商店，请显式调用 `.hideWhenEmpty(false)`。

删除子商店：

```js
QShop.removeTab('vip', 2)
QShop.removeTab('vip', 'daily-offers')
```

最后一个子商店不能删除。

当 `requiredQuests` 或 `requiredStages` 不满足时，普通玩家默认看不到该子商店及其交易项目。设置
`showWhenRequirementsNotMet: true`（或 builder 的 `.showWhenRequirementsNotMet(true)`）后，子商店会以锁定材质显示；悬停时会显示任务/阶段要求，点击未满足的 tab 会打开第一个可定位的 FTB 任务（如果有），不会切换子商店内容。
编辑模式可以继续显示受限内容。
`hideWhenEmpty` 默认是 `true`：当交易条目因任务条件或购买上限而都不可见时，隐藏该子商店；仍以锁定状态显示的条目算作有内容。管理员进入编辑模式后仍可查看全部子商店。

## 交易项目和 EntryBuilder

交易项目属于子商店。省略 `tabRef` 时使用第一个子商店。

```js
QShop.entry('vip')
  .sell('minecraft:diamond')
  .price(100, 'coins')
  .uuid('diamond-sale')
  .add()

QShop.entry('vip', 'daily-offers')
  .buy({ item: 'minecraft:oak_log', count: 8 })
  .price(2, 'coins')
  .uuid('oak-bundle')
  .add()
```

物品参数支持：

```js
'minecraft:diamond'
{ item: 'minecraft:oak_log', count: 8, nbt: '{display:{Name:"橡木包"}}' }
// 也支持 KubeJS ItemStack
```

Builder 方法：

```text
buy(item)                         sell(item)
command()                         barter(give, receive)
item(item)                        give(item)
receive(item)                     price(number)
price(number, currency)           currency(id)
payItem(item)                     payCurrency(amount, currencyId)
rewardItem(item)                  rewardCurrency(amount, currencyId)
layout(mode)                      // AUTO | SINGLE | DOUBLE
globalLimit(number)               playerLimit(number)
playerLimit(number, reset)        limitReset(reset)
dynamicPricing(optionsObj)
dynamicPricing(stepVol, stepPct, minMult, maxMult)
dynamicPricing(mode, scope, direction, countBy, stepVol, stepPct, minMult, maxMult, resetMode)
displayName(text)                 description(text)
displayItem(item)                 uuid(id)
quest(id)                         stage(id)
stageDescription(text)            showWhenRequirementsNotMet(bool)
cmd(command)                      cmd(command, op)
cmd(command, op, silent)          add()
```

`give()` 和 `receive()` 会追加 BARTER 物品。使用传统 `buy()`/`sell()` 时调用 `cmd()` 会将项目类型设为 `COMMAND`；若使用 `payItem`/`payCurrency`/`rewardItem`/`rewardCurrency` 通用双边写法，可任意组合多物品、多货币、货币兑换与附带指令：

```js
// 多物品 + 多货币混合交易（主界面自动 2×1 宽格展示）
QShop.entry('vip')
  .payCurrency(2, 'coins')
  .payCurrency(1.5, 'points')
  .rewardItem({ item: 'minecraft:bone', count: 3 })
  .rewardItem({ item: 'minecraft:dirt', count: 4 })
  .layout('AUTO')
  .uuid('combo-bundle')
  .add()

// 纯货币兑换（10 金币 换 1 点数）
QShop.entry('vip')
  .payCurrency(10, 'coins')
  .rewardCurrency(1, 'points')
  .uuid('coin-to-point')
  .add()

// 购买物品同时附带执行指令
QShop.entry('vip')
  .payCurrency(50, 'coins')
  .rewardItem('minecraft:diamond')
  .cmd('say %player% 购买了礼包', true, true)
  .uuid('diamond-with-cmd')
  .add()
```

## 动态价格（Dynamic Pricing）

支持为任意涉及货币的交易条目配置动态价格（例如玩家大量出售煤炭时收购价随累计交易量逐步降低，并在每日/每周/每月重置）：

```js
// 推荐：JS 配置对象写法（所有字段均有默认值）
QShop.entry('vip')
  .sell({ item: 'minecraft:coal', count: 64 })
  .price(10, 'coins')
  .playerLimit(-1, 'DAILY')
  .dynamicPricing({
    mode: 'STEP',          // STEP（线性阶梯）| EXPONENTIAL（指数衰减/增长）
    scope: 'GLOBAL',       // GLOBAL（全服共享）| PLAYER（玩家独立）
    direction: 'AUTO',     // AUTO（买涨卖跌）| DECREASE（降价）| INCREASE（涨价）
    countBy: 'ITEMS',      // ITEMS（按物品总数）| UNITS（按交易次数）
    stepVolume: 1000,      // 每累计多少量触发一阶变化
    stepPercent: 5,        // 每阶变化百分比（如 5 表示 5%）
    minMultiplier: 0.1,    // 最低倍率下限
    maxMultiplier: 5.0,    // 最高倍率上限
    reset: 'FOLLOW_LIMIT'  // FOLLOW_LIMIT | NEVER | DAILY | WEEKLY | MONTHLY
  })
  .uuid('dynamic-coal')
  .add()

// 查询当前累计交易量与瞬时单价（GLOBAL 模式下 player 可传 null）
const vol = QShop.getDynamicVolume('vip', 0, 'dynamic-coal', null)
const unitPrice = QShop.getEffectivePrice('vip', 0, 'dynamic-coal', null)
// 多货币条目可按货币 ID 查询指定货币的瞬时单价
const coinPrice = QShop.getEffectivePrice('vip', 0, 'combo-bundle', 'coins', player)

// 清理/重置动态价格累计量（立即推送在线玩家刷新）
QShop.clearDynamicVolume('vip', 0, 'dynamic-coal')
QShop.clearTabDynamicVolumes('vip', 0)
QShop.clearShopDynamicVolumes('vip')
```

`refreshTab` 权重池中的条目 JSON 同样支持 `pay`、`reward`、`prices`、`layout` 与 `dynamicPricing` 字段。

### 使用 UUID 更新

EntryBuilder 使用已有 UUID 时，会在原位置替换完整交易项目，不会创建重复项目：

```js
QShop.entry('vip', 'daily-offers')
  .uuid('oak-bundle')
  .buy({ item: 'minecraft:birch_log', count: 8 })
  .price(3, 'coins')
  .add()
```

删除交易项目：

```js
QShop.removeEntry('vip', 0, 0)
QShop.removeEntry('vip', 'daily-offers', 'oak-bundle')
```

## 随机刷新子商店

`refreshTab` 会清空目标子商店，并根据权重池生成新项目。新项目会生成新的 UUID，限购计数从零开始。

第二个参数 `tabRef` 支持两种写法：数字索引（从 `0` 开始）或子商店 UUID。例如 `'daily-offers'` 必须是 tab 的 `uuid`，不是子商店名称。子商店名称不能用于查找。长期脚本建议使用 UUID：

```js
const tab = QShop.getTab('vip', 0)
QShop.refreshTab('vip', tab.uuid, 5, pool)
```

```js
QShop.refreshTab('vip', 'daily-offers', 5, [
  {
    type: 'BUY',
    item: { item: 'minecraft:diamond', count: 1 },
    price: 100,
    currency: 'coins',
    playerLimit: 5,
    limitReset: 'DAILY',
    weight: 20
  },
  {
    type: 'BARTER',
    give: [{ item: 'minecraft:emerald', count: 3 }],
    receive: [{ item: 'minecraft:netherite_ingot', count: 1 }],
    weight: 10
  }
])
```

选项对象写法：

```js
QShop.refreshTab('vip', 0, {
  count: 10,
  currency: 'coins',
  pool: [
    { item: 'minecraft:iron_ingot', price: 2, weight: 50 },
    { item: 'minecraft:gold_ingot', price: 5, weight: 10 }
  ]
})
```

权重缺省为 `1`，负数按 `0` 处理；所有权重都是零时会均匀随机。无效物品和无效项目会被跳过。

## 限购

`globalLimit` 是全服限购，`playerLimit` 是玩家限购，统计单位是交易单位/购买次数，而不是物品数量。一次购买一个交易项目算 1 次，即使该项目包含多个物品。周期为：`NEVER`、`DAILY`、`WEEKLY`、`MONTHLY`。

`DAILY`、`WEEKLY` 和 `MONTHLY` 按主世界时间分别每 1、7、30 个游戏日重置。重置时刻由 `config/qshop-common.toml` 的 `server.limitReset.worldTime` 设置，数值范围为 `0..23999` 世界刻；默认 `18000`（游戏内 00:00）。Minecraft 时间刻数示例：`0` = 06:00、`6000` = 12:00、`12000` = 18:00、`18000` = 00:00。昼夜循环暂停时限购周期也暂停；到达设定时刻后，下次打开商店或交易检查时应用新的计数周期。

```js
QShop.entry('vip')
  .sell({ item: 'minecraft:diamond', count: 1 })
  .price(100, 'coins')
  .globalLimit(1000)
  .playerLimit(10, 'WEEKLY')
  .add()
```

清理限购记录：

```js
QShop.clearEntryLimits(shopRef, tabUuid, entryUuid)
QShop.clearTabLimits(shopRef, tabUuid)
QShop.clearShopLimits(shopRef)
```

这里的参数规则是：`shopRef` 支持商店 ID 或商店 UUID；`tabRef` 支持从 `0` 开始的数字索引或子商店 UUID，不支持子商店名称；`entryRef` 支持从 `0` 开始的数字索引或交易项目 UUID，不支持交易项目名称。参数名虽然写作 `tabUuid`/`entryUuid` 的旧示例仍可使用 UUID，但现在也可以直接传数字索引：

```js
const tab = QShop.getTab('vip', 0)
const entry = QShop.getEntry('vip', tab.uuid, 0)
QShop.clearEntryLimits('vip', tab.uuid, entry.uuid)
QShop.clearTabLimits('vip', tab.uuid)
```

数字索引示例：

```js
QShop.clearEntryLimits('vip', 0, 0) // 第一个子商店的第一个交易项目
QShop.clearTabLimits('vip', 0)      // 第一个子商店的全部交易项目
```

这些方法会同时清理全服记录，以及在线和离线玩家的个人记录。在线玩家直接修改实时 Capability；离线玩家直接修改 `world/playerdata/<uuid>.dat`，不需要等玩家重新上线。

## FTB Quests 和阶段检测

子商店和交易项目都支持：

```js
requiredQuests: ['quest_id']
requiredStages: ['stage_id']
requiredStageDescriptions: ['VIP 阶段']
```

这些条件由服务端检查：

- `requiredQuests` 需要安装并启用 FTB Quests；没有 FTB Quests 时，任务条件无法验证。
- `requiredStages` 可通过 AStages、GameStages（模组 ID：`gamestages`）或 KubeJS PlayerStages 检查；这些阶段提供者都是可选的。
- QShop 会检查所有可用的阶段来源，任一来源确认拥有该阶段即算满足；AStages 会同时检查服务器阶段（对所有玩家生效）和当前玩家阶段。
- 没有可用阶段来源，或所有来源都未确认该阶段时，阶段条件按未满足处理。

条件不满足时，普通玩家默认看不到对应的子商店或交易项目；编辑模式可以继续显示受限内容。
子商店和交易项目都可以设置 `showWhenRequirementsNotMet: true`，以锁定材质保留显示。
`requiredStageDescriptions` 按索引对应 `requiredStages`，缺失或留空时显示阶段 ID。

## 交易事件

事件组：

```js
QShopEvents.beforeTrade(event => { ... })
QShopEvents.afterTrade(event => { ... })
QShopEvents.currencyChanged(event => { ... })
```

### beforeTrade

交易扣款、扣物品、发放奖励和执行命令之前触发。调用 `event.cancel()` 可以拒绝交易。

```js
QShopEvents.beforeTrade(event => {
  const entry = event.getEntry()

  if (entry && entry.type.name() === 'COMMAND') {
    event.cancel()
    event.player.tell('该项目暂时不可购买')
  }
})
```

事件级数据：

```text
player, playerName
tabIndex, entryIndex, units
```

商店层级必须从对象读取：

```js
const shop = event.getShop()
const tab = event.getTab()
const entry = event.getEntry()

console.log(shop.id)
console.log(tab.uuid)
console.log(entry.type.name())
console.log(entry.count)       // 等同于 entry.getCount()
console.log(entry.price)
console.log(entry.currencyId)
```

### afterTrade

成功交易和所有交易后命令执行完成后触发。

```js
QShopEvents.afterTrade(event => {
  const entry = event.getEntry()
  console.log(`${entry.displayName} x${event.tradedUnits}`)

  if (event.isPartial()) {
    event.player.tell(`只完成了 ${event.tradedUnits} 个交易单位`)
  }
})
```

事件级数据：

```text
player, playerName
tabIndex, entryIndex
tradedUnits, totalItems, paidPrice, partial
getPaidCurrencies(), getRewardCurrencies()
getPaidAmount(currencyId), getRewardAmount(currencyId)
```

`paidPrice` 为本次交易主货币的实际结算金额（启用动态价格时为真实分段总价，否则等同 `entry.price * tradedUnits`）。多货币/混合交易可通过 `event.getPaidCurrencies()`、`event.getRewardCurrencies()`、`event.getPaidAmount('coins')`、`event.getRewardAmount('points')` 读取每种货币的实际收支。`partial` 表示实际完成数量小于请求数量；也可以调用 `event.isPartial()`。

### currencyChanged

玩家的有效货币余额发生变化后触发：

```js
QShopEvents.currencyChanged(event => {
  const player = event.getPlayer()
  console.log(`${player.getGameProfile().getName()} ${event.getCurrency()}: `
    + `${event.getOldValue()} -> ${event.getNewValue()}`)
})
```

事件提供以下方法：

```text
getPlayer()     发生变化的 ServerPlayer
getCurrency()   货币 id
getOldValue()   变化前的有效余额
getNewValue()   变化后的有效余额
getDelta()      newValue - oldValue
getSource()     变动来源 ResourceLocation
getSourcePos()  来源方块坐标，没有方块来源时为 null
```

以下来源会触发事件：

- BUY/COMMAND 扣除货币，以及 SELL 获得货币；
- FTB Quests 的 `qshop:money` 货币奖励；
- FTB Quests 的 `qshop:money` 货币任务提交时的货币消耗；
- `/qshop currency give/take/set <玩家> <货币> <数量> [true|false]`，默认触发。
- `QShop.giveCurrency/takeCurrency/setCurrency`、配置的死亡货币保留和 Java 附属 API 货币修改。

指令可以在数量后追加 `false` 禁用事件，或追加 `true` 明确启用，例如：

```text
/qshop currency give Steve coins 100 false
/qshop currency take Steve coins 25 true
```

`QShop.giveCurrency/takeCurrency/setCurrency` 在余额实际变化时也会触发
`currencyChanged`，并立即同步客户端余额。配置的死亡货币保留和 Java 附属 API
货币修改也会触发该事件。

## Java 附属模组 API

1.1.0 提供 `com.qshop.api` 正式 Java API，入口为 `QShopAddonApi`：

```java
QShopAddonApi.currency().deposit(player, "coins", 25,
        ResourceLocation.fromNamespaceAndPath("my_mod", "auto_sell"), blockPos);

// UUID 同时支持在线和离线玩家
QShopAddonApi.currency().deposit(server, ownerUuid, "coins", 25,
        ResourceLocation.fromNamespaceAndPath("my_mod", "auto_sell"), blockPos);
double balance = QShopAddonApi.currency().getBalance(server, ownerUuid, "coins");
int used = QShopAddonApi.currency().getLimitCount(
        server, ownerUuid, "vip|entry-uuid", "DAILY");

TradeResult result = QShopAddonApi.sell(
        player, itemHandler, "vip", 0, 0, 16,
        ResourceLocation.fromNamespaceAndPath("my_mod", "auto_sell"), blockPos);
```

`sell` 和 `buy` 支持 Forge `IItemHandler` 容器库存，会检查交易项目要求和限购，
并触发交易前/后事件及货币变动事件。容器应保存放置者 UUID，并在定时结算时调用
`currency().deposit(server, ownerUuid, ...)` 或 `withdraw(...)`；这些方法支持在线和离线玩家，
会直接读写 `playerdata/<uuid>.dat`。`getLimitCount(server, uuid, key, period)` 也可以读取离线玩家的个人限购计数。

UUID 方法需要传入 `MinecraftServer`，因为服务端需要定位当前世界的玩家数据目录。玩家在线时使用实时
Capability 并同步客户端；玩家离线时读写 NBT 文件。若该 UUID 没有已存在的玩家数据文件，操作返回 `0` 或
`false`，不会创建不完整的玩家文件。

Java `CurrencyChangedEvent` 始终提供 `getPlayerUuid()`。离线修改时 `getPlayer()` 为 `null`，不会发送客户端
同步包，也不会触发依赖 `ServerPlayer` 的 KubeJS 玩家事件；Forge 事件仍会携带 UUID 和来源信息。

## 配置文件和重载

```text
<world>/serverconfig/qshop/currencies.json
<world>/serverconfig/qshop/shops/<shop-id>.json
config/qshop-common.toml
```

服务器根目录的全局模板位于 `config/qshop/`。首次运行时，QShop 会从模组内置资源创建缺失的模板文件。新存档，或 `serverconfig/qshop/` 中没有有效 QShop 配置的存档，会在首次加载时自动导入模板，已有存档文件不会被自动覆盖。

整合包或服务器可以直接编辑全局模板：

```text
config/qshop/
├── currencies.json
└── shops/
    ├── starter.json
    └── my_shop.json
```

管理员指令（权限等级 2）：`/qshop overwrite` 会将全局 `config/qshop/` 模板复制到当前存档的 `serverconfig/qshop/`，覆盖同路径文件并保留仅存在于存档中的额外文件。`/qshop backup` 会将当前存档的 QShop 配置复制到 `config/qshop/`，覆盖同路径模板文件；若模板已存在，QShop 会先把旧模板备份到服务器 `config/` 下带时间戳的 `qshop-backup-*` 目录。

### 死亡货币

通用配置位于 `config/qshop-common.toml`。默认 `loseCurrencyOnDeath = false`，玩家死亡时完整保留货币。开启后使用 `defaultCurrencyRetention` 设置未列出货币的保留比例，并可用 `currencyRetention` 按货币覆盖：

```toml
[server.death]
loseCurrencyOnDeath = true
defaultCurrencyRetention = 0.0
currencyRetention = ["coins=0.2", "points=0.5"]
```

`coins=0.2` 表示死亡后保留 20% 的 coins。比例范围为 `0.0` 到 `1.0`，也支持 `coins:0.2`。关闭 `loseCurrencyOnDeath` 时这些比例不会生效。

手动编辑 JSON 后执行：

```js
QShop.reload()
```

或者使用权限等级 2 的指令：

```text
/qshop reload
/qshop overwrite
/qshop backup
```

## 完整示例

保存为 `kubejs/server_scripts/qshop_example.js`：

```js
ServerEvents.loaded(event => {
  if (!QShop.exists('adventurer')) {
    QShop.createShop('adventurer', '冒险者商店', 'coins')
  }

  if (QShop.getTabCount('adventurer') < 2) {
    QShop.tab('adventurer')
      .name('每日特惠')
      .icon('minecraft:clock')
      .uuid('daily-deals')
      .description('每天刷新')
      .stage('adventurer_unlocked')
      .add()
  }

  if (QShop.getEntryCount('adventurer', 0) === 0) {
    QShop.entry('adventurer')
      .sell('minecraft:diamond')
      .price(100, 'coins')
      .playerLimit(10, 'DAILY')
      .uuid('diamond')
      .add()
  }
})

QShopEvents.beforeTrade(event => {
  if (event.getEntry().type.name() === 'COMMAND' && event.player.isCrouching()) {
    event.cancel()
  }
})

QShopEvents.afterTrade(event => {
  if (event.isPartial()) {
    event.player.tell(`完成 ${event.tradedUnits} 个交易单位`)
  }
})
```

## 常见问题

### `QShop` 未定义

确认服务端同时安装 QShop 和 KubeJS。新增或升级 Java 插件后必须重启服务端，`/reload` 不会重新加载 Java 插件。

### 方法返回 `false`

检查商店 ID/UUID、子商店索引/UUID、交易项目索引/UUID，以及物品 ID 和参数格式。最后一个子商店不能删除。

### 子商店或项目隐藏

检查 `requiredQuests` 和 `requiredStages`。这是普通玩家的预期限制，编辑模式可以用于管理和测试。

### 刷新后数量不足

权重池中的无效物品和无效项目会被跳过。检查 `type`、`item`、`give`、`receive` 和 `commands`。

### 修改没有立即显示

API 写入会自动保存并同步客户端。手动编辑 JSON 后执行 `QShop.reload()` 或 `/qshop reload`。

## 许可

QShop 及其资源使用 ARR（All Rights Reserved）许可。详见 `LICENSE`。
