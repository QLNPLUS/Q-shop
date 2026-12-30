package com.qshop.compat;

import com.qshop.QShopMod;
import com.qshop.api.CurrencyService;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.ShopEntry;
import com.qshop.trade.DynamicPricingService;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/** Native-currency checkout policy; imported only by the builds shipping this bridge. */
public final class CobbleDollarsSettlement {
    private CobbleDollarsSettlement() {}

    public static boolean canSettleExternal(ServerPlayer player, ShopEntry entry, DynamicPricingService.Quote quote,
                                             List<CurrencyAmount> pay, List<CurrencyAmount> reward, int units) {
        // Inspect raw sides too: rounding an invalid fractional price must never create a free trade.
        var raw = java.util.stream.Stream.concat(entry.effectivePayCurrencies().stream(),
                entry.effectiveRewardCurrencies().stream()).filter(c -> CobbleDollarsCompat.owns(c.currencyId())).toList();
        if (raw.isEmpty()) return true;
        if (CurrencyRegistry.get(CobbleDollarsCompat.ID) == null
                || raw.stream().anyMatch(c -> !CobbleDollarsCompat.exact(c.amount()))) return false;
        double debit = externalTotal(quote, pay, true, units);
        double credit = externalTotal(quote, reward, false, units);
        return CobbleDollarsCompat.canSettle(CobbleDollarsCompat.balance(player), debit, credit);
    }

    public static double externalTotal(DynamicPricingService.Quote quote, List<CurrencyAmount> currencies,
                                        boolean pay, int units) {
        for (var currency : currencies) {
            if (CobbleDollarsCompat.owns(currency.currencyId())) {
                return quote.total(currency.currencyId(), currency.amount(), pay, units);
            }
        }
        return 0D;
    }

    public static boolean creditExternalReward(ServerPlayer player, DynamicPricingService.Quote quote,
                                                List<CurrencyAmount> reward, int units, ResourceLocation source,
                                                @Nullable BlockPos sourcePos, Map<String, Double> actualReward) {
        double total = externalTotal(quote, reward, false, units);
        if (total == 0D) return true;
        if (!CurrencyService.INSTANCE.creditCobbleDollars(player, total, source, sourcePos, true)) return false;
        actualReward.put(CobbleDollarsCompat.ID, total);
        return true;
    }

    public static void restoreBalances(ServerPlayer player, Map<String, Double> oldBalances,
                                        Map<String, Double> actualPaid, ResourceLocation source,
                                        @Nullable BlockPos sourcePos) {
        for (Map.Entry<String, Double> kv : oldBalances.entrySet()) {
            if (CobbleDollarsCompat.owns(kv.getKey())) {
                double paid = actualPaid.getOrDefault(kv.getKey(), 0D);
                if (paid > 0D && !CurrencyService.INSTANCE.creditCobbleDollars(player, paid, source, sourcePos, false)) {
                    QShopMod.LOGGER.error("QShop: CobbleDollars refund requires reconciliation for {} (amount {})", player.getUUID(), paid);
                }
            } else {
                CurrencyService.INSTANCE.set(player, kv.getKey(), kv.getValue(), source, sourcePos, false);
            }
        }
    }

}
