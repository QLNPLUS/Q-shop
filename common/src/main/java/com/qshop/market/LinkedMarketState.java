package com.qshop.market;

import com.qshop.api.RandomMarketEngine;
import com.qshop.shop.DynamicPricing;

import java.util.ArrayList;
import java.util.List;

/** Server-owned per-market runtime. Native adapters can serialize without depending on client classes. */
public final class LinkedMarketState {
    public static final int HISTORY_LIMIT = 48;
    private final RandomMarketEngine.State engine;
    private final ArrayList<Double> history = new ArrayList<>();
    private long up;
    private long down;
    private long revision;
    private String policyKey;
    private int lastWorkTick;
    private boolean workTickSet;

    public LinkedMarketState(String policyKey, long bucket, double baseline) {
        this.policyKey = policyKey;
        this.engine = new RandomMarketEngine.State(bucket, baseline);
    }

    public RandomMarketEngine.State engine() { return engine; }
    public List<Double> history() { return List.copyOf(history); }
    public String policyKey() { return policyKey; }
    public long increaseUnits() { return up; }
    public long decreaseUnits() { return down; }
    public long revision() { return revision; }
    public double multiplier(DynamicPricing policy) {
        return RandomMarketEngine.quote(engine, policy.minMultiplier, policy.maxMultiplier);
    }
    public void restore(long increase, long decrease, long revision) {
        up = Math.max(0, increase);
        down = Math.max(0, decrease);
        engine.periodUnits = MarketLinkRules.addSaturated(up, down);
        this.revision = Math.max(0, revision);
    }
    public void addPoint(double value) {
        if (!Double.isFinite(value) || value <= 0) return;
        if (history.size() >= HISTORY_LIMIT) history.remove(0);
        history.add(value);
    }
    public void changePoint(double value) {
        if (!Double.isFinite(value) || value <= 0) return;
        if (history.isEmpty()) addPoint(value);
        else history.set(history.size()-1, value);
    }
    public void invalidateQuote() {
        // The wrap limit is unreachable in a running game; remain nonnegative and avoid a frozen stamp.
        revision = revision == Long.MAX_VALUE ? 0 : revision + 1;
    }
    public boolean takeCatchUpBudget(long target, int serverTick) {
        if (engine.bucket >= target || (workTickSet && lastWorkTick == serverTick)) return false;
        workTickSet = true;
        lastWorkTick = serverTick;
        return true;
    }

    public boolean record(int actualUnits, int weight, int sign, DynamicPricing policy) {
        long delta = MarketLinkRules.weightedUnits(actualUnits, weight);
        if (delta == 0 || sign == 0) return false;
        if (sign > 0) up = MarketLinkRules.addSaturated(up, delta);
        else down = MarketLinkRules.addSaturated(down, delta);
        RandomMarketEngine.trade(engine, delta, sign, policy.randomVolumeImpactPercent, policy.stepVolume,
                policy.minMultiplier, policy.maxMultiplier);
        double after = multiplier(policy);
        // Volume is shared UI state even at clamped or zero instantaneous impact.
        invalidateQuote();
        changePoint(after);
        return true;
    }

    /** Release one existing V2 bucket using net direction; neither side alone owns the group policy. */
    public boolean advance(long successor, double baseline, DynamicPricing policy) {
        int sign = Long.compare(up, down);
        long abs = sign >= 0 ? up - down : down - up;
        double before = multiplier(policy);
        boolean result = RandomMarketEngine.advanceWithPressure(engine, successor, baseline, abs, sign,
                up != 0 || down != 0, policy.marketParams(), policy.minMultiplier, policy.maxMultiplier);
        if (result) {
            boolean volumeChanged = up != 0 || down != 0;
            up = 0;
            down = 0;
            double after = multiplier(policy);
            if (volumeChanged || Double.compare(before, after) != 0) invalidateQuote();
            addPoint(after);
        }
        return result;
    }

    public void rebase(String newPolicyKey, long now, DynamicPricing newPolicy) {
        // An operator changed the whole group's rules: keep its visible base inside the new band, no debt transfer.
        double price = multiplier(newPolicy);
        policyKey = newPolicyKey;
        engine.bucket = now;
        engine.baseline = price;
        engine.logOffset = 0;
        engine.idlePeriods = 0;
        restore(0, 0, revision);
        java.util.Arrays.fill(engine.pending, 0);
        invalidateQuote();
        addPoint(price);
    }
}
