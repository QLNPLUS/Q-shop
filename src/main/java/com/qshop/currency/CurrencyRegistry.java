package com.qshop.currency;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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

    /** 配置文件的绝对路径(load 时记录,create 时写回) */
    private static Path FILE;

    private CurrencyRegistry() {
    }

    /** 从文件加载;文件不存在时生成默认配置 */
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
                    CURRENCIES.put(id, new Currency(id, name, nameKey, Currency.parseColor(color)));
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
        return id == null ? null : CURRENCIES.get(id);
    }

    public static List<Currency> all() {
        return new ArrayList<>(CURRENCIES.values());
    }

    public static String firstId() {
        return CURRENCIES.isEmpty() ? null : CURRENCIES.keySet().iterator().next();
    }

    /** 创建货币类型(重复 id 或非法颜色返回 false);成功后写回配置文件 */
    public static boolean create(String id, String name, String colorHex) {
        if (id == null || id.isEmpty() || CURRENCIES.containsKey(id)) {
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
        CURRENCIES.put(id, new Currency(id, display, nameKey, parsed));
        if (FILE != null) {
            save(FILE);
        }
        return true;
    }

    /** 把当前货币列表写回配置文件 */
    public static void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            JsonArray arr = new JsonArray();
            for (Currency c : CURRENCIES.values()) {
                arr.add(currencyJson(c.id, c.displayName, c.nameKey,
                        "#" + Integer.toHexString(c.color).toUpperCase()));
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

    /** 数字展示:整数不带小数点;超出 double 精确整数范围(约 9.2e18)时避免 (long) 强转饱和 */
    public static String format(double v) {
        if (v == Math.floor(v) && !Double.isInfinite(v) && !Double.isNaN(v)
                && Math.abs(v) < 9.223372036854776E18) {
            return String.valueOf((long) v);
        }
        return String.valueOf(v);
    }

    /** 大数缩写:>=1K 用 K,>=1M 用 M,>=1B 用 B(保留 1 位小数;未达 1K 用完整数字) */
    public static String compact(double v) {
        if (v >= 1_000_000_000) {
            return one(v / 1_000_000_000) + "B";
        }
        if (v >= 1_000_000) {
            return one(v / 1_000_000) + "M";
        }
        if (v >= 1_000) {
            return one(v / 1_000) + "K";
        }
        return format(v);
    }

    private static String one(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.1f", v);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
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
