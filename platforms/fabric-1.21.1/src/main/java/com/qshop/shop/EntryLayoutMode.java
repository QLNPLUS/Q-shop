package com.qshop.shop;

/**
 * 商店主界面中交易条目的格子宽度模式。
 * <ul>
 *   <li>{@link #AUTO}: 单物品单货币占 1 格，多物品/多货币/混合交易自动占 2×1 横向宽格</li>
 *   <li>{@link #SINGLE}: 强制占 1 格</li>
 *   <li>{@link #DOUBLE}: 强制占 2×1 横向宽格</li>
 * </ul>
 */
public enum EntryLayoutMode {
    AUTO,
    SINGLE,
    DOUBLE;

    public static EntryLayoutMode fromName(String name) {
        if (name == null || name.isBlank()) {
            return AUTO;
        }
        try {
            return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return AUTO;
        }
    }

    public EntryLayoutMode next() {
        EntryLayoutMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
