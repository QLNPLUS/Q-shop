package com.qshop.market;

import com.qshop.api.DynamicPricingMath;
import com.qshop.api.RandomMarketEngine;
import com.qshop.api.RandomMarketEngine.State;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.DynamicPricing.RandomInterval;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

public final class EntryMarketRuntimeChecks {
    private static final long WORLD_SEED = 20221202L;
    private static final String KEY = "15:fixture_pending00000000-0000-4000-8000-000000000204";
    private static final long EPOCH = 2L;
    private static int checks;

    public static void main(String[] args) {
        clocks();
        deterministicSeedAndStart();
        restoreAndReplay();
        boundedCatchUp();
        System.out.println("EntryMarketRuntimeChecks: " + checks + " checks passed");
    }

    private static void clocks() {
        List<String> calls = new ArrayList<>();
        LongSupplier noWallClock = () -> { throw new AssertionError("game clock queried wall time"); };
        eq(MarketClockMath.randomBucket(null, () -> {
            calls.add("game");
            return 23_999L;
        }, () -> {
            calls.add("offset");
            return 1;
        }, noWallClock), 0L, "null still means game day");
        check(calls.equals(List.of("game", "offset")), "game time sampled once, before reset offset");
        eq(MarketClockMath.gameDay(24_001L, 1), 1L, "reset-shifted day boundary");
        eq(MarketClockMath.gameDay(0L, 1), -1L, "day uses floor for a negative offset");
        eq(MarketClockMath.gameDay(Long.MIN_VALUE, 1), Math.floorDiv(Long.MAX_VALUE, 24_000L),
                "clock subtraction remains Java long arithmetic");
        eq(MarketClockMath.randomBucket(RandomInterval.MINECRAFT_HOUR, () -> 999L, () -> 1, noWallClock),
                0L, "hour immediately before reset-shifted edge");
        eq(MarketClockMath.randomBucket(RandomInterval.MINECRAFT_HOUR, () -> 1001L, () -> 1, noWallClock),
                1L, "hour interval is 1000 ticks");
        eq(MarketClockMath.randomBucket(RandomInterval.MINECRAFT_HOUR, () -> 0L, () -> 1, noWallClock),
                -1L, "hour floors negative shifted time");
        RandomInterval[] intervals = { RandomInterval.REAL_10M, RandomInterval.REAL_30M,
                RandomInterval.REAL_1H, RandomInterval.REAL_6H, RandomInterval.REAL_24H };
        long[] durations = { 600_000L, 1_800_000L, 3_600_000L, 21_600_000L, 86_400_000L };
        for (int i = 0; i < intervals.length; i++) {
            long ms = durations[i];
            eq(realBucket(intervals[i], ms - 1), 0, intervals[i] + " before edge");
            eq(realBucket(intervals[i], ms), 1, intervals[i] + " on edge");
            eq(realBucket(intervals[i], -1), 0, intervals[i] + " uses truncation before the epoch");
            eq(realBucket(intervals[i], -ms), -1, intervals[i] + " negative exact edge");
        }
    }

    private static long realBucket(RandomInterval interval, long value) {
        return MarketClockMath.randomBucket(interval,
                () -> { throw new AssertionError("real bucket sampled game time"); },
                () -> { throw new AssertionError("real bucket sampled reset offset"); },
                () -> value);
    }

    private static void deterministicSeedAndStart() {
        eq(EntryMarketRuntime.mixSeed(WORLD_SEED, KEY, EPOCH, 108), -2940018506822987458L, "V2 fixture seed");
        eq(EntryMarketRuntime.mixSeed(WORLD_SEED, "fixture_legacy|00000000-0000-4000-8000-000000000202", EPOCH, 108),
                4059957940855900754L, "legacy delimiter stays a separate seed domain");
        eq(EntryMarketRuntime.mixSeed(-3, "\u6d4b\u8bd5\ud83d\udd12", -1, -2), 3476871094515183823L,
                "rule key hashed as UTF-16 code units");
        eq(EntryMarketRuntime.mixSeed(-3, null, -1, -2), 1355265065488983371L, "null legacy key handling");
        near(EntryMarketRuntime.startingBaseline(null, 1.125, .5, 2), 1.125, "inherit old multiplier only");
        near(EntryMarketRuntime.startingBaseline(null, Double.NaN, .5, 2), 1.0, "invalid legacy resets to neutral");
        near(EntryMarketRuntime.startingBaseline(null, 9, .5, 2), 2, "legacy seed is bounded");
        State previous = new State(8, 1.5);
        previous.logOffset = Math.log(.8);
        near(EntryMarketRuntime.startingBaseline(previous, 1.125, .5, 2), 1.2, "reconfigured V2 prefers its own quote");
        eq(previous.bucket, 8L, "choosing an initial quote does not edit the old bucket");
    }

    private static void restoreAndReplay() {
        check(EntryMarketRuntime.validPersistedBase(1.25, .03), "valid NBT numerics");
        check(!EntryMarketRuntime.validPersistedBase(0, 0), "zero base is invalid");
        check(!EntryMarketRuntime.validPersistedBase(Double.POSITIVE_INFINITY, 0), "non-finite base is invalid");
        check(!EntryMarketRuntime.validPersistedBase(1, Double.NaN), "non-finite offset is invalid");
        State invalid = new State(0, 1);
        EntryMarketRuntime.restoreScalars(invalid, -1, -2, 701);
        eq(invalid.periodUnits, 0, "negative units become zero");
        eq(invalid.idlePeriods, 0, "negative idle becomes zero");
        near(invalid.logOffset, 700, "positive offset clamp");
        EntryMarketRuntime.restoreScalars(invalid, Long.MAX_VALUE, Integer.MAX_VALUE, -701);
        eq(invalid.periodUnits, Long.MAX_VALUE, "full long volume");
        eq(invalid.idlePeriods, Integer.MAX_VALUE, "full int idle");
        near(invalid.logOffset, -700, "negative offset clamp");
        EntryMarketRuntime.restoreQueue(invalid, 65, index -> {
            check(index < 64, "never read a pending slot beyond its fixed width");
            return index == 2 ? Double.NaN : (double) index;
        });
        near(invalid.pending[2], 0, "invalid queue index becomes zero, without shifting its successors");
        near(invalid.pending[3], 3, "pending successor retains its raw index");
        near(invalid.pending[63], 63, "last pending slot");
        List<Double> points = new ArrayList<>();
        EntryMarketRuntime.restoreHistory(26, 24, i -> i == 2 ? Double.NaN : i, points::add);
        eq(points.size(), 24, "slice the last raw 24 entries before adapter validation");
        check(Double.isNaN(points.get(0)), "adapter still receives raw invalid value for native filtering");
        near(points.get(1), 3, "raw history preserves order");
        near(points.get(23), 25, "raw history includes last saved point");

        State saved = savedFixture();
        DynamicPricing dp = random(0.0);
        var params = dp.marketParams();
        List<Double> updates = new ArrayList<>();
        eq(EntryMarketRuntime.catchUp(saved, 107, dp, params, () -> 1, WORLD_SEED, KEY, EPOCH, updates::add),
                0, "same bucket does not consume persisted pressure");
        eq(EntryMarketRuntime.catchUp(saved, 106, dp, params, () -> 1, WORLD_SEED, KEY, EPOCH, updates::add),
                0, "rewind does not consume pressure");
        eq(saved.periodUnits, 3, "a same-bucket or rewind read does not consume old units");
        near(RandomMarketEngine.quote(saved, .5, 2), 1.289078945690609, "existing SNBT fixture quote");
        eq(EntryMarketRuntime.catchUp(saved, 108, dp, params, () -> 1, WORLD_SEED, KEY, EPOCH, updates::add),
                1, "next bucket advances exactly once");
        eq(saved.periodUnits, 0, "catch-up closes old units, never adds a new trade");
        near(saved.baseline, 1.25, "zero amplitude stays noise-free");
        near(saved.pending[0], 0.015392208227225666, "the pending head shifts once");
        eq(updates.size(), 1, "one point after one advance");
        near(updates.get(0), 1.3223538982164642, "next quote matches existing SNBT fixture expectation");
    }

    private static void boundedCatchUp() {
        State state = savedFixture();
        DynamicPricing dp = random(0d);
        var params = dp.marketParams();
        List<Double> updates = new ArrayList<>();
        check(EntryMarketRuntime.mayCatchUp(state, 240, false, 0, 0), "first work at tick zero");
        eq(EntryMarketRuntime.catchUp(state, 240, dp, params, () -> 1, WORLD_SEED, KEY, EPOCH, updates::add),
                64, "first tick budget");
        eq(state.bucket, 171, "progress is bounded");
        check(!EntryMarketRuntime.mayCatchUp(state, 240, true, 0, 0), "a second quote in the same tick is gated");
        check(EntryMarketRuntime.mayCatchUp(state, 240, true, 0, 1), "next tick can continue");
        eq(EntryMarketRuntime.catchUp(state, 240, dp, params, () -> 1, WORLD_SEED, KEY, EPOCH, updates::add),
                64, "second tick budget");
        eq(state.bucket, 235, "not yet ready");
        check(EntryMarketRuntime.mayCatchUp(state, 240, true, Integer.MAX_VALUE, Integer.MIN_VALUE),
                "server tick is an int equality token, including overflow");
        eq(EntryMarketRuntime.catchUp(state, 240, dp, params, () -> 1, WORLD_SEED, KEY, EPOCH, updates::add),
                5, "last tick reaches target and stops");
        eq(state.bucket, 240, "ready bucket");
        eq(updates.size(), 133, "all intermediate buckets processed exactly once");
        check(!EntryMarketRuntime.mayCatchUp(state, 240, true, 2, 3), "target reached without extra advance");
        check(!EntryMarketRuntime.mayCatchUp(state, 239, true, 2, 3), "backward target does not reopen an old bucket");
        State noisy = new State(107, 1.25);
        DynamicPricing nonzero = random(10);
        double expectedNoise = DynamicPricingMath.nextRandomMultiplier(nonzero, 1.25, -2940018506822987458L);
        eq(EntryMarketRuntime.catchUp(noisy, 108, nonzero, nonzero.marketParams(), () -> 1,
                WORLD_SEED, KEY, EPOCH, value -> {}), 1, "one stochastic step");
        near(noisy.baseline, expectedNoise, "independent baseline uses the persisted entry key, epoch and next bucket");
    }

    private static DynamicPricing random(double amplitude) {
        DynamicPricing config = new DynamicPricing();
        config.enabled = true;
        config.mode = DynamicPricing.CurveMode.RANDOM;
        config.randomV2 = true;
        config.stepPercent = amplitude;
        config.minMultiplier = .5;
        config.maxMultiplier = 2;
        return config;
    }

    private static State savedFixture() {
        State state = new State(107, 1.25);
        EntryMarketRuntime.restoreScalars(state, 3L, 0, 0.030784416454451333);
        double[] pending = { 0.023088312340838496, 0.015392208227225666, 0.007696104113612833 };
        EntryMarketRuntime.restoreQueue(state, pending.length, i -> pending[i]);
        return state;
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static void eq(long actual, long expected, String label) {
        check(actual == expected, label + " (expected " + expected + ", got " + actual + ")");
    }

    private static void near(double actual, double expected, String label) {
        check(Math.abs(actual - expected) <= 1e-12, label + " (expected " + expected + ", got " + actual + ")");
    }
}
