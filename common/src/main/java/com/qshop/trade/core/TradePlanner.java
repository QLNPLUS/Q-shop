package com.qshop.trade.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import static com.qshop.trade.core.TradePlan.Status;

/** Pure calculation only. Its caller is responsible for observing state and executing any plan. */
public final class TradePlanner {
    private TradePlanner() {}

    /** GUI rejects an undersized output; the addon path may trade only what fits. */
    public enum OutputPolicy { REQUIRE_FULL, ALLOW_PARTIAL }

    /** Capacity already observed by the platform; no simulator or callback is retained. */
    public record OutputAllowance(int units, OutputPolicy policy) {
        public OutputAllowance {
            if (units < 0) throw new IllegalArgumentException("negative output capacity");
            Objects.requireNonNull(policy, "policy");
        }
    }

    /** Keeps the original snapshot and ordered legs private so finish cannot requote with new inputs. */
    public static final class Assessment {
        private final TradeRequest request;
        private final PriceSnapshot snapshot;
        private final List<Quote.Payment> pay;
        private final List<Quote.CurrencyLeg> reward;
        private final Status status;
        private final int candidateUnits;

        private Assessment(TradeRequest request, PriceSnapshot snapshot, List<Quote.Payment> pay,
                           List<Quote.CurrencyLeg> reward, Status status, int candidateUnits) {
            this.request = request;
            this.snapshot = snapshot;
            this.pay = pay;
            this.reward = reward;
            this.status = status;
            this.candidateUnits = candidateUnits;
        }

        public Status status() { return status; }
        public int candidateUnits() { return candidateUnits; }
    }

    /**
     * Limit, readiness, stock, then ordered wallet caps. Call the platform capacity
     * simulator with candidateUnits only if assessment is PLANNED.
     */
    public static Assessment assess(TradeRequest request, PriceSnapshot snapshot,
                                    List<Quote.Payment> pay, List<Quote.CurrencyLeg> reward) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(snapshot, "snapshot");
        if (!request.entry().equals(snapshot.entry())) throw new IllegalArgumentException("snapshot belongs to another entry");
        pay = List.copyOf(pay);
        reward = List.copyOf(reward);
        requireMergedLegs(pay.stream().map(Quote.Payment::leg).toList());
        requireMergedLegs(reward);
        int units = Math.min(request.requestedUnits(), request.limitUnits());
        if (units == 0) return new Assessment(request, snapshot, pay, reward, Status.LIMIT_REACHED, 0);
        if (!snapshot.ready()) return new Assessment(request, snapshot, pay, reward, Status.MARKET_SYNCING, 0);
        units = Math.min(units, request.stockUnits());
        if (units == 0) return new Assessment(request, snapshot, pay, reward, Status.NOT_ENOUGH_ITEMS, 0);
        for (var payment : pay) {
            units = Math.min(units, snapshot.affordable(payment, units));
            if (units <= 0) return new Assessment(request, snapshot, pay, reward, Status.NOT_ENOUGH_CURRENCY, 0);
        }
        return new Assessment(request, snapshot, pay, reward, Status.PLANNED, units);
    }

    /** Reuses the same quote, then prepares only finite, positive currency movements in legacy order. */
    public static TradePlan finish(Assessment assessment, OutputAllowance output) {
        Objects.requireNonNull(assessment, "assessment");
        Objects.requireNonNull(output, "output");
        if (assessment.status != Status.PLANNED) return failure(assessment, assessment.status);
        int units = Math.min(assessment.candidateUnits, output.units());
        if (units <= 0 || (output.policy() == OutputPolicy.REQUIRE_FULL && units < assessment.candidateUnits)) {
            return failure(assessment, Status.NO_SPACE);
        }
        List<Quote.Amount> debits = new ArrayList<>();
        List<Quote.Amount> credits = new ArrayList<>();
        for (var payment : assessment.pay) {
            if (!add(assessment.snapshot, Quote.Side.PAY, payment.leg(), units, debits)) {
                return failure(assessment, Status.NON_FINITE_AMOUNT);
            }
        }
        for (var leg : assessment.reward) {
            if (!add(assessment.snapshot, Quote.Side.REWARD, leg, units, credits)) {
                return failure(assessment, Status.NON_FINITE_AMOUNT);
            }
        }
        return new TradePlan(assessment.request, Status.PLANNED,
                new Quote(assessment.request.entry(), units, debits, credits));
    }

    private static TradePlan failure(Assessment a, Status status) {
        return new TradePlan(a.request, status, null);
    }

    private static boolean add(PriceSnapshot snapshot, Quote.Side side, Quote.CurrencyLeg leg,
                               int units, List<Quote.Amount> out) {
        double amount = snapshot.total(side, leg, units);
        if (!Double.isFinite(amount)) return false;
        if (amount > 0) out.add(new Quote.Amount(leg.currencyId(), amount));
        return true;
    }

    private static void requireMergedLegs(List<Quote.CurrencyLeg> legs) {
        var seen = new HashSet<String>();
        for (var leg : legs) {
            if (!seen.add(leg.currencyId())) throw new IllegalArgumentException("currency legs must be merged per side");
        }
    }
}
