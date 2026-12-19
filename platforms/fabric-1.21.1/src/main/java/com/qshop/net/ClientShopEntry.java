package com.qshop.net;

import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryLayoutMode;
import com.qshop.shop.ShopCommand;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 发送给客户端的交易条目副本(含限购用量与多物品/多货币结构)。
 */
public class ClientShopEntry {

    /** 条目在服务端 tab 中的真实序号；客户端过滤后仍用它发送操作。 */
    public int serverIndex = -1;
    /** 条目稳定 uuid(复制会生成新 uuid;KubeJS 按 uuid 匹配) */
    public String uuid = "";
    public boolean requirementsMet = true;
    public ShopEntryType type = ShopEntryType.BUY;
    public String displayName = "";
    public String description = "";
    public ItemStack displayItem = ItemStack.EMPTY;
    public ItemStack item = ItemStack.EMPTY;
    public final List<ItemStack> give = new ArrayList<>();
    public final List<ItemStack> receive = new ArrayList<>();
    public String currencyId = "";
    public double price = 0;
    /** 统一双边列表(始终由服务端填充好供客户端渲染与计算) */
    public final List<ItemStack> payItems = new ArrayList<>();
    public final List<CurrencyAmount> payCurrencies = new ArrayList<>();
    public final List<ItemStack> rewardItems = new ArrayList<>();
    public final List<CurrencyAmount> rewardCurrencies = new ArrayList<>();
    public EntryLayoutMode layoutMode = EntryLayoutMode.AUTO;
    public int globalLimit = -1;
    public int playerLimit = -1;
    public String resetName = "NEVER";
    public final List<ShopCommand> commands = new ArrayList<>();
    public final List<String> requiredQuests = new ArrayList<>();
    public final List<String> requiredStages = new ArrayList<>();
    public final List<String> requiredStageDescriptions = new ArrayList<>();
    public boolean showWhenRequirementsNotMet = false;
    public boolean closeBeforeCommands;
    public int usedGlobal = 0;
    public int usedPlayer = 0;
    /** 动态定价配置、当前周期累计交易量、随机行情倍率及历史走势点 */
    public DynamicPricing dynamicPricing = new DynamicPricing();
    public boolean dynamicQuoteReady = true;
    public DynamicPricing marketQuotePricing;
    public long marketQuoteToken = -1L;

    public DynamicPricing quotedPricing() {
        return marketQuotePricing == null ? dynamicPricing : marketQuotePricing;
    }
    public long dynamicVolume = 0L;
    public double dynamicMarketMultiplier = 1.0D;
    public final List<Double> dynamicPriceHistory = new ArrayList<>();

    public com.qshop.shop.EntryPricingRule pricingRule() {
        return com.qshop.shop.EntryPricingRule.resolve(quotedPricing(), payItems.size(), payCurrencies,
                rewardItems.size(), rewardCurrencies, !commands.isEmpty());
    }

    // Both directions of the protocol use precisely the same field order.
    static void writePricingExtension(FriendlyByteBuf buf, DynamicPricing dp) {
        buf.writeUtf(dp.quoteSide, 16);
        buf.writeUtf(dp.quoteCurrency, 256);
        buf.writeBoolean(dp.randomV2);
        buf.writeLong(dp.referenceUnits);
        buf.writeVarInt(dp.maxPeriods);
        buf.writeDouble(dp.maxImpactPercent);
        buf.writeVarInt(dp.idleGrace);
        buf.writeDouble(dp.idleGainPercent);
        buf.writeDouble(dp.idleCapPercent);
        buf.writeDouble(dp.periodCapPercent);
        buf.writeDouble(dp.totalCapPercent);
        buf.writeBoolean(dp.enabled);
        String market = dp.marketId == null ? "" : dp.marketId;
        buf.writeUtf(market.length() > 96 ? "!invalid" : market,96);
        buf.writeVarInt(dp.marketUnitsPerTrade);
    }

    static void readPricingExtension(FriendlyByteBuf buf, DynamicPricing dp) {
        dp.quoteSide = buf.readUtf(16);
        dp.quoteCurrency = buf.readUtf(256);
        dp.randomV2 = buf.readBoolean();
        dp.referenceUnits = buf.readLong();
        dp.maxPeriods = buf.readVarInt();
        dp.maxImpactPercent = buf.readDouble();
        dp.idleGrace = buf.readVarInt();
        dp.idleGainPercent = buf.readDouble();
        dp.idleCapPercent = buf.readDouble();
        dp.periodCapPercent = buf.readDouble();
        dp.totalCapPercent = buf.readDouble();
        dp.enabled = buf.readBoolean();
        dp.marketId = buf.readUtf(96);
        dp.marketUnitsPerTrade = buf.readVarInt();
    }

    public boolean isMultiOrMixed() {
        return payItems.size() > 1 || rewardItems.size() > 1
                || payCurrencies.size() > 1 || rewardCurrencies.size() > 1
                || (!payItems.isEmpty() && !payCurrencies.isEmpty())
                || (!rewardItems.isEmpty() && !rewardCurrencies.isEmpty())
                || (!payCurrencies.isEmpty() && !rewardCurrencies.isEmpty());
    }

    public boolean isWideCell() {
        if (layoutMode == EntryLayoutMode.DOUBLE) {
            return true;
        }
        if (layoutMode == EntryLayoutMode.SINGLE) {
            return false;
        }
        return isMultiOrMixed();
    }

    /** 根据当前双边交易内容实时推导展示用类型(确保宽格角标与交易窗标签始终与实际内容一致)。 */
    public ShopEntryType effectiveType() {
        boolean hasPayItems = !payItems.isEmpty();
        boolean hasPayCur = !payCurrencies.isEmpty();
        boolean hasRewItems = !rewardItems.isEmpty();
        boolean hasRewCur = !rewardCurrencies.isEmpty();
        boolean hasCmd = !commands.isEmpty();
        if (type == ShopEntryType.COMMAND && !hasRewItems && !hasRewCur) {
            return ShopEntryType.COMMAND;
        }
        return ShopEntry.deriveType(hasPayItems, hasPayCur, hasRewItems, hasRewCur, hasCmd);
    }

    public static ClientShopEntry from(ShopEntry e, int serverIndex, boolean requirementsMet,
                                       int usedGlobal, int usedPlayer) {
        return from(e, serverIndex, requirementsMet, usedGlobal, usedPlayer, 0L);
    }

    public static ClientShopEntry from(ShopEntry e, int serverIndex, boolean requirementsMet,
                                       int usedGlobal, int usedPlayer, long dynamicVolume) {
        return from(e, serverIndex, requirementsMet, usedGlobal, usedPlayer, dynamicVolume, 1.0D, null);
    }

    public static ClientShopEntry from(ShopEntry e, int serverIndex, boolean requirementsMet,
                                       int usedGlobal, int usedPlayer, long dynamicVolume,
                                       double dynamicMarketMultiplier, List<Double> priceHistory) {
        ClientShopEntry c = new ClientShopEntry();
        c.serverIndex = serverIndex;
        c.uuid = e.uuid == null ? "" : e.uuid;
        c.requirementsMet = requirementsMet;
        c.type = e.type;
        c.displayName = e.displayName;
        c.description = e.description;
        c.displayItem = e.displayItem.copy();
        c.item = e.item.copy();
        for (ItemStack s : e.give) {
            c.give.add(s.copy());
        }
        for (ItemStack s : e.receive) {
            c.receive.add(s.copy());
        }
        c.currencyId = e.currencyId;
        c.price = e.price;
        for (ItemStack s : e.effectivePayItems()) {
            c.payItems.add(s.copy());
        }
        c.payCurrencies.addAll(e.effectivePayCurrencies());
        for (ItemStack s : e.effectiveRewardItems()) {
            c.rewardItems.add(s.copy());
        }
        c.rewardCurrencies.addAll(e.effectiveRewardCurrencies());
        c.layoutMode = e.layoutMode == null ? EntryLayoutMode.AUTO : e.layoutMode;
        c.globalLimit = e.globalLimit;
        c.playerLimit = e.playerLimit;
        c.resetName = e.reset.name();
        for (ShopCommand sc : e.commands) {
            c.commands.add(new ShopCommand(sc.command, sc.op, sc.silent));
        }
        c.requiredQuests.addAll(e.requiredQuests);
        c.requiredStages.addAll(e.requiredStages);
        c.requiredStageDescriptions.addAll(e.requiredStageDescriptions);
        c.showWhenRequirementsNotMet = e.showWhenRequirementsNotMet;
        c.closeBeforeCommands = e.closeBeforeCommands;
        c.usedGlobal = usedGlobal;
        c.usedPlayer = usedPlayer;
        c.dynamicPricing = e.dynamicPricing == null ? new DynamicPricing() : e.dynamicPricing.copy();
        c.dynamicVolume = Math.max(0L, dynamicVolume);
        c.dynamicMarketMultiplier = Double.isFinite(dynamicMarketMultiplier) && dynamicMarketMultiplier > 0D
                ? dynamicMarketMultiplier : 1.0D;
        if (priceHistory != null) {
            c.dynamicPriceHistory.addAll(priceHistory);
        }
        return c;
    }

    public static void write(ClientShopEntry e, RegistryFriendlyByteBuf buf) {
        buf.writeInt(e.serverIndex);
        buf.writeUtf(e.uuid == null ? "" : e.uuid);
        buf.writeBoolean(e.requirementsMet);
        buf.writeByte(e.type.ordinal());
        buf.writeUtf(e.displayName == null ? "" : e.displayName);
        buf.writeUtf(e.description == null ? "" : e.description);
        PacketCodecs.writeItem(buf, e.displayItem);
        PacketCodecs.writeItem(buf, e.item);
        writeStacks(e.give, buf);
        writeStacks(e.receive, buf);
        buf.writeUtf(e.currencyId == null ? "" : e.currencyId);
        buf.writeDouble(e.price);
        writeStacks(e.payItems, buf);
        writeCurrencies(e.payCurrencies, buf);
        writeStacks(e.rewardItems, buf);
        writeCurrencies(e.rewardCurrencies, buf);
        buf.writeByte((e.layoutMode == null ? EntryLayoutMode.AUTO : e.layoutMode).ordinal());
        buf.writeInt(e.globalLimit);
        buf.writeInt(e.playerLimit);
        buf.writeUtf(e.resetName == null ? "NEVER" : e.resetName);
        buf.writeInt(e.commands.size());
        for (ShopCommand sc : e.commands) {
            buf.writeUtf(sc.command == null ? "" : sc.command);
            buf.writeBoolean(sc.op);
            buf.writeBoolean(sc.silent);
        }
        buf.writeInt(e.requiredQuests.size());
        for (String s : e.requiredQuests) {
            buf.writeUtf(s == null ? "" : s);
        }
        buf.writeInt(e.requiredStages.size());
        for (String s : e.requiredStages) {
            buf.writeUtf(s == null ? "" : s);
        }
        buf.writeInt(e.requiredStageDescriptions.size());
        for (String description : e.requiredStageDescriptions) {
            buf.writeUtf(description == null ? "" : description);
        }
        buf.writeByte((e.showWhenRequirementsNotMet ? 1 : 0) | (e.closeBeforeCommands ? 2 : 0));
        buf.writeInt(e.usedGlobal);
        buf.writeInt(e.usedPlayer);
        boolean dpEnabled = e.dynamicPricing != null && (e.dynamicPricing.enabled || e.dynamicPricing.hasMarketLink());
        buf.writeBoolean(dpEnabled);
        if (dpEnabled) {
            DynamicPricing dp = e.dynamicPricing;
            buf.writeByte(dp.mode.ordinal());
            buf.writeByte(dp.scope.ordinal());
            buf.writeByte(dp.direction.ordinal());
            buf.writeByte(dp.countBy.ordinal());
            buf.writeLong(dp.stepVolume);
            buf.writeDouble(dp.stepPercent);
            buf.writeDouble(dp.minMultiplier);
            buf.writeDouble(dp.maxMultiplier);
            buf.writeByte(dp.reset.ordinal());
            buf.writeByte(dp.randomInterval.ordinal());
            buf.writeDouble(dp.randomVolumeImpactPercent);
            writePricingExtension(buf, dp);
            buf.writeLong(Math.max(0L, e.dynamicVolume));
            buf.writeDouble(e.dynamicMarketMultiplier);
            buf.writeBoolean(e.dynamicQuoteReady);
            buf.writeBoolean(e.marketQuotePricing != null);
            if (e.marketQuotePricing != null) {
                var market = e.marketQuotePricing;
                buf.writeLong(e.marketQuoteToken);
                buf.writeLong(market.stepVolume);
                buf.writeDouble(market.randomVolumeImpactPercent);
                buf.writeDouble(market.minMultiplier);
                buf.writeDouble(market.maxMultiplier);
                buf.writeByte(market.randomInterval.ordinal());
            }
            int histN = Math.min(24, e.dynamicPriceHistory.size());
            buf.writeByte(histN);
            int start = e.dynamicPriceHistory.size() - histN;
            for (int i = start; i < e.dynamicPriceHistory.size(); i++) {
                buf.writeDouble(e.dynamicPriceHistory.get(i));
            }
        }
    }

    public static ClientShopEntry read(RegistryFriendlyByteBuf buf) {
        ClientShopEntry c = new ClientShopEntry();
        c.serverIndex = buf.readInt();
        c.uuid = buf.readUtf();
        c.requirementsMet = buf.readBoolean();
        c.type = ShopEntryType.values()[buf.readByte() & 0xFF];
        c.displayName = buf.readUtf();
        c.description = buf.readUtf();
        c.displayItem = PacketCodecs.readItem(buf);
        c.item = PacketCodecs.readItem(buf);
        readStacks(c.give, buf);
        readStacks(c.receive, buf);
        c.currencyId = buf.readUtf();
        c.price = buf.readDouble();
        readStacks(c.payItems, buf);
        readCurrencies(c.payCurrencies, buf);
        readStacks(c.rewardItems, buf);
        readCurrencies(c.rewardCurrencies, buf);
        int lm = buf.readByte() & 0xFF;
        EntryLayoutMode[] modes = EntryLayoutMode.values();
        c.layoutMode = lm < modes.length ? modes[lm] : EntryLayoutMode.AUTO;
        c.globalLimit = buf.readInt();
        c.playerLimit = buf.readInt();
        c.resetName = buf.readUtf();
        int n = buf.readInt();
        for (int i = 0; i < n; i++) {
            c.commands.add(new ShopCommand(buf.readUtf(), buf.readBoolean(), buf.readBoolean()));
        }
        n = buf.readInt();
        for (int i = 0; i < n; i++) {
            c.requiredQuests.add(buf.readUtf());
        }
        n = buf.readInt();
        for (int i = 0; i < n; i++) {
            c.requiredStages.add(buf.readUtf());
        }
        n = buf.readInt();
        for (int i = 0; i < n; i++) {
            c.requiredStageDescriptions.add(buf.readUtf());
        }
        int entryFlags = buf.readUnsignedByte();
        c.showWhenRequirementsNotMet = (entryFlags & 1) != 0;
        c.closeBeforeCommands = (entryFlags & 2) != 0;
        c.usedGlobal = buf.readInt();
        c.usedPlayer = buf.readInt();
        if (buf.readBoolean()) {
            DynamicPricing dp = new DynamicPricing();
            dp.enabled = true;
            DynamicPricing.CurveMode[] curveModes = DynamicPricing.CurveMode.values();
            DynamicPricing.Scope[] scopes = DynamicPricing.Scope.values();
            DynamicPricing.Direction[] dirs = DynamicPricing.Direction.values();
            DynamicPricing.CountBy[] counts = DynamicPricing.CountBy.values();
            DynamicPricing.ResetMode[] resets = DynamicPricing.ResetMode.values();
            int m = buf.readByte() & 0xFF;
            int sc = buf.readByte() & 0xFF;
            int dr = buf.readByte() & 0xFF;
            int cb = buf.readByte() & 0xFF;
            dp.mode = m < curveModes.length ? curveModes[m] : DynamicPricing.CurveMode.STEP;
            dp.scope = sc < scopes.length ? scopes[sc] : DynamicPricing.Scope.GLOBAL;
            dp.direction = dr < dirs.length ? dirs[dr] : DynamicPricing.Direction.AUTO;
            dp.countBy = cb < counts.length ? counts[cb] : DynamicPricing.CountBy.ITEMS;
            dp.stepVolume = buf.readLong();
            dp.stepPercent = buf.readDouble();
            dp.minMultiplier = buf.readDouble();
            dp.maxMultiplier = buf.readDouble();
            int rs = buf.readByte() & 0xFF;
            dp.reset = rs < resets.length ? resets[rs] : DynamicPricing.ResetMode.FOLLOW_LIMIT;
            DynamicPricing.RandomInterval[] intervals = DynamicPricing.RandomInterval.values();
            int ri = buf.readByte() & 0xFF;
            dp.randomInterval = ri < intervals.length ? intervals[ri] : DynamicPricing.RandomInterval.MINECRAFT_DAY;
            dp.randomVolumeImpactPercent = buf.readDouble();
            readPricingExtension(buf, dp);
            dp.sanitize();
            c.dynamicPricing = dp;
            c.dynamicVolume = Math.max(0L, buf.readLong());
            double mm = buf.readDouble();
            c.dynamicQuoteReady = buf.readBoolean();
            if (buf.readBoolean()) {
                c.marketQuoteToken = buf.readLong();
                DynamicPricing group = new DynamicPricing();
                group.stepVolume = buf.readLong();
                group.randomVolumeImpactPercent = buf.readDouble();
                group.minMultiplier = buf.readDouble();
                group.maxMultiplier = buf.readDouble();
                int interval = buf.readByte() & 0xff;
                group.randomInterval = interval < intervals.length ? intervals[interval] : DynamicPricing.RandomInterval.MINECRAFT_DAY;
                c.marketQuotePricing = dp.forMarketQuote(group);
                c.marketQuotePricing.sanitize();
            }
            c.dynamicMarketMultiplier = Double.isFinite(mm) && mm > 0D ? mm : 1.0D;
            int histN = buf.readByte() & 0xFF;
            for (int i = 0; i < histN; i++) {
                double hv = buf.readDouble();
                if (Double.isFinite(hv) && hv > 0D) {
                    c.dynamicPriceHistory.add(hv);
                }
            }
        }
        return c;
    }

    private static void writeStacks(List<ItemStack> stacks, RegistryFriendlyByteBuf buf) {
        buf.writeInt(stacks.size());
        for (ItemStack s : stacks) {
            PacketCodecs.writeItem(buf, s);
        }
    }

    private static void readStacks(List<ItemStack> stacks, RegistryFriendlyByteBuf buf) {
        int n = buf.readInt();
        for (int i = 0; i < n; i++) {
            stacks.add(PacketCodecs.readItem(buf));
        }
    }

    private static void writeCurrencies(List<CurrencyAmount> list, RegistryFriendlyByteBuf buf) {
        buf.writeInt(list.size());
        for (CurrencyAmount ca : list) {
            buf.writeUtf(ca.currencyId());
            buf.writeDouble(ca.amount());
        }
    }

    private static void readCurrencies(List<CurrencyAmount> list, RegistryFriendlyByteBuf buf) {
        int n = buf.readInt();
        for (int i = 0; i < n; i++) {
            CurrencyAmount ca = new CurrencyAmount(buf.readUtf(), buf.readDouble());
            if (ca.isValid()) {
                list.add(ca);
            }
        }
    }
}
