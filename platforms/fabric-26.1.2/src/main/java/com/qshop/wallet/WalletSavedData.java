package com.qshop.wallet;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Fabric's server-thread wallet store. One ledger belongs to the overworld of one
 * server save; a UUID is independent of a live player object or dimension.
 * It never reads or writes vanilla playerdata or another loader's attachments.
 */
public final class WalletSavedData extends SavedData {
    public static final String DATA_ID = "qshop_wallets";
    private static final String WALLETS_KEY = "wallets";
    // Vanilla requires a data-fixer category. Our own keys are outside command storage's contents.
    // Persistence coverage is same-Minecraft/same-loader only.
    private static final Codec<WalletSavedData> CODEC = CompoundTag.CODEC.xmap(WalletSavedData::load, WalletSavedData::saveTag);
    private static final SavedDataType<WalletSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("qshop", DATA_ID), WalletSavedData::new, CODEC, net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<UUID, WalletImpl> wallets = new LinkedHashMap<>();

    public static WalletSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(TYPE);
    }

    /** Read an existing Fabric ledger without initializing a new one. */
    public static WalletSavedData getIfPresent(MinecraftServer server) {
        return server.overworld().getDataStorage().get(TYPE);
    }

    /** Returns null for a UUID not initialized in this ledger. */
    public WalletImpl find(UUID uuid) {
        return wallets.get(Objects.requireNonNull(uuid, "uuid"));
    }

    /** An empty account is lazy, and does not by itself dirty or enlarge the persisted ledger. */
    public WalletImpl getOrCreate(UUID uuid) {
        return wallets.computeIfAbsent(Objects.requireNonNull(uuid, "uuid"), key -> new WalletImpl(this::setDirty));
    }

    public void clearLimitCountsForAll(String key) {
        wallets.values().forEach(wallet -> wallet.clearLimitCount(key));
    }

    public static WalletSavedData load(CompoundTag tag) {
        WalletSavedData data = new WalletSavedData();
        CompoundTag saved = tag.getCompoundOrEmpty(WALLETS_KEY);
        for (String key : saved.keySet()) {
            if (!(saved.get(key) instanceof CompoundTag)) continue;
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException invalid) {
                continue;
            }
            if (!uuid.toString().equals(key)) continue;
            WalletImpl wallet = new WalletImpl(data::setDirty);
            wallet.deserializeNBT(saved.getCompoundOrEmpty(key));
            if (wallet.hasRecords()) data.wallets.put(uuid, wallet);
        }
        return data;
    }

    private CompoundTag saveTag() {
        var tag = new CompoundTag();
        CompoundTag saved = new CompoundTag();
        wallets.forEach((uuid, wallet) -> {
            if (wallet.hasRecords()) saved.put(uuid.toString(), wallet.serializeNBT());
        });
        tag.put(WALLETS_KEY, saved);
        return tag;
    }
}
