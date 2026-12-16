package com.qshop.config;

import com.qshop.jei.JeiPolicy;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * QShop common configuration (config/qshop-common.toml), split into server and client sections.
 */
public final class QShopCommonConfig {

    /** Preferred starting value; the usable range follows the current Minecraft GUI Scale. */
    public static final double DEFAULT_GUI_SCALE = 1.0D;
    public static final double GUI_SCALE_STEP = 0.2D;

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue COBBLE_DOLLARS_ENABLED;
    private static final ModConfigSpec.ConfigValue<Object> JEI_ENABLED;
    private static final ModConfigSpec.ConfigValue<Object> JEI_DEFAULT_MODE;
    /** Whether to show the translucent tab list fade masks. */
    public static final ModConfigSpec.BooleanValue SHOW_FADE_MASKS;
    /** Hex RGB color used by the tab list fade masks. */
    public static final ModConfigSpec.ConfigValue<String> FADE_COLOR;
    /** Whether the optional client layout debugger is enabled. */
    public static final ModConfigSpec.BooleanValue ENABLE_LAYOUT_DEBUG;
    /** Last layout selected by the local client (standard or wide). */
    public static final ModConfigSpec.ConfigValue<String> LAST_LAYOUT;
    /** Whether the local client should reopen the shop search box after restart. */
    public static final ModConfigSpec.BooleanValue SEARCH_ACTIVE;
    /** Last item picker mode selected by the local client (all or inventory). */
    public static final ModConfigSpec.ConfigValue<String> ITEM_PICKER_MODE;
    /** Local QShop component scale preference, bounded for the current Minecraft GUI scale and window. */
    public static final ModConfigSpec.ConfigValue<Double> GUI_SCALE;
    /** Whether a death applies currency retention rules. */
    public static final ModConfigSpec.BooleanValue LOSE_CURRENCY_ON_DEATH;
    /** Retention used for currencies without an explicit rule. */
    public static final ModConfigSpec.DoubleValue DEFAULT_CURRENCY_RETENTION;
    /** Per-currency rules in the form currencyId=retention (0..1). */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CURRENCY_RETENTION;
    /** Whether to show trade feedback messages on the server. */
    public static final ModConfigSpec.BooleanValue SHOW_TRADE_MESSAGES;
    /** Whether trade feedback should use the action bar instead of chat. */
    public static final ModConfigSpec.BooleanValue TRADE_MESSAGES_IN_ACTION_BAR;
    /** Whether purchases may overflow the player's inventory. */
    public static final ModConfigSpec.BooleanValue ALLOW_OVERFLOW_PURCHASES;
    /** Minecraft overworld time of day (0..23999) at which purchase limits roll over. */
    public static final ModConfigSpec.IntValue LIMIT_RESET_WORLD_TIME;
    /** Whether fractional (decimal) currency values are enabled; false = integer-only & ceil dynamic prices. */
    public static final ModConfigSpec.BooleanValue ENABLE_DECIMAL_CURRENCY;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment(
                "QShop 通用设置 / QShop common settings",
                "这些设置在单人和服务端环境中都生效 / These settings apply to client and server environments.")
                .push("server");
        b.comment("Optional JEI shop projection (server authoritative).").push("jei");
        // Preserve malformed explicit values for the accessors to deny. Loader correction to a
        // visible default would make a typo in HIDDEN unexpectedly expose descendants.
        JEI_ENABLED = b.comment("An off switch. When false, no shop, tab or entry can appear in JEI.")
                .define("enabled", (Object) Boolean.TRUE, value -> true);
        JEI_DEFAULT_MODE = b.comment("Default inherited mode: HIDDEN, READ_ONLY, or JUMP.",
                        "HIDDEN is a hard veto even if a descendant is configured as JUMP. Invalid values also hide.")
                .define("defaultMode", (Object) "READ_ONLY", value -> true);
        b.pop();
        b.comment(
                "交易提示消息 / Trade feedback messages",
                "这些选项只影响服务端行为 / These options affect server-side behavior.")
                .push("messages");
        SHOW_TRADE_MESSAGES = b
                .comment(
                        "是否显示交易提示消息(购买成功或失败时在聊天里弹出的消息)。",
                        "Whether to show trade notification messages (messages popped in chat on purchase success or failure).",
                        "默认 true / Default: true")
                .define("showTradeMessages", true);
        TRADE_MESSAGES_IN_ACTION_BAR = b
                .comment(
                        "是否改为在物品栏上方(statsMessage/actionbar)区域显示交易提示,而不是聊天栏。",
                        "Whether to show trade messages in the statsMessage area (above the hotbar) instead of the chat.",
                        "开启后可防止聊天记录刷屏 / Enabling this prevents chat log spam.",
                        "默认 false / Default: false")
                .define("tradeMessagesInActionBar", false);
        b.pop();

        b.comment(
                "背包与购买设置 / Inventory and purchase settings",
                "允许超出背包容量时,无法放入背包的物品会掉落在玩家脚下。",
                "When overflow purchases are allowed, items that do not fit are dropped at the player's feet.")
                .push("inventory");
        ALLOW_OVERFLOW_PURCHASES = b
                .comment(
                        "是否允许玩家购买超过当前背包容量的物品。关闭时只要完整结果无法放入背包就拒绝交易。",
                        "Whether players may buy more items than their current inventory can hold. When false, the trade is rejected if the complete result does not fit.",
                        "默认 false / Default: false")
                .define("allowOverflowPurchases", false);
        b.pop();

        b.comment(
                "限购重置时间 / Purchase limit reset time",
                "按主世界的 Minecraft 时间计算；世界时间暂停时，限购周期也暂停。",
                "Uses Minecraft time in the overworld; purchase limit periods pause when world time stops.")
                .push("limitReset");
        LIMIT_RESET_WORLD_TIME = b
                .comment(
                        "每天、每 7 个游戏日或每 30 个游戏日的限购重置时刻，范围 0..23999 世界刻。",
                        "World time of day when daily, 7-day and 30-day purchase limits reset; range 0..23999 ticks.",
                        "Minecraft clock examples: 0 = 06:00, 6000 = 12:00, 12000 = 18:00, 18000 = 00:00.",
                        "默认 18000，即游戏内午夜 / Default: 18000 (Minecraft midnight).")
                .defineInRange("worldTime", 18000, 0, 23999);
        b.pop();

        b.comment(
                "货币精度设置 / Currency precision settings")
                .push("currency");
        ENABLE_DECIMAL_CURRENCY = b
                .comment(
                        "是否启用货币小数功能。关闭时所有货币均为整数，动态价格产生小数部分将向上取整。",
                        "Whether fractional (decimal) currency values are enabled. When false, all currencies are integer-only and fractional dynamic prices round up (ceil).",
                        "默认 false / Default: false")
                .define("enableDecimalCurrency", false);
        b.pop();

        b.comment(
                "死亡货币设置 / Currency-on-death settings")
                .push("death");
        LOSE_CURRENCY_ON_DEATH = b
                .comment(
                        "玩家死亡时是否按下方规则减少货币。关闭时完整保留所有货币。",
                        "Whether death applies the currency retention rules. When false, all currencies are kept.",
                        "默认 false / Default: false")
                .define("loseCurrencyOnDeath", false);
        DEFAULT_CURRENCY_RETENTION = b
                .comment(
                        "未单独配置的货币死亡后保留比例，范围 0.0~1.0。0.2 = 保留 20%。",
                        "Retention for currencies without a rule, from 0.0 to 1.0. 0.2 keeps 20%.",
                        "默认 0.0 / Default: 0.0")
                .defineInRange("defaultCurrencyRetention", 0.0D, 0.0D, 1.0D);
        CURRENCY_RETENTION = b
                .comment(
                        "按货币 id 覆盖保留比例，每项格式为 currencyId=比例，例如 coins=0.2。",
                        "Per-currency retention overrides, one entry per line: currencyId=ratio, e.g. coins=0.2.",
                        "也接受 currencyId:比例 / currencyId:ratio。未列出的货币使用 defaultCurrencyRetention。")
                .defineList("currencyRetention", List.of(), QShopCommonConfig::validRule);
        b.pop();
        b.pop();

        b.comment(
                "客户端界面设置 / Client GUI settings",
                "这些选项也保存在 qshop-common.toml，以便客户端和服务端使用同一份配置。")
                .push("client");
        SHOW_FADE_MASKS = b.comment(
                        "是否显示子商店列表上下半透明渐隐遮罩。",
                        "Whether to show the translucent fade masks on the tab list.",
                        "默认 true / Default: true")
                .define("showFadeMasks", true);
        FADE_COLOR = b.comment(
                        "遮罩颜色(十六进制 RRGGBB,如 636363)。",
                        "Fade mask color (hex RRGGBB, e.g. 636363).",
                        "默认 636363 / Default: 636363")
                .define("fadeColor", "636363");
        ENABLE_LAYOUT_DEBUG = b.comment(
                        "启用商店布局调试编辑器(F8)。默认关闭。",
                        "Enable the shop layout debug editor (F8). Default: false.")
                .define("enableLayoutDebug", false);
        LAST_LAYOUT = b.comment(
                        "客户端上次选择的商店布局。当前固定使用 wide(8x4)。",
                        "The last shop layout selected by the client. Currently fixed to wide(8x4).",
                        "默认 wide / Default: wide")
                .define("lastLayout", "wide", QShopCommonConfig::validLayout);
        SEARCH_ACTIVE = b.comment(
                        "是否在商店界面启用搜索框。会在重启游戏后恢复。",
                        "Whether the shop search box is active. The state is restored after restarting the game.",
                        "默认 false / Default: false")
                .define("searchActive", false);
        ITEM_PICKER_MODE = b.comment(
                        "物品浏览器上次选择的模式。可选 all(全部物品) 或 inventory(背包物品)。",
                        "Last mode selected in the item picker. Use all or inventory.",
                        "默认 all / Default: all")
                .define("itemPickerMode", "all", QShopCommonConfig::validItemPickerMode);
        GUI_SCALE = b.comment(
                        "QShop 界面使用自身缩放值，并随 Minecraft GUI Scale 根据当前窗口动态调整可用范围。",
                        "QShop uses its own local scale value and dynamically adjusts its usable range for the current window and Minecraft GUI Scale.",
                        "默认偏好值 1.0 / Default preference: 1.0")
                .define("guiScale", DEFAULT_GUI_SCALE, QShopCommonConfig::validGuiScale);
        b.pop();
        b.push("compat");
        COBBLE_DOLLARS_ENABLED = b.comment(
                "Use the native CobbleDollars player balance as cobbledollars_native. Server restart required.",
                "Requires CobbleDollars 2.0.0+Beta-6.1+1.21.1. Disabled by default; online players only.")
                .define("cobbleDollars", false);
        b.pop();
        SPEC = b.build();
    }

    /** Returns the retention ratio for a currency, clamped to 0..1. */
    public static double currencyRetention(String currencyId) {
        if (currencyId != null) {
            for (String rule : CURRENCY_RETENTION.get()) {
                String[] pair = splitRule(rule);
                if (pair != null && currencyId.equals(pair[0])) {
                    return parseRatio(pair[1], DEFAULT_CURRENCY_RETENTION.get());
                }
            }
        }
        return clamp(DEFAULT_CURRENCY_RETENTION.get());
    }

    public static boolean loseCurrencyOnDeath() {
        return LOSE_CURRENCY_ON_DEATH.get();
    }

    public static boolean cobbleDollarsEnabled() {
        try {
            return COBBLE_DOLLARS_ENABLED.get();
        } catch (IllegalStateException configNotLoaded) {
            return false;
        }
    }

    public static boolean jeiEnabled() {
        try {
            return Boolean.TRUE.equals(JEI_ENABLED.get());
        } catch (IllegalStateException configNotLoaded) {
            return false;
        }
    }

    public static JeiPolicy.Mode jeiDefaultMode() {
        try {
            Object raw = JEI_DEFAULT_MODE.get();
            if (!(raw instanceof String text)) return JeiPolicy.Mode.HIDDEN;
            JeiPolicy.Mode mode = JeiPolicy.Mode.fromName(text);
            return mode == JeiPolicy.Mode.INHERIT ? JeiPolicy.Mode.HIDDEN : mode;
        } catch (IllegalStateException configNotLoaded) {
            return JeiPolicy.Mode.READ_ONLY;
        }
    }

    public static boolean showTradeMessages() {
        return SHOW_TRADE_MESSAGES.get();
    }

    public static boolean tradeMessagesInActionBar() {
        return TRADE_MESSAGES_IN_ACTION_BAR.get();
    }

    public static boolean allowOverflowPurchases() {
        return ALLOW_OVERFLOW_PURCHASES.get();
    }

    public static int limitResetWorldTime() {
        return LIMIT_RESET_WORLD_TIME.get();
    }

    public static boolean enableDecimalCurrency() {
        try {
            return ENABLE_DECIMAL_CURRENCY.get();
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Parses the client fade color, falling back to 0x636363 for invalid input. */
    public static int fadeColor() {
        try {
            return Integer.parseInt(FADE_COLOR.get().trim().replace("#", ""), 16) & 0xFFFFFF;
        } catch (Exception ignored) {
            return 0x636363;
        }
    }

    public static boolean showFadeMasks() {
        return SHOW_FADE_MASKS.get();
    }

    public static boolean layoutDebugEnabled() {
        return ENABLE_LAYOUT_DEBUG.get();
    }

    public static boolean lastLayoutWide() {
        // 仅使用 8x4 布局（已注释停用 7x3 布局）
        // return "wide".equalsIgnoreCase(LAST_LAYOUT.get());
        return true;
    }

    /** Persists the local layout choice immediately in qshop-common.toml. */
    public static void setLastLayout(boolean wide) {
        String value = wide ? "wide" : "standard";
        if (!value.equalsIgnoreCase(LAST_LAYOUT.get())) {
            LAST_LAYOUT.set(value);
            SPEC.save();
        }
    }

    public static boolean searchActive() {
        return SEARCH_ACTIVE.get();
    }

    /** Persists the local search button state immediately in qshop-common.toml. */
    public static void setSearchActive(boolean active) {
        if (SEARCH_ACTIVE.get() != active) {
            SEARCH_ACTIVE.set(active);
            SPEC.save();
        }
    }

    public static boolean itemPickerAllMode() {
        try {
            return !"inventory".equalsIgnoreCase(ITEM_PICKER_MODE.get());
        } catch (Exception ignored) {
            return true;
        }
    }

    /** Persists the item picker mode choice immediately in qshop-common.toml. */
    public static void setItemPickerAllMode(boolean allMode) {
        String value = allMode ? "all" : "inventory";
        try {
            if (!value.equalsIgnoreCase(ITEM_PICKER_MODE.get())) {
                ITEM_PICKER_MODE.set(value);
                SPEC.save();
            }
        } catch (Exception ignored) {
        }
    }

    public static double guiScale() {
        double value = GUI_SCALE.get();
        if (!Double.isFinite(value) || value <= 0.0D) {
            setGuiScale(DEFAULT_GUI_SCALE);
            return DEFAULT_GUI_SCALE;
        }
        return value;
    }

    /** Persists the QShop-only component scale immediately. */
    public static void setGuiScale(double scale) {
        double value = Double.isFinite(scale) && scale > 0.0D ? scale : DEFAULT_GUI_SCALE;
        if (Math.abs(GUI_SCALE.get() - value) > 0.0001D) {
            GUI_SCALE.set(value);
            SPEC.save();
        }
    }

    private static boolean validRule(Object value) {
        return value instanceof String && splitRule((String) value) != null;
    }

    private static boolean validLayout(Object value) {
        return value instanceof String
                && ("standard".equalsIgnoreCase((String) value) || "wide".equalsIgnoreCase((String) value));
    }

    private static boolean validItemPickerMode(Object value) {
        return value instanceof String
                && ("all".equalsIgnoreCase((String) value) || "inventory".equalsIgnoreCase((String) value));
    }

    private static boolean validGuiScale(Object value) {
        if (!(value instanceof Number)) {
            return false;
        }
        double numeric = ((Number) value).doubleValue();
        return Double.isFinite(numeric) && numeric > 0.0D;
    }

    private static String[] splitRule(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.startsWith("{") && text.endsWith("}")) {
            text = text.substring(1, text.length() - 1).trim();
        }
        int separator = text.indexOf('=');
        if (separator < 0) {
            separator = text.indexOf(':');
        }
        if (separator <= 0 || separator >= text.length() - 1) {
            return null;
        }
        String id = text.substring(0, separator).trim();
        String ratio = text.substring(separator + 1).trim();
        if (id.startsWith("\"") && id.endsWith("\"")) {
            id = id.substring(1, id.length() - 1).trim();
        }
        if (ratio.endsWith(",")) {
            ratio = ratio.substring(0, ratio.length() - 1).trim();
        }
        if (id.isEmpty()) {
            return null;
        }
        try {
            double parsed = Double.parseDouble(ratio);
            return Double.isFinite(parsed) && parsed >= 0.0D && parsed <= 1.0D
                    ? new String[]{id, ratio} : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static double parseRatio(String raw, double fallback) {
        try {
            return clamp(Double.parseDouble(raw));
        } catch (NumberFormatException ignored) {
            return clamp(fallback);
        }
    }

    private static double clamp(double value) {
        if (!Double.isFinite(value)) {
            return 0.0D;
        }
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    private QShopCommonConfig() {
    }
}
