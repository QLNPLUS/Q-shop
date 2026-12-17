package com.qshop.market;

import java.util.regex.Pattern;

/** Shared validation for an explicitly selected market ID and weighted recipe unit. */
public final class MarketLinkRules {
    public static final int MAX_WEIGHT = 1_000_000;
    public static final int MAX_MARKETS = 256;
    private static final Pattern ID = Pattern.compile("[a-z0-9_][a-z0-9_.-]*:[a-z0-9_][a-z0-9_./-]*");
    private MarketLinkRules() {}

    public static boolean validId(String id) {
        return id != null && id.length() <= 96 && ID.matcher(id).matches();
    }
    public static boolean validWeight(int weight) {
        return weight > 0 && weight <= MAX_WEIGHT;
    }
    public static long weightedUnits(int completed, int weight) {
        return completed > 0 && validWeight(weight) ? Math.multiplyExact((long) completed, (long) weight) : 0L;
    }
    public static long addSaturated(long current, long add) {
        if (current < 0 || add < 0) throw new IllegalArgumentException("negative market volume");
        return current > Long.MAX_VALUE - add ? Long.MAX_VALUE : current + add;
    }
}
