package com.qshop.shop;

import com.qshop.api.RequesterVisibility;
import com.qshop.jei.JeiPolicy;
import com.qshop.api.CurrencyMath;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个交易条目。
 *
 * <p>兼容两种表示：
 * <ul>
 *   <li>传统单物品/单货币模式：{@link #item} / {@link #give} / {@link #receive} + {@link #currencyId} / {@link #price}；</li>
 *   <li>通用双边多物品/多货币模式：{@link #payItems} / {@link #payCurrencies}（玩家付出）
 *       → {@link #rewardItems} / {@link #rewardCurrencies} / {@link #commands}（玩家获得）。</li>
 * </ul>
 * 统一读取请使用 {@link #effectivePayItems()}、{@link #effectivePayCurrencies()}、
 * {@link #effectiveRewardItems()}、{@link #effectiveRewardCurrencies()}。</p>
 */
public class ShopEntry {
    /** Configured JEI mode; visibility still depends on the server and ancestor policy. */
    public JeiPolicy.Mode jeiMode = JeiPolicy.Mode.INHERIT;

    /** Independent Requester visibility; HIDDEN is final for descendants. */
    public RequesterVisibility.Mode requesterVisibility = RequesterVisibility.Mode.INHERIT;

    /** 稳定唯一标识(JSON 缺失时自动生成;复制条目时生成新 uuid)。限购计数仍按位置键记录。 */
    public String uuid = "";

    public ShopEntryType type = ShopEntryType.BUY;

    /** 自定义显示名,留空则使用物品名 */
    public String displayName = "";

    /** 自定义描述(悬浮提示中显示),留空则显示物品原本 tooltip */
    public String description = "";

    /** 展示物品(仅作显示用,与实际交易物品无关;留空则显示实际物品) */
    public ItemStack displayItem = ItemStack.EMPTY;

    /** BUY/SELL 的物品(含数量) */
    public ItemStack item = ItemStack.EMPTY;

    /** BARTER:玩家付出的物品 */
    public final List<ItemStack> give = new ArrayList<>();

    /** BARTER:玩家获得的物品 */
    public final List<ItemStack> receive = new ArrayList<>();

    /** 价格货币 id;BARTER 中留空表示无额外货币费用 */
    public String currencyId = "";

    /** 每个交易单位的价格 */
    public double price = 0;

    // ---- 通用双边多物品/多货币字段(仅复杂条目填充;简单条目保持为空并兼容旧字段) ----

    /** 玩家付出的物品列表(多物品/混合交易时使用) */
    public final List<ItemStack> payItems = new ArrayList<>();

    /** 玩家付出的货币列表(多货币/混合交易时使用) */
    public final List<CurrencyAmount> payCurrencies = new ArrayList<>();

    /** 玩家获得的物品列表(多物品/混合交易时使用) */
    public final List<ItemStack> rewardItems = new ArrayList<>();

    /** 玩家获得的货币列表(多货币/混合交易时使用) */
    public final List<CurrencyAmount> rewardCurrencies = new ArrayList<>();

    /** 商店主界面格子宽度模式(默认 AUTO: 复杂条目自动占 2×1 宽格) */
    public EntryLayoutMode layoutMode = EntryLayoutMode.AUTO;

    /** 全服限制(按交易单位/购买次数),-1 不限 */
    public int globalLimit = -1;

    /** 玩家个人限制(按交易单位/购买次数),-1 不限 */
    public int playerLimit = -1;

    /** 限制重置周期 */
    public LimitReset reset = LimitReset.NEVER;

    /** 动态定价配置(按累计交易量动态浮动价格) */
    public DynamicPricing dynamicPricing = new DynamicPricing();

    /** 购买指令列表 */
    public final List<ShopCommand> commands = new ArrayList<>();

    /** Mandatory quest IDs; an absent provider is unsatisfied. */
    public final List<String> requiredQuests = new ArrayList<>();

    /** Mandatory stages; an absent provider is unsatisfied. */
    public final List<String> requiredStages = new ArrayList<>();

    /** 阶段显示描述,按 requiredStages 的顺序对应;为空时 Tooltip 回退显示阶段名。 */
    public final List<String> requiredStageDescriptions = new ArrayList<>();

    /** 条件未满足时是否仍在非编辑模式显示该条目(点击后跳转对应 FTB 任务)。 */
    public boolean showWhenRequirementsNotMet = false;
    public boolean closeBeforeCommands = false;

    public boolean hasStructuredSides() {
        return !payItems.isEmpty() || !payCurrencies.isEmpty()
                || !rewardItems.isEmpty() || !rewardCurrencies.isEmpty();
    }

    /** 统一读取玩家付出的全部有效物品 */
    public List<ItemStack> effectivePayItems() {
        if (hasStructuredSides()) {
            return cleanStacks(payItems);
        }
        List<ItemStack> out = new ArrayList<>();
        switch (type) {
            case SELL -> {
                if (item != null && !item.isEmpty()) out.add(item);
            }
            case BARTER -> out.addAll(cleanStacks(give));
            case COMMAND -> {
                if (item != null && !item.isEmpty()) out.add(item);
            }
            case BUY -> {
            }
        }
        return out;
    }

    /** 统一读取玩家付出的全部有效货币 */
    public List<CurrencyAmount> effectivePayCurrencies() {
        if (hasStructuredSides()) {
            return cleanCurrencies(payCurrencies);
        }
        List<CurrencyAmount> out = new ArrayList<>();
        boolean paysCurrency = switch (type) {
            case BUY, BARTER -> true;
            case COMMAND -> item == null || item.isEmpty();
            case SELL -> false;
        };
        if (paysCurrency && price > CurrencyMath.EPSILON && currencyId != null && !currencyId.isBlank()) {
            out.add(new CurrencyAmount(currencyId, price));
        }
        return out;
    }

    /** 统一读取玩家获得的全部有效物品 */
    public List<ItemStack> effectiveRewardItems() {
        if (hasStructuredSides()) {
            return cleanStacks(rewardItems);
        }
        List<ItemStack> out = new ArrayList<>();
        switch (type) {
            case BUY -> {
                if (item != null && !item.isEmpty()) out.add(item);
            }
            case BARTER -> out.addAll(cleanStacks(receive));
            case SELL, COMMAND -> {
            }
        }
        return out;
    }

    /** 统一读取玩家获得的全部有效货币 */
    public List<CurrencyAmount> effectiveRewardCurrencies() {
        if (hasStructuredSides()) {
            return cleanCurrencies(rewardCurrencies);
        }
        List<CurrencyAmount> out = new ArrayList<>();
        if (type == ShopEntryType.SELL && price > CurrencyMath.EPSILON
                && currencyId != null && !currencyId.isBlank()) {
            out.add(new CurrencyAmount(currencyId, price));
        }
        return out;
    }

    /** 是否属于多物品/多货币/混合/货币互换等复杂内容 */
    public boolean isMultiOrMixed() {
        List<ItemStack> pi = effectivePayItems();
        List<CurrencyAmount> pc = effectivePayCurrencies();
        List<ItemStack> ri = effectiveRewardItems();
        List<CurrencyAmount> rc = effectiveRewardCurrencies();
        return pi.size() > 1 || ri.size() > 1
                || pc.size() > 1 || rc.size() > 1
                || (!pi.isEmpty() && !pc.isEmpty())
                || (!ri.isEmpty() && !rc.isEmpty())
                || (!pc.isEmpty() && !rc.isEmpty());
    }

    /** 在商店主界面中是否占 2×1 横向双宽格 */
    public boolean isWideCell() {
        if (layoutMode == EntryLayoutMode.DOUBLE) {
            return true;
        }
        if (layoutMode == EntryLayoutMode.SINGLE) {
            return false;
        }
        return isMultiOrMixed();
    }

    /** 是否需要以新版 pay/reward 结构写入 JSON */
    public boolean usesStructuredJson() {
        if (isMultiOrMixed()) {
            return true;
        }
        if (!commands.isEmpty() && (!effectiveRewardItems().isEmpty() || !effectiveRewardCurrencies().isEmpty())) {
            return true;
        }
        return hasStructuredSides();
    }

    /** 是否完全为空(无任何付出、无任何获得且无指令) */
    public boolean isEmptyTrade() {
        return effectivePayItems().isEmpty()
                && effectivePayCurrencies().isEmpty()
                && effectiveRewardItems().isEmpty()
                && effectiveRewardCurrencies().isEmpty()
                && commands.isEmpty();
    }

    /** 根据双边物品/货币/指令推导展示用交易类型(供服务端、编辑页、主界面角标统一使用)。 */
    public static ShopEntryType deriveType(boolean hasPayItems, boolean hasPayCur,
                                           boolean hasRewItems, boolean hasRewCur,
                                           boolean hasCmd) {
        if (hasCmd && !hasRewItems && !hasRewCur) {
            return ShopEntryType.COMMAND;
        }
        if (!hasPayItems && hasRewItems && !hasRewCur) {
            return ShopEntryType.BUY;
        }
        if (!hasPayItems && !hasPayCur && !hasRewItems && hasRewCur) {
            return ShopEntryType.BUY;
        }
        if (hasPayItems && !hasPayCur && !hasRewItems && hasRewCur) {
            return ShopEntryType.SELL;
        }
        return ShopEntryType.BARTER;
    }

    /**
     * 从结构化双边列表(pay/reward)同步回旧字段与推导 {@link #type}，
     * 并在条目退化为传统简单形状时自动清空结构化列表以保持与旧版 KubeJS/JSON 兼容。
     */
    public void applyStructured(List<ItemStack> newPayItems, List<CurrencyAmount> newPayCurrencies,
                                List<ItemStack> newRewardItems, List<CurrencyAmount> newRewardCurrencies,
                                boolean collapseIfSimple) {
        applyStructured(newPayItems, newPayCurrencies, newRewardItems, newRewardCurrencies, collapseIfSimple, false);
    }

    /** 同 {@link #applyStructured(List, List, List, List, boolean)}，额外允许保留空指令的 COMMAND 占位条目。 */
    public void applyStructured(List<ItemStack> newPayItems, List<CurrencyAmount> newPayCurrencies,
                                List<ItemStack> newRewardItems, List<CurrencyAmount> newRewardCurrencies,
                                boolean collapseIfSimple, boolean preferCommand) {
        List<ItemStack> pi = cleanCopies(newPayItems);
        List<CurrencyAmount> pc = cleanCurrencies(newPayCurrencies);
        List<ItemStack> ri = cleanCopies(newRewardItems);
        List<CurrencyAmount> rc = cleanCurrencies(newRewardCurrencies);

        // 推导展示用 type
        boolean hasCmd = !commands.isEmpty() || preferCommand;
        this.type = deriveType(!pi.isEmpty(), !pc.isEmpty(), !ri.isEmpty(), !rc.isEmpty(), hasCmd);

        // 回填旧字段(主物品/主货币/give/receive)保证旧 API/KubeJS 不出错
        this.give.clear();
        this.receive.clear();
        this.item = ItemStack.EMPTY;
        this.currencyId = "";
        this.price = 0D;

        switch (this.type) {
            case BUY -> {
                if (!ri.isEmpty()) this.item = ri.get(0).copy();
                if (!pc.isEmpty()) {
                    this.currencyId = pc.get(0).currencyId();
                    this.price = pc.get(0).amount();
                }
            }
            case SELL -> {
                if (!pi.isEmpty()) this.item = pi.get(0).copy();
                if (!rc.isEmpty()) {
                    this.currencyId = rc.get(0).currencyId();
                    this.price = rc.get(0).amount();
                }
            }
            case COMMAND -> {
                if (!pi.isEmpty()) this.item = pi.get(0).copy();
                if (!pc.isEmpty()) {
                    this.currencyId = pc.get(0).currencyId();
                    this.price = pc.get(0).amount();
                }
            }
            case BARTER -> {
                for (ItemStack s : pi) this.give.add(s.copy());
                for (ItemStack s : ri) this.receive.add(s.copy());
                if (!pc.isEmpty()) {
                    this.currencyId = pc.get(0).currencyId();
                    this.price = pc.get(0).amount();
                } else if (!rc.isEmpty()) {
                    this.currencyId = rc.get(0).currencyId();
                    this.price = rc.get(0).amount();
                }
            }
        }

        boolean simpleBuy = this.type == ShopEntryType.BUY
                && pi.isEmpty() && pc.size() <= 1 && ri.size() == 1 && rc.isEmpty() && commands.isEmpty();
        boolean simpleSell = this.type == ShopEntryType.SELL
                && pi.size() == 1 && pc.isEmpty() && ri.isEmpty() && rc.size() <= 1 && commands.isEmpty();
        boolean simpleBarter = this.type == ShopEntryType.BARTER
                && pi.size() == 1 && pc.isEmpty() && ri.size() == 1 && rc.isEmpty() && commands.isEmpty();
        boolean simpleCommand = this.type == ShopEntryType.COMMAND
                && ri.isEmpty() && rc.isEmpty()
                && ((pi.size() == 1 && pc.isEmpty()) || (pi.isEmpty() && pc.size() <= 1));

        this.payItems.clear();
        this.payCurrencies.clear();
        this.rewardItems.clear();
        this.rewardCurrencies.clear();
        if (!collapseIfSimple || !(simpleBuy || simpleSell || simpleBarter || simpleCommand)) {
            this.payItems.addAll(pi);
            this.payCurrencies.addAll(pc);
            this.rewardItems.addAll(ri);
            this.rewardCurrencies.addAll(rc);
        }
    }

    private static List<ItemStack> cleanStacks(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>();
        if (stacks == null) return out;
        for (ItemStack s : stacks) {
            if (s != null && !s.isEmpty() && s.getCount() > 0) {
                out.add(s);
            }
        }
        return out;
    }

    private static List<ItemStack> cleanCopies(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>();
        if (stacks == null) return out;
        for (ItemStack s : stacks) {
            if (s != null && !s.isEmpty() && s.getCount() > 0) {
                out.add(s.copy());
            }
        }
        return out;
    }

    private static List<CurrencyAmount> cleanCurrencies(List<CurrencyAmount> list) {
        List<CurrencyAmount> out = new ArrayList<>();
        if (list == null) return out;
        for (CurrencyAmount ca : list) {
            if (ca != null && ca.isValid()) {
                out.add(ca);
            }
        }
        return out;
    }

    /**
     * 每个交易单位涉及的物品数量，供 KubeJS 使用 entry.count 读取。
     */
    public int getCount() {
        List<ItemStack> ri = effectiveRewardItems();
        if (!ri.isEmpty()) {
            int total = 0;
            for (ItemStack stack : ri) total += stack.getCount();
            return total;
        }
        List<ItemStack> pi = effectivePayItems();
        if (!pi.isEmpty()) {
            int total = 0;
            for (ItemStack stack : pi) total += stack.getCount();
            return total;
        }
        return 1;
    }

    /** 展示用名称:自定义名或展示物品名或实际物品名 */
    public String displayNameOrItem() {
        if (displayName != null && !displayName.isEmpty()) {
            return displayName;
        }
        if (!displayItem.isEmpty()) {
            return displayItem.getHoverName().getString();
        }
        List<ItemStack> ri = effectiveRewardItems();
        if (!ri.isEmpty()) {
            return ri.get(0).getHoverName().getString();
        }
        List<ItemStack> pi = effectivePayItems();
        if (!pi.isEmpty()) {
            return pi.get(0).getHoverName().getString();
        }
        if (type == ShopEntryType.COMMAND) {
            return "Command";
        }
        return type.name();
    }

    /** 确保有 uuid(为空时生成) */
    public void ensureUuid() {
        if (uuid == null || uuid.isBlank()) {
            uuid = java.util.UUID.randomUUID().toString();
        }
    }

    /** 深拷贝(右键菜单"复制"用;生成新 uuid,避免与源条目混淆) */
    public ShopEntry copy() {
        ShopEntry c = new ShopEntry();
        c.jeiMode = jeiMode;
        c.requesterVisibility = requesterVisibility;
        c.uuid = java.util.UUID.randomUUID().toString();
        c.type = type;
        c.displayName = displayName;
        c.description = description;
        c.displayItem = displayItem.copy();
        c.item = item.copy();
        for (ItemStack s : give) {
            c.give.add(s.copy());
        }
        for (ItemStack s : receive) {
            c.receive.add(s.copy());
        }
        c.currencyId = currencyId;
        c.price = price;
        for (ItemStack s : payItems) {
            c.payItems.add(s.copy());
        }
        c.payCurrencies.addAll(payCurrencies);
        for (ItemStack s : rewardItems) {
            c.rewardItems.add(s.copy());
        }
        c.rewardCurrencies.addAll(rewardCurrencies);
        c.layoutMode = layoutMode == null ? EntryLayoutMode.AUTO : layoutMode;
        c.globalLimit = globalLimit;
        c.playerLimit = playerLimit;
        c.reset = reset;
        c.dynamicPricing = dynamicPricing == null ? new DynamicPricing() : dynamicPricing.copy();
        for (ShopCommand sc : commands) {
            c.commands.add(new ShopCommand(sc.command, sc.op, sc.silent));
        }
        c.requiredQuests.addAll(requiredQuests);
        c.requiredStages.addAll(requiredStages);
        c.requiredStageDescriptions.addAll(requiredStageDescriptions);
        c.showWhenRequirementsNotMet = showWhenRequirementsNotMet;
        c.closeBeforeCommands = closeBeforeCommands;
        return c;
    }
}
