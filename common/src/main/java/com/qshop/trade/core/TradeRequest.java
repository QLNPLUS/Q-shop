package com.qshop.trade.core;

import java.util.Objects;

/** Platform-normalized request and observed limits, all in whole recipe units. */
public record TradeRequest(EntryKey entry, int requestedUnits, int limitUnits, int stockUnits) {
    public TradeRequest {
        Objects.requireNonNull(entry, "entry");
        if (requestedUnits < 1 || limitUnits < 0 || stockUnits < 0) {
            throw new IllegalArgumentException("invalid requested quantity or capacity");
        }
    }
}
