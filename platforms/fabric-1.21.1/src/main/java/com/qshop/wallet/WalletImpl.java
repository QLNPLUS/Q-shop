package com.qshop.wallet;

import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.api.CurrencyMath;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.PurchaseCounts;
import com.qshop.data.VolumeCounts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 钱包实现,可序列化为 NBT。
 */
public class WalletImpl implements IWallet {

    private final Map<String, Double> currencies = new LinkedHashMap<>();
    private final PurchaseCounts limits = new PurchaseCounts();
    private final VolumeCounts dynamicVolumes = new VolumeCounts();
    private final Runnable dirty;

    public WalletImpl() {
        this(() -> {});
    }

    WalletImpl(Runnable dirty) {
        this.dirty = Objects.requireNonNull(dirty, "dirty");
    }

    boolean hasRecords() {
        return !currencies.isEmpty() || !limits.isEmpty() || !dynamicVolumes.isEmpty();
    }

    @Override
    public double getBalance(String currencyId) {
        return currencies.getOrDefault(currencyId, 0D);
    }

    @Override
    public void setBalance(String currencyId, double amount) {
        if (CobbleDollarsCompat.owns(currencyId)) return;
        double normalized = CurrencyMath.round(amount, CurrencyRegistry.decimalsOf(currencyId));
        if (normalized <= CurrencyMath.EPSILON) {
            if (currencies.remove(currencyId) != null) dirty.run();
        } else {
            Double previous = currencies.put(currencyId, normalized);
            if (previous == null || Double.compare(previous, normalized) != 0) dirty.run();
        }
    }

    @Override
    public double add(String currencyId, double amount) {
        double next = CurrencyMath.add(getBalance(currencyId), amount, CurrencyRegistry.decimalsOf(currencyId));
        setBalance(currencyId, next);
        return getBalance(currencyId);
    }

    @Override
    public boolean take(String currencyId, double amount) {
        if (CobbleDollarsCompat.owns(currencyId)) return false;
        double balance = getBalance(currencyId);
        if (!CurrencyMath.hasAtLeast(balance, amount)) {
            return false;
        }
        double next = CurrencyMath.subtract(balance, amount, CurrencyRegistry.decimalsOf(currencyId));
        setBalance(currencyId, next);
        return true;
    }

    @Override
    public boolean has(String currencyId, double amount) {
        return CurrencyMath.hasAtLeast(getBalance(currencyId), amount);
    }

    @Override
    public Map<String, Double> snapshot() {
        return new LinkedHashMap<>(currencies);
    }

    @Override
    public int getLimitCount(String key, String period) {
        return limits.getCount(key, period, dirty);
    }

    @Override
    public void addLimitCount(String key, int amount, String period) {
        limits.addCount(key, amount, period);
        dirty.run();
    }

    @Override
    public void clearLimitCount(String key) {
        if (limits.remove(key)) dirty.run();
    }

    @Override
    public long getDynamicVolume(String key, String period) {
        return dynamicVolumes.getVolume(key, period, dirty);
    }

    @Override
    public void addDynamicVolume(String key, long amount, String period) {
        if (amount <= 0L) return;
        dynamicVolumes.addVolume(key, amount, period);
        dirty.run();
    }

    @Override
    public void clearDynamicVolume(String key) {
        if (dynamicVolumes.remove(key)) dirty.run();
    }

    @Override
    public void clearDynamicVolumesWithPrefix(String prefix) {
        if (dynamicVolumes.removePrefix(prefix) > 0) dirty.run();
    }

    @Override
    public void copyFrom(IWallet other) {
        if (other == this) return;
        currencies.clear();
        currencies.putAll(other.snapshot());
        if (other instanceof WalletImpl w) {
            limits.deserialize(w.limits.serialize());
            dynamicVolumes.deserialize(w.dynamicVolumes.serialize());
        }
        dirty.run();
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        CompoundTag cur = new CompoundTag();
        for (Map.Entry<String, Double> kv : currencies.entrySet()) {
            cur.putDouble(kv.getKey(), kv.getValue());
        }
        tag.put("currencies", cur);
        tag.put("limits", limits.serialize());
        tag.put("dynamic_volumes", dynamicVolumes.serialize());
        return tag;
    }

    public void deserializeNBT(CompoundTag tag) {
        currencies.clear();
        CompoundTag cur = tag.getCompound("currencies");
        for (String key : cur.getAllKeys()) {
            if (key.isBlank() || !cur.contains(key, Tag.TAG_DOUBLE)) continue;
            double amount = cur.getDouble(key);
            if (Double.isFinite(amount) && amount > CurrencyMath.EPSILON) currencies.put(key, amount);
        }
        limits.deserialize(tag.getCompound("limits"));
        dynamicVolumes.deserialize(tag.getCompound("dynamic_volumes"));
    }
}
