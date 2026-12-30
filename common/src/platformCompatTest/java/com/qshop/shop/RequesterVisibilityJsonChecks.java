package com.qshop.shop;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qshop.api.RequesterVisibility.Mode;
import com.qshop.api.QShopAddonApi;
import com.qshop.jei.JeiPolicy;

/** Execute after Minecraft bootstrap; verify actual ShopJson and offline native guard contract. */
public final class RequesterVisibilityJsonChecks {
    private static int checks;

    private RequesterVisibilityJsonChecks() {}

    public static void run() {
        JsonObject source = JsonParser.parseString("""
                {"id":"requester_fixture","jeiMode":"READ_ONLY","tabs":[
                  {"name":"Public","entries":[{"type":"COMMAND","commands":[{"command":"say synthetic visibility fixture; never executed"}],"currency":"coins","price":1,"jeiMode":"JUMP"}]},
                  {"name":"Hidden","requesterVisibility":"HIDDEN","entries":[
                    {"type":"COMMAND","commands":[{"command":"say synthetic visibility fixture; never executed"}],"currency":"coins","price":2,"requesterVisibility":"SHOWN"}
                  ]}
                ]}
                """).getAsJsonObject();
        check(ShopJson.seedMissingEntryIds(source), "modern missing tab and entry IDs are seeded in existing fields");
        Shop shop = ShopJson.shopFromJson(source);
        check(shop.tabs.get(0).uuid.equals(ShopJson.shopFromJson(source).tabs.get(0).uuid), "modern tab stable across reload");
        var publicTab = shop.tabs.get(0);
        var publicEntry = publicTab.entries.get(0);
        var hiddenTab = shop.tabs.get(1);
        var hiddenEntry = hiddenTab.entries.get(0);
        check(shop.requesterVisibility == Mode.INHERIT && publicTab.requesterVisibility == Mode.INHERIT
                && publicEntry.requesterVisibility == Mode.INHERIT, "absent values stay compatible");
        check(RequesterOfferAccess.showEntry(shop, publicTab, publicEntry), "public inherited");
        check(!RequesterOfferAccess.showEntry(shop, hiddenTab, hiddenEntry), "hidden tab veto");
        check(!RequesterOfferAccess.showTab(shop, hiddenTab), "hidden tab absent itself");
        check(hiddenEntry.requesterVisibility == Mode.SHOWN, "explicit child preserved even if vetoed");
        check(hiddenEntry.copy().requesterVisibility == Mode.SHOWN, "ordinary copy preserves setting");
        JsonObject saved = ShopJson.shopToJson(shop);
        check(!saved.has("requesterVisibility"), "inherited key omitted");
        Shop roundtrip = ShopJson.shopFromJson(saved);
        check(roundtrip.jeiMode == JeiPolicy.Mode.READ_ONLY, "JEI shop unchanged");
        check(roundtrip.tabs.get(0).entries.get(0).jeiMode == JeiPolicy.Mode.JUMP, "JEI entry unchanged");
        check(roundtrip.tabs.get(1).requesterVisibility == Mode.HIDDEN, "tab saved");
        check(roundtrip.tabs.get(1).entries.get(0).requesterVisibility == Mode.SHOWN, "entry saved");
        source.addProperty("requesterVisibility", "hIdDen");
        shop = ShopJson.shopFromJson(source);
        check(!RequesterOfferAccess.showEntry(shop, shop.tabs.get(0), shop.tabs.get(0).entries.get(0)), "shop veto");
        source.add("requesterVisibility", JsonNull.INSTANCE);
        check(ShopJson.shopFromJson(source).requesterVisibility == Mode.HIDDEN, "malformed null denied");
        source.addProperty("requesterVisibility", true);
        check(ShopJson.shopFromJson(source).requesterVisibility == Mode.HIDDEN, "boolean denied");
        source.addProperty("requesterVisibility", "typo");
        check(ShopJson.shopFromJson(source).requesterVisibility == Mode.HIDDEN, "unknown value denied");
        source.remove("requesterVisibility");
        var rawEntry = source.getAsJsonArray("tabs").get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject();
        rawEntry.addProperty("requesterVisibility", "HIDDEN");
        var updated = ShopJson.shopFromJson(source);
        check(!RequesterOfferAccess.showEntry(updated, updated.tabs.get(0), updated.tabs.get(0).entries.get(0)),
                "hidden entry veto");
        check(RequesterOfferAccess.nativeRequirements(null, publicTab), "unguarded tab available offline");
        check(RequesterOfferAccess.nativeRequirements(null, publicEntry), "unguarded entry available offline");
        publicTab.requiredQuests.add("123456");
        publicTab.showWhenRequirementsNotMet = true;
        check(!RequesterOfferAccess.nativeRequirements(null, publicTab), "locked flag cannot reveal offline quest tab");
        publicEntry.requiredStages.add("unlock");
        publicEntry.showWhenRequirementsNotMet = true;
        check(!RequesterOfferAccess.nativeRequirements(null, publicEntry), "locked flag cannot reveal offline stage entry");
        check(!QShopAddonApi.isRequesterOfferVisible(null, null, "requester_fixture", 0, 0), "missing invalid context denied");
        check(RequesterOfferAccess.ownerRequirements(null, null, null, updated.tabs.get(0)),
                "offline unguarded path remains available");
        check(!RequesterOfferAccess.ownerRequirements(null, null, null, publicTab),
                "no authoritative quest context fails closed");
        check(!RequesterOfferAccess.ownerRequirements(null, null, null, publicEntry),
                "no verified offline stage provider fails closed");
        var parsed = new java.util.ArrayList<Long>();
        OfflineFtbQuestAccess.ids("123").forEach(parsed::add);
        check(parsed.equals(java.util.List.of(123L, 291L)), "native decimal then hexadecimal quest ID interpretation");
        check(!OfflineFtbQuestAccess.ids("n/a").iterator().hasNext(), "invalid quest id fails closed");
        checkPersistence();
        System.out.println("RequesterVisibilityJsonChecks: " + checks + " checks passed");
    }

    private static void checkPersistence() {
        var raw = JsonParser.parseString("""
                {"id":"legacy","uuid":"01234567-89ab-4def-8123-456789abcdef","custom":{"keep":true},
                 "entries":[{"uuid":"e2a34567-89ab-4def-8123-456789abcdef","type":"COMMAND","commands":[{"command":"say synthetic visibility fixture; never executed"}],"currency":"coins","price":1,"customEntry":[4,5]}]}
                """).getAsJsonObject();
        Shop shop = ShopJson.shopFromJson(raw);
        check(shop.tabs.get(0).uuid.equals(ShopJson.shopFromJson(raw).tabs.get(0).uuid), "implicit tab stable across reload");
        ShopTab tab = shop.tabs.get(0);
        ShopEntry entry = tab.entries.get(0);
        tab.requesterVisibility = Mode.HIDDEN;
        check(RequesterVisibilityDocument.update(raw, shop, 0, -1), "new tab policy on flat config");
        check(raw.getAsJsonObject("custom").get("keep").getAsBoolean(), "unknown top-level fields preserved");
        check(ShopJson.shopFromJson(raw).tabs.get(0).requesterVisibility == Mode.HIDDEN, "legacy tab survives reload");
        entry.requesterVisibility = Mode.SHOWN;
        check(RequesterVisibilityDocument.update(raw, shop, 0, 0), "surgical stable entry update");
        var stored = raw.getAsJsonArray("tabs").get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject();
        check(stored.getAsJsonArray("customEntry").size() == 2, "unknown entry fields preserved");
        check(raw.getAsJsonArray("entries").get(0).getAsJsonObject().get("requesterVisibility").getAsString().equals("SHOWN"),
                "legacy entry mirror stays consistent");
        entry.requesterVisibility = Mode.INHERIT;
        check(RequesterVisibilityDocument.update(raw, shop, 0, 0) && !stored.has("requesterVisibility"), "explicit inherit removes key");
        stored.addProperty("uuid", "40234567-89ab-4def-8123-456789abcdef");
        check(!RequesterVisibilityDocument.update(raw, shop, 0, 0), "replaced entry not modified");
    }

    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
}
