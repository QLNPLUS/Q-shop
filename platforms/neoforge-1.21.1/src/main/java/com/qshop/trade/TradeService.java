package com.qshop.trade;

import com.qshop.api.CurrencyMath;
import com.qshop.api.CurrencyService;
import com.qshop.api.TradeResult;
import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.trade.core.TradePlan;
import com.qshop.trade.core.TradePlanner;
import com.qshop.config.QShopCommonConfig;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.QShopSavedData;
import com.qshop.kubejs.QShopTradeEvents;
import com.qshop.net.QShopNetwork;
import com.qshop.net.SyncWalletPacket;
import com.qshop.net.TradeSuccessPacket;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopCommand;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.shop.ShopManager;
import com.qshop.shop.ShopTab;
import com.qshop.wallet.IWallet;
import com.qshop.wallet.WalletCapability;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 交易服务:支持购买 / 出售 / 以物换物 / 指令以及多物品、多货币、混合与货币兑换交易,
 * 含全服与个人限购、购买指令与附属容器交易。
 * units 表示交易单位数。
 */
public final class TradeService {

    private static final Logger LOGGER = LogManager.getLogger("QShop");

    private TradeService() {
    }

    private static void tell(ServerPlayer player, Component msg) {
        if (!QShopCommonConfig.showTradeMessages()) {
            return;
        }
        msg = com.qshop.notice.QShopNotices.mark(msg);
        if (QShopCommonConfig.tradeMessagesInActionBar()) {
            player.displayClientMessage(msg, true);
        } else {
            player.sendSystemMessage(msg);
        }
    }

    public static void trade(ServerPlayer player, String shopId, int tabIndex, int entryIndex, int requestedUnits) {
        trade(player,shopId,tabIndex,entryIndex,requestedUnits,Long.MIN_VALUE);
    }

    private static final com.qshop.trade.core.ShopCloseGate<ServerPlayer> CLOSE_GATE =
            new com.qshop.trade.core.ShopCloseGate<>();

    public static void confirmShopClose(ServerPlayer player, long token, boolean closed) {
        var intent = CLOSE_GATE.take(player, token);
        if (intent == null || !closed) return;
        Shop shop = ShopManager.get(intent.shop());
        if (shop == null || intent.tab() < 0 || intent.tab() >= shop.tabs.size()) return;
        var entries = shop.tabs.get(intent.tab()).entries;
        if (intent.entry() < 0 || intent.entry() >= entries.size()
                || !intent.entrySnapshot().equals(com.qshop.shop.ShopJson.entryToJson(entries.get(intent.entry())).toString())) {
            tell(player, Component.translatable("qshop.msg.trade_entry_changed"));
            return;
        }
        trade(player,intent.shop(),intent.tab(),intent.entry(),intent.units(),intent.marketToken(),true);
    }

    public static void trade(ServerPlayer player, String shopId, int tabIndex, int entryIndex, int requestedUnits, long marketToken) {
        trade(player,shopId,tabIndex,entryIndex,requestedUnits,marketToken,false);
    }

    private static void trade(ServerPlayer player, String shopId, int tabIndex, int entryIndex, int requestedUnits, long marketToken, boolean closed) {
        Shop shop = ShopManager.get(shopId);
        ShopEntry selected = null;
        if (shop != null && tabIndex >= 0 && tabIndex < shop.tabs.size()) {
            var entries = shop.tabs.get(tabIndex).entries;
            if (entryIndex >= 0 && entryIndex < entries.size()) selected = entries.get(entryIndex);
        }
        try (var gate = com.qshop.market.LinkedMarketWorld.begin(selected)) {
            if (!gate.acquired()) {
                tell(player, Component.translatable("qshop.msg.market_syncing"));
                return;
            }
            tradeInGuard(player,shopId,tabIndex,entryIndex,requestedUnits,marketToken,closed);
        }
    }

    private static void tradeInGuard(ServerPlayer player, String shopId, int tabIndex, int entryIndex, int requestedUnits, long marketToken, boolean closed) {
        Shop shop = ShopManager.get(shopId);
        if (shop == null) {
            tell(player, Component.translatable("qshop.msg.shop_missing", shopId));
            return;
        }
        var entries = shop.entriesOf(tabIndex);
        if (entryIndex < 0 || entryIndex >= entries.size()) {
            return;
        }
        ShopEntry e = entries.get(entryIndex);
        if (requestedUnits < 1) {
            requestedUnits = 1;
        }
        if (e.isEmptyTrade()) {
            tell(player, Component.translatable("qshop.msg.invalid_entry"));
            return;
        }

        // ---- 前提要求检查(FTB 任务 / 阶段) ----
        if (!RequirementCheck.satisfied(player, e)) {
            tell(player, RequirementCheck.formatMissing(player, e));
            return;
        }

        IWallet wallet = WalletCapability.get(player);
        if (wallet == null) {
            return;
        }

        // ---- 限购键:按条目 uuid(稳定;删除/移动条目不串号)。旧条目无 uuid 时退回位置键 ----
        String key = e.uuid != null && !e.uuid.isEmpty()
                ? shop.id + "|" + e.uuid
                : shop.id + "|" + tabIndex + "|" + entryIndex;
        String period = e.reset.periodKey(player.getServer());

        // ---- 限购检查 ----
        int usedGlobal = 0;
        int usedPlayer = 0;
        QShopSavedData data = null;
        boolean track = e.globalLimit > 0 || e.playerLimit > 0;
        if (e.globalLimit > 0) {
            data = QShopSavedData.get(player.getServer());
            usedGlobal = data.globalCounts.getCount(key, period);
        }
        if (e.playerLimit > 0) {
            usedPlayer = wallet.getLimitCount(key, period);
        }

        var payPrecision = TradePlannerShadow.precision();
        var rewardPrecision = TradePlannerShadow.precision();
        List<ItemStack> payItems = mergeItems(e.effectivePayItems());
        List<CurrencyAmount> payCurrencies = mergeCurrencies(e.effectivePayCurrencies(), payPrecision);
        List<ItemStack> rewardItems = mergeItems(e.effectiveRewardItems());
        List<CurrencyAmount> rewardCurrencies = mergeCurrencies(e.effectiveRewardCurrencies(), rewardPrecision);

        int itemsPerUnit = computeItemsPerUnit(e, payItems, rewardItems);

        int units = requestedUnits;
        if (e.globalLimit > 0) {
            units = Math.min(units, Math.max(0, e.globalLimit - usedGlobal));
        }
        if (e.playerLimit > 0) {
            units = Math.min(units, Math.max(0, e.playerLimit - usedPlayer));
        }
        if (units <= 0) {
            tell(player, Component.translatable("qshop.msg.limit_reached"));
            return;
        }

        // ---- 购买前事件(可取消;只在 KubeJS 安装时触发) ----
        if (marketToken != Long.MIN_VALUE && com.qshop.market.LinkedMarketWorld.isLinked(e)) {
            var current = DynamicPricingService.capture(player.getServer(), player.getUUID(), shop, tabIndex, entryIndex, e);
            if (!current.ready() || marketToken != current.marketToken()) {
                tell(player, Component.translatable("qshop.msg.linked_market_quote_changed"));
                ShopManager.openShop(player, shop, true);
                return;
            }
        }
        boolean needsClose = e.closeBeforeCommands && !e.commands.isEmpty();
        if (!closed && needsClose && CLOSE_GATE.waiting(player)) return;
        if (!closed && !QShopTradeEvents.postBefore(player, shop, tabIndex, entryIndex, e, requestedUnits)) {
            return;
        }

        // ---- 按物品库存与货币余额(含动态价格)折算最大单位数 ----
        var quote = DynamicPricingService.capture(player.getServer(),player.getUUID(),shop,tabIndex,entryIndex,e);
        if (marketToken != Long.MIN_VALUE && quote.link()!=null && (!quote.ready() || marketToken != quote.marketToken())) {
            tell(player, Component.translatable("qshop.msg.linked_market_quote_changed"));
            ShopManager.openShop(player, shop, true);
            return;
        }
        var shadow = payPrecision == null ? null : TradePlannerShadow.start(shop.id, e.uuid, quote, quote.pricing(), requestedUnits, units,
                payPrecision, rewardPrecision, rewardCurrencies, TradePlanner.OutputPolicy.REQUIRE_FULL);
        if (!quote.ready()) {
            if (shadow != null) shadow.compare(TradePlan.Status.MARKET_SYNCING, 0, 0, 0);
            tell(player, Component.translatable("qshop.msg.market_syncing"));
            return;
        }
        for (ItemStack pi : payItems) {
            int byStock = ItemHelper.countItems(player, pi) / pi.getCount();
            if (shadow != null) shadow.stockObserved(byStock);
            units = Math.min(units, byStock);
            if (units <= 0) {
                if (shadow != null) shadow.compare(TradePlan.Status.NOT_ENOUGH_ITEMS, 0, 0, 0);
                tell(player, Component.translatable("qshop.msg.not_enough_items"));
                return;
            }
        }
        for (CurrencyAmount pc : payCurrencies) {
            double balance = CurrencyService.INSTANCE.getBalance(player, pc.currencyId());
            if (shadow != null) shadow.paymentObserved(pc, balance);
            int byBalance = quote.affordable(pc.currencyId(), balance, pc.amount(), units);
            units = Math.min(units, byBalance);
            if (units <= 0) {
                if (shadow != null) shadow.compare(TradePlan.Status.NOT_ENOUGH_CURRENCY, 0, 0, 0);
                tell(player, Component.translatable("qshop.msg.not_enough_currency"));
                return;
            }
        }

        // ---- 背包空间校验(所有获得物品共同模拟) ----
        List<ItemStack> scaledRewards = List.of();
        if (!rewardItems.isEmpty()) {
            for (ItemStack ri : rewardItems) {
                if ((long) ri.getCount() * units > Integer.MAX_VALUE) {
                    if (shadow != null) shadow.compare(TradePlan.Status.NO_SPACE, units, 0, 0);
                    tell(player, Component.translatable("qshop.msg.no_space"));
                    return;
                }
            }
            scaledRewards = ItemHelper.scaled(rewardItems, units);
            if (!QShopCommonConfig.allowOverflowPurchases() && !ItemHelper.canFitAll(player, scaledRewards)) {
                if (shadow != null) shadow.compare(TradePlan.Status.NO_SPACE, units, 0, 0);
                tell(player, Component.translatable("qshop.msg.no_space"));
                return;
            }
        }

        // ---- 原子扣除付出货币(按动态价格分段总价结算) ----
        if (shadow != null) shadow.compare(TradePlan.Status.PLANNED, units, units, units);
        if (!canSettleExternal(player, e, quote, payCurrencies, rewardCurrencies, units)) {
            tell(player, Component.translatable("qshop.msg.cobbledollars_unavailable"));
            return;
        }
        // Preflight completed without withdrawing anything. After the matching UI is gone,
        // repeat all stock, wallet, market and inventory checks before settling exactly once.
        if (needsClose && !closed) {
            long token = CLOSE_GATE.issue(player, new com.qshop.trade.core.ShopCloseGate.Intent(
                    shopId, tabIndex, entryIndex, requestedUnits, marketToken,
                    com.qshop.shop.ShopJson.entryToJson(e).toString()));
            if (token != 0L) QShopNetwork.sendToPlayer(player, new TradeSuccessPacket(shopId, token));
            return;
        }
        Map<String, Double> oldPayBalances = new LinkedHashMap<>();
        Map<String, Double> actualPaidCurrencies = new LinkedHashMap<>();
        Map<String, Double> actualRewardCurrencies = new LinkedHashMap<>();
        double actualPrimaryTotal = 0D;
        for (CurrencyAmount pc : payCurrencies) {
            oldPayBalances.put(pc.currencyId(), CurrencyService.INSTANCE.getBalance(player, pc.currencyId()));
            double cost = quote.total(pc.currencyId(),pc.amount(),true,units);
            if (actualPrimaryTotal == 0D) {
                actualPrimaryTotal = cost;
            }
            if (cost > 0D && !CurrencyService.INSTANCE.withdraw(player, pc.currencyId(), cost,
                    CurrencyService.SOURCE_TRADE, null)) {
                restoreBalances(player, oldPayBalances, actualPaidCurrencies, CurrencyService.SOURCE_TRADE, null);
                tell(player, Component.translatable("qshop.msg.not_enough_currency"));
                return;
            }
            if (cost > 0D) {
                actualPaidCurrencies.put(pc.currencyId(), cost);
            }
        }

        // ---- 原子扣除付出物品 ----
        List<ItemStack> removedPayItems = new ArrayList<>();
        for (ItemStack pi : payItems) {
            int need = pi.getCount() * units;
            if (!ItemHelper.removeItems(player, pi, need)) {
                ItemHelper.giveAll(player, removedPayItems);
                restoreBalances(player, oldPayBalances, actualPaidCurrencies, CurrencyService.SOURCE_TRADE, null);
                tell(player, Component.translatable("qshop.msg.not_enough_items"));
                return;
            }
            ItemStack copy = pi.copy();
            copy.setCount(need);
            removedPayItems.add(copy);
        }

        // ---- 发放获得物品与货币(按动态价格分段总价结算) ----
        // Complete the external credit before granting any goods or recording the sale.
        if (!creditExternalReward(player, quote, rewardCurrencies, units, CurrencyService.SOURCE_TRADE,
                null, actualRewardCurrencies)) {
            ItemHelper.giveAll(player, removedPayItems);
            restoreBalances(player, oldPayBalances, actualPaidCurrencies, CurrencyService.SOURCE_TRADE, null);
            tell(player, Component.translatable("qshop.msg.cobbledollars_unavailable"));
            return;
        }
        if (!scaledRewards.isEmpty()) {
            ItemHelper.giveAll(player, scaledRewards);
        }
        for (CurrencyAmount rc : rewardCurrencies) {
            double gain = quote.total(rc.currencyId(),rc.amount(),false,units);
            if (actualPrimaryTotal == 0D) {
                actualPrimaryTotal = gain;
            }
            if (gain > 0D && !CobbleDollarsCompat.owns(rc.currencyId())) {
                CurrencyService.INSTANCE.deposit(player, rc.currencyId(), gain,
                        CurrencyService.SOURCE_TRADE, null);
                actualRewardCurrencies.put(rc.currencyId(), gain);
            }
        }

        if (shadow != null) shadow.settled(actualPaidCurrencies, actualRewardCurrencies, actualPrimaryTotal);
        boolean partial = units < requestedUnits;
        int finalUnits = units;

        // ---- 记录限购与动态价格累计交易量 ----
        if (track) {
            if (e.globalLimit > 0) {
                data.globalCounts.addCount(key, finalUnits, period);
                data.setDirty();
            }
            if (e.playerLimit > 0) {
                wallet.addLimitCount(key, finalUnits, period);
            }
        }
        DynamicPricingService.recordVolume(player.getServer(), player.getUUID(),
                shop, tabIndex, entryIndex, e, finalUnits,quote);

        // ---- 购买指令 ----
        int commandRuns = e.type == ShopEntryType.COMMAND ? finalUnits : 1;
        int commandUnits = e.type == ShopEntryType.COMMAND ? 1 : finalUnits;
        int commandItems = e.type == ShopEntryType.COMMAND ? itemsPerUnit : itemsPerUnit * finalUnits;
        double primaryPrice = primaryUnitPrice(e, payCurrencies, rewardCurrencies);
        String primaryCurrency = primaryCurrencyId(e, payCurrencies, rewardCurrencies);
        double cmdPriceVal = e.type == ShopEntryType.COMMAND
                ? quote.total(primaryCurrency,primaryPrice,!payCurrencies.isEmpty(),1)
                : actualPrimaryTotal;
        String commandPrice = CurrencyRegistry.format(primaryCurrency, cmdPriceVal);
        for (int run = 0; run < commandRuns; run++) {
            for (ShopCommand sc : e.commands) {
                if (sc.command == null || sc.command.isEmpty()) {
                    continue;
                }
                String cmd = sc.command
                        .replace("%player%", player.getGameProfile().getName())
                        .replace("%player_uuid%", player.getUUID().toString())
                        .replace("%shop%", shop.id)
                        .replace("%shop_uuid%", shop.uuid.toString())
                        .replace("%entry%", String.valueOf(entryIndex))
                        .replace("%units%", String.valueOf(commandUnits))
                        .replace("%items%", String.valueOf(commandItems))
                        .replace("%price%", commandPrice)
                        .replace("%currency%", primaryCurrency)
                        .replace("%multiplier%", String.valueOf(commandUnits));
                try {
                    CommandSourceStack source = new CommandSourceStack(
                            player, player.position(), player.getRotationVector(), null,
                            sc.op ? 4 : 0,
                            player.getGameProfile().getName(), player.getDisplayName(),
                            player.getServer(), player);
                    if (sc.silent) {
                        source = source.withSuppressedOutput();
                    }
                    player.getServer().getCommands().performPrefixedCommand(source, cmd);
                } catch (Exception ex) {
                    LOGGER.warn("QShop: 购买指令执行失败: {}", cmd, ex);
                }
            }
        }

        // ---- 购买后事件(只在 KubeJS 安装时触发) ----
        QShopTradeEvents.postAfter(player, shop, tabIndex, entryIndex, e, finalUnits,
                itemsPerUnit * finalUnits, partial, actualPrimaryTotal,
                actualPaidCurrencies, actualRewardCurrencies);

        // ---- 反馈消息 ----
        sendTradeFeedback(player, e, payItems, payCurrencies, rewardItems, rewardCurrencies,
                itemsPerUnit, finalUnits, actualPrimaryTotal);
        if (partial) {
            tell(player, Component.translatable("qshop.msg.partial", finalUnits));
        }

        // ---- 刷新界面与钱包(全服动态价格变动时同时推送给其他在线玩家) ----
        QShopNetwork.sendToPlayer(player, new SyncWalletPacket(CurrencyService.INSTANCE.snapshot(player)));
        QShopNetwork.sendToPlayer(player, new TradeSuccessPacket());
        if (!closed) ShopManager.openShop(player, shop);
        if (quote.link()==null && e.dynamicPricing != null && e.dynamicPricing.isActive()
                && (e.dynamicPricing.scope == DynamicPricing.Scope.GLOBAL
                || e.dynamicPricing.hasRandomVolumeImpact() || (e.dynamicPricing.isRandomMode() && e.dynamicPricing.randomV2))) {
            ShopManager.broadcastShopUpdateExcept(shop, player);
        }
    }

    private static void sendTradeFeedback(ServerPlayer player, ShopEntry e,
                                          List<ItemStack> payItems, List<CurrencyAmount> payCurrencies,
                                          List<ItemStack> rewardItems, List<CurrencyAmount> rewardCurrencies,
                                          int itemsPerUnit, int finalUnits, double actualPrimaryTotal) {
        if (e.isMultiOrMixed()) {
            tell(player, Component.translatable("qshop.msg.traded_multi",
                    e.displayNameOrItem(), finalUnits));
            return;
        }
        int tradedItems = itemsPerUnit * finalUnits;
        String itemName = e.displayNameOrItem();
        String primaryCurrency = primaryCurrencyId(e, payCurrencies, rewardCurrencies);
        String priceStr = CurrencyRegistry.format(primaryCurrency, actualPrimaryTotal);
        var curName = CurrencyRegistry.displayNameComponent(primaryCurrency);
        switch (e.type) {
            case BUY -> tell(player, Component.translatable("qshop.msg.bought", itemName, tradedItems, priceStr, curName));
            case COMMAND -> {
                if (!payItems.isEmpty()) {
                    tell(player, Component.translatable("qshop.msg.consumed",
                            itemName, payItems.get(0).getCount() * finalUnits));
                } else {
                    tell(player, Component.translatable("qshop.msg.bought", itemName, tradedItems, priceStr, curName));
                }
            }
            case SELL -> tell(player, Component.translatable("qshop.msg.sold", itemName, tradedItems, priceStr, curName));
            case BARTER -> tell(player, Component.translatable("qshop.msg.bartered", itemName, tradedItems));
        }
    }

    /**
     * Executes a server-side BUY or SELL transaction against an addon-provided
     * NeoForge item handler. Kept for backward compatibility with older addons.
     */
    public static TradeResult tradeHandler(ServerPlayer player, IItemHandler inventory,
                                            String shopRef, Object tabRef, Object entryRef,
                                            int requestedUnits, ShopEntryType expectedType,
                                            ResourceLocation source, @Nullable BlockPos sourcePos) {
        if (player == null || inventory == null || shopRef == null || expectedType == null
                || requestedUnits < 1) {
            return TradeResult.failure(TradeResult.Status.INVALID_ARGUMENT, requestedUnits,
                    "Invalid addon trade arguments");
        }
        Shop shop = ShopManager.get(shopRef);
        if (shop == null) {
            return TradeResult.failure(TradeResult.Status.SHOP_NOT_FOUND, requestedUnits, "Shop not found");
        }
        int tabIndex = resolveTabIndex(shop, tabRef);
        if (tabIndex < 0 || tabIndex >= shop.tabs.size()) {
            return TradeResult.failure(TradeResult.Status.TAB_NOT_FOUND, requestedUnits, "Tab not found");
        }
        ShopTab tab = shop.tabs.get(tabIndex);
        int entryIndex = resolveEntryIndex(tab, entryRef);
        if (entryIndex < 0 || entryIndex >= tab.entries.size()) {
            return TradeResult.failure(TradeResult.Status.ENTRY_NOT_FOUND, requestedUnits, "Entry not found");
        }
        ShopEntry e = tab.entries.get(entryIndex);
        if (e.type != expectedType) {
            return TradeResult.failure(TradeResult.Status.UNSUPPORTED_ENTRY, requestedUnits,
                    "Addon handler trade type mismatch");
        }
        IItemHandler input = expectedType == ShopEntryType.SELL ? inventory : null;
        IItemHandler output = expectedType == ShopEntryType.BUY ? inventory : null;
        return executeContainerTrade(player, input, output, shopRef, tabIndex, entryIndex,
                requestedUnits, source, sourcePos);
    }

    /**
     * Executes a server-side BARTER transaction using separate NeoForge handlers.
     */
    public static TradeResult barterHandler(ServerPlayer player, IItemHandler input,
                                             IItemHandler output, String shopRef,
                                             Object tabRef, Object entryRef, int requestedUnits,
                                             ResourceLocation source, @Nullable BlockPos sourcePos) {
        if (player == null || input == null || output == null || shopRef == null || requestedUnits < 1) {
            return TradeResult.failure(TradeResult.Status.INVALID_ARGUMENT, requestedUnits,
                    "Invalid addon barter arguments");
        }
        Shop shop = ShopManager.get(shopRef);
        if (shop == null) {
            return TradeResult.failure(TradeResult.Status.SHOP_NOT_FOUND, requestedUnits, "Shop not found");
        }
        int tabIndex = resolveTabIndex(shop, tabRef);
        if (tabIndex < 0 || tabIndex >= shop.tabs.size()) {
            return TradeResult.failure(TradeResult.Status.TAB_NOT_FOUND, requestedUnits, "Tab not found");
        }
        ShopTab tab = shop.tabs.get(tabIndex);
        int entryIndex = resolveEntryIndex(tab, entryRef);
        if (entryIndex < 0 || entryIndex >= tab.entries.size()) {
            return TradeResult.failure(TradeResult.Status.ENTRY_NOT_FOUND, requestedUnits, "Entry not found");
        }
        ShopEntry e = tab.entries.get(entryIndex);
        if (e.type != ShopEntryType.BARTER) {
            return TradeResult.failure(TradeResult.Status.UNSUPPORTED_ENTRY, requestedUnits,
                    "Addon barter trades require a BARTER entry");
        }
        return executeContainerTrade(player, input, output, shopRef, tabIndex, entryIndex,
                requestedUnits, source, sourcePos);
    }

    /**
     * Unified server-side container trade for addons (supports BUY, SELL, BARTER,
     * multi-item, multi-currency, mixed and currency-to-currency command-free entries).
     */
    public static TradeResult executeContainerTrade(ServerPlayer player, @Nullable IItemHandler input,
                                                    @Nullable IItemHandler output, String shopRef,
                                                    Object tabRef, Object entryRef, int requestedUnits,
                                                    ResourceLocation source, @Nullable BlockPos sourcePos) {
        ShopEntry selected = null;
        Shop shop = player == null || shopRef == null ? null : ShopManager.get(shopRef);
        int tab = shop == null ? -1 : resolveTabIndex(shop, tabRef);
        if (tab >= 0 && tab < shop.tabs.size()) {
            ShopTab t = shop.tabs.get(tab);
            int entry = resolveEntryIndex(t, entryRef);
            if (entry >= 0 && entry < t.entries.size()) selected = t.entries.get(entry);
        }
        try (var gate = com.qshop.market.LinkedMarketWorld.begin(selected)) {
            if (!gate.acquired()) return TradeResult.failure(TradeResult.Status.FAILED, requestedUnits, "Linked market is settling a trade");
            return executeContainerInGuard(player,input,output,shopRef,tabRef,entryRef,requestedUnits,source,sourcePos);
        }
    }

    private static TradeResult executeContainerInGuard(ServerPlayer player, @Nullable IItemHandler input,
                                                    @Nullable IItemHandler output, String shopRef,
                                                    Object tabRef, Object entryRef, int requestedUnits,
                                                    ResourceLocation source, @Nullable BlockPos sourcePos) {
        if (player == null || shopRef == null || requestedUnits < 1) {
            return TradeResult.failure(TradeResult.Status.INVALID_ARGUMENT, requestedUnits,
                    "Invalid addon trade arguments");
        }
        Shop shop = ShopManager.get(shopRef);
        if (shop == null) {
            return TradeResult.failure(TradeResult.Status.SHOP_NOT_FOUND, requestedUnits, "Shop not found");
        }
        int tabIndex = resolveTabIndex(shop, tabRef);
        if (tabIndex < 0 || tabIndex >= shop.tabs.size()) {
            return TradeResult.failure(TradeResult.Status.TAB_NOT_FOUND, requestedUnits, "Tab not found");
        }
        ShopTab tab = shop.tabs.get(tabIndex);
        int entryIndex = resolveEntryIndex(tab, entryRef);
        if (entryIndex < 0 || entryIndex >= tab.entries.size()) {
            return TradeResult.failure(TradeResult.Status.ENTRY_NOT_FOUND, requestedUnits, "Entry not found");
        }
        ShopEntry e = tab.entries.get(entryIndex);
        if (e.isEmptyTrade() || !e.commands.isEmpty() || e.type == ShopEntryType.COMMAND) {
            return TradeResult.failure(TradeResult.Status.UNSUPPORTED_ENTRY, requestedUnits,
                    "Addon container trades require a command-free entry");
        }

        var payPrecision = TradePlannerShadow.precision();
        var rewardPrecision = TradePlannerShadow.precision();
        List<ItemStack> payItems = mergeItems(e.effectivePayItems());
        List<CurrencyAmount> payCurrencies = mergeCurrencies(e.effectivePayCurrencies(), payPrecision);
        List<ItemStack> rewardItems = mergeItems(e.effectiveRewardItems());
        List<CurrencyAmount> rewardCurrencies = mergeCurrencies(e.effectiveRewardCurrencies(), rewardPrecision);

        if ((!payItems.isEmpty() && input == null) || (!rewardItems.isEmpty() && output == null)) {
            return TradeResult.failure(TradeResult.Status.INVALID_ARGUMENT, requestedUnits,
                    "Missing required input/output item handler");
        }
        if (!RequirementCheck.satisfied(player, e)) {
            return TradeResult.failure(TradeResult.Status.REQUIREMENTS_NOT_MET, requestedUnits,
                    "Entry requirements are not satisfied");
        }

        IWallet wallet = WalletCapability.get(player);
        if (wallet == null) {
            return TradeResult.failure(TradeResult.Status.FAILED, requestedUnits,
                    "Player wallet is unavailable");
        }

        String key = e.uuid != null && !e.uuid.isEmpty()
                ? shop.id + "|" + e.uuid
                : shop.id + "|" + tabIndex + "|" + entryIndex;
        String period = e.reset.periodKey(player.getServer());
        QShopSavedData data = null;
        int usedGlobal = 0;
        int usedPlayer = 0;
        boolean track = e.globalLimit > 0 || e.playerLimit > 0;
        if (e.globalLimit > 0) {
            data = QShopSavedData.get(player.getServer());
            usedGlobal = data.globalCounts.getCount(key, period);
        }
        if (e.playerLimit > 0) {
            usedPlayer = wallet.getLimitCount(key, period);
        }

        int units = requestedUnits;
        if (e.globalLimit > 0) {
            units = Math.min(units, Math.max(0, e.globalLimit - usedGlobal));
        }
        if (e.playerLimit > 0) {
            units = Math.min(units, Math.max(0, e.playerLimit - usedPlayer));
        }
        if (units <= 0) {
            return TradeResult.failure(TradeResult.Status.LIMIT_REACHED, requestedUnits, "Trade limit reached");
        }

        if (!QShopTradeEvents.postBefore(player, shop, tabIndex, entryIndex, e, requestedUnits)) {
            return TradeResult.failure(TradeResult.Status.CANCELLED, requestedUnits,
                    "Trade cancelled by an event handler");
        }

        var quote = DynamicPricingService.capture(player.getServer(),player.getUUID(),shop,tabIndex,entryIndex,e);
        var shadow = payPrecision == null ? null : TradePlannerShadow.start(shop.id, e.uuid, quote, quote.pricing(), requestedUnits, units,
                payPrecision, rewardPrecision, rewardCurrencies, TradePlanner.OutputPolicy.ALLOW_PARTIAL);
        if (!quote.ready()) {
            if (shadow != null) shadow.compare(TradePlan.Status.MARKET_SYNCING, 0, 0, 0);
            return TradeResult.failure(TradeResult.Status.FAILED,requestedUnits,"Market history is catching up; retry shortly");
        }
        for (ItemStack pi : payItems) {
            int byStock = countHandlerItems(input, pi) / pi.getCount();
            if (shadow != null) shadow.stockObserved(byStock);
            units = Math.min(units, byStock);
        }
        if (units <= 0) {
            if (shadow != null) shadow.compare(TradePlan.Status.NOT_ENOUGH_ITEMS, 0, 0, 0);
            return TradeResult.failure(TradeResult.Status.NOT_ENOUGH_ITEMS, requestedUnits,
                    "Addon input inventory does not contain enough items");
        }
        for (CurrencyAmount pc : payCurrencies) {
            double balance = CurrencyService.INSTANCE.getBalance(player, pc.currencyId());
            if (shadow != null) shadow.paymentObserved(pc, balance);
            int byBalance = quote.affordable(pc.currencyId(), balance, pc.amount(), units);
            units = Math.min(units, byBalance);
        }
        if (units <= 0) {
            if (shadow != null) shadow.compare(TradePlan.Status.NOT_ENOUGH_CURRENCY, 0, 0, 0);
            return TradeResult.failure(TradeResult.Status.NOT_ENOUGH_CURRENCY, requestedUnits,
                    "Player wallet does not contain enough currency");
        }
        int candidateUnits = units;
        if (!rewardItems.isEmpty()) {
            units = maxHandlerCapacityUnits(output, rewardItems, units);
            if (units <= 0) {
                if (shadow != null) shadow.compare(TradePlan.Status.NO_SPACE, candidateUnits, 0, 0);
                return TradeResult.failure(TradeResult.Status.NO_SPACE, requestedUnits,
                        "Addon output inventory has no space");
            }
        }

        // ---- 原子执行(支持动态价格分段总价) ----
        if (shadow != null) shadow.compare(TradePlan.Status.PLANNED, candidateUnits, units, units);
        if (!canSettleExternal(player, e, quote, payCurrencies, rewardCurrencies, units)) {
            return TradeResult.failure(TradeResult.Status.FAILED, requestedUnits, "CobbleDollars is unavailable for this quote");
        }
        Map<String, Double> oldBalances = new LinkedHashMap<>();
        Map<String, Double> actualPaidCurrencies = new LinkedHashMap<>();
        Map<String, Double> actualRewardCurrencies = new LinkedHashMap<>();
        double primaryTotalPrice = 0D;
        for (CurrencyAmount pc : payCurrencies) {
            oldBalances.put(pc.currencyId(), CurrencyService.INSTANCE.getBalance(player, pc.currencyId()));
            double cost = quote.total(pc.currencyId(),pc.amount(),true,units);
            if (primaryTotalPrice == 0D) primaryTotalPrice = cost;
            if (cost > 0D && !CurrencyService.INSTANCE.withdraw(player, pc.currencyId(), cost, source, sourcePos)) {
                restoreBalances(player, oldBalances, actualPaidCurrencies, source, sourcePos);
                return TradeResult.failure(TradeResult.Status.NOT_ENOUGH_CURRENCY, requestedUnits,
                        "Player wallet does not contain enough currency");
            }
            if (cost > 0D) {
                actualPaidCurrencies.put(pc.currencyId(), cost);
            }
        }

        List<ItemStack> removed = new ArrayList<>();
        for (ItemStack pi : payItems) {
            int amount = pi.getCount() * units;
            if (!extractHandlerItems(input, pi, amount)) {
                for (ItemStack stack : removed) insertHandlerItems(input, stack);
                restoreBalances(player, oldBalances, actualPaidCurrencies, source, sourcePos);
                return TradeResult.failure(TradeResult.Status.FAILED, requestedUnits,
                        "Addon input inventory refused item extraction");
            }
            ItemStack copy = pi.copy();
            copy.setCount(amount);
            removed.add(copy);
        }

        List<ItemStack> inserted = new ArrayList<>();
        boolean insertedAll = true;
        for (ItemStack ri : rewardItems) {
            int amount = ri.getCount() * units;
            ItemStack toInsert = ri.copy();
            toInsert.setCount(amount);
            int insertedCount = insertHandlerItems(output, toInsert);
            if (insertedCount != amount) {
                insertedAll = false;
                if (insertedCount > 0) {
                    ItemStack partialStack = ri.copy();
                    partialStack.setCount(insertedCount);
                    inserted.add(partialStack);
                }
                break;
            }
            inserted.add(toInsert);
        }
        if (!insertedAll) {
            for (ItemStack stack : inserted) extractHandlerItems(output, stack, stack.getCount());
            for (ItemStack stack : removed) insertHandlerItems(input, stack);
            restoreBalances(player, oldBalances, actualPaidCurrencies, source, sourcePos);
            return TradeResult.failure(TradeResult.Status.FAILED, requestedUnits,
                    "Addon output inventory refused item insertion");
        }

        if (!creditExternalReward(player, quote, rewardCurrencies, units, source, sourcePos, actualRewardCurrencies)) {
            for (ItemStack stack : inserted) extractHandlerItems(output, stack, stack.getCount());
            for (ItemStack stack : removed) insertHandlerItems(input, stack);
            restoreBalances(player, oldBalances, actualPaidCurrencies, source, sourcePos);
            return TradeResult.failure(TradeResult.Status.FAILED, requestedUnits, "CobbleDollars credit was not applied");
        }
        for (CurrencyAmount rc : rewardCurrencies) {
            double gain = quote.total(rc.currencyId(),rc.amount(),false,units);
            if (primaryTotalPrice == 0D) primaryTotalPrice = gain;
            if (gain > 0D && !CobbleDollarsCompat.owns(rc.currencyId())) {
                CurrencyService.INSTANCE.deposit(player, rc.currencyId(), gain, source, sourcePos);
                actualRewardCurrencies.put(rc.currencyId(), gain);
            }
        }

        int itemsPerUnit = computeItemsPerUnit(e, payItems, rewardItems);
        if (shadow != null) shadow.settled(actualPaidCurrencies, actualRewardCurrencies, primaryTotalPrice);
        int tradedItems = itemsPerUnit * units;
        if (track) {
            if (e.globalLimit > 0) {
                data.globalCounts.addCount(key, units, period);
                data.setDirty();
            }
            if (e.playerLimit > 0) {
                wallet.addLimitCount(key, units, period);
            }
        }
        DynamicPricingService.recordVolume(player.getServer(), player.getUUID(),
                shop, tabIndex, entryIndex, e, units,quote);
        if (quote.link()==null && e.dynamicPricing != null && e.dynamicPricing.isActive()
                && (e.dynamicPricing.scope == DynamicPricing.Scope.GLOBAL
                || e.dynamicPricing.hasRandomVolumeImpact() || (e.dynamicPricing.isRandomMode() && e.dynamicPricing.randomV2))) {
            ShopManager.broadcastShopUpdate(shop);
        }
        QShopTradeEvents.postAfter(player, shop, tabIndex, entryIndex, e, units,
                tradedItems, units < requestedUnits, primaryTotalPrice,
                actualPaidCurrencies, actualRewardCurrencies);
        return TradeResult.success(requestedUnits, units, tradedItems, primaryTotalPrice);
    }

    private static boolean canSettleExternal(ServerPlayer player, ShopEntry entry, DynamicPricingService.Quote quote,
                                             List<CurrencyAmount> pay, List<CurrencyAmount> reward, int units) {
        // Inspect raw sides too: rounding an invalid fractional price must never create a free trade.
        var raw = java.util.stream.Stream.concat(entry.effectivePayCurrencies().stream(),
                entry.effectiveRewardCurrencies().stream()).filter(c -> CobbleDollarsCompat.owns(c.currencyId())).toList();
        if (raw.isEmpty()) return true;
        if (CurrencyRegistry.get(CobbleDollarsCompat.ID) == null
                || raw.stream().anyMatch(c -> !CobbleDollarsCompat.exact(c.amount()))) return false;
        double debit = externalTotal(quote, pay, true, units);
        double credit = externalTotal(quote, reward, false, units);
        return CobbleDollarsCompat.canSettle(CobbleDollarsCompat.balance(player), debit, credit);
    }

    private static double externalTotal(DynamicPricingService.Quote quote, List<CurrencyAmount> currencies,
                                        boolean pay, int units) {
        for (var currency : currencies) {
            if (CobbleDollarsCompat.owns(currency.currencyId())) {
                return quote.total(currency.currencyId(), currency.amount(), pay, units);
            }
        }
        return 0D;
    }

    private static boolean creditExternalReward(ServerPlayer player, DynamicPricingService.Quote quote,
                                                List<CurrencyAmount> reward, int units, ResourceLocation source,
                                                @Nullable BlockPos sourcePos, Map<String, Double> actualReward) {
        double total = externalTotal(quote, reward, false, units);
        if (total == 0D) return true;
        if (!CurrencyService.INSTANCE.creditCobbleDollars(player, total, source, sourcePos, true)) return false;
        actualReward.put(CobbleDollarsCompat.ID, total);
        return true;
    }

    private static void restoreBalances(ServerPlayer player, Map<String, Double> oldBalances,
                                        Map<String, Double> actualPaid, ResourceLocation source,
                                        @Nullable BlockPos sourcePos) {
        for (Map.Entry<String, Double> kv : oldBalances.entrySet()) {
            if (CobbleDollarsCompat.owns(kv.getKey())) {
                double paid = actualPaid.getOrDefault(kv.getKey(), 0D);
                if (paid > 0D && !CurrencyService.INSTANCE.creditCobbleDollars(player, paid, source, sourcePos, false)) {
                    LOGGER.error("QShop: CobbleDollars refund requires reconciliation for {} (amount {})", player.getUUID(), paid);
                }
            } else {
                CurrencyService.INSTANCE.set(player, kv.getKey(), kv.getValue(), source, sourcePos, false);
            }
        }
    }

    /** 合并同种物品(避免同一条目重复配置相同物品时库存判断失真) */
    public static List<ItemStack> mergeItems(List<ItemStack> stacks) {
        Map<String, ItemStack> map = new LinkedHashMap<>();
        if (stacks != null) {
            for (ItemStack s : stacks) {
                if (s == null || s.isEmpty() || s.getCount() <= 0) continue;
                String key = ItemHelper.stackKey(s);
                ItemStack existing = map.get(key);
                if (existing == null) {
                    map.put(key, s.copy());
                } else {
                    existing.grow(s.getCount());
                }
            }
        }
        return new ArrayList<>(map.values());
    }

    /** 合并同种货币(避免同一条目重复配置相同货币时余额判断失真) */
    public static List<CurrencyAmount> mergeCurrencies(List<CurrencyAmount> list) {
        return mergeCurrencies(list, null);
    }

    private static List<CurrencyAmount> mergeCurrencies(List<CurrencyAmount> list, TradePlannerShadow.Precision precision) {
        Map<String, Double> map = new LinkedHashMap<>();
        if (list != null) {
            for (CurrencyAmount ca : list) {
                if (ca == null || !ca.isValid()) continue;
                int dec = CurrencyRegistry.decimalsOf(ca.currencyId());
                if (precision != null) precision.observe(ca.currencyId(), dec);
                map.merge(ca.currencyId(), ca.amount(), (a, b) -> CurrencyMath.add(a, b, dec));
            }
        }
        List<CurrencyAmount> out = new ArrayList<>();
        for (Map.Entry<String, Double> kv : map.entrySet()) {
            CurrencyAmount ca = new CurrencyAmount(kv.getKey(), kv.getValue());
            if (ca.isValid()) {
                out.add(ca);
            }
        }
        return out;
    }

    private static int computeItemsPerUnit(ShopEntry e, List<ItemStack> payItems, List<ItemStack> rewardItems) {
        if (!rewardItems.isEmpty()) {
            return totalCount(rewardItems);
        }
        if (!payItems.isEmpty()) {
            return totalCount(payItems);
        }
        return 1;
    }

    private static String primaryCurrencyId(ShopEntry e, List<CurrencyAmount> payCurrencies,
                                            List<CurrencyAmount> rewardCurrencies) {
        if (!payCurrencies.isEmpty()) return payCurrencies.get(0).currencyId();
        if (!rewardCurrencies.isEmpty()) return rewardCurrencies.get(0).currencyId();
        return e.currencyId == null ? "" : e.currencyId;
    }

    private static double primaryUnitPrice(ShopEntry e, List<CurrencyAmount> payCurrencies,
                                           List<CurrencyAmount> rewardCurrencies) {
        if (!payCurrencies.isEmpty()) return payCurrencies.get(0).amount();
        if (!rewardCurrencies.isEmpty()) return rewardCurrencies.get(0).amount();
        return e.price;
    }

    private static int maxHandlerCapacityUnits(IItemHandler output, List<ItemStack> rewardItems, int maxUnits) {
        int low = 0;
        int high = maxUnits;
        while (low < high) {
            int mid = low + (high - low + 1) / 2;
            if (canFitAllHandler(output, rewardItems, mid)) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return low;
    }

    private static boolean canFitAllHandler(IItemHandler handler, List<ItemStack> rewardItems, int units) {
        int slots = handler.getSlots();
        ItemStack[] simStacks = new ItemStack[slots];
        int[] simCounts = new int[slots];
        for (int i = 0; i < slots; i++) {
            ItemStack s = handler.getStackInSlot(i);
            simStacks[i] = s.isEmpty() ? ItemStack.EMPTY : s;
            simCounts[i] = s.isEmpty() ? 0 : s.getCount();
        }
        for (ItemStack ri : rewardItems) {
            long totalLong = (long) ri.getCount() * units;
            if (totalLong > Integer.MAX_VALUE) return false;
            int remaining = (int) totalLong;
            int stackLimit = Math.max(1, ri.getMaxStackSize());
            for (int i = 0; i < slots && remaining > 0; i++) {
                if (!simStacks[i].isEmpty() && ItemHelper.sameItem(simStacks[i], ri)
                        && handler.isItemValid(i, ri)) {
                    int limit = Math.min(stackLimit, Math.max(0, handler.getSlotLimit(i)));
                    if (simCounts[i] < limit) {
                        int add = Math.min(remaining, limit - simCounts[i]);
                        simCounts[i] += add;
                        remaining -= add;
                    }
                }
            }
            for (int i = 0; i < slots && remaining > 0; i++) {
                if (simStacks[i].isEmpty() && handler.isItemValid(i, ri)) {
                    int limit = Math.min(stackLimit, Math.max(0, handler.getSlotLimit(i)));
                    if (limit > 0) {
                        int add = Math.min(remaining, limit);
                        simStacks[i] = ri;
                        simCounts[i] = add;
                        remaining -= add;
                    }
                }
            }
            if (remaining > 0) return false;
        }
        return true;
    }

    private static int countHandlerItems(IItemHandler inventory, ItemStack target) {
        int count = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (ItemHelper.sameItem(stack, target)) {
                count = Math.min(Integer.MAX_VALUE, count + stack.getCount());
            }
        }
        return count;
    }

    private static int resolveTabIndex(Shop shop, Object ref) {
        if (ref instanceof Number n) {
            return n.intValue();
        }
        if (ref == null) {
            return -1;
        }
        String value = String.valueOf(ref);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
        }
        for (int i = 0; i < shop.tabs.size(); i++) {
            if (value.equals(shop.tabs.get(i).uuid)) {
                return i;
            }
        }
        return -1;
    }

    private static int resolveEntryIndex(ShopTab tab, Object ref) {
        if (ref instanceof Number n) {
            return n.intValue();
        }
        if (ref == null) {
            return -1;
        }
        String value = String.valueOf(ref);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
        }
        for (int i = 0; i < tab.entries.size(); i++) {
            if (value.equals(tab.entries.get(i).uuid)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean extractHandlerItems(IItemHandler inventory, ItemStack target, int amount) {
        if (amount < 0 || countHandlerItems(inventory, target) < amount) {
            return false;
        }
        int remaining = amount;
        for (int slot = 0; slot < inventory.getSlots() && remaining > 0; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!ItemHelper.sameItem(stack, target)) {
                continue;
            }
            ItemStack extracted = inventory.extractItem(slot, Math.min(remaining, stack.getCount()), false);
            if (ItemHelper.sameItem(extracted, target)) {
                remaining -= extracted.getCount();
            }
        }
        if (remaining > 0) {
            ItemStack rollback = target.copy();
            rollback.setCount(amount - remaining);
            if (!rollback.isEmpty()) {
                insertHandlerItems(inventory, rollback);
            }
            return false;
        }
        return true;
    }

    private static int insertHandlerItems(IItemHandler inventory, ItemStack stack) {
        int inserted = 0;
        ItemStack remaining = stack.copy();
        for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
            int before = remaining.getCount();
            remaining = inventory.insertItem(slot, remaining, false);
            inserted += before - remaining.getCount();
        }
        return inserted;
    }

    private static int totalCount(List<ItemStack> stacks) {
        int total = 0;
        for (ItemStack s : stacks) {
            total += s.getCount();
        }
        return total;
    }
}
