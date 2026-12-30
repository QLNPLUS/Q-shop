package com.qshop.currency;

import com.qshop.compat.CobbleDollarsCompat;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qshop.api.CurrencyMath;
import com.qshop.config.QShopCommonConfig;
import com.qshop.util.QLang;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 货币注册表。活动定义文件位于世界的 serverconfig/qshop/currencies.json;
 * 服务器根目录的 config/qshop/currencies.json 作为默认模板。
 */
public final class CurrencyRegistry {

    private static final Logger LOGGER = LogManager.getLogger("QShop");

    private static final Map<String, Currency> CURRENCIES = new LinkedHashMap<>();
    private static final Currency NATIVE_COBBLE_DOLLARS = new Currency(CobbleDollarsCompat.ID, "CobbleDollars",
            "qshop.currency.cobbledollars_native", 0x64CFF5, "", Currency.SymbolPosition.SUFFIX, false, 0);

    /** 配置文件的绝对路径(load 时记录,create 时写回) */
    private static Path FILE;

    private CurrencyRegistry() {
    }

    /** Clears references to the closed world before another world loads. */
    public static void clear() {
        CURRENCIES.clear();
        FILE = null;
    }

    /** Loads the registry from the current world. */
    public static void load(Path file) {
        FILE = file;
        CURRENCIES.clear();
        try {
            ensureDefaultFile(file);
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (root.has("currencies")) {
                for (var el : root.getAsJsonArray("currencies")) {
                    JsonObject o = el.getAsJsonObject();
                    String id = o.has("id") ? o.get("id").getAsString() : "";
                    if (id.isEmpty()) {
                        continue;
                    }
                    String rawName = o.has("name") ? o.get("name").getAsString() : "";
                    String nameKey = o.has("lang") ? QLang.keyOf(o.get("lang").getAsString().trim()) : "";
                    if (QLang.isKey(rawName)) {
                        if (nameKey.isEmpty()) {
                            nameKey = QLang.keyOf(rawName);
                        }
                        rawName = fallbackNameForKey(nameKey, id);
                    }
                    if (nameKey.isEmpty() && isLegacyDefaultName(id, rawName)) {
                        nameKey = defaultKey(id);
                    }
                    String name = rawName == null || rawName.isBlank() ? id : rawName.trim();
                    String color = o.has("color") ? o.get("color").getAsString() : "#FFFFFF";
                    String symbol = o.has("symbol") && o.get("symbol").isJsonPrimitive()
                            ? o.get("symbol").getAsString() : "";
                    Currency.SymbolPosition position = o.has("symbolPosition") && o.get("symbolPosition").isJsonPrimitive()
                            ? Currency.SymbolPosition.fromName(o.get("symbolPosition").getAsString())
                            : Currency.SymbolPosition.SUFFIX;
                    boolean symbolSpace = o.has("symbolSpace") && o.get("symbolSpace").isJsonPrimitive()
                            && o.get("symbolSpace").getAsBoolean();
                    int decimals = o.has("decimals") && o.get("decimals").isJsonPrimitive()
                            ? CurrencyMath.clampDecimals(o.get("decimals").getAsInt())
                            : CurrencyMath.DEFAULT_DECIMALS;
                    CURRENCIES.put(id, new Currency(id, name, nameKey, Currency.parseColor(color),
                            symbol, position, symbolSpace, decimals));
                }
            }
            LOGGER.info("QShop: 已加载 {} 种货币", CURRENCIES.size());
        } catch (Exception e) {
            LOGGER.error("QShop: 货币配置加载失败", e);
        }
        if (CURRENCIES.isEmpty()) {
            CURRENCIES.put("coins", new Currency("coins", "金币", defaultKey("coins"), 0xFFD700));
        }
    }

    /** 旧版默认中文名：补上语言键，但保留纯文本名给附属模组读取。 */
    private static boolean isLegacyDefaultName(String id, String name) {
        if (name == null) {
            return false;
        }
        String trimmed = name.trim();
        return ("coins".equals(id) && "金币".equals(trimmed))
                || ("points".equals(id) && "点数".equals(trimmed));
    }

    /** name 本身写成 lang: 键时的纯文本兜底名。 */
    private static String fallbackNameForKey(String key, String id) {
        if ("qshop.currency.coins".equals(key)) {
            return "金币";
        }
        if ("qshop.currency.points".equals(key)) {
            return "点数";
        }
        return id;
    }

    /** 默认语言键（不含 lang: 前缀） */
    public static String defaultKey(String id) {
        return "qshop.currency." + id;
    }

    /** @deprecated 使用 {@link #defaultKey(String)}；保留仅为兼容旧调用。 */
    @Deprecated
    public static String defaultName(String id) {
        return QLang.PREFIX + defaultKey(id);
    }

    /** Creates the default file without replacing an existing configuration. */
    public static void ensureDefaultFile(Path file) {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, defaultJson());
                LOGGER.info("QShop: 已生成默认货币配置 {}", file);
            }
        } catch (Exception e) {
            LOGGER.error("QShop: 默认货币配置生成失败 {}", file, e);
        }
    }

    public static Currency get(String id) {
        if (CobbleDollarsCompat.owns(id)) {
            return CobbleDollarsCompat.available() && !hasCobbleDollarsCollision() ? NATIVE_COBBLE_DOLLARS : null;
        }
        return id == null ? null : CURRENCIES.get(id);
    }

    public static List<Currency> all() {
        List<Currency> list = new ArrayList<>(CURRENCIES.values());
        list.removeIf(currency -> CobbleDollarsCompat.owns(currency.id));
        if (get(CobbleDollarsCompat.ID) != null) list.add(NATIVE_COBBLE_DOLLARS);
        return list;
    }

    public static boolean hasCobbleDollarsCollision() {
        return CURRENCIES.containsKey(CobbleDollarsCompat.ID);
    }

    public static String firstId() {
        return CURRENCIES.keySet().stream().filter(id -> !CobbleDollarsCompat.owns(id)).findFirst().orElse(null);
    }

    /** 创建货币类型(重复 id 或非法颜色返回 false);成功后写回配置文件 */
    public static boolean create(String id, String name, String colorHex) {
        return create(id, name, colorHex, "", Currency.SymbolPosition.SUFFIX, false, CurrencyMath.DEFAULT_DECIMALS);
    }

    /** 创建货币类型(含可选符号与小数位);成功后写回配置文件 */
    public static boolean create(String id, String name, String colorHex, String symbol,
                                 Currency.SymbolPosition position, boolean symbolSpace, int decimals) {
        if (id == null || id.isEmpty() || CobbleDollarsCompat.owns(id) || CURRENCIES.containsKey(id)) {
            return false;
        }
        String color = colorHex == null || colorHex.isBlank() ? "#FFFFFF" : colorHex.trim();
        int parsed;
        try {
            parsed = Integer.parseInt(color.replace("#", ""), 16);
        } catch (NumberFormatException e) {
            return false; // 非法颜色
        }
        if (parsed < 0 || parsed > 0xFFFFFF) {
            return false;
        }
        String display = name == null || name.isBlank() ? id : name.trim();
        String nameKey = null;
        if (QLang.isKey(display)) {
            nameKey = QLang.keyOf(display);
            display = fallbackNameForKey(nameKey, id);
        }
        CURRENCIES.put(id, new Currency(id, display, nameKey, parsed, symbol, position, symbolSpace, decimals));
        if (FILE != null) {
            save(FILE);
        }
        return true;
    }

    /** 更新已有货币的缩写/符号设置并写回配置文件 */
    public static boolean updateSymbol(String id, String symbol, Currency.SymbolPosition position, boolean symbolSpace) {
        Currency old = get(id);
        if (old == null || CobbleDollarsCompat.owns(id)) {
            return false;
        }
        CURRENCIES.put(id, new Currency(old.id, old.displayName, old.nameKey, old.color,
                symbol == null ? "" : symbol.trim(), position, symbolSpace, old.decimals));
        if (FILE != null) {
            save(FILE);
        }
        return true;
    }

    /** 更新已有货币允许的小数位数(0..4)并写回配置文件 */
    public static boolean updateDecimals(String id, int decimals) {
        Currency old = get(id);
        if (old == null || CobbleDollarsCompat.owns(id)) {
            return false;
        }
        CURRENCIES.put(id, new Currency(old.id, old.displayName, old.nameKey, old.color,
                old.symbol, old.symbolPosition, old.symbolSpace, CurrencyMath.clampDecimals(decimals)));
        if (FILE != null) {
            save(FILE);
        }
        return true;
    }

    /** 查询指定货币允许的小数位数(未启用小数配置时恒为 0;未注册货币回退到 MAX_DECIMALS) */
    public static int decimalsOf(String id) {
        if (CobbleDollarsCompat.owns(id)) return 0;
        if (!QShopCommonConfig.enableDecimalCurrency()) {
            return 0;
        }
        Currency c = get(id);
        return c == null ? CurrencyMath.MAX_DECIMALS : c.decimals;
    }

    /** 按指定货币精度规范化金额 */
    public static double normalize(String id, double amount) {
        return CurrencyMath.round(amount, decimalsOf(id));
    }

    /** 把当前货币列表写回配置文件 */
    public static void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            JsonArray arr = new JsonArray();
            for (Currency c : CURRENCIES.values()) {
                arr.add(currencyJson(c));
            }
            root.add("currencies", arr);
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            Files.writeString(file, gson.toJson(root));
        } catch (Exception e) {
            LOGGER.error("QShop: 货币配置保存失败", e);
        }
    }

    /** 显示名（按当前语言解析；空名回退到 qshop.currency.&lt;id&gt;） */
    public static String displayName(String id) {
        Currency c = get(id);
        if (c == null) {
            return id == null ? "" : id;
        }
        return c.displayNameText();
    }

    /** 显示名组件：交给客户端按各自语言解析（用于聊天/指令反馈） */
    public static Component displayNameComponent(String id) {
        Currency c = get(id);
        if (c == null) {
            return Component.literal(id == null ? "" : id);
        }
        return c.displayNameComponent();
    }

    /** 数字展示:自动消除浮点误差与无意义尾零,整数不带小数点 */
    public static String format(double v) {
        int dec = QShopCommonConfig.enableDecimalCurrency() ? CurrencyMath.MAX_DECIMALS : 0;
        return CurrencyMath.formatNumber(v, dec);
    }

    /** 按指定货币的小数位配置格式化数字 */
    public static String format(String currencyId, double v) {
        return CurrencyMath.formatNumber(v, decimalsOf(currencyId));
    }

    /** 格式化"金额 + 单位"(紧凑模式优先使用货币符号) */
    public static String formatWithUnit(String currencyId, double v, boolean compact) {
        Currency c = get(currencyId);
        if (c != null) {
            return c.formatAmountText(v, compact, decimalsOf(currencyId));
        }
        String num = compact ? compact(v) : format(v);
        return currencyId == null || currencyId.isEmpty() ? num : num + " " + currencyId;
    }

    /** 格式化"金额 + 单位"组件(供聊天/行动栏提示使用,支持客户端语言键与符号) */
    public static Component formatWithUnitComponent(String currencyId, double v, boolean compact) {
        Currency c = get(currencyId);
        if (c != null) {
            return c.formatAmountComponent(v, compact, decimalsOf(currencyId));
        }
        String num = compact ? compact(v) : format(v);
        return Component.literal(currencyId == null || currencyId.isEmpty() ? num : num + " " + currencyId);
    }

    /** 大数缩写:>=1K 用 K,>=1M 用 M,>=1B 用 B(保留 1 位小数;未达 1K 用洁净小数格式) */
    public static String compact(double v) {
        int dec = QShopCommonConfig.enableDecimalCurrency() ? CurrencyMath.MAX_DECIMALS : 0;
        return CurrencyMath.compactNumber(v, dec);
    }

    /** 按指定货币的小数位配置进行紧凑缩写 */
    public static String compact(String currencyId, double v) {
        return CurrencyMath.compactNumber(v, decimalsOf(currencyId));
    }

    private static String defaultJson() {
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        arr.add(currencyJson("coins", "金币", defaultKey("coins"), "#FFD700"));
        arr.add(currencyJson("points", "点数", defaultKey("points"), "#55FFFF"));
        root.add("currencies", arr);
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        return gson.toJson(root);
    }

    private static JsonObject currencyJson(Currency c) {
        JsonObject o = currencyJson(c.id, c.displayName, c.nameKey,
                String.format(java.util.Locale.ROOT, "#%06X", c.color & 0xFFFFFF));
        if (c.hasSymbol()) {
            o.addProperty("symbol", c.symbol);
            if (c.symbolPosition != Currency.SymbolPosition.SUFFIX) {
                o.addProperty("symbolPosition", c.symbolPosition.name());
            }
            if (c.symbolSpace) {
                o.addProperty("symbolSpace", true);
            }
        }
        if (c.decimals != CurrencyMath.DEFAULT_DECIMALS) {
            o.addProperty("decimals", c.decimals);
        }
        return o;
    }

    private static JsonObject currencyJson(String id, String name, String lang, String color) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("name", name);
        if (lang != null && !lang.isBlank()) {
            o.addProperty("lang", lang);
        }
        o.addProperty("color", color);
        return o;
    }
}
