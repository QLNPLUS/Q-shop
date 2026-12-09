package com.qshop.api;

import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryPricingRule;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Portable comparison against the 2.2.0 price contract, not a Minecraft transaction harness.
 * Run with one argument, the checked-in JSONL fixture. The fixture uses one ordered
 * case with a flat numeric array per line; deliberately no runtime JSON dependency.
 */
public final class PricingGoldenFixtures {
    private static final double MIN = 0.1;
    private static final double MAX = 5;
    private static final Pattern ROW = Pattern.compile(
            "\\{\\s*\"case\"\\s*:\\s*\"([a-z0-9_]+)\"\\s*,\\s*\"expected\"\\s*:\\s*\\[([^]]+)\\]\\s*}");
    private static final Pattern NUMBER = Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?");

    private PricingGoldenFixtures() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("usage: PricingGoldenFixtures <pricing-v2.2.0.jsonl>");
        compare(Path.of(args[0]), scenarios());
    }

    private static void compare(Path fixture, Map<String, List<Observation>> remaining) throws Exception {
        int cases = 0;
        int observations = 0;
        int lineNumber = 0;
        for (String line : Files.readAllLines(fixture)) {
            lineNumber++;
            var row = ROW.matcher(line.trim());
            if (!row.matches()) throw new AssertionError(fixture + ":" + lineNumber + ": invalid golden row");
            String name = row.group(1);
            var actual = remaining.remove(name);
            if (actual == null) throw new AssertionError("unknown or duplicate golden case: " + name);
            String[] expected = row.group(2).split(",", -1);
            if (actual.size() != expected.length) throw new AssertionError(name + ": differing observation count");
            for (int i = 0; i < expected.length; i++) {
                String value = expected[i].trim();
                if (!NUMBER.matcher(value).matches()) throw new AssertionError(name + ": not a JSON number: " + value);
                actual.get(i).check(name + "[" + i + "]", new BigDecimal(value));
            }
            observations += expected.length;
            cases++;
        }
        if (!remaining.isEmpty()) throw new AssertionError("missing golden cases: " + remaining.keySet());
        System.out.println("PricingGoldenFixtures: " + cases + " scenarios, " + observations + " observations passed");
    }

    private record Observation(double value, boolean exact) {
        void check(String name, BigDecimal expected) {
            double wanted = expected.doubleValue();
            if (!Double.isFinite(value) || !Double.isFinite(wanted)
                    || (exact ? BigDecimal.valueOf(value).compareTo(expected) != 0
                              : Math.abs(value - wanted) > 1e-12 * Math.max(1.0, Math.abs(wanted)))) {
                throw new AssertionError(name + ": expected " + expected + (exact ? " exactly" : " within tolerance")
                        + ", got " + value);
            }
        }
    }
    private static Observation exact(double n) { return new Observation(n, true); }
    private static Observation near(double n) { return new Observation(n, false); }

    private static Map<String, List<Observation>> scenarios() {
        Map<String, List<Observation>> out = new LinkedHashMap<>();
        var step = curve(DynamicPricing.CurveMode.STEP, 2, 10);
        var exp = curve(DynamicPricing.CurveMode.EXPONENTIAL, 1, 10);
        out.put("step", List.of(exact(total(step, 1L, 1, 3, 2, 1)), exact(total(step, 1L, -1, 3, 2, 1)),
                exact(DynamicPricingMath.maxAffordableUnits(319, 100, 2, step, 1, 1L, 1, 3, 1)),
                exact(DynamicPricingMath.maxAffordableUnits(320, 100, 2, step, 1, 1L, 1, 3, 1))));
        out.put("exponential", List.of(exact(total(exp, 0L, 1, 3, 2, 1)), exact(total(exp, 0L, -1, 3, 2, 1)),
                exact(DynamicPricingMath.maxAffordableUnits(330, 100, 2, exp, 1, 0L, 1, 3, 1)),
                exact(DynamicPricingMath.maxAffordableUnits(331, 100, 2, exp, 1, 0L, 1, 3, 1))));

        var random = curve(DynamicPricing.CurveMode.RANDOM, 10, 15);
        random.randomVolumeImpactPercent = 1;
        var tick = new ArrayList<Observation>();
        double baseline = 1;
        for (long seed = 0; seed < 5; seed++) {
            baseline = DynamicPricingMath.nextRandomMultiplier(random, baseline, seed);
            tick.add(exact(baseline)); // rounded tagged V1/V2 baseline, not raw log math
        }
        out.put("seeded_random_baseline", tick);
        out.put("random_instant_pricing", List.of(exact(total(random, 0, -1, 3, 2, 1)),
                exact(total(random, 0, -1, 3, 0, 1)),
                exact(total(random, 0, 1, 3, 2, 1)),
                exact(total(random, 0, 1, 3, 0, 1)),
                exact(DynamicPricingMath.randomPostTradeMultiplier(random, -1, 1, 3))));

        // One selected floating leg even when a currency appears on both sides.
        var gold = List.of(new CurrencyAmount("gold", 100));
        var receive = List.of(new CurrencyAmount("gold", 20), new CurrencyAmount("silver", 10));
        var auto = EntryPricingRule.resolve(step, 0, gold, 1, List.of(), false);
        var invalid = EntryPricingRule.resolve(step, 1, gold, 1, receive, false);
        step.quoteSide = "PAY";
        step.quoteCurrency = "gold";
        var mix = EntryPricingRule.resolve(step, 1, gold, 1, receive, false);
        var exchange = EntryPricingRule.resolve(step, 0, gold, 0, receive, false);
        out.put("trade_rules", List.of(exact(auto.sign(step)), exact(invalid.valid() ? 1 : 0),
                exact(mix.sign(step)), exact(exchange.sign(step)),
                exact(mix.matches(true, "gold") ? total(step, 2, mix.sign(step), 1, 2, 1) : 100),
                exact(mix.matches(false, "gold") ? total(step, 2, mix.sign(step), 1, 2, 1) : 20),
                exact(mix.matches(false, "silver") ? total(step, 2, mix.sign(step), 1, 2, 1) : 10),
                exact(invalid.matches(true, "gold") ? total(step, 2, invalid.sign(step), 1, 2, 1) : 100)));
        step.quoteSide = "REWARD";
        step.quoteCurrency = "silver";
        var exchangeSell = EntryPricingRule.resolve(step, 0, gold, 0, receive, false);
        out.put("reverse_exchange", List.of(exact(exchangeSell.sign(step)),
                exact(exchangeSell.matches(true, "gold") ? 1 : 0),
                exact(exchangeSell.matches(false, "silver") ? 1 : 0)));

        var buy = new RandomMarketEngine.State(41, 1);
        var sell = new RandomMarketEngine.State(41, 1);
        var other = new RandomMarketEngine.State(41, 1);
        var v2 = new RandomMarketEngine.Params(100, 4, 8, 999, 0, 0, 15, 60);
        RandomMarketEngine.trade(buy, 100, 1, 0, 10, MIN, MAX);
        RandomMarketEngine.trade(sell, 100, -1, 0, 10, MIN, MAX);
        List<Observation> buyPrice = new ArrayList<>();
        List<Observation> sellPrice = new ArrayList<>();
        for (long bucket = 42; bucket <= 45; bucket++) {
            RandomMarketEngine.advanceOne(buy, bucket, 1, 1, v2, MIN, MAX);
            RandomMarketEngine.advanceOne(sell, bucket, 1, -1, v2, MIN, MAX);
            buyPrice.add(near(RandomMarketEngine.quote(buy, MIN, MAX)));
            sellPrice.add(near(RandomMarketEngine.quote(sell, MIN, MAX)));
        }
        out.put("delayed_buy", buyPrice);
        out.put("delayed_sell", sellPrice);

        // Empty buckets apply the recovery ramp to the log offset, not the price itself.
        var recovery = new RandomMarketEngine.Params(100, 0, 0, 2, 10, 25, 15, 60);
        var cold = new RandomMarketEngine.State(41, 1);
        RandomMarketEngine.trade(cold, 10, -1, 20, 10, MIN, MAX);
        RandomMarketEngine.advanceOne(cold, 42, 1, -1, recovery, MIN, MAX);
        List<Observation> idle = new ArrayList<>();
        for (long bucket = 43; bucket <= 48; bucket++) {
            RandomMarketEngine.advanceOne(cold, bucket, 1, -1, recovery, MIN, MAX);
            idle.add(near(RandomMarketEngine.quote(cold, MIN, MAX)));
        }
        out.put("idle_recovery", idle);

        var split = new RandomMarketEngine.State(41, 1);
        var bulk = new RandomMarketEngine.State(41, 1);
        for (int i = 0; i < 100; i++) RandomMarketEngine.trade(split, 1, -1, 1, 1000, MIN, MAX);
        RandomMarketEngine.trade(bulk, 100, -1, 1, 1000, MIN, MAX);
        // A non-filled request is never a successful trade. This pure fixture
        // asserts no mutation for zero units, not the Minecraft-side failure path.
        RandomMarketEngine.trade(other, 0, 1, 1, 10, MIN, MAX);
        out.put("filled_units_and_isolation", List.of(exact(split.periodUnits), exact(bulk.periodUnits),
                near(RandomMarketEngine.quote(split, MIN, MAX)), near(RandomMarketEngine.quote(bulk, MIN, MAX)),
                exact(other.periodUnits), near(RandomMarketEngine.quote(other, MIN, MAX))));
        RandomMarketEngine.advanceOne(bulk, 42, 1, -1, v2, MIN, MAX);
        var restored = new RandomMarketEngine.State(bulk.bucket, bulk.baseline);
        restored.logOffset = bulk.logOffset;
        restored.periodUnits = bulk.periodUnits;
        restored.idlePeriods = bulk.idlePeriods;
        System.arraycopy(bulk.pending, 0, restored.pending, 0, restored.pending.length);
        boolean replay = RandomMarketEngine.advanceOne(restored, 42, .8, -1, v2, MIN, MAX);
        boolean backward = RandomMarketEngine.advanceOne(restored, 41, .8, -1, v2, MIN, MAX);
        RandomMarketEngine.advanceOne(restored, 43, 1, -1, v2, MIN, MAX);
        out.put("bucket_replay", List.of(exact(replay ? 1 : 0), exact(backward ? 1 : 0), exact(restored.bucket),
                near(RandomMarketEngine.quote(restored, MIN, MAX))));
        return out;
    }

    private static DynamicPricing curve(DynamicPricing.CurveMode mode, long step, double rate) {
        var dp = new DynamicPricing();
        dp.enabled = true;
        dp.mode = mode;
        dp.stepVolume = step;
        dp.stepPercent = rate;
        dp.minMultiplier = MIN;
        dp.maxMultiplier = MAX;
        return dp;
    }

    private static double total(DynamicPricing dp, long start, int sign, int units, int decimals, double baseline) {
        return DynamicPricingMath.totalAmount(100, decimals, dp, sign, start, units,
                DynamicPricingMath.volumePerUnit(dp, 64), baseline);
    }
}
