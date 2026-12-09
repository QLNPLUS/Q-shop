package com.qshop.network;

import com.qshop.shop.CurrencyAmount;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable, transport-neutral projection of a server shop update. Native stack/NBT display and
 * editing payloads stay in their platform adapter; this view is not a trade authorization.
 */
public record ShopSnapshot(String shopId, String name, String currencyId, List<Tab> tabs,
                           Map<String, Double> balances, List<CurrencyView> currencies,
                           boolean editingAllowed, int dataVersion, boolean refresh) {
    public ShopSnapshot {
        tabs = List.copyOf(tabs);
        balances = Collections.unmodifiableMap(new LinkedHashMap<>(balances));
        currencies = List.copyOf(currencies);
    }

    public record Tab(int serverIndex, String uuid, String name, String description,
                      boolean requirementsMet, boolean showWhenRequirementsNotMet, boolean hideWhenEmpty,
                      List<Entry> entries) {
        public Tab {
            entries = List.copyOf(entries);
        }
    }

    public record Entry(int serverIndex, String uuid, String name, String description, boolean requirementsMet,
                        boolean showWhenRequirementsNotMet, int payItemCount, int rewardItemCount,
                        List<CurrencyAmount> payCurrencies, List<CurrencyAmount> rewardCurrencies,
                        boolean hasCommands, int globalLimit, int playerLimit, int usedGlobal, int usedPlayer,
                        Price price) {
        public Entry {
            payCurrencies = List.copyOf(payCurrencies);
            rewardCurrencies = List.copyOf(rewardCurrencies);
        }
    }

    public record Price(boolean ready, long volume, double multiplier, List<Double> history) {
        public Price {
            history = List.copyOf(history);
        }
    }

    public record CurrencyView(String id, String displayName, String nameKey, int color, String symbol,
                               boolean prefixSymbol, boolean symbolSpace, int decimals) {}
}
