package com.qshop.trade.core;

import com.qshop.api.CurrencyMath;
import com.qshop.api.DynamicPricingMath;
import com.qshop.shop.DynamicPricing;
import java.util.Objects;

/**
 * The pure part of one platform quote capture. Holds no world references or writable market state.
 * The platform resolves the sole floating leg against the original recipe, before currency merging.
 */
public final class PriceSnapshot {
    private final EntryKey entry;
    private final boolean ready;
    private final long volume;
    private final double multiplier;
    private final Quote.Side floatingSide;
    private final String floatingCurrency;
    private final int sign;
    private final DynamicPricing curve;

    public PriceSnapshot(EntryKey entry, boolean ready, long volume, double multiplier,
                         DynamicPricing config, Quote.Side floatingSide, String floatingCurrency, int sign) {
        this.entry = Objects.requireNonNull(entry, "entry");
        this.ready = ready;
        this.volume = volume;
        this.multiplier = multiplier;
        this.floatingSide = floatingSide;
        this.floatingCurrency = floatingCurrency == null ? "" : floatingCurrency;
        this.sign = Integer.signum(sign);
        this.curve = freezeCurve(config);
    }

    public EntryKey entry() { return entry; }
    public boolean ready() { return ready; }

    double total(Quote.Side side, Quote.CurrencyLeg leg, int units) {
        if (!affects(side, leg)) return CurrencyMath.multiply(leg.unitAmount(), units, leg.decimals());
        return DynamicPricingMath.totalAmount(leg.unitAmount(), leg.decimals(), curve, sign,
                volume, units, 1, multiplier);
    }

    int affordable(Quote.Payment payment, int cap) {
        var leg = payment.leg();
        if (affects(Quote.Side.PAY, leg)) {
            return DynamicPricingMath.maxAffordableUnits(payment.balance(), leg.unitAmount(),
                    leg.decimals(), curve, sign, volume, 1, cap, multiplier);
        }
        long affordable = CurrencyMath.maxAffordableUnits(payment.balance(), leg.unitAmount());
        return (int) Math.min(cap, Math.min(affordable, Integer.MAX_VALUE));
    }

    private boolean affects(Quote.Side side, Quote.CurrencyLeg leg) {
        return curve != null && curve.isActive() && sign != 0 && floatingSide == side
                && floatingCurrency.equals(leg.currencyId());
    }

    private static DynamicPricing freezeCurve(DynamicPricing config) {
        if (config == null) return null;
        // DynamicPricing.copy() sanitizes; do not silently change any quote input during capture.
        DynamicPricing copy = new DynamicPricing();
        copy.enabled = config.enabled;
        copy.mode = config.mode;
        copy.direction = config.direction;
        copy.stepVolume = config.stepVolume;
        copy.stepPercent = config.stepPercent;
        copy.minMultiplier = config.minMultiplier;
        copy.maxMultiplier = config.maxMultiplier;
        copy.randomV2 = config.randomV2;
        copy.randomVolumeImpactPercent = config.randomVolumeImpactPercent;
        return copy;
    }
}
