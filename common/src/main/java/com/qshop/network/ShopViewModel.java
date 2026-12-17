package com.qshop.network;

import com.qshop.api.CurrencyMath;
import com.qshop.api.DynamicPricingMath;
import com.qshop.shop.DynamicPricing;

/** Shared presentation calculations; server settlement independently revalidates the request. */
public final class ShopViewModel {
    private final ShopSnapshot snapshot;

    public ShopViewModel(ShopSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public boolean sameShop(String id) {
        return snapshot.shopId().equals(id);
    }

    public boolean editingAllowed() {
        return snapshot.editingAllowed();
    }

    public int initialServerTab(String rememberedUuid) {
        if (snapshot.tabs().isEmpty()) return 0;
        if (rememberedUuid != null && !rememberedUuid.isEmpty()) {
            for (ShopSnapshot.Tab tab : snapshot.tabs()) {
                if (rememberedUuid.equals(tab.uuid())) return tab.serverIndex();
            }
        }
        return snapshot.tabs().get(0).serverIndex();
    }

    public boolean tabRequirementsVisible(boolean inEditMode, boolean met, boolean showUnmet) {
        return !snapshot.editingAllowed() || inEditMode || met || showUnmet;
    }

    public static int limitCap(int globalLimit, int usedGlobal, int playerLimit, int usedPlayer) {
        int cap = Integer.MAX_VALUE;
        if (globalLimit > 0) cap = Math.min(cap, Math.max(0, globalLimit - usedGlobal));
        if (playerLimit > 0) cap = Math.min(cap, Math.max(0, playerLimit - usedPlayer));
        return cap;
    }

    public static int trend(DynamicPricing curve, int sign, long volume, double multiplier) {
        double current = DynamicPricingMath.unitMultiplier(curve, sign, volume, multiplier);
        if (Math.abs(current - 1.0D) <= 0.0005D) return 0;
        return current > 1.0D ? 1 : -1;
    }

    public static double amount(double base, int decimals, int units, boolean floating,
                                DynamicPricing curve, int sign, long volume, double multiplier) {
        if (!floating) {
            return units == 1 ? CurrencyMath.round(base, decimals) : CurrencyMath.multiply(base, units, decimals);
        }
        if (units <= 1) {
            return DynamicPricingMath.currentUnitPrice(base, decimals, curve, sign, volume, multiplier);
        }
        return DynamicPricingMath.totalAmount(base, decimals, curve, sign, volume, units, DynamicPricingMath.volumePerUnit(curve, 1), multiplier);
    }

    public static int affordableUnits(double balance, double base, int decimals, int cap, boolean floating,
                                      DynamicPricing curve, int sign, long volume, double multiplier) {
        if (floating) {
            return DynamicPricingMath.maxAffordableUnits(balance, base, decimals, curve, sign, volume, DynamicPricingMath.volumePerUnit(curve, 1), cap, multiplier);
        }
        long plain = CurrencyMath.maxAffordableUnits(balance, base);
        return (int) Math.min(cap, Math.min(plain, Integer.MAX_VALUE));
    }
}
