package com.qshop.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 动态价格的当前随机市场倍率与历史走势点(最多保留 {@link #MAX_HISTORY} 个点),
 * 保存在世界存档数据 {@link QShopSavedData} 中。
 */
public class MarketPriceHistory {

    public static final int MAX_HISTORY = 24;

    public static class State {
        public double currentMultiplier = 1.0D;
        public long lastBucket = Long.MIN_VALUE;
        public long resetEpoch = 0L;
        public final List<Double> history = new ArrayList<>();

        public void appendPoint(double mult) {
            if (!Double.isFinite(mult) || mult <= 0D) {
                return;
            }
            history.add(mult);
            while (history.size() > MAX_HISTORY) {
                history.remove(0);
            }
        }
    }

    private final Map<String, State> map = new HashMap<>();

    public State get(String key) {
        return map.get(key);
    }

    public State getOrCreate(String key) {
        return map.computeIfAbsent(key, k -> new State());
    }

    /** 记录一条全服历史价格倍率点(供走势图绘制)。 */
    public void recordPoint(String key, double multiplier) {
        State st = getOrCreate(key);
        if (st.history.isEmpty() && Math.abs(multiplier - 1.0D) > 1e-4D) {
            st.appendPoint(1.0D);
        }
        st.currentMultiplier = multiplier;
        st.appendPoint(multiplier);
    }

    /** 重置单条目的随机行情与历史走势(递增 resetEpoch 以便重新摇号)。 */
    public boolean reset(String key) {
        State existing = map.get(key);
        if (existing == null) {
            return false;
        }
        existing.currentMultiplier = 1.0D;
        existing.lastBucket = Long.MIN_VALUE;
        existing.resetEpoch++;
        existing.history.clear();
        return true;
    }

    public int resetPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return 0;
        }
        int count = 0;
        Iterator<Map.Entry<String, State>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, State> kv = it.next();
            if (kv.getKey().startsWith(prefix)) {
                kv.getValue().currentMultiplier = 1.0D;
                kv.getValue().lastBucket = Long.MIN_VALUE;
                kv.getValue().resetEpoch++;
                kv.getValue().history.clear();
                count++;
            }
        }
        return count;
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<String, State> kv : map.entrySet()) {
            State st = kv.getValue();
            CompoundTag en = new CompoundTag();
            en.putDouble("mult", st.currentMultiplier);
            en.putLong("bucket", st.lastBucket);
            en.putLong("epoch", st.resetEpoch);
            ListTag list = new ListTag();
            for (double v : st.history) {
                list.add(DoubleTag.valueOf(v));
            }
            en.put("history", list);
            tag.put(kv.getKey(), en);
        }
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        map.clear();
        for (String key : tag.getAllKeys()) {
            CompoundTag en = tag.getCompound(key);
            State st = new State();
            double mult = en.contains("mult") ? en.getDouble("mult") : 1.0D;
            st.currentMultiplier = Double.isFinite(mult) && mult > 0D ? mult : 1.0D;
            st.lastBucket = en.contains("bucket") ? en.getLong("bucket") : Long.MIN_VALUE;
            st.resetEpoch = en.getLong("epoch");
            ListTag list = en.getList("history", Tag.TAG_DOUBLE);
            for (int i = 0; i < list.size(); i++) {
                double v = list.getDouble(i);
                if (Double.isFinite(v) && v > 0D) {
                    st.appendPoint(v);
                }
            }
            map.put(key, st);
        }
    }
}
