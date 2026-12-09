package com.qshop.trade;

import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.trade.core.EntryKey;
import com.qshop.trade.core.PriceSnapshot;
import com.qshop.trade.core.Quote;
import com.qshop.trade.core.TradePlan;
import com.qshop.trade.core.TradePlanner;
import com.qshop.trade.core.TradeRequest;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Passive comparison of already-observed facts. The caller keeps authority over settlement. */
final class TradePlannerShadow {
    private static final boolean ENABLED = allowObservation();

    private static boolean allowObservation() {
        try {
            return Boolean.getBoolean("qshop.tradePlannerShadow");
        } catch (SecurityException ignored) {
            return false;
        }
    }

    static Precision precision() {
        return ENABLED ? new Precision() : null;
    }

    private static final class Diagnostics {
        private static final Logger LOGGER = LogManager.getLogger("QShop");
        private static final AtomicInteger REPORTED = new AtomicInteger();
    }
    private enum Difference { UNSUPPORTED_INPUT, CANDIDATE_UNITS, OUTCOME, SETTLEMENT }

    /** Each side samples precision from its existing currency merge, not from another registry read. */
    static final class Precision {
        private final Map<String, Integer> observed = new LinkedHashMap<>();
        private boolean stable = true;

        void observe(String id, int decimals) {
            Integer previous = observed.putIfAbsent(id, decimals);
            if (previous != null && previous != decimals) stable = false;
        }

        Quote.CurrencyLeg leg(CurrencyAmount amount) {
            Integer decimals = observed.get(amount.currencyId());
            if (!stable || decimals == null) throw new IllegalArgumentException("unknown price precision");
            return new Quote.CurrencyLeg(amount.currencyId(), amount.amount(), decimals);
        }
    }

    private final PriceSnapshot snapshot;
    private final int requested;
    private final int limits;
    private final TradePlanner.OutputPolicy outputPolicy;
    private final Precision payPrecision;
    private final List<Quote.Payment> pay = new ArrayList<>();
    private final List<Quote.CurrencyLeg> reward;
    private int stock = Integer.MAX_VALUE;
    private boolean unsupported;
    private Quote prediction;

    private TradePlannerShadow(PriceSnapshot snapshot, int requested, int limits,
                               TradePlanner.OutputPolicy outputPolicy, Precision payPrecision,
                               List<Quote.CurrencyLeg> reward) {
        this.snapshot = snapshot;
        this.requested = requested;
        this.limits = limits;
        this.outputPolicy = outputPolicy;
        this.payPrecision = payPrecision;
        this.reward = reward;
    }

    static TradePlannerShadow start(String shopId, String entryUuid, DynamicPricingService.Quote quote,
                                    DynamicPricing curve, int requested, int limits,
                                    Precision payPrecision, Precision rewardPrecision,
                                    List<CurrencyAmount> rewards, TradePlanner.OutputPolicy outputPolicy) {
        try {
            EntryKey key = new EntryKey(shopId, entryUuid);
            var rule = quote.rule();
            Quote.Side side = !rule.valid() ? null : rule.paySide() ? Quote.Side.PAY : Quote.Side.REWARD;
            var snapshot = new PriceSnapshot(key, quote.ready(), quote.volume(), quote.multiplier(),
                    curve, side, rule.currencyId(), rule.sign(curve));
            List<Quote.CurrencyLeg> rewardLegs = new ArrayList<>();
            for (var reward : rewards) rewardLegs.add(rewardPrecision.leg(reward));
            return new TradePlannerShadow(snapshot, requested, limits, outputPolicy, payPrecision, rewardLegs);
        } catch (RuntimeException failure) {
            warn(Difference.UNSUPPORTED_INPUT);
            return null;
        }
    }

    void stockObserved(int allowance) {
        stock = Math.min(stock, Math.max(0, allowance));
    }

    void paymentObserved(CurrencyAmount leg, double balance) {
        if (unsupported) return;
        try {
            pay.add(new Quote.Payment(payPrecision.leg(leg), balance));
        } catch (RuntimeException failure) {
            unsupported = true;
            warn(Difference.UNSUPPORTED_INPUT);
        }
    }

    void compare(TradePlan.Status observed, int candidateUnits, int outputUnits, int filledUnits) {
        if (unsupported) return;
        try {
            var request = new TradeRequest(snapshot.entry(), requested, limits, stock);
            var assessment = TradePlanner.assess(request, snapshot, pay, reward);
            var plan = TradePlanner.finish(assessment, new TradePlanner.OutputAllowance(outputUnits, outputPolicy));
            if (plan.status() == TradePlan.Status.NON_FINITE_AMOUNT) {
                warn(Difference.UNSUPPORTED_INPUT);
                return;
            }
            if (assessment.candidateUnits() != candidateUnits) {
                warn(Difference.CANDIDATE_UNITS);
            } else if (plan.status() != observed || plan.filledUnits() != filledUnits) {
                warn(Difference.OUTCOME);
            } else {
                prediction = plan.quote();
            }
        } catch (RuntimeException failure) {
            warn(Difference.UNSUPPORTED_INPUT);
        }
    }

    void settled(Map<String, Double> paid, Map<String, Double> received, double primaryTotal) {
        if (prediction == null) return;
        if (!sameOrderedAmounts(prediction.debits(), paid) || !sameOrderedAmounts(prediction.credits(), received)
                || !sameAmount(prediction.primaryTotal(), primaryTotal)) {
            warn(Difference.SETTLEMENT);
        }
    }

    private static boolean sameOrderedAmounts(List<Quote.Amount> predicted, Map<String, Double> observed) {
        if (predicted.size() != observed.size()) return false;
        Iterator<Map.Entry<String, Double>> actual = observed.entrySet().iterator();
        for (var amount : predicted) {
            var next = actual.next();
            if (!amount.currencyId().equals(next.getKey()) || !sameAmount(amount.amount(), next.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameAmount(double a, double b) {
        return Double.doubleToLongBits(a) == Double.doubleToLongBits(b);
    }

    private static void warn(Difference difference) {
        int bit = 1 << difference.ordinal();
        if ((Diagnostics.REPORTED.getAndUpdate(previous -> previous | bit) & bit) == 0) {
            // Fixed categories only: never log an entry, player, balance, or exception in shadow mode.
            Diagnostics.LOGGER.warn("QShop planner shadow comparison: {}; legacy settlement retained", difference.name());
        }
    }
}
