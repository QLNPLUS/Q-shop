package com.qshop.market;

import com.qshop.api.DynamicPricingMath;
import com.qshop.api.RandomMarketEngine;
import com.qshop.api.RandomMarketEngine.Params;
import com.qshop.api.RandomMarketEngine.State;
import com.qshop.shop.DynamicPricing;

import java.util.function.DoubleConsumer;
import java.util.function.IntSupplier;
import java.util.function.IntToDoubleFunction;

/** Calculations for an existing per-entry market; scheduling, I/O, and notifications stay with the caller. */
public final class EntryMarketRuntime {
    public static final int CATCH_UP_PER_TICK = 64;

    private EntryMarketRuntime() {}

    public static long mixSeed(long worldSeed, String key, long epoch, long bucket) {
        long h = worldSeed ^ (epoch * 0x9E3779B97F4A7C15L) ^ (bucket * 0xBF58476D1CE4E5B9L);
        if (key != null) {
            for (int i = 0; i < key.length(); i++) {
                h = (h * 31L) ^ key.charAt(i);
            }
        }
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    /** A changed V2 rule starts from its own quote; initial opt-in can inherit only the V1 multiplier. */
    public static double startingBaseline(State previousV2, double legacyMultiplier, double min, double max) {
        double start = previousV2 != null ? RandomMarketEngine.quote(previousV2, min, max) : legacyMultiplier;
        if (!Double.isFinite(start) || start <= 0d) {
            start = 1d;
        }
        return Math.max(min, Math.min(max, start));
    }

    public static boolean mayCatchUp(State state, long target, boolean workTickSet, int lastWorkTick, int currentTick) {
        return state.bucket < target && (!workTickSet || lastWorkTick != currentTick);
    }

    /**
     * Release at most one tick's budget of overdue buckets, in order. The caller applies the tick
     * latch and marks dirty/announces as before. This can run while reading a quote; it never records
     * a new trade. {@code quotePoint} is called once after each successfully advanced bucket.
     */
    public static int catchUp(State state, long target, DynamicPricing pricing, Params params, IntSupplier fixedSign,
                              long worldSeed, String key, long epoch, DoubleConsumer quotePoint) {
        int count = 0;
        while (count < CATCH_UP_PER_TICK && state.bucket < target) {
            long next = state.bucket + 1;
            double baseline = pricing.stepPercent <= 0d ? state.baseline : DynamicPricingMath.nextRandomMultiplier(
                    pricing, state.baseline, mixSeed(worldSeed, key, epoch, next));
            if (!RandomMarketEngine.advanceOne(state, next, baseline, fixedSign.getAsInt(), params,
                    pricing.minMultiplier, pricing.maxMultiplier)) {
                break;
            }
            quotePoint.accept(RandomMarketEngine.quote(state, pricing.minMultiplier, pricing.maxMultiplier));
            count++;
        }
        return count;
    }

    /** This is a numeric check only: the adapter still checks that bucket and base have the right tag types. */
    public static boolean validPersistedBase(double base, double offset) {
        return Double.isFinite(base) && base > 0 && Double.isFinite(offset);
    }

    /** Fill a newly constructed state after the native reader has admitted the record. */
    public static void restoreScalars(State state, long units, int idle, double offset) {
        state.periodUnits = Math.max(0, units);
        state.idlePeriods = Math.max(0, idle);
        state.logOffset = Math.max(-700, Math.min(700, offset));
    }

    /** The native reader defines list/tag validity and supplies the old missing-value behavior. */
    public static void restoreQueue(State state, int size, IntToDoubleFunction read) {
        for (int i = 0; i < Math.min(state.pending.length, size); i++) {
            double value = read.applyAsDouble(i);
            if (Double.isFinite(value)) {
                state.pending[i] = value;
            }
        }
    }

    /** Slice the last raw positions before the adapter's existing point validation. */
    public static void restoreHistory(int size, int limit, IntToDoubleFunction read, DoubleConsumer appendPoint) {
        for (int i = Math.max(0, size - limit); i < size; i++) {
            appendPoint.accept(read.applyAsDouble(i));
        }
    }
}
