package com.qshop.compat;

import com.qshop.QShopMod;
import com.qshop.api.CurrencyService;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.shop.ShopEntry;
import com.qshop.net.QShopNetwork;
import com.qshop.net.SyncWalletPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Optional server-side bridge used by the dedicated 1.20.1 and Fabric 1.21.1 builds.
 * The only persistent balance is CobbleDollars' native player balance.
 */
public final class CobbleDollarsCompat {
    public static final String ID = "cobbledollars_native";
    private static final long MAX_EXACT = CobbleDollarsPlatform.MAX_EXACT;
    private static final BigInteger MAX = BigInteger.valueOf(MAX_EXACT);

    private static volatile Access access;
    private static final Set<UUID> dirty = new HashSet<>();
    private static final Map<UUID, ArrayDeque<LegacyMutation>> legacyMutations = new HashMap<>();
    private static final Set<UUID> writing = new HashSet<>();

    private CobbleDollarsCompat() {}

    public static boolean owns(String currencyId) {
        return ID.equals(currencyId);
    }

    /** Gate the legacy Requester path before it can handle inventories or execute commands. */
    public static boolean requesterEligible(ServerPlayer owner, ShopEntry entry) {
        var nativeLegs = java.util.stream.Stream.concat(entry.effectivePayCurrencies().stream(),
                entry.effectiveRewardCurrencies().stream()).filter(leg -> owns(leg.currencyId())).toList();
        if (nativeLegs.isEmpty()) return true;
        return owner != null && CurrencyRegistry.get(ID) != null && Double.isFinite(balance(owner))
                && nativeLegs.stream().allMatch(leg -> exact(leg.amount()));
    }

    public static boolean available() {
        return access != null;
    }

    public static void initialize() {
        shutdown();
        if (!com.qshop.config.QShopCommonConfig.cobbleDollarsEnabled()) return;
        var version = CobbleDollarsPlatform.installedVersion();
        if (!CobbleDollarsPlatform.SUPPORTED_VERSION.equals(version)) {
            QShopMod.LOGGER.warn("QShop: {} is unavailable; expected CobbleDollars {}, found {}",
                    ID, CobbleDollarsPlatform.SUPPORTED_VERSION, version.isEmpty() ? "none" : version);
            return;
        }
        if (CurrencyRegistry.hasCobbleDollarsCollision()) {
            QShopMod.LOGGER.error("QShop: local currency {} collides with the reserved external ID; file left unchanged", ID);
            return;
        }
        try {
            Class<?> api = Class.forName(CobbleDollarsPlatform.PLAYER_INTERFACE);
            Field data = Player.class.getDeclaredField(CobbleDollarsPlatform.WALLET_FIELD);
            data.setAccessible(true);
            var key = (EntityDataAccessor<?>) data.get(null);
            if (key == null || !api.isAssignableFrom(Player.class)) {
                throw new IllegalStateException("Missing CobbleDollars player wallet");
            }
            Method read = api.getMethod(CobbleDollarsPlatform.GETTER);
            Class<?> amountType = CobbleDollarsPlatform.AMOUNT_TYPE;
            Method write = api.getMethod(CobbleDollarsPlatform.SETTER, amountType);
            if (read.getReturnType() != amountType || write.getReturnType() != void.class) {
                throw new IllegalStateException("Unexpected CobbleDollars native method signature");
            }
            access = new Access(read, write, key);
            QShopMod.LOGGER.info("QShop: registered {} against CobbleDollars {}", ID, version);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            QShopMod.LOGGER.error("QShop: rejected unsupported CobbleDollars API; external trades remain disabled", error);
        }
    }

    public static void shutdown() {
        access = null;
        dirty.clear();
        legacyMutations.clear();
        writing.clear();
    }

    public static void onBalanceDataChanged(ServerPlayer player, EntityDataAccessor<?> key) {
        Access current = access;
        if (current == null || current.key() != key || player.getServer() == null
                || !player.getServer().isSameThread()) return;
        UUID owner = player.getUUID();
        if (!writing.contains(owner)) legacyMutations.remove(owner);
        dirty.add(owner);
    }

    /** Flushes only players whose native balance actually changed, not a polling scan. */
    public static void flush(MinecraftServer server) {
        if (!dirty.isEmpty()) {
            var pending = Set.copyOf(dirty);
            dirty.clear();
            for (UUID uuid : pending) {
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player != null) {
                    QShopNetwork.sendToPlayer(player, new SyncWalletPacket(CurrencyService.INSTANCE.snapshot(player)));
                }
            }
        }
        legacyMutations.clear();
    }

    public static double balance(ServerPlayer player) {
        BigInteger value = nativeBalance(player);
        return isSafe(value) ? value.doubleValue() : Double.NaN;
    }

    public static boolean exact(double amount) {
        return Double.isFinite(amount) && amount >= 0D && amount <= MAX_EXACT && amount == Math.rint(amount);
    }

    /** Legacy API uses zero as the unavailable read sentinel, never as a substitute wallet. */
    public static double legacyBalance(ServerPlayer player) {
        double value = balance(player);
        return Double.isFinite(value) ? value : 0D;
    }

    public static boolean canSettle(double balance, double debit, double credit) {
        if (!exact(balance) || !exact(debit) || !exact(credit) || balance < debit) return false;
        return (long) balance - (long) debit + (long) credit <= (long) MAX_EXACT;
    }

    public record Mutation(boolean applied, double before, double after) {}

    public static Mutation change(ServerPlayer player, double amount, char operation,
                                  ResourceLocation source, boolean notify) {
        BigInteger before = nativeBalance(player);
        if (!isSafe(before) || !exact(amount) || !canWrite(player)) {
            double old = isSafe(before) ? before.doubleValue() : 0D;
            return new Mutation(false, old, old);
        }
        BigInteger units = BigInteger.valueOf((long) amount);
        BigInteger after;
        if (operation == '=') {
            if (!notify && !CurrencyService.SOURCE_COMMAND.equals(source)) {
                return rollbackLegacy(player, before, units, source);
            }
            after = units;
        } else {
            after = operation == '+' ? before.add(units) : before.subtract(units);
        }
        if (!isSafe(after) || !write(player, before, after)) {
            return new Mutation(false, before.doubleValue(), before.doubleValue());
        }
        UUID owner = player.getUUID();
        if (operation == '=' || notify || source == null) {
            legacyMutations.remove(owner);
        } else if (!before.equals(after)) {
            var receipts = legacyMutations.computeIfAbsent(owner, ignored -> new ArrayDeque<>());
            if (receipts.size() >= 32) receipts.removeFirst();
            receipts.addLast(new LegacyMutation(source, before, after));
        }
        return new Mutation(true, before.doubleValue(), after.doubleValue());
    }

    private static Mutation rollbackLegacy(ServerPlayer player, BigInteger current, BigInteger target,
                                           ResourceLocation source) {
        if (current.equals(target)) return new Mutation(true, current.doubleValue(), current.doubleValue());
        var receipts = legacyMutations.get(player.getUUID());
        if (receipts != null && !receipts.isEmpty()) {
            int count = 0;
            BigInteger cursor = current;
            for (var it = receipts.descendingIterator(); it.hasNext();) {
                var entry = it.next();
                if (!entry.source().equals(source) || !entry.after().equals(cursor)) break;
                cursor = entry.before();
                count++;
                if (!cursor.equals(target)) continue;
                if (write(player, current, target)) {
                    while (count-- > 0) receipts.removeLast();
                    return new Mutation(true, current.doubleValue(), target.doubleValue());
                }
                break;
            }
        }
        QShopMod.LOGGER.warn("QShop: refused unmatched external balance rollback for {} from {}", player.getUUID(), source);
        return new Mutation(false, current.doubleValue(), current.doubleValue());
    }

    private static boolean canWrite(ServerPlayer player) {
        return player != null && player.getServer() != null && player.getServer().isSameThread()
                && player.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static BigInteger nativeBalance(ServerPlayer player) {
        Access api = access;
        if (api == null || player == null || player.getServer() == null || !player.getServer().isSameThread()) return null;
        try {
            Object amount = api.read().invoke(player);
            return amount instanceof Integer value ? BigInteger.valueOf(value) : (BigInteger) amount;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            QShopMod.LOGGER.error("QShop: could not read native CobbleDollars for {}", player.getUUID(), error);
            return null;
        }
    }

    private static boolean isSafe(BigInteger amount) {
        return amount != null && amount.signum() >= 0 && amount.compareTo(MAX) <= 0;
    }

    private static boolean write(ServerPlayer player, BigInteger before, BigInteger after) {
        if (before.equals(after)) return true;
        Access api = access;
        if (api == null) return false;
        UUID owner = player.getUUID();
        writing.add(owner);
        try {
            Object amount = CobbleDollarsPlatform.AMOUNT_TYPE == int.class ? Integer.valueOf(after.intValueExact()) : after;
            api.write().invoke(player, amount);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            QShopMod.LOGGER.error("QShop: native CobbleDollars write raised an exception for {}", owner, error);
        } finally {
            writing.remove(owner);
        }
        // Never report success from a setter return alone.
        if (after.equals(nativeBalance(player))) {
            dirty.add(owner);
            return true;
        }
        QShopMod.LOGGER.error("QShop: native CobbleDollars write was not confirmed for {}", owner);
        return false;
    }

    private record Access(Method read, Method write, EntityDataAccessor<?> key) {}
    private record LegacyMutation(ResourceLocation source, BigInteger before, BigInteger after) {}
}
