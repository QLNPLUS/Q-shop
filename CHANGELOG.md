# Changelog

## 2.4.3 - Unreleased

- Trade results and relevant shop errors can be shown by Bubble Anyway. When Bubble is absent or disabled, QShop still uses the original localized message and channel; checkout, permissions and server configuration are unchanged.

## 2.3.2 - Unreleased

- Use one active QShop core version across Forge 1.20.1; NeoForge 1.21.1 and 26.1.2; and Fabric 1.20.1, 1.21.1 and 26.1.2. Fabric API remains required for Fabric.
- F8 edits the current grid directly. Fitting and scrolling modes save separate positions. A fitting grid centers as a whole; the old scrolling anchor is retained. Delete resets only the active mode.
- Document optional KubeJS on Forge/Fabric 1.20.1 and both NeoForge targets. Fabric 1.21.1 and 26.1.2 **do not have KubeJS support**. FTB Quests and JEI remain separately optional. No companion-mod version changes.

### 中文

- 本体六目标统一为本地开发版本 2.3.2，包含 Fabric 1.21.1 / 26.1.2；三个 Fabric 目标均需 Fabric API。
- F8 自动编辑当前交易区，分别记住有、无滚动条的位置。无滚动条时整块网格默认水平居中，保留旧滚动锚点；Delete 只重置当前状态。
- 补齐各平台 KubeJS 说明：Forge/Fabric 1.20.1、两条 NeoForge 为可选；**Fabric 1.21.1 / 26.1.2 不支持**。FTB Quests、JEI 独立可选；附属模组版本不变。

## 2.3.0 - Unreleased

- Optional JEI shop listings across Forge, NeoForge and Fabric; only listings permitted to open a shop can jump to the matching trade.
- Added independent Requester visibility at the shop, tab and offer levels. The native read-only Requester picker is available on Forge 1.20.1 and NeoForge 1.21.1 with a matching addon.
- Currency withdrawal commands now report insufficient funds when the debit was rejected.
- Forge, NeoForge and Fabric use the stable 2.3.0 version. The Fabric 1.20.1 build still requires Fabric API.

### 中文

- Forge、NeoForge 和 Fabric 支持可选的 JEI 商店展示；只有获准打开商店的条目才能跳转到对应交易。
- 商店、子商店和交易条目可以独立设置 Requester 可见性；Forge 1.20.1 和 NeoForge 1.21.1 配合新版插件可用原生只读选择器。
- 扣款失败时不再提示扣款成功。Fabric 1.20.1 与其他加载器统一使用正式版 2.3.0，仍需 Fabric API。

## 2.2.0 - 2026-12-09

### Added

- Optional per-entry Random Market V2. Trades can apply delayed price pressure in future periods, while idle prices recover toward baseline alongside independent market fluctuations.
- Explicit payment or reward quote selection for mixed trades and currency exchanges. Other amounts in the recipe remain fixed.

### Changed

- Step, exponential and random pricing count successful trade bundles, not the number of items inside each bundle.
- Market state is tracked separately for every shop entry. If automatic quote selection is ambiguous, the entry keeps its fixed price.
- Update the client and server together; this release uses QShop network protocol 6.

---

### 中文更新说明

- 新增可选的条目级随机市场 V2：成交可在后续多个周期继续影响报价；长时间无成交时，价格向基准回升，同时保留独立的市场随机波动。
- 混合交易和币币兑换可明确指定支付或奖励中的浮动报价，其余金额保持不变。
- 阶梯、指数和随机定价按实际成交份数计量，不乘每份物品数量。
- 每个条目独立维护行情；无法自动确定报价项时，仍按固定价成交。
- 请同时更新客户端和服务端；本版本使用 QShop 网络协议 6。

## 2.1.0 - 2026-12-08

### Added

- **Random market fluctuation (`RANDOM` dynamic pricing)**: Added periodic server-wide random market pricing with 7 configurable refresh intervals (Minecraft hour/day, real-time 10m/30m/1h/6h/24h), mean-reverting random walk, persistent 24-point price history, live client updates, and KubeJS `.randomMarket(...)` helper.
- **Stock-style price trend chart**: Added a left-docked price trend chart panel (`price_chart_panel.png`) for random-market trade popups with hover crosshair tooltips, high/low/current stats, and resource-pack customizable line colors in `assets/qshop/style.json` (`colors.chart_up` / `chart_down` / `chart_flat` / `chart_grid` / `chart_baseline`, defaulting to red rising / green falling).
- **NBTEdit-style tree NBT editor**: Rebuilt `ItemNbtScreen` with an expandable/collapsible hierarchical NBT tree, all 12 NBT data types with a quick-add type bar and type-selectable add/edit modal, keyboard shortcuts (`Ctrl+C/X/V/D`, `Delete`, `Enter`, arrow navigation), list element reordering, and one-click toggle to raw SNBT view.
- **Trade popup F8 layout debug**: Added independent F8 layout debugging for both plain trade popups (`trade_popup`) and chart trade popups (`trade_popup_chart`), repositioning widgets live without closing the popup.

### Changed

- Shifted top-right shop buttons (Search / Edit / Add) +12px right to close the gap left by removing the 7×3 layout toggle.
- Updated default GUI textures and default `style.json` / layout offsets.

### 中文

- **随机市场波动模式**：动态价格新增「随机市场」模式，支持 7 种刷新周期（游戏每小时/每日及现实 10 分~24 小时）、带温和均值回归的随机涨跌、持久化 24 期历史行情、在线实时推送及 KubeJS `.randomMarket(...)`。
- **股票风格价格走势图**：随机市场交易弹窗左侧默认展开独立走势图面板（`price_chart_panel.png`），支持悬停十字准星查看历史倍率与单价，并支持在材质包 `assets/qshop/style.json` 中自定义涨跌线条配色（默认红涨绿跌）。
- **NBTEdit 风格树形 NBT 编辑器**：重做物品 NBT 编辑界面，支持全部 12 种 NBT 数据类型选择与转换、节点逐级展开/收起、12 色类型快捷栏、列表元素排序、快捷键（`Ctrl+C/X/V/D`、方向键、双击编辑）以及一键切换原始 SNBT 文本视图。
- **交易弹窗 F8 布局调试**：普通交易弹窗与带走势图交易弹窗均纳入 F8 布局调试，支持原地实时微调各区块偏移。
- **界面与默认材质更新**：搜索/编辑/添加按钮整体右移补齐原布局切换按钮空位，并更新默认材质包与默认布局偏移。

## 2.0.0 - 2026-12-08

### Added

- **Multi-item & multi-currency trades**: Shop entries now support up to 6 items and multiple currencies on both the cost and reward sides, including pure currency exchange trades, multi-item bundles, and scrollable entry editing with command-purchase support.
- **Dynamic pricing**: Added configurable step and smooth supply/demand price curves with global or per-player volume tracking (counted by trade count), trend arrows, live curve explanations in the editor, and a manual volume reset button.
- **Currency decimal toggle & symbols**: Added currency symbols and `server.currency.enableDecimalCurrency` (disabled by default; when disabled, fractional dynamic prices round up to integers).
- **Smooth scrolling & F8 layout debug**: Added smooth pixel-based scrolling for the shop trade grid and item picker, and added sub-shop and trade-grid scrollbars to the F8 layout debugger.

### Changed

- Standardized on the 8×4 shop layout (removed the legacy 7×3 layout toggle) and updated the default GUI layout and textures (buttons, sliders, badges, complex trade panel, and trend arrows).
- Improved 2×1 wide cell 3-item horizontal alignment, multi-currency price tooltips with line breaks, removed item slot frames in the trade popup, aligned the sub-shop scrollbar track height, and shifted the edit-mode delete button 1px left.
- Updated addon and KubeJS APIs for multi-currency and dynamic pricing; QShop Sell Box and QShop Requester should be upgraded to 2.0.0 alongside QShop 2.0.0.

### 中文

- **多物品与多货币交易**：商店条目支持在支付侧与获得侧分别配置多种物品（最多 6 项）与多种货币，支持纯货币互换、多物品礼包以及可上下滚动的条目编辑界面（含命令购买）。
- **动态价格系统**：支持阶梯 / 平滑价格波动曲线，按交易次数统计全服或单玩家累计交易量，新增涨跌趋势角标、编辑界面参数说明与手动「重置交易量」按钮。
- **货币小数开关与符号**：支持货币符号显示，并在配置中新增 `server.currency.enableDecimalCurrency`（默认关闭，关闭时动态价格产生的小数向上取整）。
- **平滑滚动与 F8 调试**：为商品网格与物品选择器添加平滑像素滚动，并将子商店滚动条与商品网格滚动条纳入 F8 布局调试。
- **默认 8×4 布局与新材质**：统一采用 8×4 布局（移除 7×3 切换），更新默认界面布局与材质包；优化 2×1 宽格三物品水平摆放、多货币价格提示换行、交易弹窗去物品槽底框、子商店滑槽等高及编辑模式删除按钮左移 1px。

## 1.9.0 - 2026-12-04

### Added

- Added an optional currency price display hook (`QShopAddonApi#registerPriceDisplay` /
  `CurrencyPriceDisplay`), so a currency with denominations can be drawn as denomination text
  (for example `2 金币 2 银币`) instead of one flat smallest-unit number. Hooks are tried in
  registration order, and a `null` answer keeps the previous formatting, so other currencies and
  addons without a hook are unaffected. `CurrencyService.API_VERSION` is now `1.2.0`.
- The hook returns a `Component` rather than a `String`, so denominations keep their own colours
  (a plain string could only express the 16 legacy `§` colours). It also receives the compact
  pixel budget, so a hook can adapt to whichever grid (7x3 or 8x4) is on screen, and it may
  override `compactScale` to draw its currency at a smaller scale when its text is wider than
  QShop's own `number + 货币名`.
- The balance bar (bottom-left) now goes through the same hook: compact text on the button,
  full text in its tooltip.

### Changed

- Shop prices now go through `CurrencyDisplays.format(currencyId, amount, compact, budgetPx, fallbackName)`
  in one place: cell text, price tooltip, buy/sell tooltip lines, trade panel price row, purchase
  total and the balance bar. The amount itself is still kept in the smallest unit, so a display
  hook can never round a price or change a trade result.
- A hook may now also choose the drawing scale for its own currency through
  `compactScale(currencyId)`; returning `0` keeps the historical behaviour, so a shop without the
  hook still draws prices at 0.6 with the original `cellW - 2` clipping and looks exactly as
  before. When a hook does ask for a smaller scale, QShop clips at the unscaled font width
  (`(cellW - 2) / scale`) instead — the old fixed `cellW - 2` clip sliced the trailing unit off
  wider texts (`18 银 60 铜` was rendered as `18 银 60`).
- The fallback currency name comes from the currency list the server syncs to the client (the
  same `Currency.displayNameText()` the shop already used), so a hook never changes which name
  is shown when it declines a currency.
- `CurrencyRegistry` gained `compact(double)` — the K/M/B abbreviation that used to be private to
  `ShopScreen` — so the default formatting and any display hook share one implementation.

### Fixed

- `qshop.gui.total_price` is now a single `%s` placeholder (`合计: %s` / `Total: %s` /
  `Gesamt: %s`), because the formatted price already carries the unit name.

## 1.8.9 - 2026-12-02

### Fixed

- Currency display names are plain text again for addon compatibility. QShop SellBox and other addons that read `Currency.displayName` directly no longer show raw `lang:` keys; language keys are stored separately and still follow the client language inside QShop.

## 1.8.8 - 2026-12-01

### Fixed

- Restored `Shop#displayNameOrId()` for addon compatibility. Addons such as QShop Requester no longer fail with `NoSuchMethodError`; the method returns plain display text and never exposes internal `lang:` keys.

## 1.8.7 - 2026-11-28

### Added

- Added a `Max` button to the right of the trade quantity step button. Clicking it fills the greatest tradable amount.

### Changed

- The `1x` step button is now always visible in the trade popup, and the quantity slider shrinks to make room for the step and `Max` buttons.

## 1.8.6 - 2026-11-23

### Added

- Added German (`de_de`) localization.
- Shop, sub-shop, currency and trade-entry names can now use language keys (`lang:<key>`); the default starter shop and currencies follow the client language.
- Old default Chinese shop and currency names are migrated automatically, so existing worlds display the selected language without editing JSON files.

### Fixed

- Localized the remaining hardcoded command feedback and item parsing error messages.
- Corrected the argument order in the English currency grant/take/set feedback.

## 1.8.5 - 2026-11-02

### Fixed

- Fixed shop trades, barters and sells reporting zero available items when a configured item has no NBT tag but the same item in a player or container inventory carries an empty tag. Re-saving such an entry in game used to work around the problem.


## 1.8.4 - 2026-10-04

### Added

- Added `/qshop backup` to save the current world's QShop configuration to the global `config/qshop` template. The existing global configuration is backed up before matching files are replaced.

## 1.8.3 - 2026-09-28

### Changed

- Purchase limit resets now follow the Minecraft overworld clock. Configure `server.limitReset.worldTime` in `config/qshop-common.toml`; weekly and monthly limits now cover 7 and 30 in-game days.

## Unreleased

## 1.8.2 - 2026-09-25

### Added

- Added an option to hide sub-shop tabs when no trades are visible to the player. The option is enabled by default, can be changed per sub-shop, and hidden tabs remain available in edit mode.
- Added the `hideWhenEmpty` option to the KubeJS API for creating and updating sub-shops.
- Updated the sub-shop editor layout to make room for the new setting.

## 1.8.1 - 2026-09-18

### Added

- The shop now remembers the last selected sub-shop tab for each shop during the current game session. Reopening the same shop returns to that tab when it is still available.

## 1.8.0 - 2026-09-15

### Added

- The trade quantity field now shows 1 when the trade window opens, instead of appearing empty.
- The mouse wheel now adjusts the trade quantity, both over the quantity field and anywhere along the slider. Each notch moves by the selected multiplier (x1, x10, x100 or x1000).

### Changed

- When a trade cannot be made at all — not enough currency, items, or purchase limit left — the quantity field, the slider and the confirm button are now disabled, so a trade that is certain to fail can no longer be submitted.

### Fixed

- Fixed button labels sitting slightly above centre. The offset was most visible on short buttons in Chinese, where the label nearly touched the top edge.

## 1.7.1 - 2026-09-13

### Fixed

- Fixed the left-side sub-shop list resetting to the top after each trade.

## 1.7.0 - 2026-09-12

### Added

- Added vanilla-style GUI button interaction sounds.
- Added a custom sound effect after a successful trade.

## 1.6.2 - 2026-09-11

### Changed

- Merged server and client settings into `config/qshop-common.toml` under the `server` and `client` sections.
- Moved the global QShop template to `config/qshop/`; new or unconfigured worlds import it into `serverconfig/qshop/` automatically.
- Added `/qshop overwrite` to replace matching world configuration files with the global template.
- `/qshop reload` now reloads both currency and shop JSON files.

## 1.6.1 - 2026-09-11

### Fixed

- Fixed the trade quantity slider responding to drag gestures that started outside the slider handle.

## 1.6.0 - 2026-09-09

### Added

- Added x1, x10, x100 and x1000 quantity-step controls to the trade screen for large purchases.
- Added AStages compatibility for server and player stage requirements.

### Fixed

- Fixed trade-screen slider layout and tooltip positioning after GUI scaling changes.

## 1.5.0 - 2026-09-09

### Added

- Added resource-pack style and layout overrides through `assets/qshop/style.json`, including the tab fade-mask color.
- Added the server option `inventory.allowOverflowPurchases` for purchases that exceed inventory capacity.

### Changed

- Changed the default QShop GUI scale preference to `1.0` for newly created configurations.
- Moved the lower tab fade mask down by 1 pixel and reduced the balance tooltip activation area.

### Fixed

- Fixed QShop tooltips inheriting the local GUI scale and being positioned outside the screen.
- Removed the separator line below the shop name.

## 1.4.0 - 2026-09-04

### Added

- Added the full trade-entry editor flow for creating new entries in edit mode.
- Added the configured inventory-key shortcut for closing the main QShop screen when no text field is focused.
- Added `Shift` + mouse-wheel zoom for QShop screens and saved the local zoom level independently from Minecraft's global GUI scale.
- Adjusted the QShop zoom range dynamically to fit the current window and Minecraft GUI Scale, and doubled the zoom change per mouse-wheel step.

## 1.3.0 - 2026-09-01

### Forge 1.20.1

#### Added

- Added optional visibility for unmet sub-shop tabs and trade entries, including task navigation for visible locked content.
- Added stage descriptions for sub-shops and trade entries.
- Added F8 component-coordinate debugging for the sub-shop editor.

#### Changed

- Added dedicated dark materials for unmet tabs and entries.
- Updated default GUI layout offsets and reduced trade-entry editor row spacing by 2px.
- Updated the tab editor panel material.

## 1.2.4 - 2026-08-31

### Forge 1.20.1

#### Added

- Added optional visibility for trade entries whose quest or stage requirements are not met.
- Visible locked FTB Quests entries now open the first matching quest screen when clicked and close QShop first.
- Added stage description editing for trade entries, with descriptions mapped to `requiredStages` by position.

#### Changed

- FTB Quests requirement tooltips resolve quest IDs to quest names when client quest data is available.
- Added a tooltip hint for opening the FTB quest screen from a visible locked entry.
- Expanded the trade editor panel to accommodate stage descriptions.

## 1.2.3 - 2026-08-28

### NeoForge 1.21.1

- Adjusted the shop search text alignment and reduced the search box width by 30 pixels.
- Updated the built-in standard and wide layout offsets to match the current layout configuration.

### Forge 1.20.1

- Added F8 layout debugging to the trade settings and item browser screens.
- Added independent persisted offsets for `screens.trade_settings` and `screens.item_picker` in `config/qshop_layout.json`.
- Added no-blur background rendering for the custom trade settings and item browser screens.

## 1.2.2 - 2026-08-26

### Fixed

- Search now checks a transaction entry's custom name before falling back to the displayed item's name or ID.

## 1.2.1 - 2026-08-25

### Added

- Added a 7x3 / 8x4 shop layout toggle with a separate wide panel texture.
- Added optional F8 layout debugging with persisted offsets in `config/qshop_layout.json`.
- Added independent `layout.png` and `layout_hover.png` icon materials for the layout toggle.

### Changed

- Merged client GUI settings into `config/qshop-common.toml` under the `client` section; `qshop-client.toml` is no longer registered.
- Increased the 8x4 row pitch by 1 pixel while keeping the final row inside the panel viewport.
- Limited entries at their global or personal cap are hidden outside edit mode.
- Layout debug offsets are now stored independently for the 7x3 and 8x4 layouts; existing version 1 files are migrated to the 7x3 layout.
- The selected 7x3/8x4 layout is persisted as `client.lastLayout` in `qshop-common.toml` and restored after restarting the game.
- Added an optional item search box with normal name/ID, `#tag`, and `@namespace` filters; its active button state is persisted as `client.searchActive`.
- Converted the add-entry and edit-mode controls to independent 16x16 icon buttons; layout debugging now moves each top control independently and applies changes immediately.

### Fixed

- Fixed bulk purchases of `COMMAND` entries executing the configured command only once; commands now execute once for each purchased unit.

## 1.1.2 - 2026-08-24

### Fixed

- Fixed purchased and bartered items exceeding their native stack size, such as ender pearls being placed in stacks of 64.

## 1.1.1 - 2026-08-23

### Fixed

- Fixed the QShop item picker not showing TACZ guns, attachments and ammo added by server datapacks.
- The picker now reads TACZ's server-synchronized index cache and builds the corresponding item stacks without making TACZ a required dependency.
- Fixed wallet balances being lost after player death when `loseCurrencyOnDeath = false` by restoring the original player's capability before cloning.
- Fixed purchased and bartered items exceeding their native stack size, such as ender pearls being placed in stacks of 64.

## 1.1.0 - 2026-08-21

### Added

- Added the official Java addon API under `com.qshop.api`.
- Added centralized currency mutations with client synchronization and Forge `CurrencyChangedEvent` dispatch.
- Added `IItemHandler`-based addon BUY/SELL transactions for server-side container mods.
- Added source and block-position metadata to Java and KubeJS currency-change events.

### Changed

- Existing trades, commands, FTB money integration, KubeJS currency methods, and configured death retention now use the centralized currency service.
- KubeJS `QShop.giveCurrency/takeCurrency/setCurrency` now fire `currencyChanged` when the effective balance changes.
- Purchase limits are counted in trade units/purchase counts instead of item quantities. One completed trade unit consumes one limit even when it contains multiple items.
- `QShop.clearEntryLimits`, `QShop.clearTabLimits` and `QShop.clearShopLimits` now clear personal counters for both online and offline players.
- New-world `defaultconfigs/qshop/` import skips the example `starter.json` when another default shop JSON is present; `starter.json` is imported normally when it is the only shop.

### Fixed

- Fixed offline players retaining personal purchase-limit records after a KubeJS limit-clear operation.
- Fixed custom default shop packs receiving the example starter shop unexpectedly.

## 1.0.7 - 2026-08-20

### Added

- Added automatic first-load import from `defaultconfigs/qshop/` into a new world's `serverconfig/qshop/` directory.
- Existing world shop and currency files are never overwritten by the default import.

## 1.0.6 - 2026-08-20

### Changed

- `QShop.clearEntryLimits` and `QShop.clearTabLimits` now accept zero-based indexes or UUIDs; names are still not accepted.
- Documented that the `refreshTab` tab reference accepts a zero-based index or tab UUID, not a tab name.

### Added

- Added `config/qshop-common.toml` currency-on-death settings with a global toggle, default retention ratio, and per-currency overrides.
- Added wallet synchronization after respawn so the client does not keep showing the pre-death balance.

## 1.0.5 - 2026-08-19

### 新增

- 新增 KubeJS `QShopEvents.currencyChanged` 玩家货币变动事件，提供 `getPlayer()`、`getCurrency()`、`getOldValue()`、`getNewValue()`。
- 交易、FTB 货币奖励/任务扣款和 `/qshop currency` 指令默认触发事件；指令支持追加 `true/false` 控制是否触发。

### 说明

- `QShop.giveCurrency/takeCurrency/setCurrency` 仍不会触发货币变动事件。

## 1.0.4 - 2026-08-18

### 变更

- 商店同步改为服务端主动推送：服务端保存商店后立即向在线客户端发送更新，不再由客户端每 2 秒轮询。
- `/qshop reload` 和 `QShop.reload()` 完成后会主动同步重新加载的商店数据。

### 修复

- 修复交易子窗口打开时无法应用商店刷新数据的问题。
- 收到商店刷新时会强制关闭交易子窗口并重建主界面，避免使用已经过期的交易项目购买。

### 文档

- 更新同步机制说明和 1.0.4 构建产物版本号。
- 新增 GitHub Actions CurseForge 自动发布工作流：发布 GitHub Release 后自动构建并上传 Forge 1.20.1 JAR。

## 1.0.3 - 2026-08-18

### 新增

- 新增 Builder-first KubeJS API：`QShop.entry(...)` 和 `QShop.tab(...)`。
- 新增统一对象查询：`QShop.getShop(...)`、`QShop.getTab(...)`、`QShop.getEntry(...)`。
- `ShopEntry` 提供 `count` / `getCount()`，可直接读取单个交易单位的物品数量。
- 交易事件提供 `getShop()`、`getTab()`、`getEntry()`，可以读取完整的商店层级对象。
- 新增中文 KubeJS Wiki：`KUBEJS_WIKI_CN.md`。

### 变更

- `EntryBuilder.add()` 使用相同 UUID 时会原位替换已有交易项目。
- `TabBuilder.add()` 使用相同 UUID 时会更新子商店信息并保留已有交易项目。
- 商店、子商店、交易项目引用统一支持 ID、UUID 和零基索引（按对象层级区分）。
- 交易事件的商店、子商店、交易项目字段统一从对象读取；交易结果只保留事件专属数据。

### 不兼容调整

- 旧的全局 JSON CRUD 方法（`addEntry`、`updateEntry`、`addTab`、`updateTab`）不再公开。
- KubeJS 全局 API 不再需要或暴露 `JsonIO` 写入流程。
- 事件中的扁平层级字段（如 `entryName`、`entryType`、`price`、`currency`、`shopId`）已移除。
- 请改用 `event.getShop()`、`event.getTab()`、`event.getEntry()`，例如：

```js
const entry = event.getEntry()
console.log(entry.type.name(), entry.count, entry.price, entry.currencyId)
```

### 修复

- 修复 Builder 更新时重复创建交易项目或子商店的问题。
- 修复交易事件无法直接访问完整商店层级数据的问题。
- 更新 KubeJS API 文档，统一参数引用和 UUID 使用规则。

### 文档修正

- 明确阶段条件的标准依赖是 GameStages（模组 ID：`gamestages`），并说明 KubeJS PlayerStages 的兼容路径。
- README 已改为展示 1.0.3 Builder-first API，并将旧 JSON 示例标记为历史参考。
