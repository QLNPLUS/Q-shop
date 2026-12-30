package com.qshop.shop;

import com.qshop.api.CurrencyService;
import com.qshop.api.QShopAddonApi.RequesterShop;
import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.QShopSavedData;
import com.qshop.net.ClientShopEntry;
import com.qshop.net.ClientTab;
import com.qshop.net.OpenShopPacket;
import com.qshop.wallet.WalletCapability;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** NeoForge 1.21.1 picker projection. Never opens an ordinary shop or advances a pricing market. */
public final class RequesterPickerService {
    private static final int MAX_SHOPS = 128;
    private static final int MAX_SHOPS_SCANNED = 256;
    private static final int MAX_TABS = 32;
    private static final int MAX_ENTRIES = 128;
    private static final int MAX_LEGS = 24;
    private static final int MAX_SCAN = 4096;

    private record Scope(MinecraftServer server, ServerPlayer viewer, UUID ownerId, ServerPlayer owner) {
        static Scope create(ServerPlayer viewer, UUID ownerId) {
            if (viewer == null || ownerId == null) return null;
            MinecraftServer server = viewer.getServer();
            if (server == null || !server.isSameThread() || server.getPlayerList().getPlayer(viewer.getUUID()) != viewer) {
                return null;
            }
            return new Scope(server, viewer, ownerId, server.getPlayerList().getPlayer(ownerId));
        }
    }

    private RequesterPickerService() {}

    public static List<RequesterShop> shops(ServerPlayer viewer, UUID ownerId, Predicate<ShopEntry> supported) {
        Scope scope = Scope.create(viewer, ownerId);
        if (scope == null || supported == null) return List.of();
        PreviewBudget budget = new PreviewBudget(scope.server.registryAccess());
        List<RequesterShop> rows = new ArrayList<>();
        int scanned = 0;
        for (Shop shop : ShopManager.all()) {
            if (++scanned > MAX_SHOPS_SCANNED || rows.size() >= MAX_SHOPS) break;
            if (scan(scope, shop, supported, true) != null) {
                rows.add(new RequesterShop(shop.id, bounded(shop.displayNameOrId(), 256), budget.icon(shop.icon)));
            }
        }
        return List.copyOf(rows);
    }

    public static OpenShopPacket picker(ServerPlayer viewer, UUID ownerId, String shopId, Predicate<ShopEntry> supported) {
        Scope scope = Scope.create(viewer, ownerId);
        if (scope == null || supported == null || shopId == null) return null;
        Shop shop = ShopManager.get(shopId);
        return shop == null || !shopId.equals(shop.id) ? null : scan(scope, shop, supported, false);
    }

    private static OpenShopPacket scan(Scope scope, Shop shop, Predicate<ShopEntry> supported, boolean firstOnly) {
        return project(shop, supported,
                tab -> RequesterOfferAccess.ownerRequirements(scope.server, scope.ownerId, scope.owner, tab)
                        && (scope.viewer == scope.owner || RequesterOfferAccess.nativeRequirements(scope.viewer, tab)),
                entry -> CobbleDollarsCompat.requesterEligible(scope.owner, entry)
                        && RequesterOfferAccess.ownerRequirements(scope.server, scope.ownerId, scope.owner, entry)
                        && (scope.viewer == scope.owner || RequesterOfferAccess.nativeRequirements(scope.viewer, entry)),
                entry -> nativeStockVisible(scope, shop, entry), firstOnly, new PreviewBudget(scope.server.registryAccess()));
    }

    // Shared by list and detail. Authority is injected by scan above, never by a packet or client input.
    static OpenShopPacket project(Shop shop, Predicate<ShopEntry> supported, Predicate<ShopTab> tabAccess,
                                  Predicate<ShopEntry> entryAccess, Predicate<ShopEntry> stockVisible, boolean firstOnly) {
        return project(shop, supported, tabAccess, entryAccess, stockVisible, firstOnly, new PreviewBudget(net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY)));
    }

    private static OpenShopPacket project(Shop shop, Predicate<ShopEntry> supported, Predicate<ShopTab> tabAccess,
                                  Predicate<ShopEntry> entryAccess, Predicate<ShopEntry> stockVisible, boolean firstOnly, PreviewBudget budget) {
        if (shop == null || shop.id == null || shop.id.isBlank() || shop.id.length() > 128
                || shop.tabs.size() > MAX_SCAN || !RequesterOfferAccess.showShop(shop)) return null;
        List<ClientTab> tabs = new ArrayList<>();
        Set<String> currencyIds = new LinkedHashSet<>();
        Map<String, Integer> tabIds = occurrences(shop.tabs.stream().map(t -> t.uuid).toList());
        int entryCount = 0;
        int scanned = 0;
        for (int ti = 0; ti < Math.min(MAX_SCAN, shop.tabs.size()) && tabs.size() < MAX_TABS; ti++) {
            ShopTab tab = shop.tabs.get(ti);
            String tabId = key(tab.uuid);
            if (tabId == null || tabIds.get(tabId) != 1 || tab.entries.size() > MAX_SCAN
                    || !RequesterOfferAccess.showTab(shop, tab) || !tabAccess.test(tab)) {
                continue;
            }
            ClientTab row = new ClientTab();
            row.serverIndex = ti;
            row.uuid = tabId;
            row.name = bounded(tab.displayName(), 256);
            row.description = bounded(tab.description, 512);
            row.icon = budget.icon(tab.icon);
            row.requirementsMet = true;
            Map<String, Integer> entryIds = occurrences(tab.entries.stream().map(e -> e.uuid).toList());
            for (int ei = 0; ei < tab.entries.size() && ei < MAX_SCAN && scanned++ < MAX_SCAN
                    && entryCount < MAX_ENTRIES; ei++) {
                ShopEntry entry = tab.entries.get(ei);
                String entryId = key(entry.uuid);
                if (entryId == null || entryIds.get(entryId) != 1 || !RequesterOfferAccess.showEntry(shop, tab, entry)
                        || !entryAccess.test(entry) || entry.isEmptyTrade() || !supported.test(entry)
                        || !withinBounds(entry) || !stockVisible.test(entry)) continue;
                ClientShopEntry offer = ClientShopEntry.from(entry, ei, true, 0, 0);
                offer.uuid = entryId;
                offer.displayName = bounded(offer.displayName, 256);
                offer.description = bounded(offer.description, 512);
                if (!budget.project(offer)) continue; // omit an unrepresentable offer, never show the wrong variant
                if (firstOnly) return new OpenShopPacket(); // marker only; never transmitted
                offer.commands.clear();
                offer.requiredQuests.clear();
                offer.requiredStages.clear();
                offer.requiredStageDescriptions.clear();
                offer.showWhenRequirementsNotMet = false;
                // Eligibility was checked with actual counts; do not show another owner's
                // counters or fabricate remaining stock from zeroed display values.
                offer.playerLimit = -1;
                offer.globalLimit = -1;
                offer.payCurrencies.forEach(a -> currencyIds.add(a.currencyId()));
                offer.rewardCurrencies.forEach(a -> currencyIds.add(a.currencyId()));
                row.entries.add(offer);
                entryCount++;
            }
            if (!row.entries.isEmpty()) tabs.add(row);
            if (scanned >= MAX_SCAN || entryCount >= MAX_ENTRIES) break;
        }
        if (tabs.isEmpty()) return null;
        var currencies = CurrencyRegistry.all().stream().filter(c -> currencyIds.contains(c.id)).toList();
        String displayCurrency = currencyIds.contains(shop.currency) ? shop.currency : currencyIds.stream().findFirst().orElse("");
        return new OpenShopPacket(shop.id, bounded(shop.displayNameOrKey(), 256), displayCurrency,
                budget.icon(shop.icon), tabs, Map.of(), currencies, false, shop.dataVersion, false);
    }

    private static boolean nativeStockVisible(Scope scope, Shop shop, ShopEntry entry) {
        if (entry.globalLimit <= 0 && entry.playerLimit <= 0) return true;
        String id = shop.id + "|" + entry.uuid;
        String period = entry.reset.periodKey(scope.server);
        if (entry.globalLimit > 0) {
            QShopSavedData counts = QShopSavedData.getIfPresent(scope.server);
            if (counts != null && counts.globalCounts.getCount(id, period) >= entry.globalLimit) return false;
        }
        return entry.playerLimit <= 0 ||
                (existingLimitCount(scope, scope.owner, scope.ownerId, id, period) < entry.playerLimit
                    && (scope.viewer == scope.owner || existingLimitCount(scope, scope.viewer,
                        scope.viewer.getUUID(), id, period) < entry.playerLimit));
    }

    private static int existingLimitCount(Scope scope, ServerPlayer online, UUID playerId, String key, String period) {
        // NeoForge getData creates an attachment. Discovery must only inspect one if it already exists.
        return online == null ? CurrencyService.INSTANCE.getLimitCount(scope.server, playerId, key, period)
                : online.getExistingData(WalletCapability.WALLET).map(wallet -> wallet.getLimitCount(key, period)).orElse(0);
    }

    private static boolean withinBounds(ShopEntry entry) {
        return entry.give.size() <= MAX_LEGS && entry.receive.size() <= MAX_LEGS
                && entry.payItems.size() <= MAX_LEGS && entry.rewardItems.size() <= MAX_LEGS
                && entry.payCurrencies.size() <= MAX_LEGS && entry.rewardCurrencies.size() <= MAX_LEGS
                && entry.commands.size() <= MAX_LEGS && length(entry.currencyId) <= 128
                && entry.effectivePayCurrencies().stream().allMatch(a -> length(a.currencyId()) <= 128)
                && entry.effectiveRewardCurrencies().stream().allMatch(a -> length(a.currencyId()) <= 128);
    }

    private static Map<String, Integer> occurrences(List<String> values) {
        Map<String, Integer> counts = new HashMap<>();
        for (String value : values) {
            String key = key(value);
            if (key != null) counts.merge(key, 1, Integer::sum);
        }
        return counts;
    }

    /** Strict, canonical UUIDs for packets and selection; a corrupt identity never aliases another offer. */
    private static String key(String s) {
        if (s == null || s.length() != 36) return null;
        try {
            String uuid = UUID.fromString(s).toString();
            return uuid.equals(s.toLowerCase(Locale.ROOT)) ? uuid : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** Presentation only. The trade, persistence and delivery paths continue to use the original server stack. */
    private static final class PreviewBudget {
        static final int MAX_STACK_BYTES = 16384, MAX_TOTAL_BYTES = 262144;
        private int used;
        private final net.minecraft.core.RegistryAccess registries;
        PreviewBudget(net.minecraft.core.RegistryAccess registries) { this.registries = registries; }
        ItemStack icon(ItemStack source) {
            try { return stack(source, 1); }
            catch (RuntimeException tooLargeOrInvalid) { return ItemStack.EMPTY; }
        }
        boolean project(ClientShopEntry offer) {
            int checkpoint = used;
            try {
                offer.displayItem = stack(offer.displayItem, 1);
                offer.item = stack(offer.item);
                offer.give.replaceAll(this::stack);
                offer.receive.replaceAll(this::stack);
                offer.payItems.replaceAll(this::stack);
                offer.rewardItems.replaceAll(this::stack);
                return true;
            } catch (RuntimeException tooLargeOrInvalid) {
                used = checkpoint;
                return false;
            }
        }
        ItemStack stack(ItemStack source) { return stack(source, source == null ? 0 : source.getCount()); }
        ItemStack stack(ItemStack source, int count) {
            if (source == null || source.isEmpty()) return ItemStack.EMPTY;
            ItemStack out = visibleStack(source, count);
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(128, MAX_STACK_BYTES), registries, net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
            try {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, out);
                if (used + buf.writerIndex() > MAX_TOTAL_BYTES) throw new IllegalArgumentException("preview byte budget");
                used += buf.writerIndex();
                return out;
            } finally {
                buf.release();
            }
        }
    }

    private static final Set<String> PUBLIC_COMPONENTS = Set.of("custom_name", "item_name", "lore", "item_model",
            "custom_model_data", "damage", "max_damage", "unbreakable", "dyed_color", "potion_contents", "trim",
            "enchantments", "stored_enchantments", "enchantment_glint_override", "rarity", "base_color",
            "banner_patterns", "firework_explosion", "fireworks");
    // The registry is frozen by the time a player requests a picker. Resolve visible types once;
    // iterating DataComponentPatch itself is not ABI-stable between 1.21 and 26.4.
    private static final class PublicTypes {
        static final List<net.minecraft.core.component.DataComponentType<?>> TYPES = load();
        private static List<net.minecraft.core.component.DataComponentType<?>> load() {
            var result = new ArrayList<net.minecraft.core.component.DataComponentType<?>>();
            for (var type : net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE) {
                var id = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
                if (id != null && "minecraft".equals(id.getNamespace()) && PUBLIC_COMPONENTS.contains(id.getPath())) result.add(type);
            }
            return List.copyOf(result);
        }
    }
    private static ItemStack visibleStack(ItemStack source, int count) {
        var out = new ItemStack(source.getItem(), count);
        for (var type : PublicTypes.TYPES) copyComponent(source, out, type);
        var raw = source.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (raw != null && "tacz".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(source.getItem()).getNamespace())) {
            var tag = RequesterPreviewData.variant(raw.copyTag(), false);
            if (!tag.isEmpty()) out.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                    net.minecraft.world.item.component.CustomData.of(tag));
        }
        return out;
    }
    private static <T> void copyComponent(ItemStack from, ItemStack to, net.minecraft.core.component.DataComponentType<T> type) {
        T val = from.get(type);
        if (val == null) to.remove(type); else to.set(type, val);
    }

    private static int length(String text) {
        return text == null ? 0 : text.length();
    }

    private static String bounded(String text, int max) {
        if (text == null) return "";
        int end = text.offsetByCodePoints(0, Math.min(max, text.codePointCount(0, text.length())));
        return text.substring(0, end);
    }
}
