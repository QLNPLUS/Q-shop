package com.qshop.trade.core;

import java.util.List;
import java.util.Objects;

/** Immutable amounts for a proposed trade, before any debit or credit has run. */
public record Quote(EntryKey entry, int units, List<Amount> debits, List<Amount> credits) {
    public Quote {
        Objects.requireNonNull(entry, "entry");
        if (units < 1) throw new IllegalArgumentException("quote requires at least one unit");
        debits = List.copyOf(debits);
        credits = List.copyOf(credits);
    }

    /** Legacy receipt semantics: first positive debit, otherwise first positive credit. */
    public double primaryTotal() {
        if (!debits.isEmpty()) return debits.get(0).amount();
        return credits.isEmpty() ? 0 : credits.get(0).amount();
    }

    public enum Side { PAY, REWARD }

    /** One already-merged side of a recipe; the caller supplies the platform currency precision. */
    public record CurrencyLeg(String currencyId, double unitAmount, int decimals) {
        public CurrencyLeg {
            requireCurrency(currencyId);
            if (!Double.isFinite(unitAmount) || unitAmount < 0) {
                throw new IllegalArgumentException("invalid recipe amount");
            }
        }
    }

    /** One already-merged PAY leg with its observed balance. */
    public record Payment(CurrencyLeg leg, double balance) {
        public Payment {
            Objects.requireNonNull(leg, "leg");
        }
    }

    public record Amount(String currencyId, double amount) {
        public Amount {
            requireCurrency(currencyId);
            if (!Double.isFinite(amount) || amount <= 0) {
                throw new IllegalArgumentException("invalid planned currency amount");
            }
        }
    }

    private static void requireCurrency(String id) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("missing currency id");
    }
}
