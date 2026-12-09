package com.qshop.net.jei;

import com.qshop.QShopMod;
import com.qshop.api.CurrencyMath;
import com.qshop.config.QShopCommonConfig;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.jei.JeiPolicy;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.EntryPricingRule;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.shop.ShopManager;
import com.qshop.shop.ShopTab;
import com.qshop.trade.RequirementCheck;
import com.qshop.trade.TradeService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static com.qshop.net.jei.JeiCatalogSnapshot.*;

/** Server-thread, per-connection JEI view. Catalog reads never initialize markets or touch any ledger. */
@Mod.EventBusSubscriber(modid = QShopMod.MODID)
public final class JeiCatalogService {
    private static final long TICKET_TTL = 30_000_000_000L;
    private static final int MAX_SHOPS_SCANNED = 256;
    private static final int MAX_TABS_SCANNED = 512;
    private static final int MAX_ENTRIES_SCANNED = 2048;
    private static final AtomicLong NEXT_REVISION = new AtomicLong();
    private static final Map<Connection, Session> SESSIONS =
            java.util.Collections.synchronizedMap(new WeakHashMap<>());

    private record Ticket(Shop shop, ShopTab tab, ShopEntry entry, int dataVersion) {}
    private record Projection(boolean enabled, List<Entry> rows, Map<StableEntryRef, Ticket> tickets) {}
    private record Session(JeiCatalogProtocol protocol, Projection projection, JeiCatalogSnapshot snapshot, long issuedAt) {}

    private JeiCatalogService() {}

    static void catalog(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol, long request, long knownRevision) {
        if (!JeiCatalogNetwork.current(player, connection, protocol)) return;
        Projection view = project(player, protocol);
        Session previous = SESSIONS.get(connection);
        JeiCatalogSnapshot snapshot = previous != null && previous.protocol == protocol && previous.projection.equals(view) ? previous.snapshot
                : new JeiCatalogSnapshot(NEXT_REVISION.updateAndGet(current -> current == Long.MAX_VALUE ? 1L : current + 1L),
                        view.enabled, view.rows);
        SESSIONS.put(connection, new Session(protocol, view, snapshot, System.nanoTime()));
        if (snapshot.revision() != knownRevision) {
            JeiCatalogNetwork.sendSnapshot(player, connection, protocol, request, snapshot);
        }
    }

    static void open(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol, long request, long revision, StableEntryRef ref) {
        if (!JeiCatalogNetwork.current(player, connection, protocol)) return;
        Session previous = SESSIONS.get(connection);
        if (previous == null || previous.protocol != protocol || previous.snapshot.revision() != revision
                || System.nanoTime() - previous.issuedAt >= TICKET_TTL) return;
        Ticket sent = previous.projection.tickets.get(ref);
        if (sent == null || !sent.equals(liveTarget(player, ref))) return;
        var ordinary = ShopManager.openShopFromJei(player, sent.shop, ref);
        if (ordinary != null) JeiCatalogNetwork.sendFocus(player, connection, protocol, request, ref, ordinary);
    }

    /** Canonical ShopManager hook guards direct callers as well as network ticket users. */
    public static boolean mayOpen(ServerPlayer player, Shop shop, StableEntryRef ref) {
        if (player == null || shop == null || ref == null) return false;
        Ticket target = liveTarget(player, ref);
        return target != null && target.shop == shop;
    }

    private static Ticket liveTarget(ServerPlayer player, StableEntryRef ref) {
        if (!QShopCommonConfig.jeiEnabled() || ref == null) return null;
        Shop shop = ShopManager.get(ref.shopId());
        if (shop == null || !ref.shopId().equals(shop.id)) return null;
        if (mode(shop, null, null) == JeiPolicy.Mode.HIDDEN) return null;
        ShopTab tab = null;
        for (ShopTab candidate : shop.tabs) {
            if (!ref.tabUuid().equals(uuid(candidate.uuid))) continue;
            if (tab != null) return null;
            tab = candidate;
        }
        if (tab == null || mode(shop, tab, null) == JeiPolicy.Mode.HIDDEN || !RequirementCheck.satisfied(player, tab)) {
            return null;
        }
        ShopEntry entry = null;
        for (ShopEntry candidate : tab.entries) {
            if (!ref.entryUuid().equals(uuid(candidate.uuid))) continue;
            if (entry != null) return null;
            entry = candidate;
        }
        if (entry == null || mode(shop, tab, entry) != JeiPolicy.Mode.JUMP || !RequirementCheck.satisfied(player, entry)
                || projectRow(ref, shop, tab, entry, true, JeiCatalogProtocol.V1) == null) return null;
        return new Ticket(shop, tab, entry, shop.dataVersion);
    }

    private static Projection project(ServerPlayer player, JeiCatalogProtocol protocol) {
        if (!QShopCommonConfig.jeiEnabled() || QShopCommonConfig.jeiDefaultMode() == JeiPolicy.Mode.HIDDEN) {
            return new Projection(false, List.of(), Map.of());
        }
        List<Entry> rows = new ArrayList<>();
        Map<StableEntryRef, Ticket> tickets = new LinkedHashMap<>();
        int shops = 0;
        int tabs = 0;
        int entries = 0;
        int bytes = 32;
        outer:
        for (Shop shop : ShopManager.all()) {
            if (++shops > MAX_SHOPS_SCANNED) break;
            if (mode(shop, null, null) == JeiPolicy.Mode.HIDDEN || shop.id == null) continue;
            for (ShopTab tab : shop.tabs) {
                if (++tabs > MAX_TABS_SCANNED) break outer;
                UUID tabUuid = uuid(tab.uuid);
                if (tabUuid == null || mode(shop, tab, null) == JeiPolicy.Mode.HIDDEN
                        || !RequirementCheck.satisfied(player, tab)) continue;
                for (ShopEntry entry : tab.entries) {
                    if (++entries > MAX_ENTRIES_SCANNED || rows.size() >= MAX_ROWS) break outer;
                    JeiPolicy.Mode effective = mode(shop, tab, entry);
                    UUID entryUuid = uuid(entry.uuid);
                    if (entryUuid == null || effective == JeiPolicy.Mode.HIDDEN
                            || !RequirementCheck.satisfied(player, entry)) continue;
                    StableEntryRef ref;
                    try {
                        ref = new StableEntryRef(shop.id, tabUuid, entryUuid);
                    } catch (IllegalArgumentException invalidId) {
                        continue;
                    }
                    if (tickets.containsKey(ref)) continue;
                    Entry row = projectRow(ref, shop, tab, entry, effective == JeiPolicy.Mode.JUMP, protocol);
                    if (row == null) continue;
                    int cost = estimatedBytes(row, protocol);
                    if (bytes + cost > JeiCatalogCodec.MAX_CATALOG_BYTES) break outer;
                    bytes += cost;
                    rows.add(row);
                    tickets.put(ref, new Ticket(shop, tab, entry, shop.dataVersion));
                }
            }
        }
        return new Projection(true, List.copyOf(rows), Map.copyOf(tickets));
    }

    private static JeiPolicy.Mode mode(Shop shop, ShopTab tab, ShopEntry entry) {
        return JeiPolicy.resolve(QShopCommonConfig.jeiEnabled(), QShopCommonConfig.jeiDefaultMode(),
                shop.jeiMode, tab == null ? JeiPolicy.Mode.INHERIT : tab.jeiMode,
                entry == null ? JeiPolicy.Mode.INHERIT : entry.jeiMode);
    }

    static Entry projectRow(StableEntryRef ref, Shop shop, ShopTab tab, ShopEntry entry, boolean canOpen,
                            JeiCatalogProtocol protocol) {
        if (entry.type == ShopEntryType.COMMAND || !entry.commands.isEmpty()) return null;
        List<ItemStack> pay = entry.effectivePayItems();
        List<ItemStack> reward = entry.effectiveRewardItems();
        if (pay.size() > MAX_LEGS || reward.size() > MAX_LEGS || (pay.isEmpty() && reward.isEmpty())) return null;
        List<CurrencyAmount> payCurrency = TradeService.mergeCurrencies(entry.effectivePayCurrencies());
        List<CurrencyAmount> rewardCurrency = TradeService.mergeCurrencies(entry.effectiveRewardCurrencies());
        if (payCurrency.size() > MAX_LEGS || rewardCurrency.size() > MAX_LEGS) return null;
        boolean exact = entry.dynamicPricing == null || !entry.dynamicPricing.isActive()
                || !EntryPricingRule.resolve(entry).valid();
        // Do not derive fallback labels from NBT-backed custom item/display stack names.
        ItemStack first = reward.isEmpty() ? pay.get(0) : reward.get(0);
        try {
            return new Entry(ref, safeLabel(shop.displayNameOrKey()), safeLabel(tab.displayName()),
                    safeLabel(entry.displayName == null || entry.displayName.isBlank()
                            ? BuiltInRegistries.ITEM.getKey(first.getItem()).toString() : entry.displayName),
                    items(pay), items(reward), currencies(payCurrency, exact), currencies(rewardCurrency, exact), exact, canOpen,
                    protocol.descriptions ? safeDescription(shop.jeiDescription) : "",
                    protocol.descriptions ? safeDescription(tab.description) : "",
                    protocol.descriptions ? safeDescription(entry.description) : "");
        } catch (IllegalArgumentException unrepresentable) {
            return null; // don't omit an individual leg and show a misleading exchange.
        }
    }

    private static List<ItemAmount> items(List<ItemStack> stacks) {
        return stacks.stream().map(stack -> new ItemAmount(BuiltInRegistries.ITEM.getKey(stack.getItem()),
                stack.getCount(), stack.getTag() == null || stack.getTag().isEmpty())).toList();
    }

    private static List<CurrencyLeg> currencies(List<CurrencyAmount> amounts, boolean fixed) {
        return amounts.stream().map(amount -> new CurrencyLeg(amount.currencyId(),
                fixed ? CurrencyMath.multiply(amount.amount(), 1, CurrencyRegistry.decimalsOf(amount.currencyId()))
                        : amount.amount())).toList();
    }

    public static String safeLabel(String value) {
        return JeiCatalogText.plain(value, MAX_LABEL);
    }

    static String safeDescription(String value) {
        return JeiCatalogText.plain(value, MAX_DESCRIPTION);
    }

    private static UUID uuid(String value) {
        if (value == null || value.length() != 36) return null;
        try {
            UUID id = UUID.fromString(value);
            return id.toString().equalsIgnoreCase(value) ? id : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    // Conservative actual UTF-8 ceiling, with five bytes for every VarInt.
    static int estimatedBytes(Entry row, JeiCatalogProtocol protocol) {
        int bytes = textBytes(row.ref().shopId()) + 32 + textBytes(row.shopName()) + textBytes(row.tabName())
                + textBytes(row.entryName()) + 22;
        if (protocol.descriptions) {
            bytes += textBytes(row.shopDescription()) + textBytes(row.tabDescription()) + textBytes(row.entryDescription());
        }
        for (ItemAmount i : row.payItems()) bytes += textBytes(i.itemId().toString()) + 6;
        for (ItemAmount i : row.rewardItems()) bytes += textBytes(i.itemId().toString()) + 6;
        for (CurrencyLeg c : row.payCurrencies()) bytes += textBytes(c.id()) + 8;
        for (CurrencyLeg c : row.rewardCurrencies()) bytes += textBytes(c.id()) + 8;
        return bytes;
    }

    private static int textBytes(String text) {
        return 5 + text.getBytes(StandardCharsets.UTF_8).length;
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.connection != null) {
            Connection connection = player.connection.connection;
            SESSIONS.remove(connection);
            JeiCatalogNetwork.release(connection);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        SESSIONS.clear();
        JeiCatalogNetwork.releaseAll();
    }
}
