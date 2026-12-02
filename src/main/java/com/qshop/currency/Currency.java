package com.qshop.currency;

import com.qshop.util.QLang;
import net.minecraft.network.chat.Component;

/**
 * 一种非物品货币(保存在玩家数据里)。
 */
public class Currency {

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

    public Currency(String id, String displayName, int color) {
        this(id, displayName, null, color);
    }

    public Currency(String id, String displayName, String nameKey, int color) {
        this.id = id;
        this.displayName = displayName == null || displayName.isEmpty() ? id : displayName;
        this.nameKey = nameKey == null || nameKey.isBlank() ? null : nameKey.trim();
        this.color = color;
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

    /** 解析 "#RRGGBB" 颜色,失败返回白色 */
    public static int parseColor(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16);
        } catch (Exception e) {
            return 0xFFFFFF;
        }
    }
}
