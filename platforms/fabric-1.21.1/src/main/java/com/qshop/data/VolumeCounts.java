package com.qshop.data;

import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 按周期键统计的动态价格累计交易量(使用 long 防溢出)。
 * 周期键变化(如跨日/跨周/跨月)时自动归零。
 */
public class VolumeCounts {

    public static class Entry {
        public long volume = 0L;
        public String period = "all";
    }

    private final Map<String, Entry> map = new HashMap<>();

    /** 读取交易量;若存储的周期与当前周期不同,自动清零并更新 */
    public long getVolume(String key, String period) {
        return getVolume(key, period, null);
    }

    /** Invoke the wallet dirty hook only when a read actually resets a recorded period. */
    public long getVolume(String key, String period, Runnable onRollover) {
        Entry en = map.get(key);
        if (en == null) {
            return 0L;
        }
        if (!en.period.equals(period)) {
            en.volume = 0L;
            en.period = period;
            if (onRollover != null) onRollover.run();
            return 0L;
        }
        return en.volume;
    }

    public void addVolume(String key, long amount, String period) {
        if (amount <= 0L) {
            return;
        }
        Entry en = map.computeIfAbsent(key, k -> new Entry());
        if (!en.period.equals(period)) {
            en.volume = 0L;
            en.period = period;
        }
        en.volume = Long.MAX_VALUE - en.volume < amount ? Long.MAX_VALUE : en.volume + amount;
    }

    /** 删除指定键的全部交易量(含所有周期);返回是否存在 */
    public boolean remove(String key) {
        return map.remove(key) != null;
    }

    /** 删除所有以指定前缀开头的键(用于清空整个商店的动态价格交易量);返回删除数量 */
    public int removePrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return 0;
        }
        int removed = 0;
        Iterator<String> it = map.keySet().iterator();
        while (it.hasNext()) {
            if (it.next().startsWith(prefix)) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public boolean isEmpty() {
        return map.isEmpty();
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<String, Entry> kv : map.entrySet()) {
            CompoundTag en = new CompoundTag();
            en.putLong("volume", kv.getValue().volume);
            en.putString("period", kv.getValue().period);
            tag.put(kv.getKey(), en);
        }
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        map.clear();
        for (String key : tag.getAllKeys()) {
            CompoundTag en = tag.getCompound(key);
            Entry e = new Entry();
            e.volume = en.getLong("volume");
            e.period = en.getString("period");
            map.put(key, e);
        }
    }
}
