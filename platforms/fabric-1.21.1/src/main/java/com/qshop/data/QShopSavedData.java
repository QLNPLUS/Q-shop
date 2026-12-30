package com.qshop.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 全服限购计数,保存在世界存档数据中(qshop_data)。
 */
public class QShopSavedData extends SavedData {

    public final com.qshop.market.LinkedMarketLedger linkedMarkets = new com.qshop.market.LinkedMarketLedger();
    public final EntryMarkets entryMarkets = new EntryMarkets();
    public final PurchaseCounts globalCounts = new PurchaseCounts();
    /** 全服动态价格累计交易量(long) */
    public final VolumeCounts dynamicVolumes = new VolumeCounts();
    /** 随机市场波动当前倍率与历史走势点 */
    public final MarketPriceHistory marketPrices = new MarketPriceHistory();
    // Vanilla requires a data-fixer category. Our own keys are outside command storage's contents.
    // Persistence coverage is same-Minecraft/same-loader only.
    private static final Factory<QShopSavedData> FACTORY = new Factory<>(
            QShopSavedData::new, (tag, provider) -> load(tag), DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public static QShopSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(FACTORY, "qshop_data");
    }

    /** A read-only catalog view must not create or dirty a world ledger. */
    public static QShopSavedData getIfPresent(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, "qshop_data");
    }

    public static QShopSavedData load(CompoundTag tag) {
        QShopSavedData data = new QShopSavedData();
        if (tag.contains("global")) {
            data.globalCounts.deserialize(tag.getCompound("global"));
        }
        if (tag.contains("dynamic_volumes")) {
            data.dynamicVolumes.deserialize(tag.getCompound("dynamic_volumes"));
        }
        if (tag.contains("market_prices")) {
            data.marketPrices.deserialize(tag.getCompound("market_prices"));
        }
        if (tag.contains("entry_markets_v2")) data.entryMarkets.deserialize(tag.getCompound("entry_markets_v2"));
        if (tag.contains("linked_markets_v1")) data.linkedMarkets.deserialize(tag.getString("linked_markets_v1"));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.put("global", globalCounts.serialize());
        tag.put("dynamic_volumes", dynamicVolumes.serialize());
        tag.put("market_prices", marketPrices.serialize());
        tag.put("entry_markets_v2", entryMarkets.serialize());
        if (!linkedMarkets.isEmpty()) tag.putString("linked_markets_v1", linkedMarkets.serialize());
        return tag;
    }
}
