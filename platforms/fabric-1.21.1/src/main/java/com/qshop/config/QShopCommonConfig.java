package com.qshop.config;

import com.qshop.jei.JeiPolicy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Fabric-local qshop-fabric.json; world shop/currency JSON is unaffected. */
public final class QShopCommonConfig {
    public static final double DEFAULT_GUI_SCALE = 1.0D;
    public static final double GUI_SCALE_STEP = 0.2D;
    private static final int MAX_CONFIG_BYTES = 1_048_576;
    private static final String FILE_NAME = "qshop-fabric.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Logger LOGGER = Logger.getLogger("QShop");
    private static volatile JsonObject values = defaults();
    private static volatile boolean validForJei;
    private static Path file;
    private static boolean writable;

    private QShopCommonConfig() {}

    /** Loads instance-local options, without touching Forge's qshop-common.toml. */
    public static synchronized void load(Path configDir) {
        file = configDir.resolve(FILE_NAME);
        writable = false;
        validForJei = false;
        values = defaults();
        try {
            Files.createDirectories(configDir);
            if (Files.notExists(file)) {
                write(values);
            } else {
                if (Files.size(file) > MAX_CONFIG_BYTES) throw new IOException("QShop config exceeds 1 MiB");
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonElement content = JsonParser.parseReader(reader);
                    if (!content.isJsonObject()) throw new IOException("Expected a QShop configuration object");
                    JsonObject loaded = content.getAsJsonObject();
                    validateGroup(loaded, "client");
                    validateGroup(loaded, "server");
                    values = loaded;
                }
            }
            writable = true;
            validForJei = true;
        } catch (IOException | RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Using QShop defaults; the existing Fabric config will not be rewritten", ex);
        }
    }

    private static void validateGroup(JsonObject root, String key) throws IOException {
        if (root.has(key) && !root.get(key).isJsonObject()) {
            throw new IOException("Expected a QShop configuration group: " + key);
        }
    }

    private static synchronized void setClient(String key, JsonElement value) {
        JsonObject copy = values.deepCopy();
        JsonObject client;
        if (copy.has("client")) client = copy.getAsJsonObject("client");
        else {
            client = new JsonObject();
            copy.add("client", client);
        }
        if (value.equals(client.get(key))) return;
        client.add(key, value);
        // A bad config is left on disk untouched but does not disable session preferences.
        values = copy;
        if (writable) {
            try {
                write(copy);
            } catch (IOException ex) {
                LOGGER.log(Level.WARNING, "Could not save QShop client preferences", ex);
            }
        }
    }

    private static void write(JsonObject content) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), ".qshop-fabric-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(content, writer);
                writer.write('\n');
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static JsonObject defaults() {
        return JsonParser.parseString("""
                {
                  "server": {
                    "messages": { "showTradeMessages": true, "tradeMessagesInActionBar": false },
                    "jei": { "enabled": true, "defaultMode": "READ_ONLY" },
                    "inventory": { "allowOverflowPurchases": false },
                    "compat": { "cobbleDollars": false },
                    "limitReset": { "worldTime": 18000 },
                    "currency": { "enableDecimalCurrency": false },
                    "death": {
                      "loseCurrencyOnDeath": false,
                      "defaultCurrencyRetention": 0.0,
                      "currencyRetention": []
                    }
                  },
                  "client": {
                    "showFadeMasks": true, "fadeColor": "636363", "enableLayoutDebug": false,
                    "lastLayout": "wide", "searchActive": false, "itemPickerMode": "all", "guiScale": 1.0
                  }
                }
                """).getAsJsonObject();
    }

    private static JsonElement read(String... path) {
        JsonElement found = values;
        for (String key : path) {
            if (found == null || !found.isJsonObject()) return null;
            found = found.getAsJsonObject().get(key);
        }
        return found;
    }

    private static boolean bool(boolean fallback, String... path) {
        JsonElement value = read(path);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                ? value.getAsBoolean() : fallback;
    }

    private static double number(double fallback, String... path) {
        JsonElement value = read(path);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return fallback;
        double parsed = value.getAsDouble();
        return Double.isFinite(parsed) ? parsed : fallback;
    }

    private static String string(String fallback, String... path) {
        JsonElement value = read(path);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : fallback;
    }

    public static double currencyRetention(String currencyId) {
        double fallback = number(0.0, "server", "death", "defaultCurrencyRetention");
        if (fallback < 0.0 || fallback > 1.0) fallback = 0.0;
        JsonElement rules = read("server", "death", "currencyRetention");
        if (currencyId == null || rules == null || !rules.isJsonArray()) return fallback;
        JsonArray list = rules.getAsJsonArray();
        for (JsonElement rule : list) {
            if (!rule.isJsonPrimitive() || !rule.getAsJsonPrimitive().isString()) continue;
            String text = rule.getAsString().trim();
            if (text.startsWith("{") && text.endsWith("}")) text = text.substring(1, text.length() - 1).trim();
            int separator = text.indexOf('=');
            if (separator < 0) separator = text.indexOf(':');
            if (separator <= 0 || separator == text.length() - 1) continue;
            String id = text.substring(0, separator).trim();
            if (id.startsWith("\"") && id.endsWith("\"") && id.length() >= 2) id = id.substring(1, id.length() - 1);
            if (!currencyId.equals(id)) continue;
            String ratio = text.substring(separator + 1).trim();
            if (ratio.endsWith(",")) ratio = ratio.substring(0, ratio.length() - 1).trim();
            try {
                double value = Double.parseDouble(ratio);
                if (Double.isFinite(value) && value >= 0.0 && value <= 1.0) return value;
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    /** Missing legacy keys default to read-only; malformed explicit policy fails closed. */
    public static boolean jeiEnabled() {
        if (!validForJei) return false;
        JsonElement group = read("server", "jei");
        if (group == null) return true;
        if (!group.isJsonObject()) return false;
        JsonElement enabled = group.getAsJsonObject().get("enabled");
        return enabled == null || (enabled.isJsonPrimitive() && enabled.getAsJsonPrimitive().isBoolean()
                && enabled.getAsBoolean());
    }

    public static JeiPolicy.Mode jeiDefaultMode() {
        JsonElement group = read("server", "jei");
        if (group == null) return JeiPolicy.Mode.READ_ONLY;
        if (!group.isJsonObject()) return JeiPolicy.Mode.HIDDEN;
        JsonElement configured = group.getAsJsonObject().get("defaultMode");
        if (configured == null) return JeiPolicy.Mode.READ_ONLY;
        if (!configured.isJsonPrimitive() || !configured.getAsJsonPrimitive().isString()) return JeiPolicy.Mode.HIDDEN;
        JeiPolicy.Mode mode = JeiPolicy.Mode.fromName(configured.getAsString());
        return mode == JeiPolicy.Mode.INHERIT ? JeiPolicy.Mode.HIDDEN : mode;
    }

    public static boolean loseCurrencyOnDeath() { return bool(false, "server", "death", "loseCurrencyOnDeath"); }
    public static boolean showTradeMessages() { return bool(true, "server", "messages", "showTradeMessages"); }
    public static boolean tradeMessagesInActionBar() { return bool(false, "server", "messages", "tradeMessagesInActionBar"); }
    public static boolean allowOverflowPurchases() { return bool(false, "server", "inventory", "allowOverflowPurchases"); }
    public static boolean cobbleDollarsEnabled() { return bool(false, "server", "compat", "cobbleDollars"); }
    public static boolean enableDecimalCurrency() { return bool(false, "server", "currency", "enableDecimalCurrency"); }
    public static int limitResetWorldTime() {
        double time = number(18000, "server", "limitReset", "worldTime");
        return time == Math.rint(time) && time >= 0 && time <= 23999 ? (int) time : 18000;
    }

    public static int fadeColor() {
        try {
            return Integer.parseInt(string("636363", "client", "fadeColor").trim().replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            return 0x636363;
        }
    }

    public static boolean showFadeMasks() { return bool(true, "client", "showFadeMasks"); }
    public static boolean layoutDebugEnabled() { return bool(false, "client", "enableLayoutDebug"); }
    public static boolean lastLayoutWide() { return true; }
    public static void setLastLayout(boolean wide) {
        setClient("lastLayout", new com.google.gson.JsonPrimitive(wide ? "wide" : "standard"));
    }
    public static boolean searchActive() { return bool(false, "client", "searchActive"); }
    public static void setSearchActive(boolean active) {
        setClient("searchActive", new com.google.gson.JsonPrimitive(active));
    }
    public static boolean itemPickerAllMode() { return !"inventory".equalsIgnoreCase(string("all", "client", "itemPickerMode")); }
    public static void setItemPickerAllMode(boolean allMode) {
        setClient("itemPickerMode", new com.google.gson.JsonPrimitive(allMode ? "all" : "inventory"));
    }
    public static double guiScale() {
        double value = number(DEFAULT_GUI_SCALE, "client", "guiScale");
        return value > 0.0 ? value : DEFAULT_GUI_SCALE;
    }
    public static void setGuiScale(double scale) {
        double value = Double.isFinite(scale) && scale > 0.0 ? scale : DEFAULT_GUI_SCALE;
        if (Math.abs(guiScale() - value) > 0.0001D) setClient("guiScale", new com.google.gson.JsonPrimitive(value));
    }
}
