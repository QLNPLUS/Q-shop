package com.qshop.shop;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashSet;
import java.util.Set;

/** Runs in the NeoForge compile classpath without initializing gameplay or touching any live files. */
public final class EntryIdentityChecks {
    private EntryIdentityChecks() {}

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void run() {
        JsonObject legacy = JsonParser.parseString("{\"id\":\"shop\",\"extra\":42,\"entries\":[{\"uuid\":\"explicit\",\"extra\":3},{\"label\":\"keep\"},{\"uuid\":\"\"}]}").getAsJsonObject();
        require(ShopJson.seedMissingEntryIds(legacy), "seed missing legacy UUIDs");
        JsonArray rows = legacy.getAsJsonArray("entries");
        String second = rows.get(1).getAsJsonObject().get("uuid").getAsString();
        String third = rows.get(2).getAsJsonObject().get("uuid").getAsString();
        require(!second.isBlank() && !third.isBlank() && !second.equals(third), "missing siblings get unique IDs");
        require(rows.get(0).getAsJsonObject().get("uuid").getAsString().equals("explicit")
                && rows.get(1).getAsJsonObject().get("label").getAsString().equals("keep")
                && legacy.get("extra").getAsInt() == 42, "preserve IDs and unknown fields");
        require(!ShopJson.seedMissingEntryIds(legacy), "legacy migration is idempotent");
        JsonObject reread = JsonParser.parseString(legacy.toString()).getAsJsonObject();
        require(!ShopJson.seedMissingEntryIds(reread) && reread.equals(legacy), "JSON reload retains identities");

        JsonObject tabs = JsonParser.parseString("{\"entries\":[{\"uuid\":\"mirror\"}],\"tabs\":[{\"entries\":[{}]},{\"entries\":[{\"uuid\":\"other-tab\"}]}]}").getAsJsonObject();
        require(ShopJson.seedMissingEntryIds(tabs) && !ShopJson.seedMissingEntryIds(tabs), "canonical multi-tab migration");
        require(tabs.getAsJsonArray("entries").get(0).getAsJsonObject().get("uuid").getAsString().equals("mirror"),
                "do not overwrite explicit mirror IDs");
        Set<String> seen = new HashSet<>();
        ShopJson.requireUniqueEntryId("market","common",seen);
        boolean rejected = false;
        try { ShopJson.requireUniqueEntryId("market","common",seen); } catch (IllegalArgumentException expected) { rejected = true; }
        require(rejected, "same-shop duplicate rejected including a different tab");
        ShopJson.requireUniqueEntryId("another","common",new HashSet<>());

        JsonObject options = JsonParser.parseString("{\"randomV2\":true,\"quoteSide\":\"reward\",\"quoteCurrency\":\"silver\",\"referenceUnits\":24,\"maxPeriods\":3,\"maxImpactPercent\":9,\"idleGrace\":4,\"idleGainPercent\":6,\"idleCapPercent\":20,\"periodCapPercent\":13,\"totalCapPercent\":50}").getAsJsonObject();
        DynamicPricing dp = new DynamicPricing();
        ShopJson.readPricingOptions(options, dp); dp.sanitize();
        DynamicPricing copy = dp.copy();
        require(copy.randomV2 && copy.quoteSide.equals("REWARD") && copy.quoteCurrency.equals("silver")
                && copy.marketParams().equals(dp.marketParams()) && copy.referenceUnits == 24 && copy.maxPeriods == 3,
                "JSON/KubeJS settings agree with copied rule");
        require(!new DynamicPricing().randomV2, "legacy random markets stay opt-out");
        System.out.println("QShop entry identity and pricing schema checks passed.");
    }
}
