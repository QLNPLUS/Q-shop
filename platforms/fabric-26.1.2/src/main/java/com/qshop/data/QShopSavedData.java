package com.qshop.data;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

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
    private static final Codec<QShopSavedData> CODEC = CompoundTag.CODEC.xmap(
            QShopSavedData::load,
            QShopSavedData::saveTag);
    private static final SavedDataType<QShopSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("qshop", "qshop_data"),
            QShopSavedData::new,
            CODEC, net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public static QShopSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(TYPE);
    }

    /** Discovery must not create a market/stock ledger. */
    public static QShopSavedData getIfPresent(MinecraftServer server) {
        return server.overworld().getDataStorage().get(TYPE);
    }

    public static QShopSavedData load(CompoundTag tag) {
        QShopSavedData data = new QShopSavedData();
        if (tag.contains("global")) {
            data.globalCounts.deserialize(tag.getCompoundOrEmpty("global"));
        }
        if (tag.contains("dynamic_volumes")) {
            data.dynamicVolumes.deserialize(tag.getCompoundOrEmpty("dynamic_volumes"));
        }
        if (tag.contains("market_prices")) {
            data.marketPrices.deserialize(tag.getCompoundOrEmpty("market_prices"));
        }
        if (tag.contains("entry_markets_v2")) data.entryMarkets.deserialize(tag.getCompoundOrEmpty("entry_markets_v2"));
        if (tag.contains("linked_markets_v1")) data.linkedMarkets.deserialize(tag.getStringOr("linked_markets_v1", ""));
        return data;
    }

    private CompoundTag saveTag() {
        CompoundTag tag = new CompoundTag();
        tag.put("global", globalCounts.serialize());
        tag.put("dynamic_volumes", dynamicVolumes.serialize());
        tag.put("market_prices", marketPrices.serialize());
        tag.put("entry_markets_v2", entryMarkets.serialize());
        if (!linkedMarkets.isEmpty()) tag.putString("linked_markets_v1", linkedMarkets.serialize());
        return tag;
    }

    /** Legacy helper retained for addons that used the old SavedData callback. */
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.merge(saveTag());
        return tag;
    }
}
