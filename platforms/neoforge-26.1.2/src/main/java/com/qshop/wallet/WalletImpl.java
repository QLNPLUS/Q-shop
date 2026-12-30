package com.qshop.wallet;

import com.qshop.api.CurrencyMath;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.PurchaseCounts;
import com.qshop.data.VolumeCounts;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.util.ValueIOSerializable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 钱包实现,可序列化为 NBT。
 */
public class WalletImpl implements IWallet, ValueIOSerializable {

    private final Map<String, Double> currencies = new LinkedHashMap<>();
    private final PurchaseCounts limits = new PurchaseCounts();
    private final VolumeCounts dynamicVolumes = new VolumeCounts();

    @Override
    public double getBalance(String currencyId) {
        return currencies.getOrDefault(currencyId, 0D);
    }

    @Override
    public void setBalance(String currencyId, double amount) {
        double normalized = CurrencyMath.round(amount, CurrencyRegistry.decimalsOf(currencyId));
        if (normalized <= CurrencyMath.EPSILON) {
            currencies.remove(currencyId);
        } else {
            currencies.put(currencyId, normalized);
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
        return limits.getCount(key, period);
    }

    @Override
    public void addLimitCount(String key, int amount, String period) {
        limits.addCount(key, amount, period);
    }

    @Override
    public void clearLimitCount(String key) {
        limits.remove(key);
    }

    @Override
    public long getDynamicVolume(String key, String period) {
        return dynamicVolumes.getVolume(key, period);
    }

    @Override
    public void addDynamicVolume(String key, long amount, String period) {
        dynamicVolumes.addVolume(key, amount, period);
    }

    @Override
    public void clearDynamicVolume(String key) {
        dynamicVolumes.remove(key);
    }

    @Override
    public void clearDynamicVolumesWithPrefix(String prefix) {
        dynamicVolumes.removePrefix(prefix);
    }

    @Override
    public void copyFrom(IWallet other) {
        currencies.clear();
        currencies.putAll(other.snapshot());
        if (other instanceof WalletImpl w) {
            limits.deserialize(w.limits.serialize());
            dynamicVolumes.deserialize(w.dynamicVolumes.serialize());
        }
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
        if (tag.contains("currencies")) {
            CompoundTag cur = tag.getCompoundOrEmpty("currencies");
            for (String key : cur.keySet()) {
                currencies.put(key, cur.getDoubleOr(key, 0D));
            }
        }
        if (tag.contains("limits")) {
            limits.deserialize(tag.getCompoundOrEmpty("limits"));
        }
        if (tag.contains("dynamic_volumes")) {
            dynamicVolumes.deserialize(tag.getCompoundOrEmpty("dynamic_volumes"));
        }
    }

    @Override
    public void serialize(ValueOutput output) {
        CompoundTag tag = serializeNBT();
        output.store("currencies", CompoundTag.CODEC, tag.getCompoundOrEmpty("currencies"));
        output.store("limits", CompoundTag.CODEC, tag.getCompoundOrEmpty("limits"));
        output.store("dynamic_volumes", CompoundTag.CODEC, tag.getCompoundOrEmpty("dynamic_volumes"));
    }

    @Override
    public void deserialize(ValueInput input) {
        CompoundTag tag = new CompoundTag();
        input.read("currencies", CompoundTag.CODEC).ifPresent(value -> tag.put("currencies", value));
        input.read("limits", CompoundTag.CODEC).ifPresent(value -> tag.put("limits", value));
        input.read("dynamic_volumes", CompoundTag.CODEC).ifPresent(value -> tag.put("dynamic_volumes", value));
        deserializeNBT(tag);
    }
}
