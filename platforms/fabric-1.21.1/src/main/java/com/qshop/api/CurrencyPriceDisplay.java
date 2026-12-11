package com.qshop.api;

import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/**
 * Optional display hook that lets an addon render a currency amount as denomination text
 * (for example Confluence's platinum / gold / silver / copper coins).
 *
 * <p>Returns a {@link Component} because denomination units carry their own colours; a plain
 * {@code String} could only express the 16 legacy {@code §} colours, which cannot match an
 * arbitrary RGB palette. The returned component already carries the unit names, so QShop
 * appends nothing to it. Return {@code null} to fall back to QShop's own
 * {@code number + 货币名} formatting. Hooks are tried in registration order and the first
 * non-null answer wins.</p>
 *
 * <p>This only changes what the client draws. Amounts, balances and trade validation keep
 * using the smallest unit, so a display hook can never round a price or alter a trade.</p>
 */
@FunctionalInterface
public interface CurrencyPriceDisplay {

    /**
     * Display text for a price line.
     *
     * @param currencyId       currency id being displayed
     * @param amount           amount in that currency's smallest unit
     * @param compact          {@code true} for narrow shop cells (shorten to the largest
     *                         denomination(s)), {@code false} for tooltips and trade panels
     *                         (full denomination text)
     * @param compactBudgetPx  when {@code compact} is true, the horizontal budget in pixels the
     *                         text must fit into, measured at unscaled font size (before the
     *                         caller's 0.5x scale). Ignored when {@code compact} is false
     * @return text with unit names, or {@code null} to use QShop's default formatting
     */
    @Nullable
    Component format(String currencyId, double amount, boolean compact, int compactBudgetPx);

    /**
     * Scale to draw this currency's compact cell price at, or {@code 0} to keep QShop's default.
     *
     * <p>Denomination text (one number + unit per tier) is wider than QShop's own
     * {@code number + 货币名}, so a hook that wants several tiers visible in a narrow cell can
     * trade some size for width — QShop then sizes both the drawing scale and the clipping
     * budget from this value. Returning {@code 0} leaves untouched behaviour: the historical
     * {@code 0.6} scale and the historical clipping, so a shop without this hook looks exactly
     * as it did before the hook existed.</p>
     *
     * <p>Implement it in a named class rather than a lambda: a lambda cannot override a
     * {@code default} method.</p>
     */
    default float compactScale(String currencyId) {
        return 0f;
    }
}
