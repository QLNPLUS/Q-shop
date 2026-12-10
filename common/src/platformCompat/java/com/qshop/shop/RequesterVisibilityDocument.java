package com.qshop.shop;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.qshop.api.RequesterVisibility;
import com.qshop.api.RequesterVisibility.Mode;

/** Surgical authoring: keep unknown fields, and refuse to apply to a replaced or ambiguous object. */
final class RequesterVisibilityDocument {
    private RequesterVisibilityDocument() {}

    static boolean update(JsonObject source, Shop shop, int tabIndex, int entryIndex) {
        if (!text(source, "id").equals(shop.id) || shop.uuid == null
                || !text(source, "uuid").equalsIgnoreCase(shop.uuid.toString())) return false;
        if (tabIndex < 0) {
            apply(source, shop.requesterVisibility);
            return true;
        }
        ShopTab tab = shop.tabs.get(tabIndex);
        boolean first = tabIndex == 0;
        JsonArray tabs = array(source, "tabs");
        JsonArray legacy = array(source, "entries");
        JsonObject rawTab;
        boolean needsTabs = tabs == null || tabs.isEmpty();
        if (needsTabs) {
            if (!first || shop.tabs.size() != 1 || tab.uuid.isBlank()) return false;
            if (legacy == null && !tab.entries.isEmpty()) return false;
            // The previous flat document had no place for tab metadata. Reuse its
            // exact entries and leave the legacy mirror untouched except at the target.
            rawTab = new JsonObject();
            rawTab.addProperty("uuid", tab.uuid);
            rawTab.addProperty("name", tab.name);
            rawTab.add("entries", legacy == null ? new JsonArray() : legacy.deepCopy());
        } else {
            rawTab = unique(tabs, tab.uuid);
            if (rawTab == null) return false;
        }
        if (entryIndex < 0) {
            apply(rawTab, tab.requesterVisibility);
        } else {
            ShopEntry entry = tab.entries.get(entryIndex);
            JsonObject rawEntry = unique(array(rawTab, "entries"), entry.uuid);
            if (rawEntry == null) return false;
            apply(rawEntry, entry.requesterVisibility);
            if (first) {
                JsonObject mirrored = unique(legacy, entry.uuid);
                if (mirrored != null) apply(mirrored, entry.requesterVisibility);
            }
        }
        if (needsTabs) {
            tabs = new JsonArray();
            tabs.add(rawTab);
            source.add("tabs", tabs);
        }
        return true;
    }

    private static void apply(JsonObject object, Mode mode) {
        if (mode == Mode.INHERIT) object.remove(RequesterVisibility.JSON_KEY);
        else object.addProperty(RequesterVisibility.JSON_KEY, mode == null ? Mode.HIDDEN.name() : mode.name());
    }

    private static JsonObject unique(JsonArray array, String id) {
        if (array == null || id == null || id.isBlank()) return null;
        JsonObject selected = null;
        for (JsonElement element : array) {
            if (!element.isJsonObject() || !id.equals(text(element.getAsJsonObject(), "uuid"))) continue;
            if (selected != null) return null;
            selected = element.getAsJsonObject();
        }
        return selected;
    }

    private static String text(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    private static JsonArray array(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : null;
    }
}
