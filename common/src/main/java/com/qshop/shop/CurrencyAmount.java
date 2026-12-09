package com.qshop.shop;

import com.qshop.api.CurrencyMath;

/**
 * 一种货币及其金额，用于多货币交易条目（玩家付出或商店奖励）。
 */
public record CurrencyAmount(String currencyId, double amount) {

    public CurrencyAmount {
        currencyId = currencyId == null ? "" : currencyId.trim();
        amount = (!Double.isFinite(amount) || amount < 0D) ? 0D : amount;
    }

    public boolean isValid() {
        return !currencyId.isEmpty() && amount > CurrencyMath.EPSILON;
    }
}
