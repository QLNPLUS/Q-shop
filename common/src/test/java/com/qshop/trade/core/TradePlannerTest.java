package com.qshop.trade.core;

import com.qshop.api.DynamicPricingMath;
import com.qshop.shop.DynamicPricing;
import java.util.ArrayList;
import java.util.List;

import static com.qshop.trade.core.Quote.Side.PAY;
import static com.qshop.trade.core.Quote.Side.REWARD;
import static com.qshop.trade.core.TradePlan.Status;
import static com.qshop.trade.core.TradePlanner.OutputPolicy.ALLOW_PARTIAL;
import static com.qshop.trade.core.TradePlanner.OutputPolicy.REQUIRE_FULL;

/** JDK 17 only; expectations reproduce 2.2.0 before moving any writes. */
public final class TradePlannerTest {
    private static final EntryKey KEY = new EntryKey("fixture", "00000000-0000-4000-8000-000000000204");
    private static int checks;

    public static void main(String[] args) {
        mixedAndPartial();
        exponentAndRandom();
        failurePrecedence();
        fixedAndRounding();
        defensiveCopies();
        boundsAndInvalidIdentity();
        System.out.println("TradePlannerTest: " + checks + " checks passed");
    }

    private static void mixedAndPartial() {
        var cfg = curve(DynamicPricing.CurveMode.STEP, 2, 10);
        var prices = price(cfg, PAY, "gold", 1, 1, 1);
        var asks = List.of(payment("gold", 100, 2, 320), payment("fee", 3, 0, 9));
        var gives = List.of(leg("gold", 20, 2), leg("silver", 0.25, 2));
        var request = request(3, 3, 3);
        var assessment = TradePlanner.assess(request, prices, asks, gives);
        eq(3, assessment.candidateUnits());
        var plan = finish(assessment, 3, REQUIRE_FULL);
        eq(Status.PLANNED, plan.status());
        eq(3, plan.filledUnits());
        eq(false, plan.partial());
        eq(List.of(new Quote.Amount("gold", 320), new Quote.Amount("fee", 9)), plan.quote().debits());
        eq(List.of(new Quote.Amount("gold", 60), new Quote.Amount("silver", .75)), plan.quote().credits());
        exact(320, plan.quote().primaryTotal());
        eq(Status.NO_SPACE, finish(assessment, 2, REQUIRE_FULL).status());
        var partial = finish(assessment, 2, ALLOW_PARTIAL);
        eq(true, partial.partial());
        exact(210, partial.quote().debits().get(0).amount());
        exact(40, partial.quote().credits().get(0).amount());
        var tight = TradePlanner.assess(request, prices, List.of(payment("gold", 100, 2, 319)), gives);
        eq(2, tight.candidateUnits());
        exact(210, finish(tight, 3, REQUIRE_FULL).quote().primaryTotal());

        // Reversing the selected side changes only the floating leg; same currency is not netted.
        var sell = plan(request, price(cfg, REWARD, "gold", -1, 1, 1),
                List.of(payment("gold", 20, 2, 60)), List.of(leg("gold", 100, 2)), 3);
        exact(60, sell.quote().debits().get(0).amount());
        exact(280, sell.quote().credits().get(0).amount());
        exact(60, sell.quote().primaryTotal());
        var pureSell = plan(request, price(cfg, REWARD, "gold", -1, 1, 1),
                List.of(), List.of(leg("gold", 100, 2)), 3);
        exact(280, pureSell.quote().primaryTotal());
    }

    private static void exponentAndRandom() {
        var exp = curve(DynamicPricing.CurveMode.EXPONENTIAL, 1, 10);
        var trade = request(3, 3, 3);
        var buy = plan(trade, price(exp, PAY, "coin", 1, 0, 1),
                List.of(payment("coin", 100, 2, 331)), List.of(), 3);
        var sell = plan(trade, price(exp, REWARD, "coin", -1, 0, 1),
                List.of(), List.of(leg("coin", 100, 2)), 3);
        exact(331, buy.quote().primaryTotal());
        exact(271, sell.quote().primaryTotal());
        var price = price(exp, PAY, "coin", 1, 0, 1);
        eq(2, TradePlanner.assess(trade, price, List.of(payment("coin", 100, 2, 330)), List.of()).candidateUnits());

        var random = curve(DynamicPricing.CurveMode.RANDOM, 10, 15);
        random.randomVolumeImpactPercent = 1;
        for (boolean v2 : new boolean[] {false, true}) {
            random.randomV2 = v2;
            var randomSell = price(random, REWARD, "coin", -1, 42, 1);
            exact(299.70, plan(trade, randomSell, List.of(), List.of(leg("coin", 100, 2)), 3).quote().primaryTotal());
            exact(300, plan(trade, randomSell, List.of(), List.of(leg("coin", 100, 0)), 3).quote().primaryTotal());
            var randomBuy = price(random, PAY, "coin", 1, 42, 1);
            exact(300.30, plan(trade, randomBuy, List.of(payment("coin", 100, 2, 301)), List.of(), 3).quote().primaryTotal());
            exact(301, plan(trade, randomBuy, List.of(payment("coin", 100, 0, 301)), List.of(), 3).quote().primaryTotal());

            // Compare direct legacy pricing at hard bounds, not just alternate implementations of the same loop.
            for (double mult : new double[] {0.01, 0.10, 0.97, 1.21, 5.00, 8.00}) {
                var sold = plan(trade, price(random, REWARD, "coin", -1, 42, mult),
                        List.of(), List.of(leg("coin", 100, 2)), 3);
                exact(DynamicPricingMath.totalAmount(100, 2, random, -1, 42, 3, 1, mult),
                        sold.quote().primaryTotal());
            }
        }
    }

    private static void failurePrecedence() {
        var marketSync = new PriceSnapshot(KEY, false, 1, 1, null, null, "", 0);
        var fixed = price(null, null, "", 0, 0, 1);
        var asks = List.of(payment("gold", 100, 2, 0));
        rejects(Status.LIMIT_REACHED, request(3, 0, 0), marketSync, asks);
        rejects(Status.MARKET_SYNCING, request(3, 3, 0), marketSync, asks);
        rejects(Status.NOT_ENOUGH_ITEMS, request(3, 3, 0), fixed, asks);
        rejects(Status.NOT_ENOUGH_CURRENCY, request(3, 3, 3), fixed, asks);
        var assessed = TradePlanner.assess(request(3, 3, 3), fixed, List.of(), List.of());
        var noSpace = finish(assessed, 0, ALLOW_PARTIAL);
        eq(Status.NO_SPACE, noSpace.status());
        eq(0, noSpace.filledUnits());
        eq(false, noSpace.partial());
        eq(null, noSpace.quote());
    }

    private static void fixedAndRounding() {
        var cfg = curve(DynamicPricing.CurveMode.RANDOM, 10, 15);
        var fixed = price(cfg, null, "gold", 0, 0, 1);
        var random = price(cfg, REWARD, "gold", -1, 0, 1);
        var req = request(2, 2, 2);
        // Fixed integer amounts use half-up; dynamic integer amounts use upward rounding.
        exact(2, plan(req, fixed, List.of(), List.of(leg("gold", 1.24, 0)), 2).quote().primaryTotal());
        exact(3, plan(req, random, List.of(), List.of(leg("gold", 1.24, 0)), 2).quote().primaryTotal());
        var halfUp = plan(req, fixed, List.of(), List.of(leg("dust", 0.002, 2), leg("gold", 1.234, 2)), 2);
        eq(List.of(new Quote.Amount("gold", 2.47)), halfUp.quote().credits());
        exact(2.47, halfUp.quote().primaryTotal());
        var free = plan(req, fixed, List.of(payment("gold", 0, 2, 0)), List.of(leg("silver", 0, 2)), 2);
        eq(2, free.filledUnits());
        eq(List.of(), free.quote().debits());
        eq(List.of(), free.quote().credits());
        exact(0, free.quote().primaryTotal());

        // Baseline fixed cap uses the unrounded recipe price, not the legally distinct rounded final debit.
        eq(1, TradePlanner.assess(req, fixed, List.of(payment("gold", 1.24, 0, 2)), List.of()).candidateUnits());
    }

    private static void defensiveCopies() {
        var cfg = curve(DynamicPricing.CurveMode.STEP, 2, 10);
        var snapshot = price(cfg, PAY, "gold", 1, 1, 1);
        var asks = new ArrayList<>(List.of(payment("gold", 100, 2, 320)));
        var gives = new ArrayList<>(List.of(leg("silver", 20, 2)));
        var assessed = TradePlanner.assess(request(3, 3, 3), snapshot, asks, gives);
        cfg.stepPercent = 42;
        cfg.quoteSide = "REWARD";
        asks.clear();
        gives.clear();
        var result = finish(assessed, 3, REQUIRE_FULL);
        exact(320, result.quote().primaryTotal());
        eq(List.of(new Quote.Amount("silver", 60)), result.quote().credits());
        throwsType(UnsupportedOperationException.class, () -> result.quote().debits().clear());
        throwsType(UnsupportedOperationException.class, () -> result.quote().credits().clear());
    }

    private static void boundsAndInvalidIdentity() {
        int max = Integer.MAX_VALUE;
        var fixed = price(null, null, "", 0, 0, 1);
        var plan = plan(request(max, max, max), fixed, List.of(payment("gold", 1, 0, 1e30)), List.of(), max);
        eq(max, plan.filledUnits());
        exact(max, plan.quote().primaryTotal());
        var largeCredits = plan(request(2, 2, 2), fixed, List.of(), List.of(leg("gold", Double.MAX_VALUE, 2)), 2);
        eq(Status.NON_FINITE_AMOUNT, largeCredits.status());
        eq(0, largeCredits.filledUnits());
        eq(null, largeCredits.quote());
        throwsType(IllegalArgumentException.class, () -> new EntryKey("fixture", ""));
        throwsType(IllegalArgumentException.class, () -> request(0, 1, 1));
        throwsType(IllegalArgumentException.class, () -> TradePlanner.assess(
                new TradeRequest(new EntryKey("fixture", "other"), 1, 1, 1), fixed, List.of(), List.of()));
        throwsType(IllegalArgumentException.class, () -> TradePlanner.assess(request(1, 1, 1), fixed,
                List.of(payment("gold", 1, 2, 2), payment("gold", 1, 2, 2)), List.of()));
        // Preserve the legacy dynamic allocator's optimistic long-overflow behavior until fixed separately.
        var dynamic = price(curve(DynamicPricing.CurveMode.STEP, 2, 10), PAY, "gold", 1, 0, 1);
        eq(1, TradePlanner.assess(request(max, max, max), dynamic,
                List.of(payment("gold", 1, 0, 1e30)), List.of()).candidateUnits());
    }

    private static void rejects(Status expected, TradeRequest r, PriceSnapshot s, List<Quote.Payment> asks) {
        var a = TradePlanner.assess(r, s, asks, List.of());
        eq(expected, a.status());
        eq(0, a.candidateUnits());
        var denied = finish(a, r.requestedUnits(), REQUIRE_FULL);
        eq(expected, denied.status());
        eq(0, denied.filledUnits());
        eq(null, denied.quote());
    }

    private static TradePlan plan(TradeRequest request, PriceSnapshot snapshot, List<Quote.Payment> asks,
                                  List<Quote.CurrencyLeg> gives, int space) {
        return finish(TradePlanner.assess(request, snapshot, asks, gives), space, REQUIRE_FULL);
    }
    private static TradePlan finish(TradePlanner.Assessment assessed, int space, TradePlanner.OutputPolicy policy) {
        return TradePlanner.finish(assessed, new TradePlanner.OutputAllowance(space, policy));
    }
    private static PriceSnapshot price(DynamicPricing dp, Quote.Side side, String id, int sign, long vol, double mult) {
        return new PriceSnapshot(KEY, true, vol, mult, dp, side, id, sign);
    }
    private static TradeRequest request(int requested, int limit, int stock) {
        return new TradeRequest(KEY, requested, limit, stock);
    }
    private static Quote.CurrencyLeg leg(String id, double amount, int decimals) {
        return new Quote.CurrencyLeg(id, amount, decimals);
    }
    private static Quote.Payment payment(String id, double amount, int decimals, double balance) {
        return new Quote.Payment(leg(id, amount, decimals), balance);
    }
    private static DynamicPricing curve(DynamicPricing.CurveMode type, long step, double percent) {
        var dp = new DynamicPricing();
        dp.enabled = true;
        dp.mode = type;
        dp.stepVolume = step;
        dp.stepPercent = percent;
        dp.minMultiplier = 0.1;
        dp.maxMultiplier = 5;
        return dp;
    }
    private static void exact(double expected, double actual) {
        checks++;
        if (Double.compare(expected, actual) != 0) throw new AssertionError("expected " + expected + " got " + actual);
    }
    private static void eq(Object expected, Object actual) {
        checks++;
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + " got " + actual);
    }
    private static void throwsType(Class<? extends RuntimeException> type, Runnable fn) {
        checks++;
        try {
            fn.run();
        } catch (RuntimeException e) {
            if (type.isInstance(e)) return;
            throw e;
        }
        throw new AssertionError("expected " + type.getSimpleName());
    }
}
