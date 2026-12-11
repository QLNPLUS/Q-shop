package com.qshop.currency;

import com.qshop.api.CurrencyMath;
import com.qshop.api.CurrencyPriceDisplay;
import com.qshop.util.QText;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 已注册的货币价格显示钩子。
 *
 * <p>QShop 默认把价格画成 {@code 数字 + 货币名}(过大的数字用 K/M/B 缩写)。
 * 插件可以注册 {@link CurrencyPriceDisplay} 来表达"这个货币有面额"，
 * 例如 2200 铜币显示成 {@code 2 金币 2 银币}。钩子在客户端修改并返回组件;
 * 全部返回 null 时退回默认格式,所以没装插件的服务器行为完全不变。</p>
 *
 * <p><b>这里只负责画。</b>金额、余额、交易校验一律仍以最小单位计算,
 * 显示钩子无法四舍五入价格,也无法改变一次交易的结果。</p>
 */
public final class CurrencyDisplays {

    private static final List<CurrencyPriceDisplay> DISPLAYS = new CopyOnWriteArrayList<>();

    private CurrencyDisplays() {
    }

    /** 注册一个显示钩子;重复注册同一个实例会被忽略。 */
    public static void register(CurrencyPriceDisplay display) {
        if (display != null && !DISPLAYS.contains(display)) {
            DISPLAYS.add(display);
        }
    }

    /**
     * 价格/余额显示组件。
     *
     * @param compact         true = 窄格子(可只显示最大的几档面额), false = 悬停/交易面板(完整面额)
     * @param compactBudgetPx compact 时的像素预算(未缩放字体宽度);compact=false 时忽略
     * @param fallbackName    没有钩子处理时用的货币名。由调用方传入商店同步下来的货币列表里的名字，
     *                        而不是去读 {@link CurrencyRegistry}：客户端配置里的货币名可能和服务端
     *                        通过数据包同步下来的不一致，界面应该跟随后者。
     */
    public static Component format(String currencyId, double amount, boolean compact,
                                    int compactBudgetPx, String fallbackName) {
        return format(null, currencyId, amount, compact, compactBudgetPx, fallbackName);
    }

    /**
     * 价格/余额显示组件(携带同步下来的 {@link Currency} 元数据)。
     * <p>优先级: 外部插件注册的 {@link CurrencyPriceDisplay} 钩子 &gt; 货币自带 symbol(紧凑模式) &gt; 默认完整名。</p>
     */
    public static Component format(@Nullable Currency currency, String currencyId, double amount,
                                    boolean compact, int compactBudgetPx, String fallbackName) {
        for (CurrencyPriceDisplay display : DISPLAYS) {
            Component text = display.format(currencyId, amount, compact, compactBudgetPx);
            if (text != null && !text.getString().isEmpty()) {
                return text;
            }
        }
        if (currency != null) {
            return defaultComponent(currency, amount, compact, fallbackName);
        }
        return defaultComponent(amount, compact, fallbackName);
    }

    /** 未注册钩子且带 Currency 元数据时的格式:紧凑模式优先 symbol,否则按币种 decimals 显示全名。 */
    public static Component defaultComponent(Currency currency, double amount, boolean compact, String fallbackName) {
        String number = currency.formatNumber(amount, compact);
        if (compact && currency.hasSymbol()) {
            String sep = currency.symbolSpace ? " " : "";
            String combined = currency.symbolPosition == Currency.SymbolPosition.PREFIX
                    ? currency.symbol + sep + number
                    : number + sep + currency.symbol;
            return QText.parse(combined);
        }
        String name = fallbackName == null || fallbackName.isEmpty() ? currency.displayNameText() : fallbackName;
        return QText.parse(number + " " + name);
    }

    /** 未注册钩子时的原始格式:"数字 货币名"。 */
    public static Component defaultComponent(double amount, boolean compact, String fallbackName) {
        String number = compact ? CurrencyMath.compactNumber(amount) : CurrencyMath.formatNumber(amount);
        return Component.literal(number + " " + fallbackName);
    }

    /**
     * 该货币的格子价格要用的绘制缩放。
     *
     * @return 钩子要求的缩放；没有钩子处理这个货币时返回 {@code 0}，调用方据此保留 QShop 原本的
     *         0.6 倍与原来的裁剪预算——没装插件时画面要和引入钩子之前完全一致。
     */
    public static float compactScale(String currencyId) {
        for (CurrencyPriceDisplay display : DISPLAYS) {
            float scale = display.compactScale(currencyId);
            if (scale > 0f && scale < 1f) {
                return scale;
            }
        }
        return 0f;
    }
}
