package com.qshop.trade;

import com.qshop.api.CurrencyService;
import com.qshop.api.DynamicPricingMath;
import com.qshop.config.QShopCommonConfig;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.MarketPriceHistory;
import com.qshop.data.QShopSavedData;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.LimitReset;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopManager;
import com.qshop.shop.ShopTab;
import com.qshop.wallet.IWallet;
import com.qshop.wallet.WalletCapability;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 服务端动态定价读写与结算服务(供 TradeService、ShopManager、指令、KubeJS 与附属模组共用)。
 */
public final class DynamicPricingService {

    /** 随机模式首次初始化时生成的历史回顾点数(让走势图一打开就有真实参考曲线)。 */
    private static final int INITIAL_RANDOM_HISTORY_STEPS = 12;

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

    /** 计算当前随机市场波动所属的周期桶编号。 */
    public static long currentRandomBucket(MinecraftServer server, DynamicPricing.RandomInterval interval) {
        DynamicPricing.RandomInterval iv = interval == null ? DynamicPricing.RandomInterval.MINECRAFT_DAY : interval;
        return switch (iv) {
            case MINECRAFT_HOUR -> {
                long worldTime = server.overworld().getOverworldClockTime();
                long resetTime = QShopCommonConfig.limitResetWorldTime();
                yield Math.floorDiv(worldTime - resetTime, 1_000L);
            }
            case MINECRAFT_DAY -> {
                long worldTime = server.overworld().getOverworldClockTime();
                long resetTime = QShopCommonConfig.limitResetWorldTime();
                yield Math.floorDiv(worldTime - resetTime, 24_000L);
            }
            case REAL_10M -> System.currentTimeMillis() / 600_000L;
            case REAL_30M -> System.currentTimeMillis() / 1_800_000L;
            case REAL_1H -> System.currentTimeMillis() / 3_600_000L;
            case REAL_6H -> System.currentTimeMillis() / 21_600_000L;
            case REAL_24H -> System.currentTimeMillis() / 86_400_000L;
        };
    }

    private static long mixSeed(long worldSeed, String key, long epoch, long bucket) {
        long h = worldSeed ^ (epoch * 0x9E3779B97F4A7C15L) ^ (bucket * 0xBF58476D1CE4E5B9L);
        if (key != null) {
            for (int i = 0; i < key.length(); i++) {
                h = (h * 31L) ^ key.charAt(i);
            }
        }
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    /**
     * 确保指定随机行情条目已推进到当前周期桶;如有推进返回 true 并标记 SavedData 脏。
     */
    public static boolean ensureRandomUpdated(MinecraftServer server, String key, DynamicPricing dp) {
        if (server == null || key == null || dp == null || !dp.isRandomMode() || !dp.isActive()) {
            return false;
        }
        long bucket = currentRandomBucket(server, dp.randomInterval);
        QShopSavedData data = QShopSavedData.get(server);
        MarketPriceHistory.State st = data.marketPrices.getOrCreate(key);
        long worldSeed = server.overworld().getSeed();

        if (st.lastBucket == Long.MIN_VALUE || st.history.isEmpty()) {
            st.history.clear();
            double cur = 1.0D;
            st.appendPoint(cur);
            long startBucket = bucket - INITIAL_RANDOM_HISTORY_STEPS + 1;
            for (long b = startBucket; b <= bucket; b++) {
                cur = DynamicPricingMath.nextRandomMultiplier(dp, cur, mixSeed(worldSeed, key, st.resetEpoch, b));
                st.appendPoint(cur);
            }
            st.currentMultiplier = cur;
            st.lastBucket = bucket;
            data.setDirty();
            return true;
        }

        if (bucket > st.lastBucket) {
            long steps = bucket - st.lastBucket;
            long startBucket = steps > MarketPriceHistory.MAX_HISTORY
                    ? bucket - MarketPriceHistory.MAX_HISTORY + 1
                    : st.lastBucket + 1;
            double cur = st.currentMultiplier;
            for (long b = startBucket; b <= bucket; b++) {
                cur = DynamicPricingMath.nextRandomMultiplier(dp, cur, mixSeed(worldSeed, key, st.resetEpoch, b));
                st.appendPoint(cur);
            }
            st.currentMultiplier = cur;
            st.lastBucket = bucket;
            data.setDirty();
            return true;
        }
        return false;
    }

    /** 服务端周期性轮询:检查所有商店的随机市场条目,发生行情刷新时主动推送在线客户端。 */
    public static void tickRandomMarkets(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (Shop shop : ShopManager.all()) {
            if (shop == null) continue;
            shop.ensureTabs();
            boolean shopChanged = false;
            for (int ti = 0; ti < shop.tabs.size(); ti++) {
                ShopTab tab = shop.tabs.get(ti);
                for (int ei = 0; ei < tab.entries.size(); ei++) {
                    ShopEntry entry = tab.entries.get(ei);
                    if (entry.dynamicPricing != null && entry.dynamicPricing.isRandomMode()
                            && entry.dynamicPricing.isActive()) {
                        String key = volumeKey(shop, ti, ei, entry);
                        if (ensureRandomUpdated(server, key, entry.dynamicPricing)) {
                            shopChanged = true;
                        }
                    }
                }
            }
            if (shopChanged) {
                ShopManager.broadcastShopUpdate(shop);
            }
        }
    }

    /** 读取指定条目当前的随机市场行情倍率(非随机模式返回 1.0)。 */
    public static double getMarketMultiplier(MinecraftServer server, Shop shop,
                                             int tabIndex, int entryIndex, ShopEntry entry) {
        if (server == null || shop == null || entry == null
                || entry.dynamicPricing == null || !entry.dynamicPricing.isRandomMode()
                || !entry.dynamicPricing.isActive()) {
            return 1.0D;
        }
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        ensureRandomUpdated(server, key, entry.dynamicPricing);
        MarketPriceHistory.State st = QShopSavedData.get(server).marketPrices.get(key);
        double raw = st == null ? 1.0D : st.currentMultiplier;
        return DynamicPricingMath.unitMultiplier(entry.dynamicPricing, 1, 0L, raw);
    }

    /** 读取用于客户端走势图展示的历史价格倍率序列(最新在末尾,最多 24 个点)。 */
    public static List<Double> getPriceHistory(MinecraftServer server, @Nullable UUID playerUuid,
                                               Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        List<Double> out = new ArrayList<>();
        if (server == null || shop == null || entry == null
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return out;
        }
        DynamicPricing dp = entry.dynamicPricing;
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        if (dp.isRandomMode()) {
            ensureRandomUpdated(server, key, dp);
            MarketPriceHistory.State st = QShopSavedData.get(server).marketPrices.get(key);
            if (st != null && !st.history.isEmpty()) {
                out.addAll(st.history);
            } else {
                out.add(1.0D);
            }
            return out;
        }
        boolean isPaySide = !entry.effectivePayCurrencies().isEmpty();
        int sign = dp.effectiveSign(isPaySide);
        long vol = getVolume(server, playerUuid, shop, tabIndex, entryIndex, entry);
        double curMult = DynamicPricingMath.unitMultiplier(dp, sign, vol);

        if (dp.scope == DynamicPricing.Scope.GLOBAL) {
            MarketPriceHistory.State st = QShopSavedData.get(server).marketPrices.get(key);
            if (st != null && !st.history.isEmpty()) {
                out.addAll(st.history);
                // 若周期重置导致当前倍率回到 1.0 而历史仍是旧值,附加当前点
                double last = out.get(out.size() - 1);
                if (Math.abs(last - curMult) > 1e-4D) {
                    out.add(curMult);
                    if (out.size() > MarketPriceHistory.MAX_HISTORY) {
                        out.remove(0);
                    }
                }
                return out;
            }
        }
        // 无独立历史记录(或个人作用域):按 0..vol 采样曲线节点展示价格演变
        if (vol <= 0L) {
            out.add(1.0D);
            return out;
        }
        int samples = (int) Math.min(12L, Math.max(2L, vol + 1L));
        for (int i = 0; i < samples; i++) {
            long sampleVol = i == samples - 1 ? vol : (vol * i) / (samples - 1);
            out.add(DynamicPricingMath.unitMultiplier(dp, sign, sampleVol));
        }
        return out;
    }

    /** 读取指定条目当前的累计动态价格交易量(按 GLOBAL 或 PLAYER 作用域)。 */
    public static long getVolume(MinecraftServer server, @Nullable UUID playerUuid,
                                 Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        if (server == null || shop == null || entry == null
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()
                || entry.dynamicPricing.isRandomMode()) {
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

    /** 记录完成交易后的动态价格交易量增量(全服与启用了交易影响的随机市场同时更新行情走势并标记 SavedData 脏)。 */
    public static void recordVolume(MinecraftServer server, @Nullable UUID playerUuid,
                                    Shop shop, int tabIndex, int entryIndex, ShopEntry entry, int tradedUnits) {
        if (server == null || shop == null || entry == null || tradedUnits <= 0
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return;
        }
        long delta = (long) tradedUnits * volumePerUnit(entry);
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        if (entry.dynamicPricing.isRandomMode()) {
            if (!entry.dynamicPricing.hasRandomVolumeImpact()) {
                return;
            }
            ensureRandomUpdated(server, key, entry.dynamicPricing);
            QShopSavedData data = QShopSavedData.get(server);
            MarketPriceHistory.State st = data.marketPrices.getOrCreate(key);
            boolean isPaySide = !entry.effectivePayCurrencies().isEmpty();
            int sign = entry.dynamicPricing.effectiveSign(isPaySide);
            double nextMult = DynamicPricingMath.randomPostTradeMultiplier(
                    entry.dynamicPricing, sign, st.currentMultiplier, delta);
            if (Math.abs(nextMult - st.currentMultiplier) > 1e-6D) {
                st.currentMultiplier = nextMult;
                if (st.history.isEmpty()) {
                    st.appendPoint(nextMult);
                } else {
                    // 实时更新当前周期的末端行情点,保留既有周期历史不被高频交易冲刷
                    st.history.set(st.history.size() - 1, nextMult);
                }
                data.setDirty();
            }
            return;
        }
        String period = periodKey(server, entry);
        if (entry.dynamicPricing.scope == DynamicPricing.Scope.PLAYER) {
            if (playerUuid != null) {
                CurrencyService.INSTANCE.addDynamicVolume(server, playerUuid, key, delta, period);
            }
        } else {
            QShopSavedData data = QShopSavedData.get(server);
            data.dynamicVolumes.addVolume(key, delta, period);
            long afterVol = data.dynamicVolumes.getVolume(key, period);
            boolean isPaySide = !entry.effectivePayCurrencies().isEmpty();
            int sign = entry.dynamicPricing.effectiveSign(isPaySide);
            double newMult = DynamicPricingMath.unitMultiplier(entry.dynamicPricing, sign, afterVol);
            data.marketPrices.recordPoint(key, newMult);
            data.setDirty();
        }
    }

    /** 计算指定条目某侧某货币当前的瞬时单价(同时支持交易量模式与随机市场模式)。 */
    public static double currentUnitPrice(MinecraftServer server, @Nullable UUID playerUuid,
                                          Shop shop, int tabIndex, int entryIndex, ShopEntry entry,
                                          String currencyId, double basePrice, boolean isPaySide) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        if (entry == null || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return CurrencyRegistry.normalize(currencyId, basePrice);
        }
        long vol = getVolume(server, playerUuid, shop, tabIndex, entryIndex, entry);
        double marketMult = getMarketMultiplier(server, shop, tabIndex, entryIndex, entry);
        int sign = entry.dynamicPricing.effectiveSign(isPaySide);
        return DynamicPricingMath.currentUnitPrice(basePrice, dec, entry.dynamicPricing, sign, vol, marketMult);
    }

    /** 计算从指定起始交易量开始连续交易 {@code units} 次时的精确总金额。 */
    public static double totalCurrencyAmount(ShopEntry entry, String currencyId, double basePrice,
                                             boolean isPaySide, long startVolume, int units) {
        return totalCurrencyAmount(entry, currencyId, basePrice, isPaySide, startVolume, units, 1.0D);
    }

    public static double totalCurrencyAmount(ShopEntry entry, String currencyId, double basePrice,
                                             boolean isPaySide, long startVolume, int units, double marketMultiplier) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        DynamicPricing dp = entry == null ? null : entry.dynamicPricing;
        if (dp == null || !dp.isActive()) {
            return com.qshop.api.CurrencyMath.multiply(basePrice, units, dec);
        }
        int sign = dp.effectiveSign(isPaySide);
        return DynamicPricingMath.totalAmount(basePrice, dec, dp, sign,
                startVolume, units, volumePerUnit(entry), marketMultiplier);
    }

    /** 计算在余额限制下结合动态价格最多可支付多少个交易单位。 */
    public static int maxAffordableUnits(ShopEntry entry, String currencyId, double balance,
                                         double basePrice, long startVolume, int maxCap) {
        return maxAffordableUnits(entry, currencyId, balance, basePrice, startVolume, maxCap, 1.0D);
    }

    public static int maxAffordableUnits(ShopEntry entry, String currencyId, double balance,
                                         double basePrice, long startVolume, int maxCap, double marketMultiplier) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        DynamicPricing dp = entry == null ? null : entry.dynamicPricing;
        if (dp == null || !dp.isActive()) {
            long plain = com.qshop.api.CurrencyMath.maxAffordableUnits(balance, basePrice);
            return (int) Math.min(maxCap, Math.min(plain, Integer.MAX_VALUE));
        }
        int sign = dp.effectiveSign(true);
        return DynamicPricingMath.maxAffordableUnits(balance, basePrice, dec, dp, sign,
                startVolume, volumePerUnit(entry), maxCap, marketMultiplier);
    }

    /** 重置单条交易条目的全服 + 在线玩家动态价格交易量与随机行情,并推送刷新。 */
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
        data.marketPrices.reset(key);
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

    /** 重置整个子商店(该子商店内全部条目)的全服 + 在线玩家动态价格交易量与随机行情,并推送刷新。 */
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
            data.marketPrices.reset(key);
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

    /** 重置整个商店(所有子商店条目)的全服 + 在线玩家动态价格交易量与随机行情,并推送刷新。 */
    public static void resetShop(MinecraftServer server, Shop shop) {
        if (server == null || shop == null) {
            return;
        }
        String prefix = shop.id + "|";
        QShopSavedData data = QShopSavedData.get(server);
        data.dynamicVolumes.removePrefix(prefix);
        data.marketPrices.resetPrefix(prefix);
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
