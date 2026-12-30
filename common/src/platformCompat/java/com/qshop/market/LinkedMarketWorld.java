package com.qshop.market;

import com.mojang.logging.LogUtils;
import com.qshop.api.DynamicPricingMath;
import com.qshop.data.EntryMarkets;
import com.qshop.data.QShopSavedData;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryPricingRule;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopManager;
import com.qshop.trade.DynamicPricingService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Main-thread registry, index, quote snapshots and coalesced refresh for opt-in shared markets. */
public final class LinkedMarketWorld {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<MinecraftServer, Context> CONTEXTS = new WeakHashMap<>();
    private static final String NO_LINK = "";
    private static final int WORLD_CATCH_UP_BUDGET = 256;
    private static final ThreadLocal<Set<String>> GUARDS = ThreadLocal.withInitial(HashSet::new);

    private LinkedMarketWorld() {}

    private static final class Context {
        Map<String, LinkedMarketPolicies.Policy> policies = Map.of();
        Map<String, Set<String>> shopsByMarket = Map.of();
        final Map<UUID, String> viewers = new HashMap<>();
        final Set<String> pendingRefresh = new HashSet<>();
        final Set<String> pendingShops = new HashSet<>();
        final Map<UUID,java.util.LinkedHashSet<Long>> submitted = new HashMap<>();
        final Set<String> warned = new HashSet<>();
        final Map<String, Boolean> readiness = new HashMap<>();
        boolean indexDirty = true;
        int budgetTick;
        int remainingBudget = WORLD_CATCH_UP_BUDGET;
        long policyVersion;
    }

    public record Link(String id, DynamicPricing pricing, LinkedMarketState state,
                       boolean ready, long token, java.util.concurrent.atomic.AtomicBoolean submitted) {
        Link(String id, DynamicPricing pricing, LinkedMarketState state, boolean ready, long token) {
            this(id, pricing, state, ready, token, new java.util.concurrent.atomic.AtomicBoolean());
        }
        public long volume() { return state == null ? 0 : state.engine().periodUnits; }
        public double multiplier() { return state == null ? 1 : state.multiplier(pricing); }
        public List<Double> history() { return state == null ? List.of() : state.history(); }
    }

    public static final class Guard implements AutoCloseable {
        private final String id;
        private final boolean acquired;
        private Guard(String id, boolean acquired) { this.id = id; this.acquired = acquired; }
        public boolean acquired() { return acquired; }
        @Override public void close() {
            if (acquired && !id.isEmpty()) {
                var s = GUARDS.get();
                s.remove(id);
                if (s.isEmpty()) GUARDS.remove();
            }
        }
    }

    private static Context context(MinecraftServer server) {
        return CONTEXTS.computeIfAbsent(server, ignored -> new Context());
    }
    public static boolean isLinked(ShopEntry entry) {
        return entry != null && entry.dynamicPricing != null && entry.dynamicPricing.hasMarketLink()
                && (!entry.effectivePayCurrencies().isEmpty() || !entry.effectiveRewardCurrencies().isEmpty());
    }
    public static Guard begin(ShopEntry entry) {
        if (!isLinked(entry)) return new Guard(NO_LINK, true);
        String id = entry.dynamicPricing.marketId;
        return new Guard(id, GUARDS.get().add(id));
    }

    public static void reload(MinecraftServer world, Path configPath) {
        if (world == null) return;
        Context ctx = context(world);
        try {
            var fetched = LinkedMarketPolicies.read(configPath);
            if (!fetched.problems().isEmpty() && !ctx.policies.isEmpty()) {
                LOG.warn("QShop kept the previous linked market definitions: {}", fetched.problems());
            } else {
                ctx.policies = fetched.markets();
                ctx.policyVersion++;
                ctx.pendingShops.addAll(ctx.viewers.values());
                if (!fetched.problems().isEmpty()) LOG.warn("QShop skipped invalid linked markets: {}", fetched.problems());
            }
        } catch (RuntimeException | java.io.IOException error) {
            LOG.warn("QShop did not replace linked market definitions: {}", error.getMessage());
        }
        ctx.indexDirty = true;
        ctx.warned.clear();
        ctx.pendingRefresh.addAll(ctx.policies.keySet());
    }
    public static void invalidate(MinecraftServer world) {
        if (world != null) context(world).indexDirty = true;
    }
    public static void watch(MinecraftServer world, ServerPlayer player, String shopId) {
        if (world != null) context(world).viewers.put(player.getUUID(), shopId);
    }
    public static boolean acceptClientIntent(MinecraftServer world, ServerPlayer player, long nonce) {
        if (world == null || nonce <= 0) return false;
        var seen = context(world).submitted.computeIfAbsent(player.getUUID(), id -> new java.util.LinkedHashSet<>());
        if (!seen.add(nonce)) return false;
        if (seen.size() > 64) seen.remove(seen.iterator().next());
        return true;
    }
    public static void closeView(MinecraftServer world, ServerPlayer player, String shopId) {
        if (world != null) context(world).viewers.remove(player.getUUID(), shopId);
    }

    private static void rebuild(MinecraftServer server, Context ctx) {
        if (!ctx.indexDirty) return;
        Map<String, Set<String>> members = new HashMap<>();
        for (Shop shop : ShopManager.all()) {
            if (shop == null) continue;
            for (var tab : shop.tabs) for (ShopEntry entry : tab.entries) {
                if (!isLinked(entry)) continue;
                var rule = EntryPricingRule.resolve(entry);
                String id = entry.dynamicPricing.marketId;
                if (rule.valid() && entry.dynamicPricing.validMarketLink() && ctx.policies.containsKey(id)) {
                    members.computeIfAbsent(id, ignored -> new HashSet<>()).add(shop.id);
                }
            }
        }
        var data = QShopSavedData.getIfPresent(server);
        if (data != null) for (String id : data.linkedMarkets.stateIds()) {
            if (!members.containsKey(id) && data.linkedMarkets.setAbsent(id, true)) data.setDirty();
        }
        ctx.shopsByMarket = members;
        ctx.indexDirty = false;
    }

    private static LinkedMarketState prepare(MinecraftServer server, Context ctx, String id,
                                              LinkedMarketPolicies.Policy policy) {
        var data = QShopSavedData.get(server);
        var book = data.linkedMarkets;
        long target = DynamicPricingService.currentRandomBucket(server, policy.pricing().randomInterval);
        LinkedMarketState state = book.get(id);
        if (state == null) {
            state = new LinkedMarketState(policy.key(), target, 1);
            state.addPoint(1);
            if (!book.put(id, state)) return null;
            data.setDirty();
        } else if (book.takeAbsent(id) || !state.policyKey().equals(policy.key())) {
            state.rebase(policy.key(), target, policy.pricing());
            data.setDirty();
        }
        int tick = server.getTickCount();
        if (ctx.budgetTick != tick) {
            ctx.budgetTick = tick;
            ctx.remainingBudget = WORLD_CATCH_UP_BUDGET;
        }
        boolean wasReady = ctx.readiness.getOrDefault(id, true);
        long before = state.revision();
        if (ctx.remainingBudget > 0 && state.takeCatchUpBudget(target, tick)) {
            int cap = Math.min(EntryMarketRuntime.CATCH_UP_PER_TICK, ctx.remainingBudget);
            var raw = state.engine();
            var dp = policy.pricing();
            for (int n = 0; n < cap && raw.bucket < target; n++) {
                long next = raw.bucket + 1L;
                double base = dp.stepPercent <= 0 ? raw.baseline : DynamicPricingMath.nextRandomMultiplier(dp, raw.baseline,
                        EntryMarketRuntime.mixSeed(server.overworld().getSeed(), "linked:" + id, 0, next));
                if (!state.advance(next, base, dp)) break;
                ctx.remainingBudget--;
                data.setDirty();
            }
        }
        boolean ready = state.engine().bucket >= target;
        ctx.readiness.put(id, ready);
        if (ready != wasReady || state.revision() != before) ctx.pendingRefresh.add(id);
        return state;
    }

    public static Link capture(MinecraftServer server, Shop shop, ShopEntry entry, EntryPricingRule rule) {
        if (!isLinked(entry)) return null;
        Context ctx = context(server);
        DynamicPricing local = entry.dynamicPricing;
        String id = local.marketId;
        var policy = ctx.policies.get(id);
        if (!local.validMarketLink() || !rule.valid() || policy == null) {
            String key = shop.id + "/" + entry.uuid;
            if (ctx.warned.size() < 4096 && ctx.warned.add(key))
                LOG.warn("QShop linked market {} not ready for {}/{}: check marketId, direction, weight and quote fields",
                        id, shop.id, entry.uuid);
            return new Link(id, local.copy(), null, false, -1);
        }
        rebuild(server, ctx);
        var state = prepare(server, ctx, id, policy);
        var pricing = local.forMarketQuote(policy.pricing());
        boolean ready = state != null && state.engine().bucket >= DynamicPricingService.currentRandomBucket(server, pricing.randomInterval);
        if (state != null && entry.uuid != null && !entry.uuid.isBlank()) {
            var data = QShopSavedData.get(server);
            String legacyKey = EntryMarkets.key(shop.id, entry.uuid);
            if (data.entryMarkets.get(legacyKey) != null && data.linkedMarkets.rememberEntry(legacyKey)) data.setDirty();
        }
        long token = ready ? quoteToken(ctx, shop, entry, state, id) : -1;
        return new Link(id, pricing, state, ready, token);
    }

    private static long quoteToken(Context ctx, Shop shop, ShopEntry entry, LinkedMarketState state, String id) {
        long hash = (state.revision() * 0x9e3779b97f4a7c15L) ^ ctx.policyVersion;
        hash = 31 * hash + shop.dataVersion;
        hash = 31 * hash + id.hashCode();
        hash = 31 * hash + (entry.uuid == null ? 0 : entry.uuid.hashCode());
        return hash & Long.MAX_VALUE;
    }

    public static boolean resumeStandalone(QShopSavedData data, String legacyKey) {
        return data.linkedMarkets.takeEntry(legacyKey);
    }

    public static void record(MinecraftServer server, Link link, int units) {
        if (link == null || !link.ready() || link.state() == null || !link.submitted().compareAndSet(false, true)) return;
        long prior = link.state().revision();
        int sign = link.pricing().direction == DynamicPricing.Direction.INCREASE ? 1 : -1;
        if (link.state().record(units, link.pricing().marketUnitsPerTrade, sign, link.pricing())) {
            QShopSavedData.get(server).setDirty();
            if (prior != link.state().revision()) context(server).pendingRefresh.add(link.id());
        }
    }

    public static void tick(MinecraftServer server) {
        Context ctx = context(server);
        rebuild(server, ctx);
        for (String id : ctx.shopsByMarket.keySet()) {
            var policy = ctx.policies.get(id);
            // A nested scripted transaction must not advance the locked group in the middle of settlement.
            if (policy != null && !GUARDS.get().contains(id)) prepare(server, ctx, id, policy);
        }
        if (ctx.pendingRefresh.isEmpty() && ctx.pendingShops.isEmpty()) return;
        Set<String> dirtyShops = new HashSet<>(ctx.pendingShops);
        ctx.pendingShops.clear();
        for (String id : ctx.pendingRefresh) dirtyShops.addAll(ctx.shopsByMarket.getOrDefault(id, Set.of()));
        ctx.pendingRefresh.clear();
        ctx.viewers.entrySet().removeIf(entry -> server.getPlayerList().getPlayer(entry.getKey()) == null);
        ctx.submitted.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (var viewer : ctx.viewers.entrySet()) {
            if (!dirtyShops.contains(viewer.getValue())) continue;
            var player = server.getPlayerList().getPlayer(viewer.getKey());
            Shop shop = ShopManager.get(viewer.getValue());
            if (player != null && shop != null) ShopManager.openShop(player, shop, true);
        }
    }
}
