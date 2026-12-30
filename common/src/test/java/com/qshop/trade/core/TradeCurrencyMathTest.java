package com.qshop.trade.core;

import com.qshop.api.CurrencyMath;
import com.qshop.api.DynamicPricingMath;
import com.qshop.shop.DynamicPricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Random;

/** Standalone Java 17. Compare the extraction to both the original formula and an iterative bounded oracle. */
public final class TradeCurrencyMathTest {
    private static int checks;

    private record Inputs(double base, int decimals, DynamicPricing curve, boolean floating, int sign,
                          long start, int perUnit, double market) {
        double actualTotal(int units) {
            return TradeCurrencyMath.total(base, decimals, curve, floating, sign, start, units, perUnit, market);
        }
        int actualAffordable(double balance, int cap) {
            return TradeCurrencyMath.affordable(balance, base, decimals, curve, floating,
                    sign, start, perUnit, cap, market);
        }
        // Archived 2.2.0 branches: DynamicPricingService.totalFor/affordableFor after selection and facts.
        double legacyTotal(int units) {
            if (!floating) return CurrencyMath.multiply(base, units, decimals);
            return DynamicPricingMath.totalAmount(base, decimals, curve, sign, start, units, perUnit, market);
        }
        int legacyAffordable(double balance, int cap) {
            if (!floating) {
                long plain = CurrencyMath.maxAffordableUnits(balance, base);
                return (int) Math.min(cap, Math.min(plain, Integer.MAX_VALUE));
            }
            return DynamicPricingMath.maxAffordableUnits(balance, base, decimals, curve, sign, start, perUnit, cap, market);
        }
    }

    public static void main(String[] args) {
        knownAmounts();
        boundedDifferential();
        legacyNumericEdges();
        System.out.println("TradeCurrencyMathTest: " + checks + " checks passed");
    }

    private static void knownAmounts() {
        var step = curve(DynamicPricing.CurveMode.STEP, 2, 10);
        var exp = curve(DynamicPricing.CurveMode.EXPONENTIAL, 1, 10);
        var random = curve(DynamicPricing.CurveMode.RANDOM, 10, 15);
        random.randomVolumeImpactPercent = 1;
        var stepBuy = new Inputs(100, 2, step, true, 1, 1, 1, 1);
        var expBuy = new Inputs(100, 2, exp, true, 1, 0, 1, 1);
        same(stepBuy.actualTotal(3), 320, "STEP tagged buy");
        same(new Inputs(100, 2, step, true, -1, 1, 1, 1).actualTotal(3), 280, "STEP tagged sell");
        same(stepBuy.actualAffordable(319, 3), 2, "STEP under threshold");
        same(stepBuy.actualAffordable(320, 3), 3, "STEP on threshold");
        same(expBuy.actualTotal(3), 331, "EXP tagged buy");
        same(new Inputs(100, 2, exp, true, -1, 0, 1, 1).actualTotal(3), 271, "EXP tagged sell");
        same(expBuy.actualAffordable(330, 3), 2, "EXP under threshold");
        same(expBuy.actualAffordable(331, 3), 3, "EXP on threshold");
        same(new Inputs(100, 2, random, true, -1, 0, 1, 1).actualTotal(3), 299.70, "random sell decimals");
        same(new Inputs(100, 0, random, true, -1, 0, 1, 1).actualTotal(3), 300, "random sell integer");
        same(new Inputs(100, 2, random, true, 1, 0, 1, 1).actualTotal(3), 300.30, "random buy decimals");
        same(new Inputs(100, 0, random, true, 1, 0, 1, 1).actualTotal(3), 301, "random buy integer");
        same(new Inputs(20, 2, random, false, 1, 0, 1, 1.4).actualTotal(3), 60, "non-floating currency fixed");
        same(new Inputs(.1, 2, random, false, -1, 99, 1, 1.4).actualAffordable(.3, 20), 3, "fixed fractional balance");
    }

    private static void boundedDifferential() {
        var random = new Random(0x5132302d3033L);
        for (var mode : DynamicPricing.CurveMode.values()) {
            for (int j = 0; j < 194; j++) {
                var curve = curve(mode, 1 + random.nextInt(7), 5 + random.nextInt(32));
                curve.randomVolumeImpactPercent = 1 + random.nextInt(24);
                int units = 1 + random.nextInt(16);
                int cap = 1 + random.nextInt(16);
                int sign = random.nextBoolean() ? 1 : -1;
                int scale = random.nextInt(5);
                double base = 3.01 + random.nextDouble() * 72;
                long start = random.nextInt(70);
                int perUnit = 1 + random.nextInt(4);
                double market = .3 + random.nextDouble() * 3;
                double balance = random.nextDouble() * 700;
                for (boolean floating : new boolean[]{false, true}) {
                    var test = new Inputs(base, scale, curve, floating, sign, start, perUnit, market);
                    same(test.actualTotal(units), test.legacyTotal(units), "seeded exact total " + mode);
                    same(test.actualAffordable(balance, cap), test.legacyAffordable(balance, cap),
                            "seeded exact wallet cap " + mode);
                    same(test.actualTotal(units), iterativeTotal(test, units), "bounded independent total " + mode);
                    same(test.actualAffordable(balance, cap), iterativeAffordable(test, balance, cap),
                            "bounded independent affordability " + mode);
                }
            }
        }
    }

    private static void legacyNumericEdges() {
        var active = curve(DynamicPricing.CurveMode.RANDOM, 1, 10);
        active.randomVolumeImpactPercent = 0.000001000001;
        var disabled = new DynamicPricing();
        double[] base = {Double.NEGATIVE_INFINITY, Double.NaN, Double.POSITIVE_INFINITY, -1, -0.0,
                Double.MIN_VALUE, 1e-9, Math.nextUp(1e-9), .1, 100, Double.MAX_VALUE};
        double[] balances = {Double.NaN, Double.POSITIVE_INFINITY, -1, 0, 1e-9, 50.98, Double.MAX_VALUE};
        for (var cfg : new DynamicPricing[]{null, disabled, active}) {
            for (boolean floating : new boolean[]{false, true}) {
                for (var price : base) {
                    for (int scale : new int[]{-2, 0, 4, 8}) {
                        for (int sign : new int[]{-1, 0, 1}) {
                            var test = new Inputs(price, scale, cfg, floating, sign, 17, 1, Double.NaN);
                            for (int units : new int[]{-1, 0, 1, 17, 10000}) {
                                same(test.actualTotal(units), test.legacyTotal(units), "compat edge total");
                            }
                            for (double balance : balances) {
                                for (int cap : new int[]{-1, 0, 5, 200, Integer.MAX_VALUE}) {
                                    same(test.actualAffordable(balance, cap), test.legacyAffordable(balance, cap),
                                            "compat edge wallet cap");
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static DynamicPricing curve(DynamicPricing.CurveMode mode, long stepVolume, double percent) {
        var c = new DynamicPricing();
        c.enabled = true;
        c.mode = mode;
        c.stepVolume = stepVolume;
        c.stepPercent = percent;
        c.minMultiplier = .5;
        c.maxMultiplier = 2.5;
        return c;
    }

    private static int iterativeAffordable(Inputs p, double balance, int cap) {
        if (!p.floating) {
            var enough = BigDecimal.valueOf(balance).add(BigDecimal.valueOf(1e-9))
                    .divideToIntegralValue(BigDecimal.valueOf(p.base));
            return Math.min(cap, enough.intValueExact());
        }
        int best = 0;
        for (int candidate = 1; candidate <= cap; candidate++) {
            if (iterativeTotal(p, candidate) <= balance + 1e-9) best = candidate;
        }
        return best;
    }

    private static double iterativeTotal(Inputs p, int units) {
        if (!p.floating) {
            return BigDecimal.valueOf(p.base).multiply(BigDecimal.valueOf(units))
                    .setScale(p.decimals, RoundingMode.HALF_UP).doubleValue();
        }
        var cfg = p.curve;
        double sum = 0;
        double rate = cfg.stepPercent / 100.0;
        double initialMarket = clamp(p.market, cfg.minMultiplier, cfg.maxMultiplier);
        for (int i = 0; i < units; i++) {
            long v = p.start + (long) i * p.perUnit;
            double amount = switch (cfg.mode) {
                case STEP -> 1.0 + p.sign * (v / cfg.stepVolume) * rate;
                case EXPONENTIAL -> StrictMath.pow(1.0 + p.sign * rate, (double) v / cfg.stepVolume);
                case RANDOM -> initialMarket + p.sign * (cfg.randomVolumeImpactPercent / 100.0)
                        * p.perUnit * i / cfg.stepVolume;
            };
            sum += clamp(amount, cfg.minMultiplier, cfg.maxMultiplier);
        }
        BigDecimal price = BigDecimal.valueOf(p.base * sum);
        if (p.decimals == 0) {
            return price.setScale(6, RoundingMode.HALF_UP).setScale(0, RoundingMode.CEILING).doubleValue();
        }
        return price.setScale(p.decimals, RoundingMode.HALF_UP).doubleValue();
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static void same(double actual, double expected, String why) {
        if (Double.doubleToLongBits(actual) != Double.doubleToLongBits(expected)) {
            throw new AssertionError(why + ": " + actual + " != " + expected);
        }
        checks++;
    }
}
