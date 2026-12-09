package com.qshop.trade.core;

import com.qshop.api.CurrencyMath;
import com.qshop.api.DynamicPricingMath;
import com.qshop.shop.DynamicPricing;

/** Shared arithmetic for one already-resolved currency leg. Does not observe or freeze platform state. */
public final class TradeCurrencyMath {
    private TradeCurrencyMath() {}

    public static double total(double basePrice, int decimals, DynamicPricing config, boolean floating,
                               int sign, long startVolume, int units, int volumePerUnit, double marketMultiplier) {
        if (!floating) {
            return CurrencyMath.multiply(basePrice, units, decimals);
        }
        return DynamicPricingMath.totalAmount(basePrice, decimals, config, sign,
                startVolume, units, volumePerUnit, marketMultiplier);
    }

    public static int affordable(double balance, double basePrice, int decimals, DynamicPricing config,
                                 boolean floating, int sign, long startVolume, int volumePerUnit,
                                 int maxCap, double marketMultiplier) {
        if (!floating) {
            long plain = CurrencyMath.maxAffordableUnits(balance, basePrice);
            return (int) Math.min(maxCap, Math.min(plain, Integer.MAX_VALUE));
        }
        return DynamicPricingMath.maxAffordableUnits(balance, basePrice, decimals, config, sign,
                startVolume, volumePerUnit, maxCap, marketMultiplier);
    }
}
