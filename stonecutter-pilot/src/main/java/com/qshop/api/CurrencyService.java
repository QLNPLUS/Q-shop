package com.qshop.api;

import com.qshop.currency.CurrencyRegistry;
import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.config.QShopCommonConfig;
import com.qshop.kubejs.QShopCurrencyEvents;
import com.qshop.net.QShopNetwork;
import com.qshop.net.SyncWalletPacket;
import com.qshop.wallet.IWallet;
import com.qshop.wallet.WalletSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-thread currency API for Fabric. An online player and their offline UUID
 * share one world-owned account. Offline changes never consult vanilla playerdata,
 * and do not send packets or invoke player-only optional integrations.
 */
public final class CurrencyService {
    public static final String API_VERSION = "1.3.0";
    public static final CurrencyService INSTANCE = new CurrencyService();

    public static final ResourceLocation SOURCE_API = source("api");
    public static final ResourceLocation SOURCE_TRADE = source("trade");
    public static final ResourceLocation SOURCE_COMMAND = source("command");
    public static final ResourceLocation SOURCE_FTB_REWARD = source("ftb_reward");
    public static final ResourceLocation SOURCE_FTB_TASK = source("ftb_task");
    public static final ResourceLocation SOURCE_KUBEJS = source("kubejs");
    public static final ResourceLocation SOURCE_DEATH = source("death");

    private CurrencyService() {}

    private static ResourceLocation source(String name) {
        //? if >=1.21 {
        /*return ResourceLocation.fromNamespaceAndPath("qshop", name);
        *///?} else {
        return new ResourceLocation("qshop", name);
        //?}
    }

    /** Access the native account for server-side trade, limit and market bookkeeping. */
    public IWallet getWallet(MinecraftServer server, UUID playerUuid) {
        validateServerAndUuid(server, playerUuid);
        return WalletSavedData.get(server).getOrCreate(playerUuid);
    }

    @Nullable
    public IWallet getWallet(@Nullable ServerPlayer player) {
        if (player == null) return null;
        MinecraftServer server = player.getServer();
        return server == null ? null : getWallet(server, player.getUUID());
    }

    public double getBalance(ServerPlayer player, String currencyId) {
        if (CobbleDollarsCompat.owns(currencyId)) return CobbleDollarsCompat.legacyBalance(player);
        IWallet wallet = onlineWallet(player, currencyId);
        return wallet == null ? 0D : wallet.getBalance(currencyId);
    }

    public double getBalance(MinecraftServer server, UUID playerUuid, String currencyId) {
        validateServerAndUuid(server, playerUuid);
        if (invalid(currencyId)) return 0D;
        if (CobbleDollarsCompat.owns(currencyId)) {
            return getBalance(server.getPlayerList().getPlayer(playerUuid), currencyId);
        }
        IWallet wallet = WalletSavedData.get(server).find(playerUuid);
        return wallet == null ? 0D : wallet.getBalance(currencyId);
    }

    public int getLimitCount(MinecraftServer server, UUID playerUuid, String key, String period) {
        validateServerAndUuid(server, playerUuid);
        if (invalid(key) || invalid(period)) return 0;
        IWallet wallet = WalletSavedData.get(server).find(playerUuid);
        return wallet == null ? 0 : wallet.getLimitCount(key, period);
    }

    public boolean clearLimitCount(MinecraftServer server, UUID playerUuid, String key) {
        validateServerAndUuid(server, playerUuid);
        if (invalid(key)) return false;
        IWallet wallet = WalletSavedData.get(server).find(playerUuid);
        if (wallet == null) return false;
        wallet.clearLimitCount(key);
        return true;
    }

    public long getDynamicVolume(MinecraftServer server, UUID playerUuid, String key, String period) {
        validateServerAndUuid(server, playerUuid);
        if (invalid(key) || invalid(period)) return 0L;
        IWallet wallet = WalletSavedData.get(server).find(playerUuid);
        return wallet == null ? 0L : wallet.getDynamicVolume(key, period);
    }

    public void addDynamicVolume(MinecraftServer server, UUID playerUuid, String key, long amount, String period) {
        validateServerAndUuid(server, playerUuid);
        if (amount > 0L && !invalid(key) && !invalid(period)) {
            getWallet(server, playerUuid).addDynamicVolume(key, amount, period);
        }
    }

    public boolean clearDynamicVolume(MinecraftServer server, UUID playerUuid, String key) {
        validateServerAndUuid(server, playerUuid);
        if (invalid(key)) return false;
        IWallet wallet = WalletSavedData.get(server).find(playerUuid);
        if (wallet == null) return false;
        wallet.clearDynamicVolume(key);
        return true;
    }

    public double deposit(ServerPlayer player, String currencyId, double amount) {
        return deposit(player, currencyId, amount, SOURCE_API, null, true);
    }

    public double deposit(ServerPlayer player, String currencyId, double amount,
                          ResourceLocation source, @Nullable BlockPos sourcePos) {
        return deposit(player, currencyId, amount, source, sourcePos, true);
    }

    public double deposit(ServerPlayer player, String currencyId, double amount,
                          ResourceLocation source, @Nullable BlockPos sourcePos, boolean triggerEvent) {
        validateAmount(amount, "amount");
        if (CobbleDollarsCompat.owns(currencyId)) {
            var result = mutateExternal(player, amount, '+', source, sourcePos, triggerEvent);
            return result.applied() ? result.after() : Double.NaN;
        }
        IWallet wallet = onlineWallet(player, currencyId);
        return wallet == null ? 0D : credit(player, player.getUUID(), wallet, currencyId, amount,
                source, sourcePos, triggerEvent);
    }

    public double deposit(MinecraftServer server, UUID playerUuid, String currencyId, double amount) {
        return deposit(server, playerUuid, currencyId, amount, SOURCE_API, null, true);
    }

    public double deposit(MinecraftServer server, UUID playerUuid, String currencyId, double amount,
                          ResourceLocation source, @Nullable BlockPos sourcePos) {
        return deposit(server, playerUuid, currencyId, amount, source, sourcePos, true);
    }

    /** An offline positive credit can initialize the account before its first join. */
    public double deposit(MinecraftServer server, UUID playerUuid, String currencyId, double amount,
                          ResourceLocation source, @Nullable BlockPos sourcePos, boolean triggerEvent) {
        validateAmount(amount, "amount");
        validateServerAndUuid(server, playerUuid);
        if (invalid(currencyId)) return 0D;
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (CobbleDollarsCompat.owns(currencyId)) {
            if (online == null) return Double.NaN;
            return deposit(online, currencyId, amount, source, sourcePos, triggerEvent);
        }
        IWallet wallet = walletForWrite(server, playerUuid, online, amount);
        return wallet == null ? 0D : credit(online, playerUuid, wallet, currencyId, amount,
                source, sourcePos, triggerEvent);
    }

    public boolean withdraw(ServerPlayer player, String currencyId, double amount) {
        return withdraw(player, currencyId, amount, SOURCE_API, null, true);
    }

    public boolean withdraw(ServerPlayer player, String currencyId, double amount,
                            ResourceLocation source, @Nullable BlockPos sourcePos) {
        return withdraw(player, currencyId, amount, source, sourcePos, true);
    }

    public boolean withdraw(ServerPlayer player, String currencyId, double amount,
                            ResourceLocation source, @Nullable BlockPos sourcePos, boolean triggerEvent) {
        validateAmount(amount, "amount");
        if (CobbleDollarsCompat.owns(currencyId)) return mutateExternal(player, amount, '-', source, sourcePos, triggerEvent).applied();
        IWallet wallet = onlineWallet(player, currencyId);
        return wallet != null && debit(player, player.getUUID(), wallet, currencyId, amount,
                source, sourcePos, triggerEvent);
    }

    public boolean withdraw(MinecraftServer server, UUID playerUuid, String currencyId, double amount) {
        return withdraw(server, playerUuid, currencyId, amount, SOURCE_API, null, true);
    }

    public boolean withdraw(MinecraftServer server, UUID playerUuid, String currencyId, double amount,
                            ResourceLocation source, @Nullable BlockPos sourcePos) {
        return withdraw(server, playerUuid, currencyId, amount, source, sourcePos, true);
    }

    public boolean withdraw(MinecraftServer server, UUID playerUuid, String currencyId, double amount,
                            ResourceLocation source, @Nullable BlockPos sourcePos, boolean triggerEvent) {
        validateAmount(amount, "amount");
        validateServerAndUuid(server, playerUuid);
        if (invalid(currencyId)) return false;
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (CobbleDollarsCompat.owns(currencyId)) {
            if (online == null) return false;
            return withdraw(online, currencyId, amount, source, sourcePos, triggerEvent);
        }
        IWallet wallet = online == null ? WalletSavedData.get(server).find(playerUuid) : getWallet(server, playerUuid);
        return wallet != null && debit(online, playerUuid, wallet, currencyId, amount,
                source, sourcePos, triggerEvent);
    }

    public double set(ServerPlayer player, String currencyId, double amount) {
        return set(player, currencyId, amount, SOURCE_API, null, true);
    }

    public double set(ServerPlayer player, String currencyId, double amount,
                      ResourceLocation source, @Nullable BlockPos sourcePos) {
        return set(player, currencyId, amount, source, sourcePos, true);
    }

    public double set(ServerPlayer player, String currencyId, double amount,
                      ResourceLocation source, @Nullable BlockPos sourcePos, boolean triggerEvent) {
        validateAmount(amount, "balance");
        if (CobbleDollarsCompat.owns(currencyId)) return mutateExternal(player, amount, '=', source, sourcePos, triggerEvent).after();
        IWallet wallet = onlineWallet(player, currencyId);
        return wallet == null ? 0D : assign(player, player.getUUID(), wallet, currencyId, amount,
                source, sourcePos, triggerEvent);
    }

    public double set(MinecraftServer server, UUID playerUuid, String currencyId, double amount) {
        return set(server, playerUuid, currencyId, amount, SOURCE_API, null, true);
    }

    public double set(MinecraftServer server, UUID playerUuid, String currencyId, double amount,
                      ResourceLocation source, @Nullable BlockPos sourcePos) {
        return set(server, playerUuid, currencyId, amount, source, sourcePos, true);
    }

    public double set(MinecraftServer server, UUID playerUuid, String currencyId, double amount,
                      ResourceLocation source, @Nullable BlockPos sourcePos, boolean triggerEvent) {
        validateAmount(amount, "balance");
        validateServerAndUuid(server, playerUuid);
        if (invalid(currencyId)) return 0D;
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (CobbleDollarsCompat.owns(currencyId)) {
            if (online == null) return 0D;
            return set(online, currencyId, amount, source, sourcePos, triggerEvent);
        }
        IWallet wallet = walletForWrite(server, playerUuid, online, amount);
        return wallet == null ? 0D : assign(online, playerUuid, wallet, currencyId, amount,
                source, sourcePos, triggerEvent);
    }

    public Map<String, Double> snapshot(ServerPlayer player) {
        IWallet local = getWallet(player);
        Map<String, Double> balances = local == null ? new LinkedHashMap<>() : local.snapshot();
        balances.remove(CobbleDollarsCompat.ID);
        if (CurrencyRegistry.get(CobbleDollarsCompat.ID) != null) {
            balances.put(CobbleDollarsCompat.ID, CobbleDollarsCompat.balance(player));
        }
        return balances;
    }

    /** A definitive outcome for the built-in checkout without changing any existing addon signatures. */
    public boolean creditCobbleDollars(ServerPlayer player, double amount, ResourceLocation source,
                                      @Nullable BlockPos sourcePos, boolean triggerEvent) {
        return mutateExternal(player, amount, '+', source, sourcePos, triggerEvent).applied();
    }

    public boolean setCobbleDollars(ServerPlayer player, double amount, ResourceLocation source,
                                    @Nullable BlockPos sourcePos, boolean triggerEvent) {
        return mutateExternal(player, amount, '=', source, sourcePos, triggerEvent).applied();
    }

    // Fabric stages inventory changes first; notify listeners only after the item transaction commits.
    public CobbleDollarsCompat.Mutation stageCobbleDollarsCredit(ServerPlayer player, double amount,
                                                                 ResourceLocation source, @Nullable BlockPos sourcePos) {
        return mutateExternal(player, amount, '+', source, sourcePos, false);
    }

    public void publishCobbleDollarsCredit(ServerPlayer player, CobbleDollarsCompat.Mutation result,
                                           ResourceLocation source, @Nullable BlockPos sourcePos) {
        if (result != null && result.applied()) {
            finish(player, player.getUUID(), getWallet(player), CobbleDollarsCompat.ID, result.before(),
                    result.after(), source, sourcePos, true);
        }
    }

    private CobbleDollarsCompat.Mutation mutateExternal(ServerPlayer player, double amount, char operation,
                                                        ResourceLocation source, @Nullable BlockPos sourcePos,
                                                        boolean triggerEvent) {
        if (CurrencyRegistry.get(CobbleDollarsCompat.ID) == null) {
            return new CobbleDollarsCompat.Mutation(false, 0D, 0D);
        }
        var result = CobbleDollarsCompat.change(player, amount, operation, source, triggerEvent);
        if (result.applied() && triggerEvent) {
            finish(player, player.getUUID(), getWallet(player), CobbleDollarsCompat.ID, result.before(), result.after(),
                    source, sourcePos, true);
        }
        return result;
    }

    public void onPlayerJoin(ServerPlayer player) {
        syncWallet(player);
    }

    /** Fabric passes alive=true for non-death returns, including the End exit. */
    public void onPlayerRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive) {
        IWallet wallet = getWallet(newPlayer);
        if (wallet == null) return;
        if (!alive && oldPlayer != null && oldPlayer.getUUID().equals(newPlayer.getUUID())
                && QShopCommonConfig.loseCurrencyOnDeath()) {
            for (var entry : wallet.snapshot().entrySet()) {
                double retained = entry.getValue() * QShopCommonConfig.currencyRetention(entry.getKey());
                set(newPlayer, entry.getKey(), retained, SOURCE_DEATH, null);
            }
        }
        syncWallet(newPlayer);
    }

    public void syncWallet(ServerPlayer player) {
        IWallet wallet = getWallet(player);
        if (wallet != null) sendWallet(player, wallet);
    }

    private static void sendWallet(ServerPlayer player, IWallet wallet) {
        QShopNetwork.sendToPlayer(player, new SyncWalletPacket(INSTANCE.snapshot(player)));
    }

    @Nullable
    private IWallet walletForWrite(MinecraftServer server, UUID uuid, @Nullable ServerPlayer online, double amount) {
        // A no-op for an unknown offline UUID should not initialize a new account.
        return online == null && amount == 0D ? WalletSavedData.get(server).find(uuid) : getWallet(server, uuid);
    }

    @Nullable
    private IWallet onlineWallet(@Nullable ServerPlayer player, String currencyId) {
        return invalid(currencyId) ? null : getWallet(player);
    }

    private static double credit(@Nullable ServerPlayer player, UUID uuid, IWallet wallet,
                                 String currency, double amount, ResourceLocation source,
                                 @Nullable BlockPos sourcePos, boolean emit) {
        double before = wallet.getBalance(currency);
        wallet.add(currency, amount);
        double after = wallet.getBalance(currency);
        finish(player, uuid, wallet, currency, before, after, source, sourcePos, emit);
        return after;
    }

    private static boolean debit(@Nullable ServerPlayer player, UUID uuid, IWallet wallet,
                                 String currency, double amount, ResourceLocation source,
                                 @Nullable BlockPos sourcePos, boolean emit) {
        double before = wallet.getBalance(currency);
        if (!wallet.take(currency, amount)) return false;
        finish(player, uuid, wallet, currency, before, wallet.getBalance(currency), source, sourcePos, emit);
        return true;
    }

    private static double assign(@Nullable ServerPlayer player, UUID uuid, IWallet wallet,
                                  String currency, double amount, ResourceLocation source,
                                  @Nullable BlockPos sourcePos, boolean emit) {
        double before = wallet.getBalance(currency);
        wallet.setBalance(currency, amount);
        double after = wallet.getBalance(currency);
        finish(player, uuid, wallet, currency, before, after, source, sourcePos, emit);
        return after;
    }

    private static void finish(@Nullable ServerPlayer player, UUID uuid, IWallet wallet,
                               String currency, double before, double after, ResourceLocation source,
                               @Nullable BlockPos sourcePos, boolean emit) {
        if (player != null && !CobbleDollarsCompat.owns(currency)) sendWallet(player, wallet);
        if (!emit || Double.compare(before, after) == 0) return;
        ResourceLocation actualSource = source == null ? SOURCE_API : source;
        BlockPos actualPos = sourcePos == null ? null : sourcePos.immutable();
        CurrencyChangedEvent.EVENT.invoker().onCurrencyChanged(new CurrencyChangedEvent(
                player, uuid, currency, before, after, actualSource, actualPos));
        if (player != null) {
            QShopCurrencyEvents.post(player, currency, before, after, actualSource, actualPos);
        }
    }

    private static boolean invalid(String value) {
        return value == null || value.isBlank();
    }

    private static void validateAmount(double amount, String kind) {
        if (!Double.isFinite(amount) || amount < 0) {
            throw new IllegalArgumentException("Currency " + kind + " must be finite and non-negative");
        }
    }

    private static void validateServerAndUuid(MinecraftServer server, UUID playerUuid) {
        if (server == null) throw new IllegalArgumentException("MinecraftServer must not be null");
        if (playerUuid == null) throw new IllegalArgumentException("Player UUID must not be null");
    }
}
