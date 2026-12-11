package com.qshop.data;

import com.qshop.api.RandomMarketEngine;
import com.qshop.market.EntryMarketRuntime;
import net.minecraft.nbt.*;
import java.util.*;

/** Separate, opt-in per-entry random market state: legacy curves remain untouched. */
public final class EntryMarkets {
    public static final class Entry {
        public String signature;
        public RandomMarketEngine.State state;
        public final List<Double> history = new ArrayList<>();
        public int lastWorkTick;
        public boolean workTickSet;
        public boolean announce; // transient: publish a completed catch-up even if a query advanced first
        public Entry(String signature, long bucket, double baseline) {
            this.signature = signature;
            this.state = new RandomMarketEngine.State(bucket, baseline);
        }
        public void point(double v) {
            if (Double.isFinite(v) && v > 0) {
                history.add(v);
                if (history.size() > MarketPriceHistory.MAX_HISTORY) history.remove(0);
            }
        }
        public void currentPoint(double v) {
            if (history.isEmpty()) point(v); else history.set(history.size()-1, v);
        }
    }
    private final Map<String, Entry> entries = new HashMap<>();
    public Entry get(String key) { return entries.get(key); }
    public void put(String key, Entry e) { entries.put(key,e); }
    public boolean remove(String key) { return entries.remove(key) != null; }
    public void removeShop(String shopId) { entries.keySet().removeIf(k -> k.startsWith(shopId.length()+":"+shopId)); }
    // Length-prefix avoids a script-provided id containing a separator aliasing another entry.
    public static String key(String shop, String uuid) { return shop.length()+":"+shop+uuid; }

    public CompoundTag serialize() {
        CompoundTag all = new CompoundTag();
        entries.forEach((key,e) -> {
            var s = e.state;
            CompoundTag t = new CompoundTag();
            t.putString("rule",e.signature); t.putLong("bucket",s.bucket); t.putLong("units",s.periodUnits);
            t.putInt("idle",s.idlePeriods); t.putDouble("base",s.baseline); t.putDouble("offset",s.logOffset);
            ListTag q = new ListTag(), h = new ListTag();
            for(double v : s.pending) q.add(DoubleTag.valueOf(v));
            for(double v : e.history) h.add(DoubleTag.valueOf(v));
            t.put("queue",q); t.put("history",h); all.put(key,t);
        });
        return all;
    }
    public void deserialize(CompoundTag all) {
        entries.clear();
        for(String key : all.getAllKeys()) {
            CompoundTag t = all.getCompound(key);
            if (!t.contains("bucket",Tag.TAG_LONG) || !t.contains("base",Tag.TAG_DOUBLE)) continue;
            long bucket = t.getLong("bucket");
            double base = t.getDouble("base"), offset = t.getDouble("offset");
            if (!EntryMarketRuntime.validPersistedBase(base, offset)) continue;
            Entry e = new Entry(t.getString("rule"), bucket, base);
            var s = e.state;
            EntryMarketRuntime.restoreScalars(s, t.getLong("units"), t.getInt("idle"), offset);
            ListTag q = t.getList("queue",Tag.TAG_DOUBLE), h = t.getList("history",Tag.TAG_DOUBLE);
            EntryMarketRuntime.restoreQueue(s, q.size(), q::getDouble);
            EntryMarketRuntime.restoreHistory(h.size(), MarketPriceHistory.MAX_HISTORY, h::getDouble, e::point);
            entries.put(key,e);
        }
    }
}
