package com.qshop.api;

import java.util.Arrays;

/** Executable Java 17 contract used by addons; no loader or game state required. */
public final class TradeResultChecks {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        String[] statusNames = {
            "SUCCESS", "INVALID_ARGUMENT", "SHOP_NOT_FOUND", "TAB_NOT_FOUND", "ENTRY_NOT_FOUND",
            "UNSUPPORTED_ENTRY", "REQUIREMENTS_NOT_MET", "CANCELLED", "LIMIT_REACHED",
            "NOT_ENOUGH_CURRENCY", "NOT_ENOUGH_ITEMS", "NO_SPACE", "FAILED"
        };
        require(Arrays.equals(statusNames, Arrays.stream(TradeResult.Status.values())
            .map(Enum::name).toArray(String[]::new)), "public status names and ordinals");
        TradeResult ok = TradeResult.success(5, 3, 12, 13.25);
        require(ok.isSuccess() && ok.getStatus() == TradeResult.Status.SUCCESS, "successful status");
        require(ok.getRequestedUnits() == 5 && ok.getTradedUnits() == 3
            && ok.getTotalItems() == 12 && ok.getTotalPrice() == 13.25, "partial success quantities");
        require("".equals(ok.getMessage()), "default success message");
        for (TradeResult.Status status : TradeResult.Status.values()) {
            if (status == TradeResult.Status.SUCCESS) continue;
            TradeResult failure = TradeResult.failure(status, 4, "reason");
            require(failure.getStatus() == status && !failure.isSuccess(), "failure status " + status);
            require(failure.getRequestedUnits() == 4 && failure.getTradedUnits() == 0
                && failure.getTotalItems() == 0 && failure.getTotalPrice() == 0.0, "failed quantities " + status);
            require("reason".equals(failure.getMessage()), "failure message");
        }
        require("".equals(TradeResult.failure(TradeResult.Status.FAILED, 4, null).getMessage()),
            "null diagnostic is normalized");
        for (TradeResult.Status invalid : new TradeResult.Status[]{null, TradeResult.Status.SUCCESS}) {
            try {
                TradeResult.failure(invalid, 1, "invalid");
                throw new AssertionError("Invalid failure status accepted: " + invalid);
            } catch (IllegalArgumentException expected) {
                // Contract deliberately rejects a success or null status on the failure path.
            }
        }
        System.out.println("TradeResultChecks: public contract passed");
    }
}
