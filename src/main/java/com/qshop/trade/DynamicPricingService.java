package com.qshop.trade;

import com.qshop.api.CurrencyService;
import com.qshop.api.DynamicPricingMath;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.QShopSavedData;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.LimitReset;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopManager;
import com.qshop.wallet.IWallet;
import com.qshop.wallet.WalletCapability;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 服务端动态定价读写与结算服务(供 TradeService、ShopManager、指令、KubeJS 与附属模组共用)。
 */
public final class DynamicPricingService {

    private DynamicPricingService() {
    }

    /** 与限购保持同一键规则:优先使用条目稳定 uuid,缺失时退回位置键。 */
    public static String volumeKey(Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        return entry.uuid != null && !entry.uuid.isEmpty()
                ? shop.id + "|" + entry.uuid
                : shop.id + "|" + tabIndex + "|" + entryIndex;
    }

    /** 计算条目动态价格实际生效的重置周期。 */
    public static LimitReset effectiveReset(ShopEntry entry) {
        DynamicPricing dp = entry.dynamicPricing;
        if (dp == null || dp.reset == null || dp.reset == DynamicPricing.ResetMode.FOLLOW_LIMIT) {
            return entry.reset == null ? LimitReset.NEVER : entry.reset;
        }
        return switch (dp.reset) {
            case DAILY -> LimitReset.DAILY;
            case WEEKLY -> LimitReset.WEEKLY;
            case MONTHLY -> LimitReset.MONTHLY;
            case NEVER, FOLLOW_LIMIT -> LimitReset.NEVER;
        };
    }

    public static String periodKey(MinecraftServer server, ShopEntry entry) {
        return effectiveReset(entry).periodKey(server);
    }

    public static int volumePerUnit(ShopEntry entry) {
        return DynamicPricingMath.volumePerUnit(entry.dynamicPricing, entry.getCount());
    }

    /** 读取指定条目当前的累计动态价格交易量(按 GLOBAL 或 PLAYER 作用域)。 */
    public static long getVolume(MinecraftServer server, @Nullable UUID playerUuid,
                                 Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        if (server == null || shop == null || entry == null
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return 0L;
        }
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        String period = periodKey(server, entry);
        if (entry.dynamicPricing.scope == DynamicPricing.Scope.PLAYER) {
            if (playerUuid == null) {
                return 0L;
            }
            return CurrencyService.INSTANCE.getDynamicVolume(server, playerUuid, key, period);
        }
        return QShopSavedData.get(server).dynamicVolumes.getVolume(key, period);
    }

    /** 记录完成交易后的动态价格交易量增量(全服模式下同时标记 SavedData 脏)。 */
    public static void recordVolume(MinecraftServer server, @Nullable UUID playerUuid,
                                    Shop shop, int tabIndex, int entryIndex, ShopEntry entry, int tradedUnits) {
        if (server == null || shop == null || entry == null || tradedUnits <= 0
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return;
        }
        long delta = (long) tradedUnits * volumePerUnit(entry);
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        String period = periodKey(server, entry);
        if (entry.dynamicPricing.scope == DynamicPricing.Scope.PLAYER) {
            if (playerUuid != null) {
                CurrencyService.INSTANCE.addDynamicVolume(server, playerUuid, key, delta, period);
            }
        } else {
            QShopSavedData data = QShopSavedData.get(server);
            data.dynamicVolumes.addVolume(key, delta, period);
            data.setDirty();
        }
    }

    /** 计算指定条目某侧某货币当前的瞬时单价。 */
    public static double currentUnitPrice(MinecraftServer server, @Nullable UUID playerUuid,
                                          Shop shop, int tabIndex, int entryIndex, ShopEntry entry,
                                          String currencyId, double basePrice, boolean isPaySide) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        if (entry == null || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return CurrencyRegistry.normalize(currencyId, basePrice);
        }
        long vol = getVolume(server, playerUuid, shop, tabIndex, entryIndex, entry);
        int sign = entry.dynamicPricing.effectiveSign(isPaySide);
        return DynamicPricingMath.currentUnitPrice(basePrice, dec, entry.dynamicPricing, sign, vol);
    }

    /** 计算从指定起始交易量开始连续交易 {@code units} 次时的精确总金额。 */
    public static double totalCurrencyAmount(ShopEntry entry, String currencyId, double basePrice,
                                             boolean isPaySide, long startVolume, int units) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        DynamicPricing dp = entry == null ? null : entry.dynamicPricing;
        if (dp == null || !dp.isActive()) {
            return com.qshop.api.CurrencyMath.multiply(basePrice, units, dec);
        }
        int sign = dp.effectiveSign(isPaySide);
        return DynamicPricingMath.totalAmount(basePrice, dec, dp, sign, startVolume, units, volumePerUnit(entry));
    }

    /** 计算在余额限制下结合动态价格最多可支付多少个交易单位。 */
    public static int maxAffordableUnits(ShopEntry entry, String currencyId, double balance,
                                         double basePrice, long startVolume, int maxCap) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        DynamicPricing dp = entry == null ? null : entry.dynamicPricing;
        if (dp == null || !dp.isActive()) {
            long plain = com.qshop.api.CurrencyMath.maxAffordableUnits(balance, basePrice);
            return (int) Math.min(maxCap, Math.min(plain, Integer.MAX_VALUE));
        }
        int sign = dp.effectiveSign(true);
        return DynamicPricingMath.maxAffordableUnits(balance, basePrice, dec, dp, sign,
                startVolume, volumePerUnit(entry), maxCap);
    }

    /** 重置单条交易条目的全服 + 在线玩家动态价格交易量,并推送刷新。 */
    public static boolean resetEntry(MinecraftServer server, Shop shop, int tabIndex, int entryIndex) {
        if (server == null || shop == null) {
            return false;
        }
        var list = shop.entriesOf(tabIndex);
        if (entryIndex < 0 || entryIndex >= list.size()) {
            return false;
        }
        ShopEntry entry = list.get(entryIndex);
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        QShopSavedData data = QShopSavedData.get(server);
        data.dynamicVolumes.remove(key);
        data.setDirty();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            IWallet wallet = WalletCapability.get(player);
            if (wallet != null) {
                wallet.clearDynamicVolume(key);
            }
        }
        ShopManager.broadcastShopUpdate(shop);
        return true;
    }

    /** 重置整个子商店(该子商店内全部条目)的全服 + 在线玩家动态价格交易量,并推送刷新。 */
    public static boolean resetTab(MinecraftServer server, Shop shop, int tabIndex) {
        if (server == null || shop == null) {
            return false;
        }
        shop.ensureTabs();
        if (tabIndex < 0 || tabIndex >= shop.tabs.size()) {
            return false;
        }
        var entries = shop.tabs.get(tabIndex).entries;
        QShopSavedData data = QShopSavedData.get(server);
        for (int i = 0; i < entries.size(); i++) {
            String key = volumeKey(shop, tabIndex, i, entries.get(i));
            data.dynamicVolumes.remove(key);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                IWallet wallet = WalletCapability.get(player);
                if (wallet != null) {
                    wallet.clearDynamicVolume(key);
                }
            }
        }
        data.setDirty();
        ShopManager.broadcastShopUpdate(shop);
        return true;
    }

    /** 重置整个商店(所有子商店条目)的全服 + 在线玩家动态价格交易量,并推送刷新。 */
    public static void resetShop(MinecraftServer server, Shop shop) {
        if (server == null || shop == null) {
            return;
        }
        String prefix = shop.id + "|";
        QShopSavedData data = QShopSavedData.get(server);
        data.dynamicVolumes.removePrefix(prefix);
        data.setDirty();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            IWallet wallet = WalletCapability.get(player);
            if (wallet != null) {
                wallet.clearDynamicVolumesWithPrefix(prefix);
            }
        }
        ShopManager.broadcastShopUpdate(shop);
    }
}
