package com.qshop.shop;

import java.util.List;
import java.util.Locale;

/** A transaction always has one direction and one floating currency leg. The opposite side is the asset. */
public record EntryPricingRule(boolean paySide, String currencyId) {
    private static final EntryPricingRule NONE = new EntryPricingRule(false, "");

    public boolean valid() { return currencyId != null && !currencyId.isBlank(); }

    public boolean matches(boolean isPaySide, String id) {
        return valid() && paySide == isPaySide && currencyId.equals(id);
    }

    /** A trend override is per entry, never per payment/reward leg. */
    public int sign(DynamicPricing dp) {
        return valid() && dp != null ? dp.effectiveSign(paySide) : 0;
    }

    public static EntryPricingRule resolve(ShopEntry entry) {
        if (entry == null || entry.dynamicPricing == null) return NONE;
        return resolve(entry.dynamicPricing, entry.effectivePayItems().size(), entry.effectivePayCurrencies(),
                entry.effectiveRewardItems().size(), entry.effectiveRewardCurrencies(), !entry.commands.isEmpty());
    }

    public static EntryPricingRule resolve(DynamicPricing dp, int payItemCount, List<CurrencyAmount> pay,
                                           int rewardItemCount, List<CurrencyAmount> reward, boolean hasCommand) {
        if (dp == null || pay == null || reward == null) return NONE;
        String side = dp.quoteSide == null ? "AUTO" : dp.quoteSide.trim().toUpperCase(Locale.ROOT);
        String id = dp.quoteCurrency == null ? "" : dp.quoteCurrency.trim();
        if ("AUTO".equals(side)) {
            if (!id.isEmpty()) return NONE;
            if (payItemCount == 0 && pay.size() == 1 && pay.get(0).isValid() && reward.isEmpty()
                    && (rewardItemCount == 1 || (rewardItemCount == 0 && hasCommand)))
                return new EntryPricingRule(true, pay.get(0).currencyId());
            if (rewardItemCount == 0 && reward.size() == 1 && reward.get(0).isValid() && pay.isEmpty()
                    && payItemCount == 1 && !hasCommand)
                return new EntryPricingRule(false, reward.get(0).currencyId());
            return NONE;
        }
        if (!"PAY".equals(side) && !"REWARD".equals(side)) return NONE;
        boolean paid = "PAY".equals(side);
        if (id.isEmpty() || (paid ? (rewardItemCount == 0 && reward.isEmpty() && !hasCommand)
                                  : (payItemCount == 0 && pay.isEmpty()))) return NONE;
        int candidates = 0;
        for (CurrencyAmount c : paid ? pay : reward) {
            if (c != null && c.isValid() && id.equals(c.currencyId())) candidates++;
        }
        // The trade service merges duplicate currency IDs; there is no unique row to move in that case.
        return candidates == 1 ? new EntryPricingRule(paid, id) : NONE;
    }
}
