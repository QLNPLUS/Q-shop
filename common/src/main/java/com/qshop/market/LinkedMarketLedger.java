package com.qshop.market;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Platform-neutral disk codec; the native adapter stores the JSON in a new SavedData tag. */
public final class LinkedMarketLedger {
    private final Map<String, LinkedMarketState> states = new HashMap<>();
    private final Set<String> pausedEntries = new HashSet<>();
    private final Set<String> absentMarkets = new HashSet<>();

    public LinkedMarketState get(String id) { return states.get(id); }
    public boolean put(String id, LinkedMarketState state) {
        if (!states.containsKey(id) && states.size() >= MarketLinkRules.MAX_MARKETS) return false;
        states.put(id, state);
        return true;
    }
    public Set<String> stateIds() { return Set.copyOf(states.keySet()); }
    public boolean setAbsent(String id, boolean absent) {
        return absent ? absentMarkets.add(id) : absentMarkets.remove(id);
    }
    public boolean takeAbsent(String id) { return absentMarkets.remove(id); }
    public boolean rememberEntry(String identity) { return pausedEntries.size() < 8192 && pausedEntries.add(identity); }
    public boolean takeEntry(String identity) { return pausedEntries.remove(identity); }

    public boolean isEmpty() { return states.isEmpty() && pausedEntries.isEmpty(); }

    public String serialize() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject groups = new JsonObject();
        states.keySet().stream().sorted().forEach(id -> {
            LinkedMarketState market = states.get(id);
            var state = market.engine();
            JsonObject record = new JsonObject();
            record.addProperty("key", market.policyKey());
            record.addProperty("bucket", state.bucket);
            record.addProperty("base", state.baseline);
            record.addProperty("offset", state.logOffset);
            record.addProperty("idle", state.idlePeriods);
            record.addProperty("up", market.increaseUnits());
            record.addProperty("down", market.decreaseUnits());
            record.addProperty("revision", market.revision());
            record.addProperty("absent", absentMarkets.contains(id));
            JsonArray queue = new JsonArray();
            for (double delta : state.pending) queue.add(delta);
            record.add("queue", queue);
            JsonArray history = new JsonArray();
            market.history().forEach(history::add);
            record.add("history", history);
            groups.add(id, record);
        });
        root.add("groups", groups);
        JsonArray paused = new JsonArray();
        pausedEntries.stream().sorted().forEach(paused::add);
        root.add("standalonePaused", paused);
        return root.toString();
    }

    public void deserialize(String json) {
        if (json == null || json.isBlank() || json.length() > 2_097_152) return;
        JsonObject root;
        try {
            root = JsonParser.parseString(json).getAsJsonObject();
            if (root.get("version").getAsInt() != 1) return;
        } catch (RuntimeException invalid) { return; }

        JsonObject groups = root.has("groups") && root.get("groups").isJsonObject()
                ? root.getAsJsonObject("groups") : new JsonObject();
        for (var entry : groups.entrySet()) {
            if (!MarketLinkRules.validId(entry.getKey()) || states.size() >= MarketLinkRules.MAX_MARKETS) continue;
            try {
                JsonObject v = entry.getValue().getAsJsonObject();
                String key = v.get("key").getAsString();
                double base = v.get("base").getAsDouble();
                double offset = v.get("offset").getAsDouble();
                if (key.length() > 1_024 || !EntryMarketRuntime.validPersistedBase(base, offset)) continue;
                LinkedMarketState state = new LinkedMarketState(key, v.get("bucket").getAsLong(), base);
                EntryMarketRuntime.restoreScalars(state.engine(), 0, v.get("idle").getAsInt(), offset);
                state.restore(v.get("up").getAsLong(), v.get("down").getAsLong(), v.get("revision").getAsLong());
                JsonArray queue = v.getAsJsonArray("queue");
                EntryMarketRuntime.restoreQueue(state.engine(), queue.size(), i -> queue.get(i).getAsDouble());
                JsonArray history = v.getAsJsonArray("history");
                EntryMarketRuntime.restoreHistory(history.size(), LinkedMarketState.HISTORY_LIMIT,
                        i -> history.get(i).getAsDouble(), state::addPoint);
                states.put(entry.getKey(), state);
                if (v.has("absent") && v.get("absent").getAsBoolean()) absentMarkets.add(entry.getKey());
            } catch (RuntimeException invalidRecord) {
                // One malformed record must not discard other market histories or any old QShop data.
            }
        }
        if (root.has("standalonePaused") && root.get("standalonePaused").isJsonArray()) {
            for (var entry : root.getAsJsonArray("standalonePaused")) {
                if (pausedEntries.size() >= 8192) break;
                if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()
                        && entry.getAsString().length() <= 500) pausedEntries.add(entry.getAsString());
            }
        }
    }
}
