package com.qshop.shop;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qshop.config.QShopCommonConfig;
import com.qshop.jei.JeiPolicy;
import com.qshop.jei.JeiPolicy.Mode;
import net.neoforged.fml.config.IConfigSpec;

/** Run on a NeoForge runtime after Minecraft registries have been bootstrapped. */
public final class JeiJsonChecks {
    private static int checks;

    public static void main(String[] args) {
        run();
        System.out.println("JeiJsonChecks: " + checks + " checks passed");
    }

    public static void run() {
        RequesterVisibilityJsonChecks.run();
        String commandEntry = """
                {"type":"COMMAND","currency":"coins","price":100,
                 "commands":[{"command":"say synthetic test only; never executed"}]}
                """;
        JsonObject legacy = parse("""
                {"id":"jei_legacy","displayName":"Legacy shop","entries":[%s]}
                """.formatted(commandEntry));
        ShopJson.seedMissingEntryIds(legacy);
        Shop old = ShopJson.shopFromJson(legacy);
        ShopTab oldTab = old.tabs.get(0);
        ShopEntry oldEntry = oldTab.entries.get(0);
        check(old.jeiMode == Mode.INHERIT && oldTab.jeiMode == Mode.INHERIT && oldEntry.jeiMode == Mode.INHERIT,
                "missing policy inherits at every level in legacy shop");
        check(effective(old, oldTab, oldEntry) == Mode.READ_ONLY, "legacy shop is read-only by default");
        JsonObject oldOutput = ShopJson.shopToJson(old);
        check(!oldOutput.has("jeiMode") && !firstTab(oldOutput).has("jeiMode")
                && !firstEntry(firstTab(oldOutput)).has("jeiMode"), "legacy JSON has no added policy fields");

        JsonObject canonical = oldOutput.deepCopy();
        canonical.addProperty("jeiMode", " jUmP ");
        JsonObject tabJson = firstTab(canonical);
        tabJson.addProperty("jeiMode", "hidden");
        JsonObject entryJson = firstEntry(tabJson);
        entryJson.addProperty("jeiMode", "JUMP");
        // Canonical tab is authoritative when the saved document carries the compatibility mirror too.
        firstEntry(canonical).addProperty("jeiMode", "READ_ONLY");
        Shop changed = ShopJson.shopFromJson(canonical);
        ShopTab tab = changed.tabs.get(0);
        ShopEntry entry = tab.entries.get(0);
        check(changed.jeiMode == Mode.JUMP && tab.jeiMode == Mode.HIDDEN && entry.jeiMode == Mode.JUMP,
                "the policy is parsed at every canonical scope");
        check(effective(changed, tab, entry) == Mode.HIDDEN, "JUMP cannot override hidden tab");
        check(oldEntry.uuid.equals(entry.uuid), "policy edits keep stable entry identity");
        ShopEntry clone = entry.copy();
        check(clone.jeiMode == entry.jeiMode && !clone.uuid.equals(entry.uuid),
                "duplicate keeps source policy but receives a fresh UUID");
        JsonObject saved = ShopJson.shopToJson(changed);
        check(saved.get("jeiMode").getAsString().equals("JUMP"), "writer uses canonical shop mode spelling");
        check(firstTab(saved).get("jeiMode").getAsString().equals("HIDDEN"), "writer retains tab veto");
        check(firstEntry(saved).get("jeiMode").getAsString().equals("JUMP"), "writer mirrors first-tab entry policy");
        Shop reread = ShopJson.shopFromJson(saved);
        check(reread.tabs.get(0).entries.get(0).jeiMode == Mode.JUMP, "canonical save and re-read preserve policy");

        for (String invalid : new String[]{"null", "17", "true", "[]", "{}", "\"typo\""}) {
            entryJson.add("jeiMode", JsonParser.parseString(invalid));
            check(ShopJson.entryFromJson(entryJson).jeiMode == Mode.HIDDEN, "malformed explicit entry hides: " + invalid);
        }
        canonical.addProperty("jeiMode", "INHERIT");
        tabJson.addProperty("jeiMode", "READ_ONLY");
        entryJson.addProperty("jeiMode", "JUMP");
        Shop restored = ShopJson.shopFromJson(canonical);
        check(effective(restored, restored.tabs.get(0), restored.tabs.get(0).entries.get(0)) == Mode.JUMP,
                "a second read uses the nearest explicit visible mode");
        check(!ShopJson.shopToJson(restored).has("jeiMode"), "explicit INHERIT normalizes to omission");

        CommentedConfig generated = CommentedConfig.inMemory();
        loadConfig(generated);
        try {
            check(QShopCommonConfig.jeiEnabled(), "new NeoForge config enables read-only projection");
            check(QShopCommonConfig.jeiDefaultMode() == Mode.READ_ONLY, "new NeoForge config default is READ_ONLY");
            CommentedConfig disabled = CommentedConfig.inMemory();
            disabled.set("server.jei.enabled", false);
            disabled.set("server.jei.defaultMode", "JUMP");
            loadConfig(disabled);
            check(!QShopCommonConfig.jeiEnabled() && QShopCommonConfig.jeiDefaultMode() == Mode.JUMP,
                    "global switch and global mode are independently read from loaded config");
            check(JeiPolicy.resolve(QShopCommonConfig.jeiEnabled(), QShopCommonConfig.jeiDefaultMode(),
                    Mode.JUMP, Mode.JUMP, Mode.JUMP) == Mode.HIDDEN, "global off is a hard veto");
            for (Object malformed : new Object[]{"HIDEN", "INHERIT", 17, true}) {
                CommentedConfig invalid = CommentedConfig.inMemory();
                invalid.set("server.jei.enabled", "true"); // string is not the boolean opt-in
                invalid.set("server.jei.defaultMode", malformed);
                loadConfig(invalid);
                check(!QShopCommonConfig.jeiEnabled(), "malformed master switch disables JEI");
                check(QShopCommonConfig.jeiDefaultMode() == Mode.HIDDEN, "malformed global mode hides");
            }
        } finally {
            QShopCommonConfig.SPEC.acceptConfig(null);
        }
    }

    private static void loadConfig(CommentedConfig config) {
        QShopCommonConfig.SPEC.correct(config);
        // This detached JavaExec test has no FML mod container or file system config.
        // Use FML's actual sealed in-memory config record, not a fake implementation.
        try {
            var nativeConfig = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructor(
                    CommentedConfig.class, java.nio.file.Path.class, net.neoforged.fml.config.ModConfig.class);
            if (!nativeConfig.trySetAccessible()) throw new AssertionError("FML synthetic config fixture inaccessible");
            QShopCommonConfig.SPEC.acceptConfig((IConfigSpec.ILoadedConfig) nativeConfig.newInstance(config, null, null));
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("FML synthetic config fixture changed", failure);
        }
    }

    private static JsonObject parse(String json) { return JsonParser.parseString(json).getAsJsonObject(); }

    private static JsonObject firstTab(JsonObject shop) {
        return shop.getAsJsonArray("tabs").get(0).getAsJsonObject();
    }

    private static JsonObject firstEntry(JsonObject object) {
        return object.getAsJsonArray("entries").get(0).getAsJsonObject();
    }

    private static Mode effective(Shop shop, ShopTab tab, ShopEntry entry) {
        return JeiPolicy.resolve(true, Mode.READ_ONLY, shop.jeiMode, tab.jeiMode, entry.jeiMode);
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
        checks++;
    }
}
