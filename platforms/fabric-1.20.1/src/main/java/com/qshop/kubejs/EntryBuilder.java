package com.qshop.kubejs;

import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryLayoutMode;
import com.qshop.shop.LimitReset;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopCommand;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.shop.ShopManager;
import com.qshop.shop.ShopTab;

/**
 * KubeJS 交易条目 builder(链式,与现有 addEntry(JSON) 双轨并存)。
 *
 * <pre>
 * // 出售条目
 * QShop.entry('vip').sell('minecraft:diamond').price(100, 'coins')
 *     .playerLimit(10, 'DAILY').description('§a稀有材料').uuid('my-entry').add();
 *
 * // 指令条目(自动切换 COMMAND 类型)
 * QShop.entry('vip').cmd('give %player% minecraft:elytra 1', true, true).price(50, 'coins').add();
 *
 * // 以物换物
 * QShop.entry('vip', 0).barter({item: 'minecraft:stone', count: 2}, 'minecraft:cobblestone').add();
 * </pre>
 *
 * <p>物品参数支持:ItemStack / 物品 id 字符串 / 物品 JSON / JS 对象(经 KubeJS JsonIO 转换)。
 * tabRef 为 Number=子商店序号(0 起)、String=子商店 uuid、null=默认子商店。</p>
 */
public class EntryBuilder {

    private final String shopId;
    private final Object tabRef;
    private final ShopEntry entry = new ShopEntry();

    EntryBuilder(String shopId, Object tabRef) {
        this.shopId = shopId;
        this.tabRef = tabRef;
    }

    // ---------------- 类型便捷方法 ----------------

    /** 购买条目:玩家付货币,获得 item */
    public EntryBuilder buy(Object item) {
        entry.type = ShopEntryType.BUY;
        return item(item);
    }

    /** 出售条目:玩家交 item,获得货币 */
    public EntryBuilder sell(Object item) {
        entry.type = ShopEntryType.SELL;
        return item(item);
    }

    /** 指令条目:支付货币或物品后执行指令(配合 cmd()) */
    public EntryBuilder command() {
        entry.type = ShopEntryType.COMMAND;
        return this;
    }

    /** 以物换物:give = 玩家付出,receive = 玩家获得 */
    public EntryBuilder barter(Object give, Object receive) {
        entry.type = ShopEntryType.BARTER;
        entry.give.add(QShopBindings.parseItem(give));
        entry.receive.add(QShopBindings.parseItem(receive));
        return this;
    }

    /** 设置 BUY/SELL/COMMAND 的交易物品(可重复调用覆盖) */
    public EntryBuilder item(Object item) {
        entry.item = QShopBindings.parseItem(item);
        return this;
    }

    /** 以物换物:追加一件付出物品 */
    public EntryBuilder give(Object item) {
        entry.give.add(QShopBindings.parseItem(item));
        return this;
    }

    /** 以物换物:追加一件获得物品 */
    public EntryBuilder receive(Object item) {
        entry.receive.add(QShopBindings.parseItem(item));
        return this;
    }

    // ---------------- 通用双边多物品 / 多货币 ----------------

    /** 玩家付出侧:追加一件物品 */
    public EntryBuilder payItem(Object item) {
        var stack = QShopBindings.parseItem(item);
        if (!stack.isEmpty()) {
            entry.payItems.add(stack);
        }
        return this;
    }

    /** 玩家付出侧:追加一种货币 */
    public EntryBuilder payCurrency(double amount, String currencyId) {
        CurrencyAmount ca = new CurrencyAmount(currencyId, amount);
        if (ca.isValid()) {
            entry.payCurrencies.add(ca);
        }
        return this;
    }

    /** 玩家获得侧:追加一件物品 */
    public EntryBuilder rewardItem(Object item) {
        var stack = QShopBindings.parseItem(item);
        if (!stack.isEmpty()) {
            entry.rewardItems.add(stack);
        }
        return this;
    }

    /** 玩家获得侧:追加一种货币 */
    public EntryBuilder rewardCurrency(double amount, String currencyId) {
        CurrencyAmount ca = new CurrencyAmount(currencyId, amount);
        if (ca.isValid()) {
            entry.rewardCurrencies.add(ca);
        }
        return this;
    }

    /** 设置主界面格子宽度模式: AUTO / SINGLE / DOUBLE */
    public EntryBuilder layout(String mode) {
        entry.layoutMode = EntryLayoutMode.fromName(mode);
        return this;
    }

    // ---------------- 价格 / 货币 ----------------

    public EntryBuilder price(double price) {
        entry.price = Math.max(0, price);
        return this;
    }

    /** 单价 + 货币 */
    public EntryBuilder price(double price, String currency) {
        entry.price = Math.max(0, price);
        entry.currencyId = currency == null ? "" : currency;
        return this;
    }

    public EntryBuilder currency(String currencyId) {
        entry.currencyId = currencyId == null ? "" : currencyId;
        return this;
    }

    // ---------------- 限购 ----------------

    public EntryBuilder globalLimit(int limit) {
        entry.globalLimit = Math.max(-1, limit);
        return this;
    }

    public EntryBuilder playerLimit(int limit) {
        entry.playerLimit = Math.max(-1, limit);
        return this;
    }

    /** 个人限购 + 重置周期(NEVER/DAILY/WEEKLY/MONTHLY) */
    public EntryBuilder playerLimit(int limit, String reset) {
        entry.playerLimit = Math.max(-1, limit);
        return limitReset(reset);
    }

    public EntryBuilder limitReset(String reset) {
        entry.reset = (reset == null || reset.isBlank())
                ? LimitReset.NEVER : LimitReset.fromName(reset);
        return this;
    }

    // ---------------- 动态定价 ----------------

    /** 开启线性阶梯动态定价(默认 GLOBAL + AUTO + ITEMS + FOLLOW_LIMIT) */
    public EntryBuilder dynamicPricing(long stepVolume, double stepPercent,
                                       double minMultiplier, double maxMultiplier) {
        return dynamicPricing("STEP", "GLOBAL", "AUTO", "UNITS",
                stepVolume, stepPercent, minMultiplier, maxMultiplier, "FOLLOW_LIMIT");
    }

    /** 使用 JS 配置对象开启并配置动态定价(字段均可选:mode/scope/direction/countBy/stepVolume/stepPercent/minMultiplier/maxMultiplier/reset) */
    public EntryBuilder dynamicPricing(Object options) {
        com.google.gson.JsonObject obj = QShopBindings.asJsonObject(options);
        if (obj == null) {
            return this;
        }
        DynamicPricing dp = new DynamicPricing();
        dp.enabled = !obj.has("enabled") || obj.get("enabled").getAsBoolean();
        if (obj.has("mode")) dp.mode = DynamicPricing.CurveMode.fromName(obj.get("mode").getAsString());
        if (obj.has("scope")) dp.scope = DynamicPricing.Scope.fromName(obj.get("scope").getAsString());
        if (obj.has("direction")) dp.direction = DynamicPricing.Direction.fromName(obj.get("direction").getAsString());
        if (obj.has("countBy")) dp.countBy = DynamicPricing.CountBy.fromName(obj.get("countBy").getAsString());
        if (obj.has("stepVolume")) dp.stepVolume = obj.get("stepVolume").getAsLong();
        if (obj.has("stepPercent")) dp.stepPercent = obj.get("stepPercent").getAsDouble();
        if (obj.has("minMultiplier")) dp.minMultiplier = obj.get("minMultiplier").getAsDouble();
        if (obj.has("maxMultiplier")) dp.maxMultiplier = obj.get("maxMultiplier").getAsDouble();
        if (obj.has("reset")) dp.reset = DynamicPricing.ResetMode.fromName(obj.get("reset").getAsString());
        if (obj.has("randomInterval")) dp.randomInterval = DynamicPricing.RandomInterval.fromName(obj.get("randomInterval").getAsString());
        if (obj.has("randomVolumeImpactPercent")) dp.randomVolumeImpactPercent = obj.get("randomVolumeImpactPercent").getAsDouble();
        else if (obj.has("volumeImpactPercent")) dp.randomVolumeImpactPercent = obj.get("volumeImpactPercent").getAsDouble();
        com.qshop.shop.ShopJson.readPricingOptions(obj, dp);
        dp.sanitize();
        entry.dynamicPricing = dp;
        return this;
    }

    /** 完整配置动态定价参数 */
    public EntryBuilder dynamicPricing(String mode, String scope, String direction, String countBy,
                                       long stepVolume, double stepPercent,
                                       double minMultiplier, double maxMultiplier, String resetMode) {
        DynamicPricing dp = new DynamicPricing();
        dp.enabled = true;
        dp.mode = DynamicPricing.CurveMode.fromName(mode);
        dp.scope = DynamicPricing.Scope.fromName(scope);
        dp.direction = DynamicPricing.Direction.fromName(direction);
        dp.countBy = DynamicPricing.CountBy.fromName(countBy);
        dp.stepVolume = stepVolume;
        dp.stepPercent = stepPercent;
        dp.minMultiplier = minMultiplier;
        dp.maxMultiplier = maxMultiplier;
        dp.reset = DynamicPricing.ResetMode.fromName(resetMode);
        dp.sanitize();
        entry.dynamicPricing = dp;
        return this;
    }

    /** 快捷开启随机市场波动(例如 .randomMarket(15, 0.5, 2.0, "MINECRAFT_DAY")) */
    public EntryBuilder randomMarket(double maxSwingPercent, double minMultiplier, double maxMultiplier, String interval) {
        return randomMarket(maxSwingPercent, minMultiplier, maxMultiplier, interval, 0.0D, 100L);
    }

    /** 快捷开启带交易量影响的随机市场波动(每累计 impactStepVolume 次交易额外推动价格 ±volumeImpactPercent%) */
    public EntryBuilder randomMarket(double maxSwingPercent, double minMultiplier, double maxMultiplier,
                                     String interval, double volumeImpactPercent, long impactStepVolume) {
        DynamicPricing dp = new DynamicPricing();
        dp.enabled = true;
        dp.mode = DynamicPricing.CurveMode.RANDOM;
        dp.direction = DynamicPricing.Direction.AUTO;
        dp.stepPercent = maxSwingPercent;
        dp.stepVolume = Math.max(1L, impactStepVolume);
        dp.randomVolumeImpactPercent = Math.max(0D, volumeImpactPercent);
        dp.minMultiplier = minMultiplier;
        dp.maxMultiplier = maxMultiplier;
        dp.randomInterval = DynamicPricing.RandomInterval.fromName(interval);
        dp.sanitize();
        entry.dynamicPricing = dp;
        return this;
    }

    // ---------------- 显示 ----------------

    public EntryBuilder displayName(String name) {
        entry.displayName = name == null ? "" : name;
        return this;
    }

    public EntryBuilder description(String desc) {
        entry.description = desc == null ? "" : desc;
        return this;
    }

    public EntryBuilder displayItem(Object item) {
        entry.displayItem = QShopBindings.parseItem(item);
        return this;
    }

    // ---------------- uuid / 要求 ----------------

    /** 指定条目 uuid(空/省略则随机生成),便于后续 updateEntryByUuid 稳定引用 */
    public EntryBuilder uuid(String uuid) {
        if (uuid != null && !uuid.isBlank()) {
            entry.uuid = uuid.trim();
        }
        return this;
    }

    public EntryBuilder quest(String questId) {
        if (questId != null && !questId.isBlank()) {
            entry.requiredQuests.add(questId.trim());
        }
        return this;
    }

    public EntryBuilder stage(String stage) {
        if (stage != null && !stage.isBlank()) {
            entry.requiredStages.add(stage.trim());
        }
        return this;
    }

    /** 添加与最近阶段要求按索引对应的显示描述。 */
    public EntryBuilder stageDescription(String description) {
        entry.requiredStageDescriptions.add(description == null ? "" : description.trim());
        return this;
    }

    /** 条件未满足时仍显示条目;点击后由客户端跳转到对应 FTB 任务。 */
    public EntryBuilder showWhenRequirementsNotMet(boolean show) {
        entry.showWhenRequirementsNotMet = show;
        return this;
    }

    // ---------------- 指令(自动切换 COMMAND 类型) ----------------

    /** 添加购买指令(op=false 玩家权限,silent=true) */
    public EntryBuilder cmd(String command) {
        return cmd(command, false, true);
    }

    /** 添加购买指令(silent=true) */
    public EntryBuilder cmd(String command, boolean op) {
        return cmd(command, op, true);
    }

    /** 添加购买指令(可多次调用添加多条;已使用 payItem/payCurrency/rewardItem/rewardCurrency 通用双边写法时不覆写类型) */
    public EntryBuilder cmd(String command, boolean op, boolean silent) {
        if (command != null && !command.isBlank()) {
            if (!entry.hasStructuredSides()
                    && (entry.type == ShopEntryType.BUY || entry.type == ShopEntryType.SELL)) {
                entry.type = ShopEntryType.COMMAND;
            }
            entry.commands.add(new ShopCommand(command, op, silent));
        }
        return this;
    }

    // ---------------- 提交 ----------------

    /** 添加到商店并保存,返回是否成功 */
    public boolean add() {
        Shop shop = ShopManager.get(shopId);
        if (shop == null) {
            return false;
        }
        shop.ensureTabs();
        if (entry.hasStructuredSides()) {
            entry.applyStructured(entry.payItems, entry.payCurrencies,
                    entry.rewardItems, entry.rewardCurrencies, true);
        }
        if (entry.type != ShopEntryType.COMMAND && entry.isEmptyTrade()) {
            return false;
        }
        ShopTab target = QShopBindings.resolveTab(shop, tabRef);
        if (target == null) {
            return false;
        }
        entry.ensureUuid();
        for (int i = 0; i < target.entries.size(); i++) {
            if (entry.uuid.equals(target.entries.get(i).uuid)) {
                // This builder has no JEI setting; a scripted upsert must not reset stored privacy.
                entry.jeiMode = target.entries.get(i).jeiMode;
                entry.requesterVisibility = target.entries.get(i).requesterVisibility;
                target.entries.set(i, entry);
                ShopManager.save(shop);
                return true;
            }
        }
        if (ShopManager.hasEntryId(shop, entry.uuid)) return false;
        target.entries.add(entry);
        ShopManager.save(shop);
        return true;
    }
}
