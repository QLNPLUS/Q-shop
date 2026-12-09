package com.qshop.trade.core;

import java.util.Objects;

/** Candidate settlement only. PLANNED does not mean that inventory, wallet, or volume changed. */
public record TradePlan(TradeRequest request, Status status, Quote quote) {
    public enum Status {
        PLANNED, LIMIT_REACHED, MARKET_SYNCING, NOT_ENOUGH_ITEMS, NOT_ENOUGH_CURRENCY, NO_SPACE,
        NON_FINITE_AMOUNT
    }

    public TradePlan {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(status, "status");
        if ((status == Status.PLANNED) != (quote != null)
                || (quote != null && (!request.entry().equals(quote.entry()) || quote.units() > request.requestedUnits()
                    || quote.units() > request.limitUnits() || quote.units() > request.stockUnits()))) {
            throw new IllegalArgumentException("trade plan and quote disagree");
        }
    }

    public int filledUnits() { return quote == null ? 0 : quote.units(); }
    public boolean partial() { return quote != null && quote.units() < request.requestedUnits(); }
}
