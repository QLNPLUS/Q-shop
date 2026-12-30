package com.qshop.kubejs;

import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopTab;
import dev.latvian.mods.kubejs.event.KubeEvent;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Event fired after a successful trade. */
public class AfterTradeEvent implements KubeEvent {

    private final ServerPlayer player;
    private final Shop shop;
    private final int tabIndex;
    private final int entryIndex;
    private final ShopEntry entry;
    private final int tradedUnits;
    private final int totalItems;
    private final boolean partial;
    private final double actualPaidPrice;
    private final Map<String, Double> paidCurrencies;
    private final Map<String, Double> rewardCurrencies;

    public AfterTradeEvent() {
        this(null, null, 0, 0, null, 0, 0, false, Double.NaN, null, null);
    }

    public AfterTradeEvent(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                           ShopEntry entry, int tradedUnits, int totalItems, boolean partial) {
        this(player, shop, tabIndex, entryIndex, entry, tradedUnits, totalItems, partial, Double.NaN, null, null);
    }

    public AfterTradeEvent(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                           ShopEntry entry, int tradedUnits, int totalItems, boolean partial,
                           double actualPaidPrice,
                           Map<String, Double> paidCurrencies,
                           Map<String, Double> rewardCurrencies) {
        this.player = player;
        this.shop = shop;
        this.tabIndex = tabIndex;
        this.entryIndex = entryIndex;
        this.entry = entry;
        this.tradedUnits = tradedUnits;
        this.totalItems = totalItems;
        this.partial = partial;
        this.actualPaidPrice = actualPaidPrice;
        this.paidCurrencies = paidCurrencies == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(paidCurrencies));
        this.rewardCurrencies = rewardCurrencies == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(rewardCurrencies));
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public ShopEntry getEntry() {
        return entry;
    }

    public ShopTab getTab() {
        if (shop == null || tabIndex < 0 || tabIndex >= shop.tabs.size()) {
            return null;
        }
        return shop.tabs.get(tabIndex);
    }

    public Shop getShop() {
        return shop;
    }

    public String getPlayerName() {
        return player == null ? "" : player.getGameProfile().getName();
    }

    public int getTabIndex() {
        return tabIndex;
    }

    public int getEntryIndex() {
        return entryIndex;
    }

    public int getTradedUnits() {
        return tradedUnits;
    }

    public int getTotalItems() {
        return totalItems;
    }

    /**
     * Actual primary currency amount settled for this trade (reflects dynamic pricing
     * when enabled; falls back to {@code entry.price * tradedUnits}).
     */
    public double getPaidPrice() {
        if (!Double.isNaN(actualPaidPrice)) {
            return actualPaidPrice;
        }
        return entry == null ? 0 : entry.price * tradedUnits;
    }

    /** Map of all currencies actually paid by the player ({@code currencyId -> totalAmount}). */
    public Map<String, Double> getPaidCurrencies() {
        return paidCurrencies;
    }

    /** Map of all currencies actually awarded to the player ({@code currencyId -> totalAmount}). */
    public Map<String, Double> getRewardCurrencies() {
        return rewardCurrencies;
    }

    /** Actual total amount paid by the player for a specific currency id. */
    public double getPaidAmount(String currencyId) {
        if (currencyId == null) {
            return 0D;
        }
        return paidCurrencies.getOrDefault(currencyId, 0D);
    }

    /** Actual total amount awarded to the player for a specific currency id. */
    public double getRewardAmount(String currencyId) {
        if (currencyId == null) {
            return 0D;
        }
        return rewardCurrencies.getOrDefault(currencyId, 0D);
    }

    /** True when fewer units completed than the player requested. */
    public boolean isPartial() {
        return partial;
    }
}
