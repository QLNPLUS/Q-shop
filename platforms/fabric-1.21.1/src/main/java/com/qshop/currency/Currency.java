package com.qshop.currency;

import com.qshop.api.CurrencyMath;
import com.qshop.util.QLang;
import com.qshop.util.QText;
import net.minecraft.network.chat.Component;

/**
 * 一种非物品货币(保存在玩家数据里)。
 */
public class Currency {

    public enum SymbolPosition {
        SUFFIX,
        PREFIX;

        public static SymbolPosition fromName(String raw) {
            if (raw != null && "PREFIX".equalsIgnoreCase(raw.trim())) {
                return PREFIX;
            }
            return SUFFIX;
        }
    }

    public final String id;

    /**
     * 纯文本显示名。
     * <p>兼容附属模组直接读取本字段：这里永远不会是 {@code lang:} 键；
     * QShop 自己的界面请优先使用 {@link #nameKey} / {@link #displayNameText()}。</p>
     */
    public final String displayName;

    /** 语言键(可空)；存在时 QShop 界面按客户端语言解析 */
    public final String nameKey;

    public final int color;

    /** 可选缩写/符号(如 "$"、"€"、"金")；为空时回退完整显示名 */
    public final String symbol;

    /** 符号位置(前缀 "$1" 或后缀 "1$") */
    public final SymbolPosition symbolPosition;

    /** 使用符号时是否在数字与符号之间加空格 */
    public final boolean symbolSpace;

    /** 允许的小数位数(0..4,默认 2) */
    public final int decimals;

    public Currency(String id, String displayName, int color) {
        this(id, displayName, null, color);
    }

    public Currency(String id, String displayName, String nameKey, int color) {
        this(id, displayName, nameKey, color, "", SymbolPosition.SUFFIX, false, CurrencyMath.DEFAULT_DECIMALS);
    }

    public Currency(String id, String displayName, String nameKey, int color,
                    String symbol, SymbolPosition symbolPosition, boolean symbolSpace, int decimals) {
        this.id = id;
        this.displayName = displayName == null || displayName.isEmpty() ? id : displayName;
        this.nameKey = nameKey == null || nameKey.isBlank() ? null : nameKey.trim();
        this.color = color;
        this.symbol = symbol == null ? "" : symbol.trim();
        this.symbolPosition = symbolPosition == null ? SymbolPosition.SUFFIX : symbolPosition;
        this.symbolSpace = symbolSpace;
        this.decimals = CurrencyMath.clampDecimals(decimals);
    }

    public boolean hasSymbol() {
        return !symbol.isEmpty();
    }

    /** 按当前语言显示的纯文本 */
    public String displayNameText() {
        return nameKey == null ? displayName : QLang.textByKey(nameKey, displayName);
    }

    /** 按客户端语言解析的显示名组件 */
    public Component displayNameComponent() {
        return nameKey == null
                ? Component.literal(displayName)
                : Component.translatableWithFallback(nameKey, displayName);
    }

    /** 按该货币精度规范化金额 */
    public double normalize(double amount) {
        return CurrencyMath.round(amount, decimals);
    }

    /** 按该货币精度格式化纯数字 */
    public String formatNumber(double amount, boolean compact) {
        return formatNumber(amount, compact, decimals);
    }

    /** 按指定小数位格式化纯数字 */
    public String formatNumber(double amount, boolean compact, int maxDecimals) {
        return compact ? CurrencyMath.compactNumber(amount, maxDecimals)
                : CurrencyMath.formatNumber(amount, maxDecimals);
    }

    /**
     * 格式化金额与单位。
     * <p>紧凑模式(格子价格条/余额条等)优先使用配置的 {@link #symbol}；
     * 完整模式(tooltip/交易悬浮窗/聊天提示)使用完整显示名。</p>
     */
    public String formatAmountText(double amount, boolean compact) {
        return formatAmountText(amount, compact, decimals);
    }

    public String formatAmountText(double amount, boolean compact, int maxDecimals) {
        String num = formatNumber(amount, compact, maxDecimals);
        if (compact && hasSymbol()) {
            String sep = symbolSpace ? " " : "";
            return symbolPosition == SymbolPosition.PREFIX ? symbol + sep + num : num + sep + symbol;
        }
        return num + " " + displayNameText();
    }

    /** 返回带样式的金额组件(支持符号中的 § 颜色代码与客户端语言键) */
    public Component formatAmountComponent(double amount, boolean compact) {
        return formatAmountComponent(amount, compact, decimals);
    }

    public Component formatAmountComponent(double amount, boolean compact, int maxDecimals) {
        String num = formatNumber(amount, compact, maxDecimals);
        if (compact && hasSymbol()) {
            String sep = symbolSpace ? " " : "";
            String combined = symbolPosition == SymbolPosition.PREFIX
                    ? symbol + sep + num : num + sep + symbol;
            return QText.parse(combined);
        }
        return Component.literal(num + " ").append(displayNameComponent());
    }

    /** 解析 "#RRGGBB" 颜色,失败返回白色 */
    public static int parseColor(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16);
        } catch (Exception e) {
            return 0xFFFFFF;
        }
    }
}
