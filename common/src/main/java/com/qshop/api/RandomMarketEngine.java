package com.qshop.api;

/**
 * Deterministic, Minecraft-independent arithmetic for one one-way market entry.
 * A State belongs to exactly one entry. Fractions below are natural-log price
 * offsets; its baseline is the independent random walk, not the displayed quote.
 */
public final class RandomMarketEngine {
    public static final int QUEUE_SIZE = 64;
    private RandomMarketEngine() {}

    /** Percentage arguments are in percent points: 8 means 8%, not 0.08. */
    public record Params(long referenceUnits, int maxPeriods, double maxImpactPercent,
                         int idleGrace, double idleGainPercent, double idleCapPercent,
                         double periodCapPercent, double totalCapPercent) {
        public Params {
            referenceUnits = Math.max(1L, referenceUnits);
            maxPeriods = Math.max(0, Math.min(QUEUE_SIZE, maxPeriods));
            maxImpactPercent = capPct(maxImpactPercent, 99.99);
            idleGrace = Math.max(0, Math.min(1_000_000, idleGrace));
            idleGainPercent = capPct(idleGainPercent, 100);
            idleCapPercent = capPct(idleCapPercent, 100);
            periodCapPercent = capPct(periodCapPercent, 99.99);
            totalCapPercent = capPct(totalCapPercent, 99.99);
        }

        public static Params defaults() {
            return new Params(100, 4, 8, 2, 5, 25, 15, 60);
        }
        private static double capPct(double v, double upper) {
            return Double.isFinite(v) ? Math.max(0, Math.min(upper, v)) : 0;
        }
    }

    /** Serializable by the platform adapter; pending[0] belongs to bucket + 1. */
    public static final class State {
        public long bucket, periodUnits;
        public int idlePeriods;
        public double baseline, logOffset;
        public final double[] pending = new double[QUEUE_SIZE];
        public State(long bucket, double baseline) {
            this.bucket = bucket;
            this.baseline = validPositive(baseline) ? baseline : 1.0;
        }
    }

    /** No history append, volume consumption, or scheduled payment on a quote. */
    public static double quote(State s, double min, double max) {
        requireBounds(min, max);
        double base = boundedBaseline(s.baseline, min, max);
        double offset = finiteOrZero(s.logOffset);
        return clamp(base * Math.exp(offset), min, max);
    }

    /**
     * Record the ACTUALLY completed number of recipe units exactly once.
     * Consistent with the batch-pricing ramp: each additional unit shifts the
     * quoted multiplier by sign * (instantImpactPercent/100) / instantStep.
     * There is no rounding to a display precision here, even for tiny trades.
     */
    public static void trade(State s, long actualUnits, int fixedSign, double instantImpactPercent,
                             long instantStep, double min, double max) {
        requireBounds(min, max);
        int sign = Integer.signum(fixedSign);
        if (actualUnits <= 0 || sign == 0) return;
        long previous = Math.max(0L, s.periodUnits);
        s.periodUnits = previous > Long.MAX_VALUE - actualUnits ? Long.MAX_VALUE : previous + actualUnits;
        s.idlePeriods = 0;
        if (!(instantImpactPercent > 0) || !Double.isFinite(instantImpactPercent)) return;
        double current = quote(s, min, max);
        double shift = (instantImpactPercent / 100.0) * ((double)actualUnits / Math.max(1L, instantStep));
        double after = clamp(current + sign * shift, min, max);
        if (after != current) s.logOffset = Math.log(after / boundedBaseline(s.baseline, min, max));
    }

    /**
     * Close s.bucket and open exactly its successor. The caller supplies one
     * independent baseline update, seeded by entry and bucket. Missing buckets
     * are advanced explicitly by the caller (bounded work per tick). Replays and
     * backward time are no-ops; jumping forward is an adapter error.
     */
    public static boolean advanceOne(State s, long nextBucket, double nextIndependentBaseline,
                                     int fixedSign, Params p, double min, double max) {
        long qty = Math.max(0L, s.periodUnits);
        return advanceWithPressure(s, nextBucket, nextIndependentBaseline, qty, fixedSign, qty != 0, p, min, max);
    }

    /** Grouped markets use net pressure, but opposing trades still make the bucket active. */
    public static boolean advanceWithPressure(State s, long nextBucket, double nextIndependentBaseline,
                                              long absolutePressure, int pressureSign, boolean hadTrades,
                                              Params p, double min, double max) {
        requireBounds(min, max);
        if (nextBucket <= s.bucket) return false;
        if (nextBucket != s.bucket + 1L) throw new IllegalArgumentException("advance each market bucket in order");
        int sign = Integer.signum(pressureSign);
        if (hadTrades) {
            s.idlePeriods = 0;
            if (sign != 0 && absolutePressure > 0) schedule(s, absolutePressure, sign, p);
        } else {
            s.idlePeriods = Math.max(0, s.idlePeriods);
            if (s.idlePeriods < Integer.MAX_VALUE) s.idlePeriods++;
        }
        double due = finiteOrZero(s.pending[0]);
        System.arraycopy(s.pending, 1, s.pending, 0, QUEUE_SIZE - 1);
        s.pending[QUEUE_SIZE - 1] = 0;
        s.periodUnits = 0;
        s.bucket = nextBucket;
        s.baseline = boundedBaseline(validPositive(nextIndependentBaseline) ? nextIndependentBaseline : s.baseline, min, max);

        double offset = finiteOrZero(s.logOffset);
        double periodCap = p.periodCapPercent() / 100;
        double totalCap = p.totalCapPercent() / 100;
        // Discard excess at release; do not defer capped pressure to a later
        // bucket. Instantaneous moves can already put offset outside this cap:
        // clipping a new impulse must never itself move the quote backwards.
        double delta = clamp(due, Math.log1p(-periodCap), Math.log1p(periodCap));
        if (delta > 0) offset += Math.min(delta, Math.max(0, Math.log1p(totalCap) - offset));
        if (delta < 0) offset += Math.max(delta, Math.min(0, Math.log1p(-totalCap) - offset));
        if (s.idlePeriods > p.idleGrace()) {
            double recovery = Math.min(p.idleCapPercent(),
                    (double)(s.idlePeriods - p.idleGrace()) * p.idleGainPercent()) / 100.0;
            offset *= 1.0 - recovery;
        }
        // Keep the internal displacement inside the actual price band: movement
        // lost at a hard limit must not silently accumulate behind that limit.
        s.logOffset = clamp(offset, Math.log(min/s.baseline), Math.log(max/s.baseline));
        return true;
    }

    private static void schedule(State s, long qty, int sign, Params p) {
        double r = Math.min(1.0, (double)qty / p.referenceUnits());
        int n = (int)Math.ceil(p.maxPeriods() * Math.sqrt(r));
        if (n == 0 || p.maxImpactPercent() == 0) return;
        double y = p.maxImpactPercent() * r / 100;
        double logTarget = Math.log1p(sign * y);
        double weightSum = n * (n + 1.0) / 2.0;
        for (int k = 0; k < n; k++) {
            s.pending[k] = finiteOrZero(s.pending[k]) + logTarget * ((n - k) / weightSum);
        }
    }

    private static boolean validPositive(double x) { return Double.isFinite(x) && x > 0; }
    private static double finiteOrZero(double x) { return Double.isFinite(x) ? x : 0; }
    private static double clamp(double x, double min, double max) { return Math.max(min, Math.min(max, x)); }
    private static double boundedBaseline(double x, double min, double max) {
        return clamp(validPositive(x) ? x : 1.0, min, max);
    }
    private static void requireBounds(double min, double max) {
        if (!validPositive(min) || !validPositive(max) || max < min)
            throw new IllegalArgumentException("invalid market multiplier bounds");
    }
}
